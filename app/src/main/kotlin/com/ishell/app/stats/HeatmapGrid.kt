// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * The heatmap's grid (docs/design.md §6.8): 7 rows (days, starting at the
 * locale's [firstDayOfWeek]) × [weeks] columns, the rightmost being the week
 * that contains [today]. Days after [today] in that week are `null` (drawn
 * empty). Pure, so the week arithmetic is unit-tested.
 */
class HeatmapGrid(val today: LocalDate, val weeks: Int, val firstDayOfWeek: DayOfWeek) {

    init {
        require(weeks > 0) { "weeks must be positive" }
    }

    /** First day of the rightmost column. */
    private val currentWeekStart: LocalDate = today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))

    /** First day of the leftmost column. */
    val firstDay: LocalDate = currentWeekStart.minusWeeks((weeks - 1).toLong())

    /** The day at [column], [row], or `null` for a day after [today]. */
    fun dayAt(column: Int, row: Int): LocalDate? {
        require(column in 0 until weeks && row in 0..6) { "cell out of range: $column, $row" }
        val day = firstDay.plusDays(column * 7L + row)
        return day.takeIf { !it.isAfter(today) }
    }

    /** Every non-future day in the grid, oldest first. */
    fun days(): Sequence<LocalDate> =
        generateSequence(firstDay) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }

    /** The column a (non-future) [day] falls in, or `null` outside the grid. */
    fun columnOf(day: LocalDate): Int? {
        if (day.isBefore(firstDay) || day.isAfter(today)) return null
        return (ChronoUnit.DAYS.between(firstDay, day) / 7).toInt()
    }

    /**
     * The axis' month labels as `column to month (1–12)`: every other month,
     * counted back from [today]'s (as on the board: `jun aug oct dec`), each at
     * the column holding its 1st day — the leftmost month at column 0 when it
     * began before the grid. A label closer than [minGapColumns] to the
     * previous one is dropped, so two labels never collide.
     */
    fun monthLabels(minGapColumns: Int): List<Pair<Int, Int>> {
        val labels = mutableListOf<Pair<Int, Int>>()
        var month = firstDay.withDayOfMonth(1)
        while (!month.isAfter(today)) {
            val monthsBack = ChronoUnit.MONTHS.between(month, today.withDayOfMonth(1))
            if (monthsBack % 2 == 0L) {
                val column = if (month.isBefore(firstDay)) 0 else columnOf(month)
                if (column != null) labels += column to month.monthValue
            }
            month = month.plusMonths(1)
        }
        // Later labels win: the current month's is never the one dropped.
        val kept = ArrayDeque<Pair<Int, Int>>()
        for (label in labels.asReversed()) {
            val next = kept.firstOrNull()
            if (next == null || next.first - label.first >= minGapColumns) kept.addFirst(label)
        }
        return kept.toList()
    }

    companion object {
        const val PORTRAIT_WEEKS = 26
        const val LANDSCAPE_WEEKS = 52

        /** Number of intensity levels above empty. */
        const val LEVELS = 4

        /**
         * A day's intensity, `0` (nothing heard) to [LEVELS], relative to the
         * day with the most listening in the visible window ([maxMs]): each
         * level is a quarter of it, so only days near the top get [LEVELS].
         */
        fun levelOf(listeningMs: Long, maxMs: Long): Int {
            if (listeningMs <= 0 || maxMs <= 0) return 0
            val clamped = listeningMs.coerceAtMost(maxMs)
            // Ceiling of LEVELS * ms / max, without overflow for long histories.
            val level = Math.ceil(LEVELS * (clamped.toDouble() / maxMs.toDouble())).toInt()
            return level.coerceIn(1, LEVELS)
        }
    }
}
