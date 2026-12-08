// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class LogBandsTest {

    @Test
    fun `edges are log-spaced from 30 Hz to 16 kHz`() {
        val edges = LogBands.edgesHz(bandCount = 4)
        assertEquals(5, edges.size)
        assertEquals(30f, edges[0], 0.01f)
        assertEquals(16_000f, edges[4], 1f)
        // Log spacing: the ratio between consecutive edges is constant.
        val ratio = edges[1] / edges[0]
        for (i in 1 until edges.size - 1) {
            assertEquals(ratio, edges[i + 1] / edges[i], ratio * 0.01f)
        }
    }

    @Test
    fun `a pure sine at 100 Hz, 1 kHz and 10 kHz lands in the right band`() {
        for (targetHz in listOf(100f, 1_000f, 10_000f)) {
            assertPeakBandContains(targetHz)
        }
    }

    private fun assertPeakBandContains(targetHz: Float) {
        val sampleRateHz = 44_100
        val fftSize = VisualizerEngine.DEFAULT_FFT_SIZE
        val bandCount = 32
        val samples = FloatArray(fftSize) { i -> sin(2.0 * PI * targetHz * i / sampleRateHz).toFloat() }

        val bands = VisualizerEngine(fftSize).process(samples, bandCount, sampleRateHz)
        val peakBand = bands.indices.maxBy { bands[it] }

        val edges = LogBands.edgesHz(bandCount)
        val loHz = edges[peakBand]
        val hiHz = edges[peakBand + 1]
        assertTrue(
            "expected $targetHz Hz to peak in a band containing it, but peak band $peakBand spans $loHz..$hiHz Hz",
            targetHz in loHz..hiHz,
        )
    }
}
