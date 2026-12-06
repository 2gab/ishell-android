// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumAggregatorTest {

    @Test
    fun `silence produces all-zero bars`() {
        val magnitudes = FloatArray(32)
        val bars = SpectrumAggregator.toBars(magnitudes, barCount = 8)
        bars.forEach { assertEquals(0f, it, 0f) }
    }

    @Test
    fun `a single loud bin clamps its bar to one and leaves the rest at zero`() {
        val magnitudes = FloatArray(32)
        magnitudes[10] = 100f // 40 dB, well above the 0 dB ceiling -> clamps to 1f
        val bars = SpectrumAggregator.toBars(magnitudes, barCount = 8)

        // 32 bins / 8 bars = 4 bins per bar; bin 10 falls into bar 2.
        assertEquals(1f, bars[2], 1e-6f)
        for (i in bars.indices) {
            if (i != 2) assertEquals(0f, bars[i], 1e-6f)
        }
    }

    @Test
    fun `output always stays within 0 and 1`() {
        val magnitudes = FloatArray(64) { i -> i.toFloat() }
        val bars = SpectrumAggregator.toBars(magnitudes, barCount = 32)
        bars.forEach { assertTrue(it in 0f..1f) }
    }

    @Test
    fun `empty magnitudes produce zeroed bars without crashing`() {
        val bars = SpectrumAggregator.toBars(FloatArray(0), barCount = 16)
        assertEquals(16, bars.size)
        bars.forEach { assertEquals(0f, it, 0f) }
    }
}
