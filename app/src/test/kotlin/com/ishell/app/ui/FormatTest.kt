// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {

    private val now = 1_700_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun `plays line shows the count and how long ago the last play was`() {
        assertEquals("plays 9 · last 2d", formatPlaysLine(9, now - 2 * day - 3 * hour, now))
        assertEquals("plays 1 · last agora", formatPlaysLine(1, now - 20_000, now))
        assertEquals("plays 3 · last 5min", formatPlaysLine(3, now - 5 * minute, now))
        assertEquals("plays 14 · last 23h", formatPlaysLine(14, now - 23 * hour - 59 * minute, now))
        assertEquals("plays 2 · last 2mo", formatPlaysLine(2, now - 65 * day, now))
    }

    @Test
    fun `plays line says nunca when nothing counted yet`() {
        assertEquals("plays 0 · nunca", formatPlaysLine(0, null, now))
        assertEquals("plays 0 · nunca", formatPlaysLine(0, now - day, now))
    }

    @Test
    fun `a last play in the future (clock moved back) reads as now`() {
        assertEquals("plays 1 · last agora", formatPlaysLine(1, now + hour, now))
    }
}
