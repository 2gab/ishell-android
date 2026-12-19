// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import com.ishell.app.history.RecentPlay
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeQueueTest {
    /** 1:01, 2:01, … 12:01. */
    private val durations = List<Long?>(12) { (it + 1) * 60_000L + 1_000L }
    private val past = listOf("Cais Antigo", "Onda Mansa", "Sargaço").mapIndexed { i, title -> RecentPlay("rec-$i", title, i * 1_000L) }
    private val empty = HomeQueue(emptyList(), null, IntRange.EMPTY, null)

    private fun of(currentIndex: Int, lines: Int, past: List<RecentPlay> = emptyList(), durations: List<Long?> = this.durations) =
        HomeQueue.of(past, durations, currentIndex, lines)

    @Test
    fun `the last two played come before the current track`() {
        val queue = of(currentIndex = 0, lines = 9, past = past)
        assertEquals(listOf("Onda Mansa", "Sargaço"), queue.past.map { it.title })
        assertEquals(0, queue.current)
        assertEquals(1..5, queue.next)
        assertEquals("+6 · 57:06", queue.footer) // 7:01 … 12:01
    }

    @Test
    fun `the last line counts only the tracks not listed, and their time`() {
        val queue = of(currentIndex = 0, lines = 9)
        assertEquals(1..7, queue.next)
        assertEquals("+4 · 42:04", queue.footer) // 9:01 + 10:01 + 11:01 + 12:01
    }

    @Test
    fun `it counts from the playing track, not from the start of the queue`() {
        val queue = of(currentIndex = 6, lines = 5)
        assertEquals(6, queue.current)
        assertEquals(7..9, queue.next)
        assertEquals("+2 · 23:02", queue.footer)
    }

    @Test
    fun `a queue that fits has no count, and says it ends when a line is left`() {
        assertEquals(HomeQueue.END, of(currentIndex = 11, lines = 9).footer)
        assertEquals(0, of(currentIndex = 11, lines = 9).next.count())
        assertEquals(HomeQueue.END, of(currentIndex = 0, lines = 13).footer)
        assertEquals(null, of(currentIndex = 0, lines = 12).footer)
        assertEquals("+2 · 23:02", of(currentIndex = 0, lines = 11).footer)
    }

    @Test
    fun `over an hour it stays in minutes, an unknown duration leaves the time out`() {
        assertEquals("+2 · 80:00", of(0, lines = 2, durations = List(3) { 40 * 60_000L }).footer)
        assertEquals("+4", of(0, lines = 9, durations = durations.toMutableList().also { it[10] = null }).footer)
        assertEquals("+4 · 42:04", of(0, lines = 9, durations = durations.toMutableList().also { it[2] = null }).footer)
    }

    @Test
    fun `with few lines the past goes first, then the next tracks, then the count`() {
        assertEquals(listOf("Sargaço"), of(0, lines = 4, past = past).past.map { it.title })
        val three = of(0, lines = 3, past = past)
        assertEquals(0, three.past.size)
        assertEquals(1..1, three.next)
        assertEquals("+10 · 75:10", three.footer) // 3:01 … 12:01
        assertEquals("+11 · 77:11", of(0, lines = 2, past = past).footer)
        assertEquals(HomeQueue(emptyList(), 0, IntRange.EMPTY, null), of(0, lines = 1, past = past).copy(next = IntRange.EMPTY))
    }

    @Test
    fun `with no queue the past is still there, with no room nothing is`() {
        assertEquals(empty, of(0, lines = 9, durations = emptyList()))
        assertEquals(empty, of(0, lines = 0, past = past))
        assertEquals(2, of(0, lines = 9, past = past, durations = emptyList()).past.size)
    }
}
