// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shared `[−] valor [+]` control (docs/design.md §5.1, only a spec until this
 * etapa): a tap on either side fires one step; holding repeats it with light
 * acceleration ([nextStepperRepeatDelayMs]) until released. The side at its
 * limit ([canDecrement]/[canIncrement] `false`) renders in `faint` and stops
 * responding, instead of wrapping or going out of range — callers own what
 * "limit" means (0/100% for volume, a different range for `config`).
 *
 * Reusable: this etapa wires it to player volume; `config` mode is the next
 * caller.
 */
@Composable
fun Stepper(
    value: String,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    decrementContentDescription: String = "diminuir",
    incrementContentDescription: String = "aumentar",
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StepperButton(
            label = "−",
            enabled = canDecrement,
            contentDescription = decrementContentDescription,
            onStep = onDecrement,
        )
        BasicText(
            text = value,
            style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
        StepperButton(
            label = "+",
            enabled = canIncrement,
            contentDescription = incrementContentDescription,
            onStep = onIncrement,
        )
    }
}

/**
 * The touch target is >=44dp even when the bordered box drawn inside it is
 * smaller (docs/design.md §5.1), same idea as the playlist row's `⋯` menu
 * glyph: a centered inner [Box] carries the visible border, an outer one
 * carries the minimum size and the gesture.
 */
@Composable
private fun StepperButton(label: String, enabled: Boolean, contentDescription: String, onStep: () -> Unit) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val color = if (enabled) tokens.fg else tokens.faint
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .repeatablePress(enabled, onStep)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
                if (!enabled) disabled()
                if (enabled) onClick { onStep(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            modifier = Modifier.border(1.dp, color).padding(horizontal = 10.dp, vertical = 4.dp),
            style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
    }
}

/** A tap fires [onStep] once; holding past [STEPPER_INITIAL_REPEAT_DELAY_MS] repeats it, speeding up each time via [nextStepperRepeatDelayMs], until the pointer lifts. No-op when [enabled] is `false`. */
private fun Modifier.repeatablePress(enabled: Boolean, onStep: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(onStep) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            onStep()
            var delayMs = STEPPER_INITIAL_REPEAT_DELAY_MS
            while (true) {
                val liftedBeforeTimeout = withTimeoutOrNull(delayMs) { waitForUpOrCancellation() } != null
                if (liftedBeforeTimeout) break
                onStep()
                delayMs = nextStepperRepeatDelayMs(delayMs)
            }
        }
    }

/** How long a held [Stepper] side waits before its first repeat. */
internal const val STEPPER_INITIAL_REPEAT_DELAY_MS = 450L

/** The fastest a held [Stepper] side ever repeats at. */
internal const val STEPPER_MIN_REPEAT_DELAY_MS = 90L

private const val STEPPER_REPEAT_ACCELERATION_MS = 40L

/** Light, linear acceleration (docs/design.md §5.1): each repeat while a [Stepper] side is held shaves [STEPPER_REPEAT_ACCELERATION_MS] off the wait, floored at [STEPPER_MIN_REPEAT_DELAY_MS]. */
internal fun nextStepperRepeatDelayMs(previousDelayMs: Long): Long =
    (previousDelayMs - STEPPER_REPEAT_ACCELERATION_MS).coerceAtLeast(STEPPER_MIN_REPEAT_DELAY_MS)
