// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Test

/** The `mountains` wallpaper's layers (docs/design.md §2). */
class MountainTonesTest {

    @Test
    fun `gruvbox uses its browns, the near layer the lightest`() {
        val bg1 = Color(0xFF3C3836)
        val tones = IshellTokens.Gruvbox.mountains
        assertEquals(bg1.copy(alpha = 0.5f).compositeOver(IshellTokens.Gruvbox.bg), tones.far)
        assertEquals(bg1, tones.middle)
        assertEquals(Color(0xFF504945), tones.near)
    }

    @Test
    fun `the other themes tint their own bg with deepDark`() {
        listOf(
            IshellTokens.Ishell, IshellTokens.TokyoNight, IshellTokens.Catppuccin, IshellTokens.Nord,
            IshellTokens.Dracula, IshellTokens.Matrix, IshellTokens.Discovery,
        ).forEach { assertEquals(MountainTones.of(it.bg, it.deepDark), it.mountains) }
    }
}
