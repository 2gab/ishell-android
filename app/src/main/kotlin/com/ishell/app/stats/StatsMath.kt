// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import com.ishell.coreffi.IshellCore
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The time heard against the period before, in whole percent: negative is less. */
@JvmInline
value class Versus(val percent: Int) {
    companion object {
        /** `null` when the period before has nothing to compare with. */
        fun of(currentMs: Long, previousMs: Long): Versus? {
            if (previousMs <= 0) return null
            return Versus(((currentMs - previousMs) * 100.0 / previousMs).roundToInt())
        }
    }
}

/** The numbers behind mode `8`'s graphs (docs/design.md §6.8), pure so they're unit-tested. */
object StatsMath {
    const val TREND_WEEKS = HeatmapGrid.PORTRAIT_WEEKS

    /** Rows of dots in one character cell. */
    const val DOT_ROWS = 4

    /** Cells of a `mais puladas` bar at its longest. */
    const val SKIP_CELLS = 4

    /** Time heard in each of the last [TREND_WEEKS] weeks, oldest first: the heatmap's columns, so the last one is the week so far. */
    fun weeklyMs(days: Map<LocalDate, IshellCore.DayPlays>, today: LocalDate, firstDayOfWeek: DayOfWeek): List<Long> {
        val grid = HeatmapGrid(today, TREND_WEEKS, firstDayOfWeek)
        val weeks = LongArray(TREND_WEEKS)
        days.forEach { (day, plays) -> grid.columnOf(day)?.let { weeks[it] += plays.listeningMs } }
        return weeks.toList()
    }

    /** Height in dots of each value, relative to the highest: 0 for nothing, at least 1 for anything. */
    fun dotHeights(values: List<Long>): List<Int> {
        val max = values.maxOrNull() ?: 0
        return values.map { if (it <= 0) 0 else ceil(DOT_ROWS * (it.toDouble() / max)).toInt().coerceIn(1, DOT_ROWS) }
    }

    /** The hour with the most time heard (the earliest of equals), or `null` with none. */
    fun peakHour(hours: List<IshellCore.HourPlays>): Int? = hours.filter { it.listeningMs > 0 }.maxByOrNull { it.listeningMs }?.hour

    /** Lit `■` of [cells] for [value] out of [max]; anything at all lights one. */
    fun blocks(value: Int, max: Int, cells: Int): Int {
        if (value <= 0 || max <= 0 || cells <= 0) return 0
        return (value.toDouble() / max * cells).roundToInt().coerceIn(1, cells)
    }

    /** A `mais puladas` bar as the dot height of each of its cells, full ones first. */
    fun skipCells(skips: Int, max: Int): List<Int> {
        val rows = blocks(skips, max, SKIP_CELLS * DOT_ROWS)
        return List((rows + DOT_ROWS - 1) / DOT_ROWS) { (rows - it * DOT_ROWS).coerceAtMost(DOT_ROWS) }
    }
}
