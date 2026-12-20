// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ishell.app.lock.TouchLock

/** Where the padlock is, and how far its hold has got: written by the bar and the overlay, read by both. */
class LockHoldState {
    /** In root px, as drawn. */
    var bounds by mutableStateOf(Rect.Zero)

    /** 0 to 1. */
    var progress by mutableFloatStateOf(0f)
}

/**
 * Over everything while locked (docs/design.md §3.2): takes every touch, and
 * the back gesture. Only holding the padlock for [TouchLock.HOLD_MS] does
 * something, in a target of at least 48dp around it.
 */
@Composable
fun TouchLockOverlay(hold: LockHoldState, onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    val latestOnUnlock by rememberUpdatedState(onUnlock)
    var holding by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focusManager.clearFocus() }
    // Composed only while locked, so it's the newest back handler: it wins over any open picker's.
    BackHandler {}
    DisposableEffect(hold) { onDispose { hold.progress = 0f } }
    LaunchedEffect(holding) {
        hold.progress = 0f
        if (!holding) return@LaunchedEffect
        val start = withFrameMillis { it }
        while (true) withFrameMillis { now -> hold.progress = ((now - start) / TouchLock.HOLD_MS.toFloat()).coerceAtMost(1f) }
    }
    Box(
        modifier
            .fillMaxSize()
            .semantics {
                contentDescription = "tela travada, segure o cadeado por 1 segundo para destravar"
                onLongClick("destravar") { latestOnUnlock(); true }
            }
            .pointerInput(hold) {
                val minTarget = 48.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val target = hold.bounds.inflate(((minTarget - hold.bounds.size.minDimension) / 2f).coerceAtLeast(0f))
                    if (target.contains(down.position)) {
                        holding = true
                        val letGo = withTimeoutOrNull(TouchLock.HOLD_MS) { awaitLeaving(down.id) { target.contains(it) } }
                        holding = false
                        if (letGo == null) latestOnUnlock()
                    }
                    // Whatever is still down, until it's lifted; nothing may be (a short hold), and the next touch is a new gesture.
                    while (currentEvent.changes.any { it.pressed }) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
    )
}

/** Returns once [id] is lifted or moves out of the target. */
private suspend fun AwaitPointerEventScope.awaitLeaving(id: PointerId, inside: (Offset) -> Boolean) {
    while (true) {
        val event = awaitPointerEvent()
        event.changes.forEach { it.consume() }
        val change = event.changes.firstOrNull { it.id == id } ?: return
        if (!change.pressed || !inside(change.position)) return
    }
}
