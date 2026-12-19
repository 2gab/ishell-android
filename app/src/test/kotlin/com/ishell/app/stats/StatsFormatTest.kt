// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsFormatTest {

    private val minute = 60_000L
    private val hour = 60 * minute

    @Test
    fun `totals time is whole hours, minutes under an hour`() {
        assertEquals("412h", StatsFormat.totalTime(412 * hour + 59 * minute))
        assertEquals("1h", StatsFormat.totalTime(hour))
        assertEquals("59m", StatsFormat.totalTime(hour - 1))
        assertEquals("42m", StatsFormat.totalTime(42 * minute + 30_000))
        assertEquals("0m", StatsFormat.totalTime(0))
        assertEquals("0m", StatsFormat.totalTime(-5))
    }

    @Test
    fun `echo time is hours and two-digit minutes`() {
        assertEquals("2h14", StatsFormat.clockTime(2 * hour + 14 * minute + 59_000))
        assertEquals("1h05", StatsFormat.clockTime(hour + 5 * minute))
        assertEquals("1h00", StatsFormat.clockTime(hour))
        assertEquals("42m", StatsFormat.clockTime(42 * minute))
        assertEquals("0m", StatsFormat.clockTime(30_000))
        assertEquals("100h00", StatsFormat.clockTime(100 * hour))
    }

    @Test
    fun `streak and new tracks`() {
        assertEquals("6d · best 41", StatsFormat.streak(6, 41))
        assertEquals("0d · best 0", StatsFormat.streak(0, 0))
        assertEquals("1104 tracks", StatsFormat.newTracks(1104))
        assertEquals("1 track", StatsFormat.newTracks(1))
        assertEquals("0 tracks", StatsFormat.newTracks(0))
    }

    @Test
    fun `the three echoes`() {
        assertEquals(": 31 plays today · 2h14 · streak 6d", StatsFormat.todayEcho(31, 2 * hour + 14 * minute, 6))
        assertEquals(": 1 play today · 4m · streak 1d", StatsFormat.todayEcho(1, 4 * minute, 1))
        assertEquals(": 12 dez · 1h40 · 23 plays", StatsFormat.dayEcho(LocalDate.of(2026, 12, 12), hour + 40 * minute, 23, ptBr))
        assertEquals(": 3 fev · 0m · 0 plays", StatsFormat.dayEcho(LocalDate.of(2026, 2, 3), 0, 0, ptBr))
        assertEquals(": 12 dec · 1h40 · 23 plays", StatsFormat.dayEcho(LocalDate.of(2026, 12, 12), hour + 40 * minute, 23, Locale.US))
        assertEquals(": 22h · 41 plays · 2h10", StatsFormat.hourEcho(22, 41, 2 * hour + 10 * minute))
        assertEquals(": 0h · 0 plays · 0m", StatsFormat.hourEcho(0, 0, 0))
    }

    @Test
    fun `month names follow the locale, lowercase and without the dot`() {
        assertEquals(listOf("jun", "ago", "out", "dez"), listOf(6, 8, 10, 12).map { StatsFormat.monthLabel(it, ptBr) })
        assertEquals(listOf("jun", "aug", "oct", "dec"), listOf(6, 8, 10, 12).map { StatsFormat.monthLabel(it, Locale.US) })
        assertEquals("fev", StatsFormat.monthLabel(2, ptBr))
    }

    private val ptBr = Locale.forLanguageTag("pt-BR")

    @Test
    fun `the daily average is rounded, and never 0 when there were plays`() {
        assertEquals("19/d", StatsFormat.perDay(18.7))
        assertEquals("1/d", StatsFormat.perDay(0.5))
        assertEquals("<1/d", StatsFormat.perDay(0.2))
        assertEquals("0/d", StatsFormat.perDay(0.0))
    }

    @Test
    fun `what each period is compared with`() {
        val today = LocalDate.of(2026, 12, 14)
        assertEquals(
            listOf("vs 7d antes", "vs 30d antes", "vs 2025"),
            listOf(StatsPeriod.Week, StatsPeriod.Month, StatsPeriod.Year).map { StatsFormat.versusLabel(it, today) },
        )
    }

    @Test
    fun `weekdays and legend follow the locale`() {
        val days = listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        assertEquals(listOf("seg", "qua", "sex"), days.map { StatsFormat.weekdayLabel(it, ptBr) })
        assertEquals(listOf("mon", "wed", "fri"), days.map { StatsFormat.weekdayLabel(it, Locale.US) })
        assertEquals("menos" to "mais", StatsFormat.legend(ptBr))
        assertEquals("less" to "more", StatsFormat.legend(Locale.US))
    }
}
