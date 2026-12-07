// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

/**
 * Turns a fixed-size, contiguous snapshot of mono PCM samples into raw
 * (linear-scale, un-normalized) log-band magnitudes via windowed FFT
 * (docs/design.md §7). Does not accumulate its own sliding window anymore —
 * continuity across audio buffers is [PcmRingBuffer]'s job (see
 * [VisualizerPipeline]); this class only ever sees one complete, already-
 * contiguous window per call. Gain/gravity are a separate, stateful-across-
 * frames concern ([AutoGain]/[BarGravity] in [VisualizerPipeline]) — this
 * class is purely a per-frame, stateless transform. Not thread-safe; confine
 * calls to a single thread/coroutine.
 */
class VisualizerEngine(private val fftSize: Int = DEFAULT_FFT_SIZE) {
    private val window = Fft.hannWindow(fftSize)
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)

    /** [samples] must contain exactly [fftSize] values. */
    fun process(samples: FloatArray, bandCount: Int, sampleRateHz: Int): FloatArray {
        require(samples.size == fftSize) { "expected $fftSize samples, got ${samples.size}" }

        for (i in 0 until fftSize) real[i] = samples[i] * window[i]
        imag.fill(0f)
        Fft.transform(real, imag)
        val magnitudes = Fft.magnitudes(real, imag)
        return LogBands.aggregate(magnitudes, bandCount, sampleRateHz, fftSize)
    }

    companion object {
        const val DEFAULT_FFT_SIZE = 2048
        const val DEFAULT_BAR_COUNT = 32
    }
}
