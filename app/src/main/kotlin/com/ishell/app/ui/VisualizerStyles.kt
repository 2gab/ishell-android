// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.ishell.app.ui.theme.IshellTokens
import com.ishell.player.VizStyle
import kotlin.math.roundToInt
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** The four `cava`-style render styles for one frame of [bars] (docs/design.md §7, §6.2/§6.9). */

/**
 * One frame of [bars] in [style]; [VizStyle.Off] draws nothing (its pane
 * shows a `viz off` label instead, see `VisualizerCanvas`).
 */
fun DrawScope.drawVizStyle(style: VizStyle, bars: FloatArray, tokens: IshellTokens, blocksTypeface: Typeface) {
    if (bars.isEmpty()) return
    when (style) {
        VizStyle.Bars -> drawBarsStyle(bars, tokens)
        VizStyle.Blocks -> drawBlocksStyle(bars, tokens, blocksTypeface)
        VizStyle.Mirror -> drawMirrorStyle(bars, tokens)
        VizStyle.Wave -> drawWaveStyle(bars, tokens)
        VizStyle.Off -> Unit
    }
}

/**
 * A fixed, plausible-looking spectrum (a hill: quiet edges, loud low-mids):
 * what a pane draws when the system's "remove animations" is on, and what
 * the `viz` picker's thumbnails show. Deterministic, no audio involved.
 */
fun staticSpectrum(count: Int): FloatArray = FloatArray(count) { i ->
    val x = if (count > 1) i / (count - 1f) else 0f
    (0.15f + 0.75f * sin(PI.toFloat() * x.pow(0.8f)) + 0.08f * sin(i * 1.7f)).coerceIn(0.06f, 1f)
}

/** `deep -> accent -> accent2`, the same gradient docs/design.md §6.1 describes for the now-playing level bar. */
private fun levelColor(magnitude: Float, tokens: IshellTokens): Color = when {
    magnitude > 0.66f -> tokens.accent2
    magnitude > 0.33f -> tokens.accent
    else -> tokens.deep
}

private inline fun DrawScope.forEachBar(count: Int, action: (index: Int, left: Float, width: Float) -> Unit) {
    val gap = size.width * 0.005f
    val barWidth = (size.width - gap * (count - 1)) / count
    for (i in 0 until count) action(i, i * (barWidth + gap), barWidth)
}

fun DrawScope.drawBarsStyle(bars: FloatArray, tokens: IshellTokens) {
    forEachBar(bars.size) { i, left, width ->
        val magnitude = bars[i].coerceIn(0f, 1f)
        val barHeight = size.height * magnitude
        drawRect(
            color = levelColor(magnitude, tokens),
            topLeft = Offset(left, size.height - barHeight),
            size = Size(width, barHeight.coerceAtLeast(1f)),
        )
    }
}

/** Each bar extends symmetrically up and down from the vertical center, mirror-style (02b-viz.png). */
fun DrawScope.drawMirrorStyle(bars: FloatArray, tokens: IshellTokens) {
    val centerY = size.height / 2f
    forEachBar(bars.size) { i, left, width ->
        val magnitude = bars[i].coerceIn(0f, 1f)
        val halfHeight = (centerY * magnitude).coerceAtLeast(0.5f)
        drawRect(
            color = levelColor(magnitude, tokens),
            topLeft = Offset(left, centerY - halfHeight),
            size = Size(width, halfHeight * 2f),
        )
    }
}

/** A single continuous stroke tracing each bar's peak, instead of discrete filled bars. */
fun DrawScope.drawWaveStyle(bars: FloatArray, tokens: IshellTokens) {
    if (bars.isEmpty()) return
    val gap = size.width * 0.005f
    val barWidth = (size.width - gap * (bars.size - 1)) / bars.size

    val path = Path()
    bars.forEachIndexed { i, raw ->
        val magnitude = raw.coerceIn(0f, 1f)
        val x = i * (barWidth + gap) + barWidth / 2f
        val y = size.height * (1f - magnitude)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color = tokens.accent, style = Stroke(width = (size.height * 0.02f).coerceAtLeast(2f)))
}

private const val BLOCK_CHARS = "▁▂▃▄▅▆▇█"

/** Below this magnitude, a bar draws nothing at all (review item #5 — even the shortest glyph, `▁`, read as a floor that was too high in silence). */
private const val BLOCKS_SILENCE_THRESHOLD = 0.03f

/**
 * Bars drawn as Unicode block characters (`▁▂▃▄▅▆▇█`), like `cava` in a
 * terminal (docs/design.md §6.2, §6.9) — [typeface] must be the actual
 * packaged JetBrains Mono font, not a generic system monospace: Canvas text
 * rendering still falls back to a substitute font for a codepoint missing
 * from the given [Typeface], same as Compose's own text layout (see
 * `Glyphs.kt`'s KDoc) — JetBrains Mono's `cmap` was confirmed (offline, not
 * at runtime) to cover all eight block-element codepoints, so this never
 * actually hits that fallback path.
 */
fun DrawScope.drawBlocksStyle(bars: FloatArray, tokens: IshellTokens, typeface: Typeface) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textAlign = Paint.Align.CENTER
        textSize = size.height
    }
    val baselineY = size.height - paint.descent()

    // A block glyph this tall (textSize == the full pane height, so a "█" reaches from
    // top to bottom) is far WIDER than one bar's slot too -- textSize scales a glyph's
    // width right along with its height. textScaleX compresses width independently,
    // without affecting the height the chosen glyph already encodes the magnitude as.
    val gap = size.width * 0.005f
    val barWidth = (size.width - gap * (bars.size - 1).coerceAtLeast(0)) / bars.size
    val naturalWidth = paint.measureText(BLOCK_CHARS.last().toString()).takeIf { it > 0f } ?: barWidth
    paint.textScaleX = (barWidth / naturalWidth).coerceAtMost(1f)

    forEachBar(bars.size) { i, left, width ->
        val magnitude = bars[i].coerceIn(0f, 1f)
        if (magnitude < BLOCKS_SILENCE_THRESHOLD) return@forEachBar
        val levelIndex = (magnitude * (BLOCK_CHARS.length - 1)).roundToInt().coerceIn(0, BLOCK_CHARS.length - 1)
        paint.color = levelColor(magnitude, tokens).toArgb()
        drawContext.canvas.nativeCanvas.drawText(
            BLOCK_CHARS[levelIndex].toString(),
            left + width / 2f,
            baselineY,
            paint,
        )
    }
}
