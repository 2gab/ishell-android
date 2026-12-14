// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import android.content.Context
import android.media.AudioManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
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

/**
 * [MediaSessionService] wrapping an [ExoPlayer]: promotes itself to a
 * `mediaPlayback` foreground service with a `MediaStyle` notification while
 * playing (handled by the base class — see docs/android.md §8), and taps
 * decoded PCM for [VisualizerDisplay] via a [VisualizerPipeline].
 */
@UnstableApi // Required by the custom buildAudioSink()/TeeAudioProcessor wiring below.
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var visualizerPipeline: VisualizerPipeline
    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession

    override fun onCreate() {
        super.onCreate()

        visualizerPipeline = VisualizerPipeline(serviceScope, outputLatencyMs = outputLatencyEstimateMs())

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

        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    visualizerPipeline.setPlaying(isPlaying)
                }

                // Embedded lyrics (docs/design.md §6.6) ride on the selected audio format's
                // static metadata, which a MediaController doesn't carry -- handed to the app
                // in-process instead, keyed by the item they belong to.
                override fun onTracksChanged(tracks: Tracks) {
                    val mediaId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
                    if (mediaId == null) {
                        NowPlayingLyricsTags.publish(null)
                        return
                    }
                    val format = tracks.groups
                        .filter { it.type == C.TRACK_TYPE_AUDIO }
                        .firstNotNullOfOrNull { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) }
                    if (format != null) NowPlayingLyricsTags.publish(NowPlayingLyricsTags.extract(mediaId, format.metadata))
                }
            },
        )

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onDestroy() {
        visualizerPipeline.shutdown()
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
}
