// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeTest {

    @Test
    fun `index to percent rounds to the nearest percent`() {
        // 11 of 15 is 73.33...%, rounded to 73, not floored to 72.
        assertEquals(73, volumeIndexToPercent(index = 11, maxIndex = 15))
    }

    @Test
    fun `index 0 is always 0 percent, max index is always 100 percent`() {
        assertEquals(0, volumeIndexToPercent(index = 0, maxIndex = 15))
        assertEquals(100, volumeIndexToPercent(index = 15, maxIndex = 15))
    }

    @Test
    fun `percent to index rounds to the nearest step`() {
        assertEquals(11, volumePercentToIndex(percent = 73, maxIndex = 15))
    }

    @Test
    fun `percent to index clamps into 0 and maxIndex even past 0 or 100`() {
        assertEquals(0, volumePercentToIndex(percent = 0, maxIndex = 15))
        assertEquals(15, volumePercentToIndex(percent = 100, maxIndex = 15))
    }

    @Test
    fun `every index round-trips through its own percent back to itself`() {
        // This is what lets the Stepper/cover-drag gesture compute a target percent from
        // a one-index step and have setVolumePercent land back on that exact index,
        // never an adjacent one (docs/design.md §6.2 4d-fix).
        for (maxIndex in listOf(1, 2, 3, 7, 15, 16, 25, 30, 100)) {
            for (index in 0..maxIndex) {
                val percent = volumeIndexToPercent(index, maxIndex)
                assertEquals(
                    "maxIndex=$maxIndex index=$index percent=$percent",
                    index,
                    volumePercentToIndex(percent, maxIndex),
                )
            }
        }
    }

    @Test
    fun `maxIndex of 0 never divides by zero`() {
        assertEquals(0, volumeIndexToPercent(index = 0, maxIndex = 0))
        assertEquals(0, volumePercentToIndex(percent = 50, maxIndex = 0))
    }
}
