// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ishell.player.VisualizerDisplay

/**
 * Draws the ~32 dB-scaled bars published by [VisualizerDisplay], ~30fps.
 *
 * Deliberately uses [collectAsStateWithLifecycle] rather than plain
 * `collectAsState`: that's what actually drops [VisualizerDisplay]'s
 * subscriber count to zero when the screen turns off (Activity `STOPPED`),
 * which is what [com.ishell.player.VisualizerPipeline] relies on to stop
 * running the FFT with nobody watching — a plain `collectAsState` would
 * keep collecting regardless of lifecycle state and never let that happen.
 */
@Composable
fun VisualizerCanvas(modifier: Modifier = Modifier) {
    val bars by VisualizerDisplay.bars.collectAsStateWithLifecycle()

    Canvas(modifier = modifier) {
        val barCount = bars.size
        if (barCount == 0) return@Canvas

        val gap = size.width * 0.005f
        val barWidth = (size.width - gap * (barCount - 1)) / barCount

        for (i in 0 until barCount) {
            val magnitude = bars[i].coerceIn(0f, 1f)
            val barHeight = size.height * magnitude
            val left = i * (barWidth + gap)
            drawRect(
                color = BAR_COLOR,
                topLeft = Offset(left, size.height - barHeight),
                size = Size(barWidth, barHeight.coerceAtLeast(1f)),
            )
        }
    }
}

// Placeholder terminal-green; the real "ricing" palette comes from the theme
// system in a later stage (docs/android.md §6) — not in scope for this spike.
private val BAR_COLOR = Color(0xFF39FF88)
