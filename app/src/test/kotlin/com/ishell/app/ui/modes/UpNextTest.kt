// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import org.junit.Assert.assertEquals
import org.junit.Test

class UpNextTest {
    private val titles = List(12) { "Faixa ${it + 1}" }

    /** 1:01, 2:01, … 12:01. */
    private val durations = List<Long?>(12) { (it + 1) * 60_000L + 1_000L }

    @Test
    fun `the last line counts only the tracks not listed, and their time`() {
        val upNext = UpNext.of(titles, durations, currentIndex = 0, lines = 9)
        assertEquals(titles.take(8), upNext.titles)
        assertEquals("+4 · 42:04", upNext.footer) // 9:01 + 10:01 + 11:01 + 12:01
    }

    @Test
    fun `it counts from the playing track, not from the start of the queue`() {
        val upNext = UpNext.of(titles, durations, currentIndex = 6, lines = 5)
        assertEquals(listOf("Faixa 7", "Faixa 8", "Faixa 9", "Faixa 10"), upNext.titles)
        assertEquals("+2 · 23:02", upNext.footer)
    }

    @Test
    fun `a queue that fits has no count, and says it ends when a line is left`() {
        assertEquals(UpNext(titles.takeLast(1), UpNext.END), UpNext.of(titles, durations, currentIndex = 11, lines = 9))
        assertEquals(UpNext(titles, UpNext.END), UpNext.of(titles, durations, currentIndex = 0, lines = 13))
        assertEquals(UpNext(titles, null), UpNext.of(titles, durations, currentIndex = 0, lines = 12))
        assertEquals("+2 · 23:02", UpNext.of(titles, durations, currentIndex = 0, lines = 11).footer)
    }

    @Test
    fun `over an hour it stays in minutes`() {
        assertEquals("+2 · 80:00", UpNext.of(titles.take(3), List(3) { 40 * 60_000L }, currentIndex = 0, lines = 2).footer)
    }

    @Test
    fun `with an unknown duration among the hidden tracks there is no time`() {
        val oneMissing = durations.toMutableList().also { it[10] = null }
        assertEquals("+4", UpNext.of(titles, oneMissing, currentIndex = 0, lines = 9).footer)
        val listedMissing = durations.toMutableList().also { it[2] = null }
        assertEquals("+4 · 42:04", UpNext.of(titles, listedMissing, currentIndex = 0, lines = 9).footer)
    }

    @Test
    fun `no queue, no room`() {
        assertEquals(UpNext(emptyList(), null), UpNext.of(emptyList(), emptyList(), currentIndex = 0, lines = 9))
        assertEquals(UpNext(emptyList(), null), UpNext.of(titles, durations, currentIndex = 0, lines = 0))
        assertEquals(UpNext(titles.take(1), null), UpNext.of(titles, durations, currentIndex = 0, lines = 1))
    }
}
