// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import com.ishell.app.history.RecentPlay
import com.ishell.app.ui.formatMs

/**
 * What the home's `queue` shows in the lines it has (docs/design.md §6.1):
 * the last tracks played, the [current] one, the [next] ones by their index
 * in the queue, and the last line.
 */
data class HomeQueue(val past: List<RecentPlay>, val current: Int?, val next: IntRange, val footer: String?) {
    companion object {
        const val END = "fim da fila"
        const val PAST = 2

        /**
         * The queue from [currentIndex] on, in at most [lines] lines. When it
         * doesn't fit, the last line counts what was left out: `+N · mm:ss`,
         * the number of tracks *not listed* and how long they last — just `+N`
         * if the duration of any of them isn't known. With few lines, what's
         * playing comes first, then the count and one next track, then the past.
         */
        fun of(past: List<RecentPlay>, durationsMs: List<Long?>, currentIndex: Int, lines: Int): HomeQueue {
            val size = durationsMs.size
            if (lines <= 0) return HomeQueue(emptyList(), null, IntRange.EMPTY, null)
            if (size == 0) return HomeQueue(past.takeLast(minOf(PAST, lines)), null, IntRange.EMPTY, null)
            val from = currentIndex.coerceIn(0, size - 1)
            val shownPast = past.takeLast(minOf(PAST, (lines - 3).coerceAtLeast(0)))
            val room = lines - shownPast.size - 1
            val upcoming = size - from - 1
            if (upcoming <= room) return HomeQueue(shownPast, from, from + 1 until size, END.takeIf { upcoming < room })
            val shown = (room - 1).coerceAtLeast(0)
            val hidden = durationsMs.subList(from + 1 + shown, size)
            val known = hidden.filterNotNull()
            val time = if (known.size == hidden.size) " · ${formatMs(known.sum())}" else ""
            return HomeQueue(shownPast, from, from + 1..from + shown, "+${hidden.size}$time".takeIf { room > 0 })
        }
    }
}
