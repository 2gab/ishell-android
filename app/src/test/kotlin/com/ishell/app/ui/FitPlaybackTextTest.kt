// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitPlaybackTextTest {
    private fun fit(maxChars: Int, title: String? = "Fita Antiga") = fitPlaybackText(title, "1:13", "72%", maxChars)

    @Test
    fun `everything shows when it fits, the title capped at 12`() {
        assertEquals(" Fita Antiga 1:13 72%", fit(21))
        assertEquals(" Uma Faixa B… 1:13 72%", fit(60, title = "Uma Faixa Bem Comprida"))
        assertEquals(" 1:13 72%", fit(9, title = null))
    }

    @Test
    fun `on a narrow screen the volume goes first, then the title shrinks, then goes`() {
        assertEquals(" Fita Antiga 1:13", fit(20))
        assertEquals(" Fita Ant… 1:13", fit(15))
        assertEquals(" Fi… 1:13", fit(9))
        assertEquals(" 1:13", fit(8))
        assertEquals(" 1:13", fit(0))
    }

    @Test
    fun `it never takes more than it was given, down to the time alone`() {
        for (max in 5..30) assertTrue("$max", fit(max).length <= max)
    }
}
