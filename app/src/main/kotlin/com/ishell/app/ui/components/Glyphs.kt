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

/**
 * Playback state glyphs (▶/⏸/■), drawn on a [Canvas] instead of as text.
 *
 * None of these codepoints are guaranteed to exist in JetBrains Mono, and
 * when a glyph is missing from the active [androidx.compose.ui.text.font.FontFamily],
 * Android's font-fallback chain picks the next font that *does* have it —
 * usually a color emoji font, which ignores the surrounding text color
 * entirely (docs/design.md item 7 of the 2a visual review: `⏸` was rendering
 * orange). Drawing the shape ourselves sidesteps font coverage altogether.
 */
enum class PlaybackGlyph {
    Playing,
    Paused,

    /** No track loaded — distinct from [Paused], which implies a track exists but isn't advancing. */
    Stopped,
}

@Composable
fun PlaybackGlyphIcon(
    glyph: PlaybackGlyph,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        when (glyph) {
            PlaybackGlyph.Playing -> {
                val path = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, size.height / 2f)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(path, color)
            }
            PlaybackGlyph.Paused -> {
                val barWidth = size.width * 0.34f
                drawRect(color, topLeft = Offset.Zero, size = Size(barWidth, size.height))
                drawRect(color, topLeft = Offset(size.width - barWidth, 0f), size = Size(barWidth, size.height))
            }
            PlaybackGlyph.Stopped -> drawRect(color, size = size)
        }
    }
}

/** Pane corner-action glyphs (`↗` open mode, `⤢` zoom, `↙` collapse back out of a zoom), same font-fallback problem as [PlaybackGlyph]. */
enum class PaneActionGlyph { OpenMode, Zoom, Collapse }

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
        }
    }
}

/** The `▶` current-track marker in `up next` (docs/design.md §6.1) — same shape as [PlaybackGlyph.Playing]. */
@Composable
fun CurrentTrackMarker(color: Color, modifier: Modifier = Modifier) {
    PlaybackGlyphIcon(glyph = PlaybackGlyph.Playing, color = color, modifier = modifier)
}
