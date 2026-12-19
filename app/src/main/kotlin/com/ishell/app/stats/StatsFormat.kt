// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** Text formats of mode `8` (docs/design.md §6.8), pure so they're unit-tested. */
object StatsFormat {

    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS

    /** `totals`' time: whole hours (`412h`); under an hour, minutes (`42m`). */
    fun totalTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0)
        return if (safe >= HOUR_MS) "${safe / HOUR_MS}h" else "${safe / MINUTE_MS}m"
    }

    /** Echo time: hours and minutes (`2h14`, `1h05`); under an hour, minutes (`42m`). */
    fun clockTime(ms: Long): String {
        val minutes = ms.coerceAtLeast(0) / MINUTE_MS
        return if (minutes >= 60) "${minutes / 60}h%02d".format(minutes % 60) else "${minutes}m"
    }

    /** `6d · best 41`. */
    fun streak(current: Int, best: Int): String = "${current}d · best $best"

    /** `1104 tracks` (`1 track`). */
    fun newTracks(count: Int): String = if (count == 1) "1 track" else "$count tracks"

    /** `: 31 plays today · 2h14 · streak 6d` — the echo on entering the mode. */
    fun todayEcho(plays: Int, listeningMs: Long, streak: Int): String =
        ": $plays ${playsWord(plays)} today · ${clockTime(listeningMs)} · streak ${streak}d"

    /** `: 12 dez · 1h40 · 23 plays` — a tapped heatmap day, its month in the device's [locale]. */
    fun dayEcho(day: LocalDate, listeningMs: Long, plays: Int, locale: Locale = Locale.getDefault()): String =
        ": ${day.dayOfMonth} ${monthLabel(day.monthValue, locale)} · ${clockTime(listeningMs)} · $plays ${playsWord(plays)}"

    /** `: 22h · 41 plays · 2h10` — a tapped hour bar. */
    fun hourEcho(hour: Int, plays: Int, listeningMs: Long): String =
        ": ${hour}h · $plays ${playsWord(plays)} · ${clockTime(listeningMs)}"

    /**
     * A month's short name in [locale], lowercase and without the abbreviation
     * dot (`dez`, `dec`): the heatmap's axis and the day echo both use it.
     */
    fun monthLabel(month: Int, locale: Locale = Locale.getDefault()): String =
        Month.of(month).getDisplayName(TextStyle.SHORT, locale).removeSuffix(".").lowercase(locale)

    /** `31 plays`. */
    fun plays(count: Int): String = "$count ${playsWord(count)}"

    private fun playsWord(count: Int) = if (count == 1) "play" else "plays"
}
