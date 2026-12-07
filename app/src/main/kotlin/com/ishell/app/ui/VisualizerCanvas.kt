// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.player.VisualizerDisplay
import kotlin.math.roundToInt

/** Visual pitch (bar + gap) a band is drawn at, used to derive the bar count from the pane's width (docs/design.md §7). */
private val TARGET_BAR_PITCH = 8.dp
private const val MIN_BARS = 8
private const val MAX_BARS = 96

/**
 * Draws the log-band bars published by [VisualizerDisplay], ~30fps, and
 * reports this pane's own width to [VisualizerDisplay.setRequestedBarCount]
 * so the pipeline aggregates into however many bands actually fit here
 * (docs/design.md §7 — band count follows the pane, not a fixed constant).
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
    val density = LocalDensity.current
    var widthPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(widthPx) {
        if (widthPx <= 0) return@LaunchedEffect
        val pitchPx = with(density) { TARGET_BAR_PITCH.toPx() }
        val desired = (widthPx / pitchPx).roundToInt().coerceIn(MIN_BARS, MAX_BARS)
        VisualizerDisplay.setRequestedBarCount(desired)
    }

    Canvas(modifier = modifier.onSizeChanged { widthPx = it.width }) {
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
