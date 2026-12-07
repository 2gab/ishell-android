// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.ishell.app.ui.theme.IshellTheme
import kotlin.random.Random

/**
 * Deterministic pixel-art placeholder cover, seeded by track identity.
 *
 * There is no real album-art pipeline yet (no embedded-art extraction, no
 * MediaStore art lookup) — that's a later etapa. This stands in for
 * "capa (pixel art)" (docs/design.md §6.1/§6.2) in the meantime: same
 * [seed] always renders the same mosaic, so a given track's placeholder
 * cover doesn't flicker between recompositions.
 */
@Composable
fun PixelCover(seed: Int, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val palette = remember(tokens) {
        listOf(tokens.deepDark, tokens.deep, tokens.accent, tokens.accent2)
    }
    Canvas(modifier = modifier) {
        val grid = 12
        val cellW = size.width / grid
        val cellH = size.height / grid
        val random = Random(seed)
        // A couple of `warn` pixels as the one highlight accent, matching the
        // mockups' cover art (a few orange pixels among the teal mosaic).
        val warnCount = 2
        val warnCells = (0 until warnCount).map { random.nextInt(grid) to random.nextInt(grid) }.toSet()

        for (row in 0 until grid) {
            for (col in 0 until grid) {
                val color = if ((row to col) in warnCells) {
                    tokens.warn
                } else {
                    palette[random.nextInt(palette.size)]
                }
                drawRect(
                    color = color,
                    topLeft = Offset(col * cellW, row * cellH),
                    size = Size(cellW + 1f, cellH + 1f),
                )
            }
        }
    }
}
