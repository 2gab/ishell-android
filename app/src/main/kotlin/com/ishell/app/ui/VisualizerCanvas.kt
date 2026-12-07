// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ishell.app.ui.theme.IshellTheme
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
    val tokens = IshellTheme.tokens

    Canvas(modifier = modifier) {
        val barCount = bars.size
        if (barCount == 0) return@Canvas

        val gap = size.width * 0.005f
        val barWidth = (size.width - gap * (barCount - 1)) / barCount

        for (i in 0 until barCount) {
            val magnitude = bars[i].coerceIn(0f, 1f)
            val barHeight = size.height * magnitude
            val left = i * (barWidth + gap)
            // deep -> accent -> accent2, matching the gradient docs/design.md §6.1
            // describes for the now-playing level bar, reused here for `cava`.
            val color = when {
                magnitude > 0.66f -> tokens.accent2
                magnitude > 0.33f -> tokens.accent
                else -> tokens.deep
            }
            drawRect(
                color = color,
                topLeft = Offset(left, size.height - barHeight),
                size = Size(barWidth, barHeight.coerceAtLeast(1f)),
            )
        }
    }
}
