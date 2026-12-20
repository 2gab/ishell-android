// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.ishell.app.ui.theme.IshellTheme

/**
 * The player's `●` (docs/design.md §6.2): playing, in `ok` with a light glow,
 * slowly fading and coming back; paused, still and in `faint`. With "remove
 * animations" on, the playing one stays lit.
 */
@Composable
fun NowPlayingDot(isPlaying: Boolean, sizeDelta: Int, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val pulse = if (isPlaying && !rememberAnimationsDisabled()) rememberPulse() else remember { mutableFloatStateOf(1f) }
    Canvas(modifier.size(textSizeDp(sizeDelta) * 0.6f)) {
        val radius = size.minDimension / 2
        if (isPlaying) {
            // Read here, so that each frame only draws again.
            val strength = pulse.value
            val glow = radius * GLOW_REACH
            drawCircle(Brush.radialGradient(listOf(tokens.ok.copy(alpha = GLOW_ALPHA * strength), Color.Transparent), radius = glow), glow)
            drawCircle(tokens.ok.copy(alpha = strength), radius)
        } else {
            drawCircle(tokens.faint, radius)
        }
    }
}

@Composable
private fun rememberPulse(): State<Float> = rememberInfiniteTransition(label = "now-playing").animateFloat(
    initialValue = 1f,
    targetValue = PULSE_LOW,
    animationSpec = infiniteRepeatable(tween(PULSE_HALF_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    label = "now-playing-dot",
)

private const val PULSE_HALF_MS = 1_200
private const val PULSE_LOW = 0.35f
private const val GLOW_REACH = 2.2f
private const val GLOW_ALPHA = 0.45f
