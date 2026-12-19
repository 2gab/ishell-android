// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.ishell.player.monitor.MonitorMeter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer

/**
 * Wires a cheap [TeeAudioProcessor] sink (does only an array copy, on
 * whatever internal ExoPlayer thread calls it) to a background consumer
 * loop that runs the actual FFT/log-band/auto-gain/gravity pipeline
 * (docs/design.md §7) and publishes bars to [VisualizerDisplay], at a fixed
 * ~30fps.
 *
 * The poll loop only runs while [setPlaying] is `true`, something is
 * actually observing [VisualizerDisplay.bars] ([VisualizerDisplay.hasObservers])
 * — e.g. not with the screen off — **and** `viz` isn't `off`
 * ([VisualizerDisplay.enabled]), so no FFT work happens when nobody can see
 * it (ADR 0005); [VisualizerGate] owns that decision. The sink itself
 * short-circuits on [VisualizerDisplay.isCapturing], so PCM isn't even
 * decoded then, and stopping drops the buffered PCM window.
 *
 * ## Latency compensation (docs/design.md §7)
 *
 * [outputLatencyMs] delays when a computed frame of bars is actually
 * *published* (see [enqueueForDisplay]/[flushDueFrames]), so what's drawn
 * corresponds to what's audible, not to what's merely been decoded.
 *
 * The first approach tried here compared "how many PCM frames have been
 * tee'd so far" (from the same buffers [handleBuffer] decodes) against
 * `Player.getCurrentPosition()` (which Media3 computes correctly using the
 * sink's measured `AudioTrack` timestamp). On a real device this turned out
 * to measure the wrong thing: `handleBuffer` runs the moment ExoPlayer
 * *decodes* a buffer, which it does well ahead of real time (it keeps
 * several seconds of decoded audio queued), so that gap is the decode-ahead
 * buffer's depth, not a fixed hardware latency — it grew unboundedly over
 * a single track's playback (84ms → 600ms+ in under 30s) instead of
 * settling at a stable value, confirmed by the measured-latency log this
 * class used to emit.
 *
 * `DefaultAudioSink` doesn't expose the underlying `AudioTrack` for a direct
 * `getTimestamp()` read, so [outputLatencyMs] instead comes from the
 * device's minimum output buffer duration (`PROPERTY_OUTPUT_FRAMES_PER_BUFFER`
 * / `PROPERTY_OUTPUT_SAMPLE_RATE`, see `PlaybackService`) — a real
 * `AudioManager` property, not a true round-trip hardware-latency reading
 * (there isn't a public API for that), but a genuine, stable, device-reported
 * number, which the decode-ahead comparison never was. See the PR
 * description for the measured value.
 *
 * `TeeAudioProcessor` (and the `AudioProcessor` interface it implements)
 * are marked `@UnstableApi` by Media3 — see docs/android.md §8.
 */
@UnstableApi
class VisualizerPipeline(
    private val scope: CoroutineScope,
    private val outputLatencyMs: Long = 0L,
    /** Mode 7's levels, fed from this same tee; it decides by itself whether anyone is looking. */
    private val meter: MonitorMeter? = null,
) {

    private val ring = PcmRingBuffer(capacity = VisualizerEngine.DEFAULT_FFT_SIZE * 2)
    private val engine = VisualizerEngine()
    private val autoGain = AutoGain()

    private var gravity: BarGravity? = null
    private var gravityBandCount = -1

    private var sinkChannelCount = 0
    private var sinkEncoding = C.ENCODING_INVALID
    private var sinkSampleRateHz = 0

    private val pendingDisplay = ArrayDeque<Pair<Long, FloatArray>>()

    private val isPlaying = MutableStateFlow(false)
    private var loopJob: Job? = null
    private val coordinatorJob: Job

    private val gate = VisualizerGate(
        object : VisualizerCapture {
            override fun start() = startLoop()
            override fun stop() = stopLoop()
        },
    )

    init {
        Log.i(TAG, "output latency estimate: ${outputLatencyMs}ms (AudioManager.PROPERTY_OUTPUT_LATENCY)")
        coordinatorJob = scope.launch {
            combine(isPlaying, VisualizerDisplay.subscriberCount, VisualizerDisplay.enabled) { playing, subscribers, enabled ->
                Triple(playing, subscribers, enabled)
            }.distinctUntilChanged().collect { (playing, subscribers, enabled) ->
                gate.update(playing = playing, subscribers = subscribers, enabled = enabled)
            }
        }
    }

    val audioProcessor: TeeAudioProcessor = TeeAudioProcessor(
        object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                sinkChannelCount = channelCount
                sinkEncoding = encoding
                sinkSampleRateHz = sampleRateHz
                meter?.onFlush()
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                meter?.onPcm(buffer, sinkEncoding, sinkChannelCount, sinkSampleRateHz)
                // Skip decoding entirely while nobody is watching the visualizer -- this
                // runs on an internal ExoPlayer thread, so it must stay cheap either way.
                if (!VisualizerDisplay.isCapturing) return
                val mono = PcmDecoder.extractMonoSamples(buffer, sinkEncoding, sinkChannelCount)
                if (mono.isNotEmpty()) ring.write(mono)
            }
        },
    )

    fun setPlaying(playing: Boolean) {
        isPlaying.value = playing
        meter?.setPlaying(playing)
    }

    /** Releases everything, including the coordinator started in [init]. */
    fun shutdown() {
        coordinatorJob.cancel()
        stopLoop()
        meter?.shutdown()
    }

    private fun startLoop() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch(Dispatchers.Default) {
            var lastTickNanos = System.nanoTime()
            while (isActive) {
                val bandCount = VisualizerDisplay.requestedBarCount.value
                ring.readLatest(VisualizerEngine.DEFAULT_FFT_SIZE)?.let { window ->
                    val now = System.nanoTime()
                    val dtSeconds = ((now - lastTickNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.2f)
                    lastTickNanos = now

                    val raw = engine.process(window, bandCount, sinkSampleRateHz)
                    val gained = autoGain.apply(raw, dtSeconds)
                    val displayed = gravityFor(bandCount).update(gained, dtSeconds)

                    enqueueForDisplay(displayed)
                }
                flushDueFrames()
                delay(FRAME_INTERVAL_MS)
            }
        }
    }

    private fun stopLoop() {
        loopJob?.cancel()
        loopJob = null
        pendingDisplay.clear()
        ring.clear()
        VisualizerDisplay.clear()
    }

    private fun gravityFor(bandCount: Int): BarGravity {
        val current = gravity
        if (current != null && gravityBandCount == bandCount) return current
        return BarGravity(bandCount).also {
            gravity = it
            gravityBandCount = bandCount
        }
    }

    private fun enqueueForDisplay(bars: FloatArray) {
        pendingDisplay.addLast((SystemClock.elapsedRealtime() + outputLatencyMs) to bars)
    }

    /** Publishes only the most recently *due* frame -- any older ones that became due in the same tick are superseded, not queued up. */
    private fun flushDueFrames() {
        val now = SystemClock.elapsedRealtime()
        var latestDue: FloatArray? = null
        while (pendingDisplay.isNotEmpty() && pendingDisplay.first().first <= now) {
            latestDue = pendingDisplay.removeFirst().second
        }
        latestDue?.let { VisualizerDisplay.publish(it) }
    }

    private companion object {
        const val TAG = "VisualizerPipeline"
        const val FRAME_INTERVAL_MS = 33L // ~30 fps
    }
}
