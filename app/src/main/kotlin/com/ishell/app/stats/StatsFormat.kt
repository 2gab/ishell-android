// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import java.time.LocalDate

/** Text formats of mode `8` (docs/design.md §6.8), pure so they're unit-tested. */
object StatsFormat {

    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS

    /** Portuguese month abbreviations, for the echo (`12 dez`). */
    private val MONTHS_PT = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

    /** English month abbreviations, for the heatmap's axis, as on the board (`jun … dec`). */
    private val MONTHS_EN = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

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

    /** `: 12 dez · 1h40 · 23 plays` — a tapped heatmap day. */
    fun dayEcho(day: LocalDate, listeningMs: Long, plays: Int): String =
        ": ${day.dayOfMonth} ${MONTHS_PT[day.monthValue - 1]} · ${clockTime(listeningMs)} · $plays ${playsWord(plays)}"

    /** `: 22h · 41 plays · 2h10` — a tapped hour bar. */
    fun hourEcho(hour: Int, plays: Int, listeningMs: Long): String =
        ": ${hour}h · $plays ${playsWord(plays)} · ${clockTime(listeningMs)}"

    /** The heatmap's month label. */
    fun monthLabel(month: Int): String = MONTHS_EN[month - 1]

    private fun playsWord(count: Int) = if (count == 1) "play" else "plays"
}
