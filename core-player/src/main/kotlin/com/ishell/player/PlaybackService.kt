// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.ishell.player.history.PlayClock
import com.ishell.player.history.ItemTransition
import com.ishell.player.history.PlayEndReason
import com.ishell.player.history.PlayEndings
import com.ishell.player.history.PlayHistorySink
import com.ishell.player.history.PlayTracker
import com.ishell.player.history.TrackedItem
import com.ishell.player.monitor.MonitorMeter
import com.ishell.player.monitor.NowPlayingTech
import com.ishell.player.monitor.PlaybackProbe

/**
 * [MediaSessionService] wrapping an [ExoPlayer]: promotes itself to a
 * `mediaPlayback` foreground service with a `MediaStyle` notification while
 * playing (handled by the base class — see docs/android.md §8), and taps
 * decoded PCM for [VisualizerDisplay] via a [VisualizerPipeline].
 *
 * Also runs the listening-history [PlayTracker] (docs/design.md §6.8): here,
 * not in the UI, so plays are tracked with the app in the background. Its
 * output goes to the [PlayHistorySink] the `Application` provides.
 */
@UnstableApi // Required by the custom buildAudioSink()/TeeAudioProcessor wiring below.
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var visualizerPipeline: VisualizerPipeline
    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession
    private lateinit var playTracker: PlayTracker
    private val playEndings = PlayEndings()

    override fun onCreate() {
        super.onCreate()

        visualizerPipeline = VisualizerPipeline(serviceScope, outputLatencyMs = outputLatencyEstimateMs(), meter = MonitorMeter(serviceScope))

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .setAudioProcessors(arrayOf(visualizerPipeline.audioProcessor))
                    // Media3's default provider, only observed: mode 7 reads route and latency from its AudioTrack.
                    .setAudioOutputProvider(PlaybackProbe.outputProvider(context))
                    .build()
        }

        player = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            // The status line shows the device's media volume, not the player's own
            // gain (docs/design.md §3 review item #1) -- but *not* through this
            // builder's own setDeviceVolumeControlEnabled(true): on at least one test
            // emulator, Media3's own device-volume path echoed success without ever
            // moving the real STREAM_MUSIC index (4d-fix review). PlayerViewModel talks
            // to AudioManager.setStreamVolume(STREAM_MUSIC, ...) directly instead, so
            // this player's own gain (the default Player.volume = 1.0) is the only
            // volume knob left unused here -- never touched, so the two never fight.
            // Default is false: without this, unplugging a wired/Bluetooth headset would
            // keep playing out loud on the speaker instead of pausing (review item #1).
            .setHandleAudioBecomingNoisy(true)
            // Already the Builder's default (WAKE_MODE_LOCAL, unless a stuck...DetectionTimeoutMs
            // is MAX_VALUE, which none of ours are — confirmed against the Media3 1.11.1 docs,
            // see the PR description) — set explicitly so screen-off background playback (review
            // item #2) doesn't depend on relying on an implicit default. Requires WAKE_LOCK,
            // declared in this module's manifest.
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        PlaybackProbe.attach(player)

        val historyProvider = application as? PlayHistorySink.Provider
        playTracker = PlayTracker(
            clock = object : PlayClock {
                override fun wallMs(): Long = System.currentTimeMillis()
                override fun elapsedMs(): Long = SystemClock.elapsedRealtime()
            },
            sink = historyProvider?.playHistorySink ?: PlayHistorySink.None,
            contextPlaylistId = { (application as? PlayContextProvider)?.checkedOutPlaylistId },
        )

        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    visualizerPipeline.setPlaying(isPlaying)
                    playTracker.onPlayingChanged(isPlaying)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val next = mediaItem?.toTrackedItem()
                    val transition = when (reason) {
                        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> ItemTransition.Auto
                        Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> ItemTransition.Repeat
                        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> ItemTransition.Seek
                        else -> ItemTransition.QueueChanged
                    }
                    // null: QueueController rebuilt the queue around the same entry, the same session goes on.
                    val reasonForPrevious = playEndings.onTransition(next, transition) ?: return
                    // The player may land on this entry without playing it (the last track of the queue
                    // removed), and onIsPlayingChanged only comes after this: no play opens for it.
                    if (!player.isPlaying) playTracker.onPlayingChanged(false)
                    playTracker.onItemChanged(next, reasonForPrevious)
                    publishTech(player.currentTracks)
                    player.duration.takeIf { it != C.TIME_UNSET }?.let(playTracker::onDurationKnown)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_READY -> player.duration.takeIf { it != C.TIME_UNSET }?.let(playTracker::onDurationKnown)
                        Player.STATE_ENDED -> playTracker.end(playEndings.onQueueEnded())
                        Player.STATE_IDLE -> playTracker.end(playEndings.onPlayerStopped(failed = player.playerError != null))
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    playTracker.end(playEndings.onPlayerStopped(failed = true))
                }

                // Embedded lyrics (docs/design.md §6.6) ride on the selected audio format's
                // static metadata, which a MediaController doesn't carry -- handed to the app
                // in-process instead, keyed by the item they belong to.
                override fun onTracksChanged(tracks: Tracks) {
                    publishTech(tracks)
                    val mediaId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
                    if (mediaId == null) {
                        NowPlayingLyricsTags.publish(null)
                        return
                    }
                    val format = tracks.selectedAudioFormat()
                    if (format != null) NowPlayingLyricsTags.publish(NowPlayingLyricsTags.extract(mediaId, format.metadata))
                }
            },
        )

        // Crash/kill insurance: the open session's state is written out every
        // CHECKPOINT_INTERVAL_MS, so an app killed mid-track still records it (as
        // `stopped`) on the next start. Cheap: one small file, and nothing at all
        // when no session is open.
        serviceScope.launch {
            while (isActive) {
                delay(CHECKPOINT_INTERVAL_MS)
                playTracker.checkpoint()
            }
        }

        mediaSession = MediaSession.Builder(this, player).build()
    }

    /** Mode 7's `track` pane: the selected audio format, tags included — a MediaController gets neither the tags nor the uri. */
    private fun publishTech(tracks: Tracks) {
        val item = player.currentMediaItem
        val mediaId = item?.mediaId?.takeIf { it.isNotBlank() }
        NowPlayingTech.publish(
            mediaId?.let { NowPlayingTech.describe(it, item.localConfiguration?.uri?.toString(), tracks.selectedAudioFormat()) },
        )
    }

    private fun Tracks.selectedAudioFormat(): Format? = groups
        .filter { it.type == C.TRACK_TYPE_AUDIO }
        .firstNotNullOfOrNull { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onDestroy() {
        playTracker.end(PlayEndReason.Stopped)
        visualizerPipeline.shutdown()
        NowPlayingTech.publish(null)
        PlaybackProbe.detach()
        mediaSession.release()
        player.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Best-effort output latency estimate for the visualizer (see
     * [VisualizerPipeline]'s KDoc for why this, not a decode-position
     * comparison). There's no public `AudioManager` property for the output
     * path's actual hardware/mixer latency (`PROPERTY_OUTPUT_LATENCY` isn't
     * real API, despite showing up in some latency-measurement snippets) --
     * `PROPERTY_OUTPUT_FRAMES_PER_BUFFER` / `PROPERTY_OUTPUT_SAMPLE_RATE` is
     * the one actually documented (Android's own low-latency-audio guidance
     * uses exactly this division): the device's minimum output buffer
     * duration. Static device properties -- read once, not per-frame.
     */
    private fun outputLatencyEstimateMs(): Long {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0L
        val sampleRate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toLongOrNull() ?: return 0L
        val framesPerBuffer = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toLongOrNull() ?: return 0L
        if (sampleRate <= 0) return 0L
        return framesPerBuffer * 1000L / sampleRate
    }

    companion object {
        /** How often the open play session is checkpointed (docs/design.md §6.8). */
        const val CHECKPOINT_INTERVAL_MS = 30_000L
    }
}

/**
 * The `Application` side of the playback context: which playlist is checked
 * out right now (`context_playlist_id` of a play), or `null`.
 */
interface PlayContextProvider {
    val checkedOutPlaylistId: String?
}

/** Media item extras the app sets so the tracker knows what it's playing — see [toTrackedItem]. */
object PlayItemExtras {
    const val RECORDING_ID = "com.ishell.recording_id"
    const val DURATION_MS = "com.ishell.duration_ms"

    /** On the one track the user chose when it replaced the queue, different for every choice; tells choosing a track from checking out a playlist. */
    const val PICK_ID = "com.ishell.pick_id"
}

private fun MediaItem.toTrackedItem(): TrackedItem {
    val extras = mediaMetadata.extras
    return TrackedItem(
        itemKey = mediaId,
        recordingId = extras?.getString(PlayItemExtras.RECORDING_ID)?.takeIf { it.isNotBlank() },
        fallbackDurationMs = extras?.getLong(PlayItemExtras.DURATION_MS, 0L)?.takeIf { it > 0 },
        pickId = extras?.getLong(PlayItemExtras.PICK_ID, 0L)?.takeIf { it != 0L },
    )
}
