// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap

/** Pane corner-action glyphs (`↗` open mode, `⤢` zoom, `↙` collapse back out of a zoom, `✕` close a [com.ishell.app.ui.components.RofiPicker]), drawn on a [Canvas] rather than as text since none of these codepoints are guaranteed to exist in JetBrains Mono — a missing glyph falls back to a color emoji font that ignores the surrounding text color (docs/design.md item 7 of the 2a visual review: `⏸` used to render orange this exact way). */
enum class PaneActionGlyph { OpenMode, Zoom, Collapse, Close }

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
            PaneActionGlyph.Close -> {
                val pad = size.width * 0.16f
                drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), strokeWidth, cap)
                drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), strokeWidth, cap)
            }
        }
    }
}
