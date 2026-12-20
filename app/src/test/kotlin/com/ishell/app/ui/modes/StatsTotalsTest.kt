// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsTotalsTest {

    private val streak = "streak  108d · best 108".length
    private val new = "new    12 faixas".length

    @Test
    fun `a short streak keeps the columns where they are`() {
        assertEquals(540.dp.value, totalsLeftWidth(1000.dp, 8.dp, leftChars = 20, rightChars = new).value, 0.01f)
    }

    @Test
    fun `a three-digit streak takes the room it needs, and a space after it`() {
        assertEquals(8f * (streak + 1), totalsLeftWidth(330.dp, 8.dp, streak, new).value, 0.01f)
    }

    @Test
    fun `but not from a right column that has none to spare`() {
        assertEquals(300 * 0.54f, totalsLeftWidth(300.dp, 8.dp, streak, new).value, 0.01f)
    }
}
