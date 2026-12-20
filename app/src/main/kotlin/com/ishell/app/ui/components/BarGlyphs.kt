// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * The icons of the tab bar, the modeline and the player's buttons, drawn for
 * the same reason as [PaneActionGlyph]: JetBrains Mono has none of them, and
 * the fallback would be a color emoji.
 */
enum class BarGlyph { Lock, Speaker, Battery, Branch, Scan, Play, Pause, Previous, Next }

/** [glyph] on a 24×24 grid scaled to the smaller side of [modifier]'s size, centered. */
@Composable
fun BarGlyphIcon(glyph: BarGlyph, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / GRID
        val origin = Offset((size.width - GRID * unit) / 2f, (size.height - GRID * unit) / 2f)
        draw(glyph, color, unit, origin)
    }
}

private const val GRID = 24f

private fun DrawScope.draw(glyph: BarGlyph, color: Color, unit: Float, origin: Offset) {
    fun at(x: Float, y: Float) = Offset(origin.x + x * unit, origin.y + y * unit)
    val stroke = Stroke(width = 2.4f * unit, cap = StrokeCap.Square, join = StrokeJoin.Miter)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, at(x1, y1), at(x2, y2), stroke.width, StrokeCap.Square)
    fun shape(vararg points: Pair<Float, Float>) = Path().apply {
        points.forEachIndexed { index, (x, y) ->
            val p = at(x, y)
            if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }
    fun arc(left: Float, top: Float, side: Float, start: Float, sweep: Float) =
        drawArc(color, start, sweep, useCenter = false, topLeft = at(left, top), size = Size(side * unit, side * unit), style = stroke)

    when (glyph) {
        BarGlyph.Lock -> {
            drawRect(color, at(4f, 11f), Size(16f * unit, 10f * unit), style = stroke)
            line(8f, 11f, 8f, 7f)
            line(16f, 11f, 16f, 7f)
            arc(8f, 3f, 8f, 180f, 180f)
        }
        BarGlyph.Speaker -> {
            drawPath(shape(3f to 9f, 7f to 9f, 12f to 5f, 12f to 19f, 7f to 15f, 3f to 15f), color, style = stroke)
            arc(11f, 8f, 8f, -50f, 100f)
        }
        BarGlyph.Battery -> drawRect(color, at(8f, 3f), Size(8f * unit, 18f * unit))
        BarGlyph.Branch -> {
            // ⎇, the "alternative" key sign: one line steps down, the other goes on.
            line(2f, 18f, 8f, 18f)
            line(8f, 18f, 14f, 7f)
            line(14f, 7f, 22f, 7f)
            line(15f, 18f, 22f, 18f)
        }
        BarGlyph.Scan -> {
            arc(4f, 4f, 16f, -30f, 280f)
            drawPath(shape(20f to 4f, 20f to 11f, 13f to 10f), color)
        }
        BarGlyph.Play -> drawPath(shape(7f to 4f, 19f to 12f, 7f to 20f), color, style = stroke)
        BarGlyph.Pause -> {
            line(8f, 5f, 8f, 19f)
            line(16f, 5f, 16f, 19f)
        }
        BarGlyph.Previous -> {
            line(4f, 4f, 4f, 20f)
            drawPath(shape(20f to 4f, 8f to 12f, 20f to 20f), color, style = stroke)
        }
        BarGlyph.Next -> {
            line(20f, 4f, 20f, 20f)
            drawPath(shape(4f to 4f, 16f to 12f, 4f to 20f), color, style = stroke)
        }
    }
}
