// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection

/**
 * `←`/`→` anywhere on the screen changes modes (docs/design.md §4), for the
 * root of the whole app. What handles a horizontal drag itself (the player's
 * cover and progress, whatever scrolls sideways) is below this one and so
 * takes the drag first. The edges where Android's back gesture starts are
 * the system's, and [excludes] tells any other place a swipe can't start from.
 */
@Composable
fun Modifier.modeSwipe(currentMode: Int, enabled: Boolean, excludes: (Offset) -> Boolean, onSelectMode: (Int) -> Unit): Modifier {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val systemEdges = WindowInsets.systemGestures
    val latestMode by rememberUpdatedState(currentMode)
    val latestExcludes by rememberUpdatedState(excludes)
    val latestOnSelect by rememberUpdatedState(onSelectMode)
    if (!enabled) return this
    return pointerInput(systemEdges, density, direction) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val left = systemEdges.getLeft(density, direction)
            val right = size.width - systemEdges.getRight(density, direction)
            if (down.position.x < left || down.position.x > right || latestExcludes(down.position)) return@awaitEachGesture
            val velocity = VelocityTracker()
            var totalDx = 0f
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                change.consume()
                totalDx = overSlop
            } ?: return@awaitEachGesture
            val finished = horizontalDrag(drag.id) { change ->
                velocity.addPosition(change.uptimeMillis, change.position)
                totalDx += change.positionChange().x
                change.consume()
            }
            if (finished) {
                StatusLineNav.swipeTarget(latestMode, totalDx, velocity.calculateVelocity().x, density.density)?.let(latestOnSelect)
            }
        }
    }
}
