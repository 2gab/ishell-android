// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import com.ishell.coreffi.IshellCore
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsPeriodTest {

    /** São Paulo (-03:00); [now] is 2026-12-14 01:30 there. */
    private val brt = -180
    private val now = OffsetDateTime.of(2026, 12, 14, 1, 30, 0, 0, ZoneOffset.ofHours(-3)).toInstant().toEpochMilli()

    private fun midnight(day: LocalDate, offsetMinutes: Int) =
        day.atStartOfDay().toInstant(ZoneOffset.ofTotalSeconds(offsetMinutes * 60)).toEpochMilli()

    @Test
    fun `today is the local day, not the UTC one`() {
        // 23:30 on the 13th in São Paulo is already the 14th in UTC.
        val lateEvening = OffsetDateTime.of(2026, 12, 13, 23, 30, 0, 0, ZoneOffset.ofHours(-3)).toInstant().toEpochMilli()
        val clock = StatsClock(lateEvening, brt)
        assertEquals(LocalDate.of(2026, 12, 13), clock.today)
        assertEquals(IshellCore.TimeRange(midnight(LocalDate.of(2026, 12, 13), brt), midnight(LocalDate.of(2026, 12, 14), brt)), clock.todayRange)
    }

    @Test
    fun `week and month are the last 7 and 30 local days with today`() {
        val clock = StatsClock(now, brt)
        val tomorrow = midnight(LocalDate.of(2026, 12, 15), brt)
        assertEquals(IshellCore.TimeRange(midnight(LocalDate.of(2026, 12, 8), brt), tomorrow), clock.rangeOf(StatsPeriod.Week))
        assertEquals(IshellCore.TimeRange(midnight(LocalDate.of(2026, 11, 15), brt), tomorrow), clock.rangeOf(StatsPeriod.Month))
    }

    @Test
    fun `year is the calendar year and all is everything`() {
        val clock = StatsClock(now, brt)
        assertEquals(
            IshellCore.TimeRange(midnight(LocalDate.of(2026, 1, 1), brt), midnight(LocalDate.of(2027, 1, 1), brt)),
            clock.rangeOf(StatsPeriod.Year),
        )
        assertEquals(StatsClock.ALL_TIME, clock.rangeOf(StatsPeriod.All))
    }

    @Test
    fun `the year button is labeled with the year, and turns by itself`() {
        assertEquals("2026", StatsPeriod.Year.label(LocalDate.of(2026, 12, 31)))
        assertEquals("2027", StatsPeriod.Year.label(LocalDate.of(2027, 1, 1)))
        assertEquals(listOf("week", "month", "all"), listOf(StatsPeriod.Week, StatsPeriod.Month, StatsPeriod.All).map { it.label(LocalDate.of(2027, 1, 1)) })
        val newYearsEve = OffsetDateTime.of(2026, 12, 31, 23, 59, 0, 0, ZoneOffset.ofHours(-3)).toInstant().toEpochMilli()
        assertEquals(2026, StatsClock(newYearsEve, brt).today.year)
        assertEquals(2027, StatsClock(newYearsEve + 120_000, brt).today.year)
    }

    @Test
    fun `tokens round-trip`() {
        StatsPeriod.entries.forEach { assertEquals(it, StatsPeriod.fromToken(it.token)) }
        StatsTopKind.entries.forEach { assertEquals(it, StatsTopKind.fromToken(it.token)) }
        assertEquals(StatsTopKind.Albums, StatsTopKind.Artists.next())
        assertEquals(StatsTopKind.Tracks, StatsTopKind.Albums.next())
        assertEquals(StatsTopKind.Artists, StatsTopKind.Tracks.next())
    }

    @Test
    fun `each period is compared with the equivalent one before it`() {
        val clock = StatsClock(now, brt)
        fun range(first: LocalDate, dayAfterLast: LocalDate) = IshellCore.TimeRange(midnight(first, brt), midnight(dayAfterLast, brt))
        assertEquals(range(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8)), clock.previousRangeOf(StatsPeriod.Week))
        assertEquals(range(LocalDate.of(2026, 10, 16), LocalDate.of(2026, 11, 15)), clock.previousRangeOf(StatsPeriod.Month))
        // Last year only up to today's date.
        assertEquals(range(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 15)), clock.previousRangeOf(StatsPeriod.Year))
        assertEquals(null, clock.previousRangeOf(StatsPeriod.All))
        // No gap and no overlap with the period itself.
        listOf(StatsPeriod.Week, StatsPeriod.Month).forEach {
            assertEquals(clock.rangeOf(it).fromUnixMs, clock.previousRangeOf(it)!!.toUnixMs)
        }
    }

    @Test
    fun `the average divides by the days so far`() {
        val clock = StatsClock(now, brt)
        assertEquals(7, clock.daysIn(StatsPeriod.Week, null))
        assertEquals(30, clock.daysIn(StatsPeriod.Month, null))
        assertEquals(348, clock.daysIn(StatsPeriod.Year, null)) // January 1st to December 14th
        assertEquals(10, clock.daysIn(StatsPeriod.All, LocalDate.of(2026, 12, 5)))
        assertEquals(1, clock.daysIn(StatsPeriod.All, clock.today))
        assertEquals(1, clock.daysIn(StatsPeriod.All, null))
    }
}
