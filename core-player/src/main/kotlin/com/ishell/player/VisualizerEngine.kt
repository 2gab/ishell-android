// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

/**
 * Turns a fixed-size, contiguous snapshot of mono PCM samples into
 * dB-scaled bars via windowed FFT. Does not accumulate its own sliding
 * window anymore — continuity across audio buffers is [PcmRingBuffer]'s job
 * (see [VisualizerPipeline]); this class only ever sees one complete,
 * already-contiguous window per call. Not thread-safe; confine calls to a
 * single thread/coroutine.
 */
class VisualizerEngine(
    private val fftSize: Int = DEFAULT_FFT_SIZE,
    private val barCount: Int = DEFAULT_BAR_COUNT,
) {
    private val window = Fft.hannWindow(fftSize)
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)

    /** [samples] must contain exactly [fftSize] values. */
    fun process(samples: FloatArray): FloatArray {
        require(samples.size == fftSize) { "expected $fftSize samples, got ${samples.size}" }

        for (i in 0 until fftSize) real[i] = samples[i] * window[i]
        imag.fill(0f)
        Fft.transform(real, imag)
        val magnitudes = Fft.magnitudes(real, imag)
        return SpectrumAggregator.toBars(magnitudes, barCount)
    }

    companion object {
        const val DEFAULT_FFT_SIZE = 1024
        const val DEFAULT_BAR_COUNT = 32
    }
}
