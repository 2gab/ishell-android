// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatmapGridTest {

    // A Monday.
    private val monday = LocalDate.of(2026, 12, 14)

    @Test
    fun `today is in the last column and the week starts on the locale's first day`() {
        val sundayFirst = HeatmapGrid(monday, 26, DayOfWeek.SUNDAY)
        assertEquals(25, sundayFirst.columnOf(monday))
        // Sunday-first: the last column starts Sunday 13, so Monday is row 1.
        assertEquals(LocalDate.of(2026, 12, 13), sundayFirst.dayAt(25, 0))
        assertEquals(monday, sundayFirst.dayAt(25, 1))

        val mondayFirst = HeatmapGrid(monday, 26, DayOfWeek.MONDAY)
        assertEquals(monday, mondayFirst.dayAt(25, 0))
        assertEquals(25, mondayFirst.columnOf(monday))
        assertEquals(LocalDate.of(2026, 12, 13), mondayFirst.dayAt(24, 6))
    }

    @Test
    fun `future days of the current week are empty`() {
        val grid = HeatmapGrid(monday, 26, DayOfWeek.SUNDAY)
        (2..6).forEach { row -> assertNull("row $row", grid.dayAt(25, row)) }
        val mondayFirst = HeatmapGrid(monday, 26, DayOfWeek.MONDAY)
        (1..6).forEach { row -> assertNull("row $row", mondayFirst.dayAt(25, row)) }
        assertEquals(null, grid.columnOf(monday.plusDays(1)))
        assertEquals(monday, grid.days().last())
    }

    @Test
    fun `the grid covers exactly weeks columns back from the current week`() {
        val grid = HeatmapGrid(monday, 26, DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 6, 21), grid.firstDay)
        assertEquals(DayOfWeek.SUNDAY, grid.firstDay.dayOfWeek)
        assertEquals(0, grid.columnOf(grid.firstDay))
        assertNull(grid.columnOf(grid.firstDay.minusDays(1)))
        assertEquals(25 * 7 + 2, grid.days().count())

        val landscape = HeatmapGrid(monday, 52, DayOfWeek.SUNDAY)
        assertEquals(51, landscape.columnOf(monday))
        assertEquals(grid.firstDay.minusWeeks(26), landscape.firstDay)
        // Every day the landscape grid shows is inside what a load reads.
        assertTrue(landscape.firstDay >= monday.minusDays(StatsController.HEATMAP_DAYS - 1L))
    }

    @Test
    fun `the year turns inside the grid`() {
        val newYear = LocalDate.of(2027, 1, 2) // a Saturday
        val grid = HeatmapGrid(newYear, 26, DayOfWeek.SUNDAY)
        // The last column runs Sun 27 Dec 2026 to Sat 2 Jan 2027, all of it past or today.
        assertEquals(LocalDate.of(2026, 12, 27), grid.dayAt(25, 0))
        assertEquals(LocalDate.of(2027, 1, 1), grid.dayAt(25, 5))
        assertEquals(newYear, grid.dayAt(25, 6))
        assertEquals(25, grid.columnOf(LocalDate.of(2026, 12, 31)))
        assertEquals(24, grid.columnOf(LocalDate.of(2026, 12, 26)))
        // January's label sits on the column holding the 1st.
        assertEquals(25 to 1, grid.monthLabels(minGapColumns = 3).last())
    }

    @Test
    fun `a week that is all in the past has no empty days`() {
        val saturday = LocalDate.of(2026, 12, 19)
        val grid = HeatmapGrid(saturday, 26, DayOfWeek.SUNDAY)
        (0..6).forEach { row -> assertEquals(LocalDate.of(2026, 12, 13).plusDays(row.toLong()), grid.dayAt(25, row)) }
    }

    @Test
    fun `every month is labeled where its 1st falls`() {
        val grid = HeatmapGrid(monday, 26, DayOfWeek.SUNDAY)
        val labels = grid.monthLabels(minGapColumns = 3)
        // June began before the grid and would label column 0, too close to July.
        assertEquals(listOf(7, 8, 9, 10, 11, 12), labels.map { it.second })
        assertEquals(grid.columnOf(LocalDate.of(2026, 7, 1)), labels.first().first)
        assertEquals(grid.columnOf(LocalDate.of(2026, 8, 1)), labels[1].first)
        assertEquals(grid.columnOf(LocalDate.of(2026, 12, 1)), labels.last().first)
    }

    @Test
    fun `a label too close to the next one is dropped, never the current month`() {
        // 2026-09-02: the grid starts Sun 8 Mar, so March labels column 0 and April 1st is in column 3.
        val grid = HeatmapGrid(LocalDate.of(2026, 9, 2), 26, DayOfWeek.SUNDAY)
        assertEquals(listOf(3, 4, 5, 6, 7, 8, 9), grid.monthLabels(minGapColumns = 3).map { it.second })
        assertEquals(listOf(5, 7, 9), grid.monthLabels(minGapColumns = 8).map { it.second })
    }

    @Test
    fun `levels are thirds of the window's busiest day, as on the board`() {
        val max = 3_000L
        assertEquals(3, HeatmapGrid.LEVELS)
        assertEquals(0, HeatmapGrid.levelOf(0, max))
        assertEquals(1, HeatmapGrid.levelOf(1, max))
        assertEquals(1, HeatmapGrid.levelOf(1_000, max))
        assertEquals(2, HeatmapGrid.levelOf(1_001, max))
        assertEquals(2, HeatmapGrid.levelOf(2_000, max))
        assertEquals(3, HeatmapGrid.levelOf(2_001, max))
        assertEquals(3, HeatmapGrid.levelOf(max, max))
        assertEquals(3, HeatmapGrid.levelOf(max * 2, max))
        assertEquals(0, HeatmapGrid.levelOf(500, 0))
        assertEquals(3, HeatmapGrid.levelOf(Long.MAX_VALUE, Long.MAX_VALUE))
    }

    @Test
    fun `weekdays are named on rows 2, 4 and 6, from the locale's first day`() {
        val monWedFri = listOf(1 to DayOfWeek.MONDAY, 3 to DayOfWeek.WEDNESDAY, 5 to DayOfWeek.FRIDAY)
        assertEquals(monWedFri, HeatmapGrid(monday, 26, DayOfWeek.SUNDAY).weekdayRows())
        val tueThuSat = listOf(1 to DayOfWeek.TUESDAY, 3 to DayOfWeek.THURSDAY, 5 to DayOfWeek.SATURDAY)
        assertEquals(tueThuSat, HeatmapGrid(monday, 26, DayOfWeek.MONDAY).weekdayRows())
    }
}
