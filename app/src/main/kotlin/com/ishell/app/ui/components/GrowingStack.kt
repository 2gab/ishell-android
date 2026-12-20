// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * Children stacked [gap] apart, each as tall as its content except the one at
 * [growing], which fills what's left of [viewport] — never under [minGrowing]
 * (with less room than that the stack is taller than the viewport, for the
 * scroll around it) nor over [maxGrowing], past which the rest stays empty.
 */
@Composable
fun GrowingStack(
    viewport: Dp,
    growing: Int,
    minGrowing: Dp,
    gap: Dp,
    modifier: Modifier = Modifier,
    maxGrowing: Dp = Dp.Infinity,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val fixed = measurables.mapIndexed { index, child -> if (index == growing) null else child.measure(loose) }
        val gaps = gap.roundToPx() * (measurables.size - 1)
        val left = viewport.roundToPx() - gaps - fixed.sumOf { it?.height ?: 0 }
        val most = if (maxGrowing == Dp.Infinity) Int.MAX_VALUE else maxGrowing.roundToPx()
        val height = left.coerceAtMost(most).coerceAtLeast(minGrowing.roundToPx())
        val grown = measurables[growing].measure(Constraints.fixed(constraints.maxWidth, height))
        val placeables = fixed.map { it ?: grown }
        layout(constraints.maxWidth, gaps + placeables.sumOf { it.height }) {
            var y = 0
            placeables.forEach {
                it.place(0, y)
                y += it.height + gap.roundToPx()
            }
        }
    }
}
