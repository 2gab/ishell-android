// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import kotlin.math.min

/**
 * Accumulates a sliding window of mono PCM samples and turns it into
 * dB-scaled bars via windowed FFT. Not thread-safe by itself; callers must
 * confine calls to a single thread/coroutine (see [VisualizerPipeline]).
 */
class VisualizerEngine(
    private val fftSize: Int = DEFAULT_FFT_SIZE,
    private val barCount: Int = DEFAULT_BAR_COUNT,
) {
    private val window = Fft.hannWindow(fftSize)
    private val samples = FloatArray(fftSize)
    private var filled = 0

    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)

    /**
     * Feeds newly decoded mono samples. Returns updated bars once the
     * sliding window has enough data, `null` otherwise (e.g. right after
     * playback starts).
     */
    fun process(newSamples: FloatArray): FloatArray? {
        pushIntoWindow(newSamples)
        if (filled < fftSize) return null

        for (i in 0 until fftSize) real[i] = samples[i] * window[i]
        imag.fill(0f)
        Fft.transform(real, imag)
        val magnitudes = Fft.magnitudes(real, imag)
        return SpectrumAggregator.toBars(magnitudes, barCount)
    }

    private fun pushIntoWindow(newSamples: FloatArray) {
        if (newSamples.isEmpty()) return
        if (newSamples.size >= fftSize) {
            System.arraycopy(newSamples, newSamples.size - fftSize, samples, 0, fftSize)
            filled = fftSize
            return
        }
        val incoming = newSamples.size
        val keep = fftSize - incoming
        System.arraycopy(samples, incoming, samples, 0, keep)
        System.arraycopy(newSamples, 0, samples, keep, incoming)
        filled = min(fftSize, filled + incoming)
    }

    companion object {
        const val DEFAULT_FFT_SIZE = 1024
        const val DEFAULT_BAR_COUNT = 32
    }
}
