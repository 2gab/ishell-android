// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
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

    /**
     * `ExoPlayer.getCurrentPosition()` may only be called on the app's main
     * thread (it throws otherwise) -- but [VisualizerPipeline] reads
     * [audiblePositionMs] from its own background FFT loop. This is sampled
     * on the main thread (same dispatcher [serviceScope] already uses) and
     * handed over as a plain `@Volatile` field, safe to read from any thread.
     */
    @Volatile private var lastKnownPositionMs = 0L

    override fun onCreate() {
        super.onCreate()

        visualizerPipeline = VisualizerPipeline(serviceScope, audiblePositionMs = { lastKnownPositionMs })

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
            // The status line shows the device's media volume, not the player's
            // own gain (docs/design.md §3 review item #1) -- this makes
            // getDeviceVolume()/getDeviceInfo() reflect the real
            // STREAM_MUSIC level, and setDeviceVolume() actually change it,
            // instead of both being a no-op local-only value disconnected
            // from the hardware volume buttons.
            .setDeviceVolumeControlEnabled(true)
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
            },
        )

        mediaSession = MediaSession.Builder(this, player).build()

        serviceScope.launch {
            while (isActive) {
                lastKnownPositionMs = player.currentPosition
                delay(POSITION_SAMPLE_INTERVAL_MS)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onDestroy() {
        visualizerPipeline.shutdown()
        mediaSession.release()
        player.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val POSITION_SAMPLE_INTERVAL_MS = 33L // matches VisualizerPipeline's own ~30fps tick
    }
}
