// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer

/**
 * Wires a cheap [TeeAudioProcessor] sink (does only an array copy, on
 * whatever internal ExoPlayer thread calls it) to a background consumer
 * loop that runs the actual FFT/aggregation and publishes bars to
 * [VisualizerDisplay], at a fixed ~30fps independent of how often audio
 * buffers actually arrive.
 *
 * `TeeAudioProcessor` (and the `AudioProcessor` interface it implements)
 * are marked `@UnstableApi` by Media3 — see docs/android.md §8.
 */
@UnstableApi
class VisualizerPipeline(private val scope: CoroutineScope) {

    private val frameBuffer = PcmFrameBuffer()
    private val engine = VisualizerEngine()

    private var sinkChannelCount = 0
    private var sinkEncoding = androidx.media3.common.C.ENCODING_INVALID

    val audioProcessor: TeeAudioProcessor = TeeAudioProcessor(
        object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                sinkChannelCount = channelCount
                sinkEncoding = encoding
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                val mono = PcmDecoder.extractMonoSamples(buffer, sinkEncoding, sinkChannelCount)
                if (mono.isNotEmpty()) frameBuffer.publish(mono)
            }
        },
    )

    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) {
            while (isActive) {
                val frame = frameBuffer.takeLatest()
                if (frame != null) {
                    engine.process(frame)?.let(VisualizerDisplay::publish)
                }
                delay(FRAME_INTERVAL_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        VisualizerDisplay.clear()
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 33L // ~30 fps
    }
}
