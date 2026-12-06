// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class FftTest {

    @Test
    fun `sine wave produces a peak at the expected bin`() {
        val n = 64
        val targetBin = 5
        val real = FloatArray(n) { i -> sin(2 * PI * targetBin * i / n).toFloat() }
        val imag = FloatArray(n)

        Fft.transform(real, imag)
        val magnitudes = Fft.magnitudes(real, imag)

        val peakBin = magnitudes.indices.maxBy { magnitudes[it] }
        assertEquals(targetBin, peakBin)

        val peak = magnitudes[peakBin]
        for (bin in magnitudes.indices) {
            if (bin != peakBin) assertTrue(magnitudes[bin] < peak * 0.05f)
        }
    }

    @Test
    fun `silence produces zero magnitude everywhere`() {
        val n = 64
        val real = FloatArray(n)
        val imag = FloatArray(n)

        Fft.transform(real, imag)
        val magnitudes = Fft.magnitudes(real, imag)

        magnitudes.forEach { assertEquals(0f, it, 1e-6f) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non power of two size is rejected`() {
        Fft.transform(FloatArray(10), FloatArray(10))
    }

    @Test
    fun `hann window is zero at the edges and one at the centre`() {
        val window = Fft.hannWindow(64)
        assertEquals(0f, window[0], 1e-6f)
        assertEquals(1f, window[32], 1e-3f)
    }
}
