// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import com.ishell.app.monitor.BlockMeter.Zone
import com.ishell.player.monitor.Waveform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CellsTest {

    @Test
    fun `a level lights its share of the blocks`() {
        assertEquals(listOf(0, 25, 34), listOf(0f, 0.74f, 1f).map { BlockMeter.lit(it, 34) })
        assertEquals(listOf(0, 34), listOf(-0.5f, 1.5f).map { BlockMeter.lit(it, 34) })
        assertEquals(0, BlockMeter.lit(0.5f, 0))
    }

    @Test
    fun `blocks are ok up to 60 percent, warn up to 85, err above`() {
        assertEquals(
            List(12) { Zone.Ok } + List(5) { Zone.Warn } + List(3) { Zone.Err },
            (0 until 20).map { BlockMeter.zone(it, 20) },
        )
        // The board's 34 blocks: 20 green.
        assertEquals(20, (0 until 34).count { BlockMeter.zone(it, 34) == Zone.Ok })
    }

    @Test
    fun `the buffer is measured against Media3's target`() {
        val target = 50_000L
        assertEquals(listOf(0, 0, 1, 5, 8, 8), listOf(null, 0L, 900L, 32_000L, 50_000L, 52_400L).map { BlockMeter.buffer(it, target) })
    }

    /** 300 columns: one per 100 ms block. */
    @Test
    fun `the waveform fills from the right and peaks become dots on each side of the middle`() {
        val heights = DotGrid.waveform(Waveform(listOf(0f, 0.5f, 1f), endBlock = 3), columns = 300, halfRows = 20)
        assertEquals(List(297) { 0 } + listOf(1, 10, 20), heights)
        assertEquals(List(10) { 0 }, DotGrid.waveform(Waveform(), 10, 20))
        assertEquals(emptyList<Int>(), DotGrid.waveform(Waveform(listOf(1f), 1), 0, 20))
        assertEquals(List(10) { 0 }, DotGrid.waveform(Waveform(listOf(1f), 1), 10, 0))
    }

    @Test
    fun `a column shows its highest peak`() {
        val peaks = List(300) { if (it == 4) 0.8f else 0.1f }
        val heights = DotGrid.waveform(Waveform(peaks, endBlock = 300), columns = 30, halfRows = 10)
        assertEquals(listOf(8) + List(29) { 1 }, heights)
    }

    @Test
    fun `a full window has no holes, whatever the width`() {
        val full = Waveform(List(300) { 0.5f }, endBlock = 12_345)
        for (columns in listOf(2, 7, 86, 90, 118, 299, 300, 420)) {
            assertTrue("$columns columns", DotGrid.waveform(full, columns, 10).drop(1).all { it == 5 })
        }
    }

    @Test
    fun `a peak keeps its height as the window slides`() {
        // One loud block in silence, followed for 20 s: always exactly one tall column, only ever moving left.
        val columns = 86
        val stream = List(600) { if (it == 250) 1f else 0f }
        val positions = (260..460).map { end ->
            val heights = DotGrid.waveform(Waveform(stream.subList(maxOf(0, end - 300), end), end.toLong()), columns, 20)
            assertEquals(1, heights.count { it == 20 })
            heights.indexOf(20)
        }
        assertEquals(positions.sortedDescending(), positions)
        assertTrue(positions.first() > positions.last())
    }

    @Test
    fun `colors step from the middle out`() {
        assertEquals(listOf(0, 0, 1, 1, 2, 2, 3, 3), (0 until 8).map { DotGrid.band(it, 8) })
    }

    @Test
    fun `the cpu line is flat when idle and steps its scale up for a busy app`() {
        assertEquals(listOf(0, 0, 1, 1, 3), DotGrid.sparkline(listOf(0.0, 0.4, 7.0), columns = 5))
        // A steady 15% isn't drawn as a full load.
        assertEquals(listOf(2, 2, 2), DotGrid.sparkline(listOf(15.0, 15.0, 15.0), columns = 3))
        // Only what's shown sets the scale: the 80 has scrolled out.
        assertEquals(listOf(2, 4), DotGrid.sparkline(listOf(80.0, 5.0, 10.0), columns = 2))
        assertEquals(listOf(4), DotGrid.sparkline(listOf(130.0), columns = 1))
    }

    @Test
    fun `a job's bar shows any progress, and only a finished one is full`() {
        assertEquals(listOf(0, 0, 1, 4, 5, 6), listOf(null, 0, 1, 64, 99, 100).map(DotGrid::progress))
    }

    @Test
    fun `the base line dots every other column with nothing heard yet`() {
        assertEquals(listOf(0, 2, 4), DotGrid.baseline(listOf(0, 0, 0, 0, 0, 3, 1, 2)))
        assertEquals(emptyList<Int>(), DotGrid.baseline(listOf(1, 1, 2, 5)))
    }
}
