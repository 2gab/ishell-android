// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.ishell.app.ui.theme.IshellTheme

/** Whether the item this [PlayingIndicator] marks is the one currently loaded and playing or paused — docs/design.md §5.1. A row with neither simply doesn't show the indicator at all (caller's concern, not a third state here). */
enum class PlayingState { Playing, Paused }

/**
 * The shared "mini-equalizer" (docs/design.md §5.1): three vertical bars,
 * replacing every ad hoc `▶` text glyph that used to mark the currently
 * playing row (queue, library, "up next", status line). [PlayingState.Playing]
 * bounces the bars in [IshellTheme]'s `accent`; [PlayingState.Paused] freezes
 * them at a flat level in `faint`.
 *
 * Respects the system "remove animations" accessibility setting
 * ([ValueAnimator.areAnimatorsEnabled]) — when it's off, `Playing` renders a
 * static (but still accent-colored, still visually "mid-bounce") bar
 * pattern instead of animating.
 */
@Composable
fun PlayingIndicator(state: PlayingState, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val color = if (state == PlayingState.Playing) tokens.accent else tokens.faint
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }

    val heights: List<Float> = if (state == PlayingState.Playing && animationsEnabled) {
        val transition = rememberInfiniteTransition(label = "playing-indicator")
        listOf(0, 1, 2).map { index ->
            val height by transition.animateFloat(
                initialValue = 0.22f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 360 + index * 110, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar-$index",
            )
            height
        }
    } else if (state == PlayingState.Playing) {
        STATIC_PLAYING_HEIGHTS
    } else {
        STATIC_PAUSED_HEIGHTS
    }

    Canvas(modifier = modifier) {
        val barWidth = size.width / 5f
        val gap = barWidth
        heights.forEachIndexed { index, fraction ->
            val barHeight = size.height * fraction.coerceIn(0f, 1f)
            val x = index * (barWidth + gap)
            drawRect(color = color, topLeft = Offset(x, size.height - barHeight), size = Size(barWidth, barHeight))
        }
    }
}

private val STATIC_PLAYING_HEIGHTS = listOf(0.55f, 1f, 0.4f)
private val STATIC_PAUSED_HEIGHTS = listOf(0.4f, 0.4f, 0.4f)
