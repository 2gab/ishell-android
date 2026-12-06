// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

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
 * loop that runs the actual FFT/aggregation and publishes bars to
 * [VisualizerDisplay], at a fixed ~30fps.
 *
 * The poll loop only runs while [setPlaying] is `true` **and** something is
 * actually observing [VisualizerDisplay.bars] ([VisualizerDisplay.hasObservers])
 * — e.g. not with the screen off — so no FFT work happens when nobody can
 * see it. The sink itself short-circuits on the same `hasObservers` check,
 * so PCM isn't even decoded while nobody is watching.
 *
 * `TeeAudioProcessor` (and the `AudioProcessor` interface it implements)
 * are marked `@UnstableApi` by Media3 — see docs/android.md §8.
 */
@UnstableApi
class VisualizerPipeline(private val scope: CoroutineScope) {

    private val ring = PcmRingBuffer(capacity = VisualizerEngine.DEFAULT_FFT_SIZE * 2)
    private val engine = VisualizerEngine()

    private var sinkChannelCount = 0
    private var sinkEncoding = C.ENCODING_INVALID

    private val isPlaying = MutableStateFlow(false)
    private var loopJob: Job? = null
    private val coordinatorJob: Job

    val audioProcessor: TeeAudioProcessor = TeeAudioProcessor(
        object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                sinkChannelCount = channelCount
                sinkEncoding = encoding
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                // Skip decoding entirely while nobody is watching the visualizer -- this
                // runs on an internal ExoPlayer thread, so it must stay cheap either way.
                if (!VisualizerDisplay.hasObservers) return
                val mono = PcmDecoder.extractMonoSamples(buffer, sinkEncoding, sinkChannelCount)
                if (mono.isNotEmpty()) ring.write(mono)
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
            while (isActive) {
                ring.readLatest(VisualizerEngine.DEFAULT_FFT_SIZE)?.let { window ->
                    VisualizerDisplay.publish(engine.process(window))
                }
                delay(FRAME_INTERVAL_MS)
            }
        }
    }

    private fun stopLoop() {
        loopJob?.cancel()
        loopJob = null
        VisualizerDisplay.clear()
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 33L // ~30 fps
    }
}
