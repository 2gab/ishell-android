// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ishell.app.R
import com.ishell.app.ui.theme.IshellFontFamily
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
 * fixed constant). There is one count for the whole app: with two of these on
 * screen, only one may have [setsBarCount].
 *
 * Two cases never subscribe to [VisualizerDisplay.bars] at all, so the
 * pipeline gets no observer from them and runs no FFT:
 * - [VizStyle.Off]: just `viz off` in `faint` (the capture is also stopped
 *   app-wide by `VisualizerDisplay.setEnabled(false)`, see `IshellApp`);
 * - the system's "remove animations" setting: a static frame of
 *   [staticSpectrum] in the chosen style instead of live bars.
 *
 * Deliberately uses [collectAsStateWithLifecycle] rather than plain
 * `collectAsState`: that's what actually drops [VisualizerDisplay]'s
 * subscriber count to zero when the screen turns off (Activity `STOPPED`),
 * which is what [com.ishell.player.VisualizerPipeline] relies on to stop
 * running the FFT with nobody watching — a plain `collectAsState` would
 * keep collecting regardless of lifecycle state and never let that happen.
 */
@Composable
fun VisualizerCanvas(style: VizStyle, modifier: Modifier = Modifier, setsBarCount: Boolean = true) {
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    when {
        style == VizStyle.Off -> VizOffLabel(modifier)
        !animationsEnabled -> StaticVisualizer(style, modifier)
        else -> LiveVisualizer(style, modifier, setsBarCount)
    }
}

@Composable
private fun LiveVisualizer(style: VizStyle, modifier: Modifier, setsBarCount: Boolean) {
    val bars by VisualizerDisplay.bars.collectAsStateWithLifecycle()
    val tokens = IshellTheme.tokens
    val density = LocalDensity.current
    var widthPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(widthPx, setsBarCount) {
        if (widthPx <= 0 || !setsBarCount) return@LaunchedEffect
        val pitchPx = with(density) { TARGET_BAR_PITCH.toPx() }
        val desired = (widthPx / pitchPx).roundToInt().coerceIn(MIN_BARS, MAX_BARS)
        VisualizerDisplay.setRequestedBarCount(desired)
    }

    // Only "blocks" draws text, but a Typeface load is cheap and avoids a conditional
    // remember -- see drawBlocksStyle's KDoc for why this exact font, not a generic monospace.
    val blocksTypeface = rememberBlocksTypeface()

    // Review item #5: a glyph's font metrics (ascent/descent) can overshoot the nominal
    // textSize box slightly -- clipToBounds() guarantees nothing (any style, not just
    // blocks) ever visibly escapes the pane regardless.
    Canvas(modifier = modifier.onSizeChanged { widthPx = it.width }.clipToBounds()) {
        drawVizStyle(style, bars, tokens, blocksTypeface)
    }
}

/** One still frame — also the `viz` picker's thumbnail (see `ConfigMode`). */
@Composable
fun StaticVisualizer(style: VizStyle, modifier: Modifier = Modifier, barCount: Int? = null) {
    val tokens = IshellTheme.tokens
    val blocksTypeface = rememberBlocksTypeface()
    val pitchPx = with(LocalDensity.current) { TARGET_BAR_PITCH.toPx() }
    Canvas(modifier = modifier.clipToBounds()) {
        val count = barCount ?: (size.width / pitchPx).roundToInt().coerceIn(MIN_BARS, MAX_BARS)
        drawVizStyle(style, staticSpectrum(count), tokens, blocksTypeface)
    }
}

@Composable
private fun VizOffLabel(modifier: Modifier) {
    val tokens = IshellTheme.tokens
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        BasicText(
            text = "viz off",
            style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp()),
        )
    }
}

@Composable
private fun rememberBlocksTypeface(): android.graphics.Typeface {
    val context = LocalContext.current
    return remember { ResourcesCompat.getFont(context, R.font.jetbrains_mono_regular)!! }
}
