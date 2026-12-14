// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Color tokens for one ishell theme, matching the table in docs/design.md §2.
 *
 * `panel` already carries the 80% opacity from the spec baked into its alpha
 * (mode `C`'s `panes` key replaces it via [withPaneOpacity]);
 * `panelOpaque` is the same hue at full alpha, used where the spec's own
 * contrast table (§8) explicitly computes against the solid `#0f1419` value
 * rather than the translucent one (e.g. [ContrastTest]).
 */
data class IshellTokens(
    val bg: Color,
    val panel: Color,
    val panelOpaque: Color,
    val border: Color,
    val surface: Color,
    val fg: Color,
    val dim: Color,
    val faint: Color,
    val accent: Color,
    val accent2: Color,
    val deep: Color,
    val deepDark: Color,
    val selection: Color,
    val selectionText: Color,
    val warn: Color,
    val ok: Color,
    val err: Color,
) {
    /** Same theme with the panes' background at [percent] opacity (`panes`, 60–100). */
    fun withPaneOpacity(percent: Int): IshellTokens = copy(panel = panelOpaque.copy(alpha = percent / 100f))

    companion object {
        /** The default theme (ADR 0005). Every future theme defines the same token set. */
        val Ishell = IshellTokens(
            bg = Color(0xFF0A0F14),
            panelOpaque = Color(0xFF0F1419),
            panel = Color(0xFF0F1419).copy(alpha = 0.8f),
            border = Color(0xFF26323C),
            surface = Color(0xFF1A2229),
            fg = Color(0xFFD6E4EA),
            dim = Color(0xFF8A9BA6),
            faint = Color(0xFF5C6B75),
            accent = Color(0xFF2DD4BF),
            accent2 = Color(0xFF22D3EE),
            deep = Color(0xFF1E8A9A),
            deepDark = Color(0xFF18505A),
            selection = Color(0xFFF5C26B),
            selectionText = Color(0xFF0F1419),
            warn = Color(0xFFFB923C),
            ok = Color(0xFF86EFAC),
            err = Color(0xFFFB7185),
        )
    }
}

/**
 * Text size and row density (docs/design.md §8), from mode `C`'s `font` and
 * `density` keys. Every text size in the app is [textSp] of an offset from
 * the 13sp the layouts were designed at, scaled proportionally — `font =
 * 17` makes a 12sp caption ~15.7sp, not 16sp.
 *
 * `compact` shortens list rows to 36dp and halves the gaps between panes
 * ([space]); touch targets that aren't list rows (buttons, Stepper sides,
 * the status line's numbers) keep their own >=44dp minimum regardless, see
 * [MIN_TOUCH_DP].
 */
data class IshellDensity(val compact: Boolean = false, val fontSp: Int = DESIGN_FONT_SP) {

    /** List-row minimum height: 44dp `comfortable`, 36dp `compact`. */
    val minLineHeightDp: Int get() = if (compact) 36 else 44

    /** The base size as a plain number, for the few glyph boxes sized in dp from it. */
    val bodyTextSp: Int get() = fontSp

    /** The size of text designed at `13 + delta` sp, scaled to the user's `font`. */
    fun textSp(delta: Int = 0): TextUnit = (fontSp * (DESIGN_FONT_SP + delta) / DESIGN_FONT_SP.toFloat()).sp

    /** A gap between/inside panes: as designed in `comfortable`, half of it in `compact`. */
    fun space(comfortable: Dp): Dp = if (compact) comfortable * 0.5f else comfortable

    companion object {
        /** The text size every layout was drawn at — `font`'s default. */
        const val DESIGN_FONT_SP = 13

        /** Floor for every touch target that isn't a list row, in both densities. */
        const val MIN_TOUCH_DP = 44

        val Comfortable = IshellDensity()
        val Compact = IshellDensity(compact = true)
    }
}
