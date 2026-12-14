// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/** Pane corner-action glyphs (`↗` open mode, `⤢` zoom, `↙` collapse back out of a zoom, `✕` close a [com.ishell.app.ui.components.RofiPicker]; `⇄` shuffle and `↻` repeat in the player's `mode` pane), drawn on a [Canvas] rather than as text since none of these codepoints are guaranteed to exist in JetBrains Mono — a missing glyph falls back to a color emoji font that ignores the surrounding text color (docs/design.md item 7 of the 2a visual review: `⏸` used to render orange this exact way). */
enum class PaneActionGlyph { OpenMode, Zoom, Collapse, Close, Shuffle, Repeat }

@Composable
fun PaneActionGlyphIcon(
    glyph: PaneActionGlyph,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.14f
        val cap = StrokeCap.Round
        when (glyph) {
            PaneActionGlyph.OpenMode -> {
                val pad = size.width * 0.12f
                val tipX = size.width - pad
                val tipY = pad
                val tailX = pad
                val tailY = size.height - pad
                val headLength = size.width * 0.38f
                drawLine(color, Offset(tailX, tailY), Offset(tipX, tipY), strokeWidth, cap)
                drawLine(color, Offset(tipX, tipY), Offset(tipX - headLength, tipY), strokeWidth, cap)
                drawLine(color, Offset(tipX, tipY), Offset(tipX, tipY + headLength), strokeWidth, cap)
            }
            PaneActionGlyph.Zoom -> {
                val arm = size.minDimension * 0.3f
                // Top-left corner bracket.
                drawLine(color, Offset(0f, arm), Offset(0f, 0f), strokeWidth, cap)
                drawLine(color, Offset(0f, 0f), Offset(arm, 0f), strokeWidth, cap)
                // Bottom-right corner bracket.
                drawLine(color, Offset(size.width, size.height - arm), Offset(size.width, size.height), strokeWidth, cap)
                drawLine(color, Offset(size.width, size.height), Offset(size.width - arm, size.height), strokeWidth, cap)
            }
            PaneActionGlyph.Collapse -> {
                // Mirror image of OpenMode's arrow: tail at top-right, tip (with arrowhead) at bottom-left.
                val pad = size.width * 0.12f
                val tipX = pad
                val tipY = size.height - pad
                val tailX = size.width - pad
                val tailY = pad
                val headLength = size.width * 0.38f
                drawLine(color, Offset(tailX, tailY), Offset(tipX, tipY), strokeWidth, cap)
                drawLine(color, Offset(tipX, tipY), Offset(tipX + headLength, tipY), strokeWidth, cap)
                drawLine(color, Offset(tipX, tipY), Offset(tipX, tipY - headLength), strokeWidth, cap)
            }
            PaneActionGlyph.Shuffle -> {
                // ⇄: an arrow to the right on top, one to the left below.
                val head = size.width * 0.28f
                val top = size.height * 0.3f
                val bottom = size.height * 0.7f
                drawLine(color, Offset(0f, top), Offset(size.width, top), strokeWidth, cap)
                drawLine(color, Offset(size.width, top), Offset(size.width - head, top - head * 0.8f), strokeWidth, cap)
                drawLine(color, Offset(size.width, bottom), Offset(0f, bottom), strokeWidth, cap)
                drawLine(color, Offset(0f, bottom), Offset(head, bottom + head * 0.8f), strokeWidth, cap)
            }
            PaneActionGlyph.Repeat -> {
                // ↻: an open circle drawn clockwise from the upper right, its arrowhead at the
                // end (upper left) pointing along the direction of travel.
                val thin = size.minDimension * 0.11f
                val radius = size.minDimension * 0.36f
                val center = Offset(size.width / 2f, size.height / 2f)
                val startDeg = -50f
                val sweepDeg = 280f
                drawArc(
                    color = color,
                    startAngle = startDeg,
                    sweepAngle = sweepDeg,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = thin, cap = cap),
                )
                val end = Math.toRadians((startDeg + sweepDeg).toDouble())
                val tip = Offset(center.x + radius * cos(end).toFloat(), center.y + radius * sin(end).toFloat())
                // Clockwise on screen (y down) moves along (-sin, cos); the head's two strokes point back from the tip.
                val head = size.minDimension * 0.32f
                for (spread in listOf(-0.6, 0.6)) {
                    val back = end + Math.PI / 2 + Math.PI + spread
                    drawLine(color, tip, Offset(tip.x + head * cos(back).toFloat(), tip.y + head * sin(back).toFloat()), thin, cap)
                }
            }
            PaneActionGlyph.Close -> {
                val pad = size.width * 0.16f
                drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), strokeWidth, cap)
                drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), strokeWidth, cap)
            }
        }
    }
}
