// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Color tokens for one ishell theme, matching the table in docs/design.md §2.
 *
 * `panel` already carries the 80% opacity from the spec baked into its alpha;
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
 * Text/row density (docs/design.md §8). `Comfortable` is the default and the
 * only one reachable today (no config screen yet); `Compact` exists so the
 * theme plumbing doesn't need to change shape when §6.9 (`config`) ships.
 *
 * Touch targets stay >=48dp in both densities — that rule lives on the
 * interactive components themselves (e.g. Pane's action glyphs), not here,
 * since it applies even when the visual row is shorter than 48dp.
 */
enum class IshellDensity(val bodyTextSp: Int, val minLineHeightDp: Int) {
    Comfortable(bodyTextSp = 13, minLineHeightDp = 44),
    Compact(bodyTextSp = 12, minLineHeightDp = 32),
}
