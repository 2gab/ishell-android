// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.ui.theme.IshellTokens

/**
 * The current theme's 8 core tokens as a row of swatches, neofetch-style
 * (docs/design.md §6.1) — the same order as the theme sample strip in
 * `docs/design/09-config.png` and the same 8 tokens docs/design.md §2's
 * color check verifies pixel-for-pixel: `panel`, `border`, `dim`, `fg`,
 * `accent`, `accent2`, `deep`, `selection`.
 * Driven entirely by [tokens], so it switches with the theme — this is the
 * *theme's* palette, never one derived from cover art (docs/design.md §6.2
 * keeps the player free of a cover palette).
 *
 * Purely decorative — it reports no information a sighted swatch adds beyond
 * what the theme already is — so it's cleared from the accessibility tree
 * rather than announced swatch by swatch.
 */
@Composable
fun ThemePaletteRow(tokens: IshellTokens, modifier: Modifier = Modifier, barHeight: Dp = 10.dp) {
    val swatches = listOf(
        tokens.panelOpaque,
        tokens.border,
        tokens.dim,
        tokens.fg,
        tokens.accent,
        tokens.accent2,
        tokens.deep,
        tokens.selection,
    )
    Row(modifier = modifier.height(barHeight).clearAndSetSemantics {}) {
        swatches.forEach { color ->
            Box(modifier = Modifier.weight(1f).fillMaxHeight().background(color))
        }
    }
}
