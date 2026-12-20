// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.monitor.DotGrid
import com.ishell.app.stats.StatsMath
import com.ishell.app.ui.theme.IshellTheme

/**
 * The grid mode 7 draws its graphs on: character-like cells of 2×4 dots, as
 * braille characters have, but drawn — the font's own braille glyphs are never
 * used. Sizes in dp, measured on the board.
 */
object DotCell {
    val WIDTH: Dp = 8.dp
    val HEIGHT: Dp = 11.dp
    private val DOT = 1.8.dp
    private val LEFT = 1.2.dp
    private val PITCH_X = 3.3.dp
    private val TOP = 1.2.dp
    private val PITCH_Y = 3.dp

    fun DrawScope.dotX(column: Int): Float =
        (WIDTH * (column / DotGrid.COLUMNS) + LEFT + PITCH_X * (column % DotGrid.COLUMNS)).toPx()

    fun DrawScope.dotY(row: Int): Float =
        (HEIGHT * (row / DotGrid.ROWS) + TOP + PITCH_Y * (row % DotGrid.ROWS)).toPx()

    /** One draw call per color, however many dots. [points] is x, y, x, y…; the first [count] floats are used. */
    fun DrawScope.drawDots(points: FloatArray, count: Int, color: Color, paint: Paint) {
        if (count == 0) return
        paint.color = color.toArgb()
        paint.strokeWidth = DOT.toPx()
        paint.strokeCap = Paint.Cap.ROUND
        drawIntoCanvas { it.nativeCanvas.drawPoints(points, 0, count, paint) }
    }
}

/** A one-cell-high graph of the last percentages in [values] ([DotGrid.sparkline]), [cells] wide. */
@Composable
fun DotSparkline(values: List<Double>, cells: Int, color: Color, modifier: Modifier = Modifier) =
    DotSparkline(values, color, modifier.width(DotCell.WIDTH * cells))

/** The same, with as many cells as fit in the width [modifier] gives it; columns with no sample yet get one dot in [emptyColor]. */
@Composable
fun DotSparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier, emptyColor: Color = Color.Transparent) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(modifier.height(DotCell.HEIGHT)) {
        with(DotCell) {
            // Rounded: a width of exactly n cells may come out a fraction of a pixel short.
            val heights = DotGrid.sparkline(values, ((size.width + 1f) / WIDTH.toPx()).toInt() * DotGrid.COLUMNS)
            val points = FloatArray(heights.sum() * 2)
            val empty = FloatArray(heights.count { it == 0 } * 2)
            var n = 0
            var e = 0
            heights.forEachIndexed { column, height ->
                if (height == 0) {
                    empty[e++] = dotX(column)
                    empty[e++] = dotY(DotGrid.ROWS - 1)
                }
                for (row in DotGrid.ROWS - height until DotGrid.ROWS) {
                    points[n++] = dotX(column)
                    points[n++] = dotY(row)
                }
            }
            if (emptyColor != Color.Transparent) drawDots(empty, e, emptyColor, paint)
            drawDots(points, n, color, paint)
        }
    }
}

/**
 * One cell per entry of [heights], spread over the width [modifier] gives it
 * and lit from the bottom up; an entry of 0 shows its lowest dots in [emptyColor].
 */
@Composable
fun DotColumns(heights: List<Int>, color: Color, modifier: Modifier = Modifier, emptyColor: Color = Color.Transparent) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(modifier.height(DotCell.HEIGHT)) {
        if (heights.isEmpty()) return@Canvas
        with(DotCell) {
            val stretch = size.width / (WIDTH.toPx() * heights.size)
            fun draw(cells: List<IndexedValue<Int>>, spanColor: Color) {
                val points = FloatArray(cells.sumOf { it.value } * DotGrid.COLUMNS * 2)
                var n = 0
                for ((index, height) in cells) {
                    for (column in index * DotGrid.COLUMNS until (index + 1) * DotGrid.COLUMNS) {
                        for (row in DotGrid.ROWS - height until DotGrid.ROWS) {
                            points[n++] = dotX(column) * stretch
                            points[n++] = dotY(row)
                        }
                    }
                }
                drawDots(points, n, spanColor, paint)
            }
            val (empty, lit) = heights.withIndex().partition { it.value == 0 }
            if (emptyColor != Color.Transparent) draw(empty.map { IndexedValue(it.index, 1) }, emptyColor)
            draw(lit, color)
        }
    }
}

/** [cells] full cells of dots, the first [lit] in [color] and the others in [offColor]. */
@Composable
fun DotBar(lit: Int, cells: Int, color: Color, offColor: Color, modifier: Modifier = Modifier) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(modifier.width(DotCell.WIDTH * cells).height(DotCell.HEIGHT)) {
        with(DotCell) {
            fun span(from: Int, to: Int, spanColor: Color) {
                val points = FloatArray((to - from).coerceAtLeast(0) * DotGrid.COLUMNS * DotGrid.ROWS * 2)
                var n = 0
                for (column in from * DotGrid.COLUMNS until to * DotGrid.COLUMNS) {
                    for (row in 0 until DotGrid.ROWS) {
                        points[n++] = dotX(column)
                        points[n++] = dotY(row)
                    }
                }
                drawDots(points, n, spanColor, paint)
            }
            span(0, lit, color)
            span(lit, cells, offColor)
        }
    }
}

/** A waiting job's bar: one dot in the middle of each cell. */
@Composable
fun DotLeader(cells: Int, color: Color, modifier: Modifier = Modifier) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(modifier.width(DotCell.WIDTH * cells).height(DotCell.HEIGHT)) {
        val points = FloatArray(cells * 2) { if (it % 2 == 0) (DotCell.WIDTH * (it / 2 + 0.5f)).toPx() else size.height / 2 }
        with(DotCell) { drawDots(points, points.size, color, paint) }
    }
}

/** A row of [cells] `■`, the first [lit] in [color]. */
@Composable
fun BlockRow(lit: Int, cells: Int, color: Color, modifier: Modifier = Modifier) {
    val off = IshellTheme.tokens.surface
    Canvas(modifier.width(BLOCK_PITCH * cells).height(BLOCK_SIZE)) {
        repeat(cells) { index ->
            drawRect(
                if (index < lit) color else off,
                topLeft = Offset(BLOCK_PITCH.toPx() * index, 0f),
                size = Size(BLOCK_SIZE.toPx(), size.height),
            )
        }
    }
}

/** As many `■` as fit in the width [modifier] gives it, lit for [value] out of [max] ([StatsMath.blocks]). */
@Composable
fun BlockMeterBar(value: Int, max: Int, color: Color, modifier: Modifier = Modifier) {
    val off = IshellTheme.tokens.surface
    Canvas(modifier.height(BLOCK_SIZE)) {
        val block = BLOCK_SIZE.toPx()
        if (size.width < block) return@Canvas
        val cells = ((size.width - block) / BLOCK_PITCH.toPx()).toInt() + 1
        // Whatever is left over widens the gaps, so the meter ends exactly at its edge.
        val pitch = if (cells > 1) (size.width - block) / (cells - 1) else 0f
        val lit = StatsMath.blocks(value, max, cells)
        repeat(cells) { index -> drawRect(if (index < lit) color else off, topLeft = Offset(index * pitch, 0f), size = Size(block, block)) }
    }
}

private val BLOCK_PITCH = 6.4.dp
private val BLOCK_SIZE = 5.4.dp
