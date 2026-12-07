// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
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
 * The poll loop only runs while [setPlaying] is `true` **and** something is
 * actually observing [VisualizerDisplay.bars] ([VisualizerDisplay.hasObservers])
 * — e.g. not with the screen off — so no FFT work happens when nobody can
 * see it (ADR 0005). The sink itself short-circuits on the same
 * `hasObservers` check, so PCM isn't even decoded while nobody is watching.
 *
 * [audiblePositionMs] is how output-latency compensation is measured: the
 * tee point sits *before* the sink's own resampling/buffering and the
 * AudioTrack hardware buffer, so "how much PCM has been tee'd so far"
 * (tracked from the same buffers [handleBuffer] already decodes) runs ahead
 * of "what's actually audible right now". [audiblePositionMs] should be the
 * real `Player.getCurrentPosition()` — Media3 computes that by correcting
 * for the sink's measured `AudioTrack` timestamp internally, so the
 * difference between the two is the pipeline's true end-to-end latency
 * without this class needing its own `AudioTrack` reflection. See
 * `PlaybackService` for the wiring and the PR description for the measured
 * value.
 *
 * `TeeAudioProcessor` (and the `AudioProcessor` interface it implements)
 * are marked `@UnstableApi` by Media3 — see docs/android.md §8.
 */
@UnstableApi
class VisualizerPipeline(
    private val scope: CoroutineScope,
    private val audiblePositionMs: () -> Long = { 0L },
) {

    private val ring = PcmRingBuffer(capacity = VisualizerEngine.DEFAULT_FFT_SIZE * 2)
    private val engine = VisualizerEngine()
    private val autoGain = AutoGain()

    private var gravity: BarGravity? = null
    private var gravityBandCount = -1

    private var sinkChannelCount = 0
    private var sinkEncoding = C.ENCODING_INVALID
    private var sinkSampleRateHz = 0

    /** Total mono samples ever tee'd (see [audiblePositionMs]'s KDoc) — only written from the sink's thread. */
    @Volatile private var totalFramesDecoded = 0L

    private var smoothedLatencyMs = 0f
    private var lastLatencyLogNanos = 0L

    private val pendingDisplay = ArrayDeque<Pair<Long, FloatArray>>()

    private val isPlaying = MutableStateFlow(false)
    private var loopJob: Job? = null
    private val coordinatorJob: Job

    val audioProcessor: TeeAudioProcessor = TeeAudioProcessor(
        object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                sinkChannelCount = channelCount
                sinkEncoding = encoding
                sinkSampleRateHz = sampleRateHz
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                // Skip decoding entirely while nobody is watching the visualizer -- this
                // runs on an internal ExoPlayer thread, so it must stay cheap either way.
                if (!VisualizerDisplay.hasObservers) return
                val mono = PcmDecoder.extractMonoSamples(buffer, sinkEncoding, sinkChannelCount)
                if (mono.isNotEmpty()) {
                    ring.write(mono)
                    totalFramesDecoded += mono.size
                }
            }
        },
    )

    init {
        coordinatorJob = scope.launch {
            combine(isPlaying, VisualizerDisplay.subscriberCount) { playing, subscribers ->
                playing && subscribers > 0
            }.distinctUntilChanged().collect { shouldRun ->
                if (shouldRun) startLoop() else stopLoop()
            }
        }
    }

    fun setPlaying(playing: Boolean) {
        isPlaying.value = playing
    }

    /** Releases everything, including the coordinator started in [init]. */
    fun shutdown() {
        coordinatorJob.cancel()
        stopLoop()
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

                    enqueueForDisplay(displayed, measureLatencyMs())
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

    /** See the class KDoc for the measurement technique; smoothed and clamped to stay sane across seeks/track changes. */
    private fun measureLatencyMs(): Long {
        if (sinkSampleRateHz <= 0) return 0L
        val decodedMs = totalFramesDecoded * 1000L / sinkSampleRateHz
        val audibleMs = audiblePositionMs()
        val rawLatencyMs = (decodedMs - audibleMs).coerceIn(0L, MAX_LATENCY_MS)

        smoothedLatencyMs += (rawLatencyMs - smoothedLatencyMs) * LATENCY_SMOOTHING
        logLatencyAtMostOncePerSecond(smoothedLatencyMs)
        return smoothedLatencyMs.toLong()
    }

    private fun logLatencyAtMostOncePerSecond(latencyMs: Float) {
        val now = System.nanoTime()
        if (now - lastLatencyLogNanos < 1_000_000_000L) return
        lastLatencyLogNanos = now
        Log.i(TAG, "measured output latency ~${latencyMs.toInt()} ms (decoded-vs-audible position, smoothed)")
    }

    private fun enqueueForDisplay(bars: FloatArray, latencyMs: Long) {
        pendingDisplay.addLast((SystemClock.elapsedRealtime() + latencyMs) to bars)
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
        const val MAX_LATENCY_MS = 1_000L
        const val LATENCY_SMOOTHING = 0.15f
    }
}
