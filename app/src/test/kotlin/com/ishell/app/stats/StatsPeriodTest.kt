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
}
