// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.monitor

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioTimestamp
import android.media.AudioTrack
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutput
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/** Where the sound comes out (mode 7's `output` pane). */
enum class OutputRoute(val token: String) {
    Speaker("speaker"),
    Wired("wired"),
    Bluetooth("bt"),
    Usb("usb"),
    ;

    companion object {
        /** An `AudioDeviceInfo.TYPE_*`; `null` for anything else (HDMI, remote…), which the pane shows as unknown. */
        fun ofDeviceType(type: Int): OutputRoute? = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> Speaker
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE,
            -> Wired
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST,
            -> Bluetooth
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> Usb
            else -> null
        }
    }
}

/** [route]/[latencyMs] are `null` when the system doesn't say (nothing playing, no timestamp yet). */
data class OutputReading(val route: OutputRoute? = null, val latencyMs: Int? = null)

/**
 * Read-only view of the playback service's output for mode 7: only public
 * API (Media3's `AudioTrackAudioOutput.getAudioTrack`, then the platform's
 * `AudioTrack`), and nothing is sampled unless someone asks.
 */
object PlaybackProbe {
    @Volatile private var track: WeakReference<AudioTrack>? = null
    @Volatile private var player: Player? = null

    internal fun attach(player: Player) {
        this.player = player
    }

    internal fun detach() {
        player = null
        track = null
    }

    /**
     * How much of the item is loaded ahead of what's playing (`bufferedPosition −
     * currentPosition`). Hops to the player's thread for that one read.
     */
    suspend fun bufferedAheadMs(): Long? = withContext(Dispatchers.Main.immediate) {
        player?.takeIf { it.currentMediaItem != null }?.let { (it.bufferedPosition - it.currentPosition).coerceAtLeast(0) }
    }

    /**
     * How far ahead Media3 loads a local file before it pauses loading: its own default,
     * which the service keeps. It then plays most of that down before loading again.
     */
    @get:OptIn(UnstableApi::class)
    val targetBufferMs: Long get() = DefaultLoadControl.DEFAULT_MAX_BUFFER_FOR_LOCAL_PLAYBACK_MS.toLong()

    fun readOutput(): OutputReading {
        val current = track?.get() ?: return OutputReading()
        return try {
            if (current.state != AudioTrack.STATE_INITIALIZED) return OutputReading()
            OutputReading(
                route = current.routedDevice?.type?.let(OutputRoute::ofDeviceType),
                latencyMs = if (current.playState == AudioTrack.PLAYSTATE_PLAYING) latencyMs(current) else null,
            )
        } catch (_: IllegalStateException) {
            OutputReading() // Released by the player between the check and the read.
        }
    }

    private fun latencyMs(track: AudioTrack): Int? {
        val timestamp = AudioTimestamp()
        if (!track.getTimestamp(timestamp)) return null
        return OutputLatency.estimateMs(
            headFrames = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL,
            presentedFrames = timestamp.framePosition,
            presentedAtNanos = timestamp.nanoTime,
            nowNanos = System.nanoTime(),
            sampleRateHz = track.sampleRate,
        )
    }

    /** The default output provider, remembering the `AudioTrack` it opened last. Playback itself is untouched. */
    @UnstableApi
    internal fun outputProvider(context: Context): AudioOutputProvider =
        object : ForwardingAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()) {
            override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput =
                super.getAudioOutput(config).also { output ->
                    track = (output as? AudioTrackAudioOutput)?.let { WeakReference(it.audioTrack) }
                }
        }
}

/**
 * Output latency from `AudioTrack.getTimestamp`: the system says which frame
 * was at the speaker at a given instant; extrapolated to now, its distance
 * to the frame the mixer is already taking from the track is the time spent
 * in mixer, HAL and device. Media3's own buffering ahead isn't included.
 */
object OutputLatency {
    private const val MAX_PLAUSIBLE_MS = 2_000L
    private const val MAX_TIMESTAMP_AGE_NANOS = 10_000_000_000L

    fun estimateMs(headFrames: Long, presentedFrames: Long, presentedAtNanos: Long, nowNanos: Long, sampleRateHz: Int): Int? {
        val ageNanos = nowNanos - presentedAtNanos
        // Zero frames: the timestamp isn't running yet. Old: it stopped being updated.
        if (sampleRateHz <= 0 || presentedFrames <= 0 || ageNanos !in 0..MAX_TIMESTAMP_AGE_NANOS) return null
        val presentedNow = (presentedFrames and 0xFFFFFFFFL) + ageNanos * sampleRateHz / 1_000_000_000L
        val ms = (headFrames - presentedNow) * 1000 / sampleRateHz
        return ms.takeIf { it in 1..MAX_PLAUSIBLE_MS }?.toInt()
    }
}
