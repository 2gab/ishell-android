// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import com.ishell.app.ui.formatMs

/** What the home's `up next` shows in the lines it has (docs/design.md §6.1): [titles], the playing one first, and the dim last line. */
data class UpNext(val titles: List<String>, val footer: String?) {
    companion object {
        const val END = "fim da fila"

        /**
         * The queue from [currentIndex] on, in at most [lines] lines. When it
         * doesn't fit, the last line counts what was left out: `+N · mm:ss`,
         * the number of tracks *not listed* and how long they last — just `+N`
         * if the duration of any of them isn't known.
         */
        fun of(titles: List<String>, durationsMs: List<Long?>, currentIndex: Int, lines: Int): UpNext {
            val from = currentIndex.coerceAtLeast(0)
            val queue = titles.drop(from)
            if (queue.isEmpty() || lines <= 0) return UpNext(emptyList(), null)
            if (queue.size <= lines) return UpNext(queue, END.takeIf { queue.size < lines })
            // With a single line, what's playing is worth more than the count.
            val shown = (lines - 1).coerceAtLeast(1)
            val hidden = List(queue.size - shown) { durationsMs.getOrNull(from + shown + it) }
            val known = hidden.filterNotNull()
            val time = if (known.size == hidden.size) " · ${formatMs(known.sum())}" else ""
            return UpNext(queue.take(shown), "+${hidden.size}$time".takeIf { lines > 1 })
        }
    }
}
