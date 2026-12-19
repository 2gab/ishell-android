// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import com.ishell.coreffi.IshellCore
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsMathTest {

    private fun day(date: LocalDate, ms: Long) = date to IshellCore.DayPlays(date.toString(), 1, ms)

    private fun hours(vararg heard: Pair<Int, Long>) = (0..23).map { IshellCore.HourPlays(it, 0, heard.toMap()[it] ?: 0) }

    @Test
    fun `versus is the rounded change, up or down`() {
        assertEquals(18, Versus.of(1_180, 1_000)?.percent)
        assertEquals(-25, Versus.of(750, 1_000)?.percent)
        assertEquals(13, Versus.of(1_126, 1_000)?.percent)
        assertEquals(12, Versus.of(1_124, 1_000)?.percent)
        assertEquals(0, Versus.of(1_001, 1_000)?.percent)
        assertEquals(-100, Versus.of(0, 1_000)?.percent)
    }

    @Test
    fun `with nothing before there is no versus`() {
        assertNull(Versus.of(1_000, 0))
        assertNull(Versus.of(0, 0))
    }

    @Test
    fun `the trend is 26 weeks across the new year, the last one so far`() {
        val today = LocalDate.of(2027, 1, 5) // a Tuesday
        val weeks = StatsMath.weeklyMs(
            mapOf(
                day(LocalDate.of(2027, 1, 5), 10),
                day(LocalDate.of(2027, 1, 3), 20), // the Sunday this week began on
                day(LocalDate.of(2027, 1, 2), 300),
                day(LocalDate.of(2026, 12, 27), 400), // same week as January 2nd
                day(LocalDate.of(2026, 7, 12), 7), // the first day of the oldest week
                day(LocalDate.of(2026, 7, 11), 9_999), // the day before it
            ),
            today,
            DayOfWeek.SUNDAY,
        )
        assertEquals(26, weeks.size)
        assertEquals(30L, weeks[25])
        assertEquals(700L, weeks[24])
        assertEquals(7L, weeks[0])
        assertEquals(737L, weeks.sum())
    }

    @Test
    fun `dots are relative to the busiest week, at least one for any listening`() {
        assertEquals(listOf(0, 1, 1, 2, 3, 4), StatsMath.dotHeights(listOf(0, 1, 100, 200, 201, 400)))
        assertEquals(listOf(0, 0), StatsMath.dotHeights(listOf(0, 0)))
    }

    @Test
    fun `the peak is the hour with the most time, not plays`() {
        assertEquals(22, StatsMath.peakHour(hours(9 to 500, 22 to 900, 23 to 100)))
        assertEquals("the earliest of equals", 9, StatsMath.peakHour(hours(9 to 500, 22 to 500)))
        assertNull(StatsMath.peakHour(hours()))
    }

    @Test
    fun `blocks are relative to the highest, and anything lights one`() {
        assertEquals(24, StatsMath.blocks(214, 214, 24))
        assertEquals(18, StatsMath.blocks(160, 214, 24))
        assertEquals(9, StatsMath.blocks(77, 214, 24))
        assertEquals(1, StatsMath.blocks(1, 214, 24))
        assertEquals(0, StatsMath.blocks(0, 214, 24))
        assertEquals(0, StatsMath.blocks(0, 0, 24))
    }

    @Test
    fun `a skip bar is full cells and a partial one`() {
        assertEquals(listOf(4, 4, 4, 4), StatsMath.skipCells(14, 14))
        assertEquals(listOf(4, 4, 2), StatsMath.skipCells(9, 14))
        assertEquals(listOf(4, 2), StatsMath.skipCells(5, 14))
        assertEquals(listOf(1), StatsMath.skipCells(2, 200))
    }
}
