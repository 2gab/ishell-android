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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ishell.app.R
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.player.VisualizerDisplay
import com.ishell.player.VizStyle
import kotlin.math.roundToInt

/** Visual pitch (bar + gap) a band is drawn at, used to derive the bar count from the pane's width (docs/design.md §7). */
private val TARGET_BAR_PITCH = 8.dp
private const val MIN_BARS = 8
private const val MAX_BARS = 96

/**
 * Draws the log-band bars published by [VisualizerDisplay] in the current
 * [style] (docs/design.md §7), ~30fps, and reports this pane's own width to
 * [VisualizerDisplay.setRequestedBarCount] so the pipeline aggregates into
 * however many bands actually fit here (band count follows the pane, not a
 * fixed constant).
 *
 * Deliberately uses [collectAsStateWithLifecycle] rather than plain
 * `collectAsState`: that's what actually drops [VisualizerDisplay]'s
 * subscriber count to zero when the screen turns off (Activity `STOPPED`),
 * which is what [com.ishell.player.VisualizerPipeline] relies on to stop
 * running the FFT with nobody watching — a plain `collectAsState` would
 * keep collecting regardless of lifecycle state and never let that happen.
 */
@Composable
fun VisualizerCanvas(style: VizStyle = VizStyle.Bars, modifier: Modifier = Modifier) {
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

    // Only "blocks" draws text, but a Typeface load is cheap and avoids a conditional
    // remember -- see BlockGlyphs's KDoc for why this exact font, not a generic monospace.
    val blocksTypeface = rememberBlocksTypeface()

    // Review item #5: a glyph's font metrics (ascent/descent) can overshoot the nominal
    // textSize box slightly -- clipToBounds() guarantees nothing (any style, not just
    // blocks) ever visibly escapes the pane regardless.
    Canvas(modifier = modifier.onSizeChanged { widthPx = it.width }.clipToBounds()) {
        if (bars.isEmpty()) return@Canvas
        when (style) {
            VizStyle.Bars -> drawBarsStyle(bars, tokens)
            VizStyle.Blocks -> drawBlocksStyle(bars, tokens, blocksTypeface)
            VizStyle.Mirror -> drawMirrorStyle(bars, tokens)
            VizStyle.Wave -> drawWaveStyle(bars, tokens)
        }
    }
}

@Composable
private fun rememberBlocksTypeface(): android.graphics.Typeface {
    val context = LocalContext.current
    return remember { ResourcesCompat.getFont(context, R.font.jetbrains_mono_regular)!! }
}
