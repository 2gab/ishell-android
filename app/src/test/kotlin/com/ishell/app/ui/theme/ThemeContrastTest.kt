// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.ishell.app.config.IshellConfig
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG 2.x contrast for every theme mode `C` offers (docs/design.md §2,
 * §8), computed from the [IshellTokens] the app actually draws with. A
 * theme fails if any pair is under its floor:
 *
 * - `fg`/`bg` ≥ 7 (AAA body text)
 * - `dim`/`bg`, `accent`/`bg`, `err`/`bg`, `warn`/`bg`, `selectionText`/`selection` ≥ 4.5 (AA)
 * - on the bars (echo, modeline): `dim`, `err`, `warn`, and the segments' own texts ≥ 4.5 (AA)
 * - `faint`/`bg` ≥ 3 (AA large text / non-text: `faint` is decoration only)
 */
class ThemeContrastTest {

    private data class Pair(val name: String, val fg: (IshellTokens) -> Color, val bg: (IshellTokens) -> Color, val min: Double)

    private val pairs = listOf(
        Pair("fg/bg", { it.fg }, { it.bg }, 7.0),
        Pair("dim/bg", { it.dim }, { it.bg }, 4.5),
        Pair("faint/bg", { it.faint }, { it.bg }, 3.0),
        Pair("selectionText/selection", { it.selectionText }, { it.selection }, 4.5),
        Pair("accent/bg", { it.accent }, { it.bg }, 4.5),
        Pair("err/bg", { it.err }, { it.bg }, 4.5),
        Pair("warn/bg", { it.warn }, { it.bg }, 4.5),
        // Echo and modeline (docs/design.md §3): their background is solid, so this holds on any wallpaper.
        Pair("dim/bar", { it.dim }, { it.bar }, 4.5),
        Pair("err/bar", { it.err }, { it.bar }, 4.5),
        Pair("warn/bar", { it.warn }, { it.bar }, 4.5),
        Pair("fg/userSegment", { it.fg }, { it.userSegment }, 4.5),
        Pair("fg/navSegments 1", { it.fg }, { it.navSegments[0] }, 4.5),
        Pair("fg/navSegments 2", { it.fg }, { it.navSegments[1] }, 4.5),
        Pair("ok/playlistSegment", { it.ok }, { it.playlistSegment }, 4.5),
        Pair("bg/accent", { it.bg }, { it.accent }, 4.5),
        Pair("bg/warn", { it.bg }, { it.warn }, 4.5),
    )

    @Test
    fun `every theme meets the contrast floors`() {
        val failures = IshellConfig.Theme.entries.flatMap { theme ->
            val tokens = IshellTokens.forTheme(theme)
            pairs.mapNotNull { pair ->
                val ratio = contrastRatio(pair.fg(tokens), pair.bg(tokens))
                if (ratio >= pair.min) null else "${theme.token} ${pair.name} = ${"%.2f".format(ratio)}:1 < ${pair.min}:1"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** The worst picture a user can choose is plain white. */
    @Test
    fun `body text in a pane passes over a white wallpaper at the default dim`() {
        val failures = IshellConfig.Theme.entries.mapNotNull { theme ->
            val defaults = IshellConfig()
            val tokens = IshellTokens.forTheme(theme).withPaneOpacity(defaults.panesPercent)
            val wallpaper = tokens.bg.copy(alpha = defaults.wallpaperDimPercent / 100f).compositeOver(Color.White)
            val ratio = contrastRatio(tokens.fg, tokens.panel.compositeOver(wallpaper))
            if (ratio >= 4.5) null else "${theme.token} fg = ${"%.2f".format(ratio)}:1"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun `every theme's colors are opaque except the translucent panel`() {
        IshellConfig.Theme.entries.forEach { theme ->
            val t = IshellTokens.forTheme(theme)
            listOf(t.bg, t.bar, t.userSegment, t.playlistSegment, t.panelOpaque, t.border, t.surface, t.fg, t.dim, t.faint, t.accent, t.accent2, t.deep, t.deepDark, t.selection, t.selectionText, t.warn, t.ok, t.err)
                .forEach { assertTrue("${theme.token}: $it", it.alpha == 1f) }
            assertTrue(theme.token, t.panel.copy(alpha = 1f) == t.panelOpaque)
        }
    }

    @Test
    fun `the ratio matches the WCAG reference values`() {
        // Black on white is the maximum, 21:1; equal colors are 1:1.
        assertTrue(contrastRatio(Color.Black, Color.White) in 20.99..21.01)
        assertTrue(contrastRatio(Color(0xFF777777), Color(0xFF777777)) in 0.999..1.001)
        // #767676 on white is the classic "just passes AA" grey (4.54:1).
        assertTrue(contrastRatio(Color(0xFF767676), Color.White) in 4.53..4.55)
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val la = relativeLuminance(a.toArgb())
        val lb = relativeLuminance(b.toArgb())
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun relativeLuminance(argb: Int): Double {
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)
    }
}
