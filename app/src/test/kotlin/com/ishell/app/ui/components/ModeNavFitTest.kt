// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import com.ishell.app.modes.ModeRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeNavFitTest {

    private fun widthDp(char: Float, icon: Float, padding: Float): Float {
        val modes = ModeRegistry.statusLine
        return modes.sumOf { it.short.length } * char + icon + (modes.size + 1) * (padding * 2 + ModelineState.ARROW_DP)
    }

    @Test
    fun `the words are the board's`() {
        assertEquals("home play list lib lyr mon stat cfg", ModeRegistry.statusLine.joinToString(" ") { it.short })
    }

    @Test
    fun `it fits in 360dp with the default font`() {
        val (char, icon) = 12 * TabBarFit.CHAR_EM to 12 * 0.7f
        val padding = ModeNavFit.paddingDp(360f, char, icon)
        assertTrue("$padding", padding > 3f)
        assertTrue(widthDp(char, icon, padding) <= 360.01f)
    }

    @Test
    fun `a wide screen keeps the modeline's own padding`() {
        assertEquals(ModelineState.SEGMENT_PADDING_DP, ModeNavFit.paddingDp(800f, 7.2f, 8f))
    }
}
