// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * Children stacked [gap] apart, each as tall as its content except the one at
 * [growing], which fills what's left of [viewport] — never under [minGrowing]:
 * with less room than that the stack is taller than the viewport, for the
 * scroll around it.
 */
@Composable
fun GrowingStack(viewport: Dp, growing: Int, minGrowing: Dp, gap: Dp, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val fixed = measurables.mapIndexed { index, child -> if (index == growing) null else child.measure(loose) }
        val gaps = gap.roundToPx() * (measurables.size - 1)
        val left = viewport.roundToPx() - gaps - fixed.sumOf { it?.height ?: 0 }
        val grown = measurables[growing].measure(Constraints.fixed(constraints.maxWidth, left.coerceAtLeast(minGrowing.roundToPx())))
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
