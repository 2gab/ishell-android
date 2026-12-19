// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import com.ishell.coreffi.IshellCore
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * Mode `8`'s period buttons (docs/design.md §6.8): what `totals`, `top` and
 * `by hour` cover. The heatmap ignores it. [token] is what `:stats <token>` takes.
 */
enum class StatsPeriod(val token: String) {
    /** The last 7 local days, today included. */
    Week("week"),

    /** The last 30 local days, today included. */
    Month("month"),

    /** The current calendar year; its button shows the year itself (`2026`). */
    Year("year"),

    /** The whole history. */
    All("all"),
    ;

    /** The button label: the token, except [Year], which is the year of [today]. */
    fun label(today: LocalDate): String = if (this == Year) today.year.toString() else token

    companion object {
        fun fromToken(token: String): StatsPeriod? = entries.firstOrNull { it.token == token }
    }
}

/**
 * The local day and UTC offset one stats load works in. The offset is read
 * once per load and every query of that load gets the same one — ranges,
 * heatmap, by hour, streak and "today" all agree on where a day starts,
 * even across a DST change mid-load.
 */
data class StatsClock(val nowUnixMs: Long, val utcOffsetMinutes: Int) {
    private val offset: ZoneOffset = ZoneOffset.ofTotalSeconds(utcOffsetMinutes * 60)

    val today: LocalDate = java.time.Instant.ofEpochMilli(nowUnixMs).atOffset(offset).toLocalDate()

    /** Unix ms of [day]'s local midnight. */
    fun startOf(day: LocalDate): Long = day.atStartOfDay().toInstant(offset).toEpochMilli()

    /** `[first day's midnight, the day after last's midnight)`. */
    fun days(first: LocalDate, last: LocalDate): IshellCore.TimeRange =
        IshellCore.TimeRange(startOf(first), startOf(last.plusDays(1)))

    val todayRange: IshellCore.TimeRange get() = days(today, today)

    fun rangeOf(period: StatsPeriod): IshellCore.TimeRange = when (period) {
        StatsPeriod.Week -> days(today.minusDays(6), today)
        StatsPeriod.Month -> days(today.minusDays(29), today)
        StatsPeriod.Year -> days(today.withDayOfYear(1), today.withDayOfYear(1).plusYears(1).minusDays(1))
        StatsPeriod.All -> ALL_TIME
    }

    /**
     * What [period] is compared with: the 7 or 30 days before it, or last
     * year **up to this same date**, since this year isn't over either.
     * `null` for [StatsPeriod.All], which has nothing before it.
     */
    fun previousRangeOf(period: StatsPeriod): IshellCore.TimeRange? = when (period) {
        StatsPeriod.Week -> days(today.minusDays(13), today.minusDays(7))
        StatsPeriod.Month -> days(today.minusDays(59), today.minusDays(30))
        StatsPeriod.Year -> days(today.minusYears(1).withDayOfYear(1), today.minusYears(1))
        StatsPeriod.All -> null
    }

    /** Days of [period] so far, today included; [firstDay] is the history's first, where [StatsPeriod.All] begins. */
    fun daysIn(period: StatsPeriod, firstDay: LocalDate?): Int = when (period) {
        StatsPeriod.Week -> 7
        StatsPeriod.Month -> 30
        StatsPeriod.Year -> today.dayOfYear
        StatsPeriod.All -> if (firstDay == null) 1 else (ChronoUnit.DAYS.between(firstDay, today).toInt() + 1).coerceAtLeast(1)
    }

    companion object {
        val ALL_TIME = IshellCore.TimeRange(0L, Long.MAX_VALUE)
    }
}
