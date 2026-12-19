// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import com.ishell.player.monitor.Waveform
import com.ishell.player.monitor.WaveformWindow
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** A row of `■`: how many are lit and, for a level meter, each one's zone (docs/design.md §6.7). */
object BlockMeter {
    enum class Zone { Ok, Warn, Err }

    const val BUFFER_BLOCKS = 8
    private const val WARN_FROM = 0.60f
    private const val ERR_FROM = 0.85f

    fun lit(fraction: Float, cells: Int): Int = (fraction * cells).roundToInt().coerceIn(0, cells)

    /** The zone of block [index] of [cells]: by where the block *ends*, so `Ok` never goes past 60%. */
    fun zone(index: Int, cells: Int): Zone {
        val end = (index + 1f) / cells
        return when {
            end <= WARN_FROM -> Zone.Ok
            end <= ERR_FROM -> Zone.Warn
            else -> Zone.Err
        }
    }

    /** Blocks of the buffer lit for [aheadMs] out of Media3's [targetMs]; anything loaded at all lights one. */
    fun buffer(aheadMs: Long?, targetMs: Long): Int {
        if (aheadMs == null || aheadMs <= 0 || targetMs <= 0) return 0
        return lit(aheadMs.toFloat() / targetMs, BUFFER_BLOCKS).coerceAtLeast(1)
    }
}

/** What goes on the braille-like grids of dots: [COLUMNS] × [ROWS] dots per character cell. */
object DotGrid {
    const val COLUMNS = 2
    const val ROWS = 4

    /** Cells of a job's little progress bar, and of the cpu sparkline. */
    const val BAR_CELLS = 6

    /**
     * Dots lit on each side of the middle, per column, for the last 30 s
     * spread over [columns]: the highest peak in the column, at least one dot;
     * 0 where nothing was heard yet. Columns are cut at fixed points of the
     * whole stream, not of the window, so a peak stays in its column (and
     * keeps its height) as it moves left.
     */
    fun waveform(waveform: Waveform, columns: Int, halfRows: Int): List<Int> {
        if (columns <= 0 || halfRows <= 0 || waveform.peaks.isEmpty()) return List(columns.coerceAtLeast(0)) { 0 }
        val blocksPerColumn = WaveformWindow.BLOCKS.toDouble() / columns
        val firstBlock = waveform.endBlock - waveform.peaks.size
        val newest = ceil(waveform.endBlock / blocksPerColumn).toLong() - 1
        return List(columns) { index ->
            val column = newest - (columns - 1) + index
            val from = floor(column * blocksPerColumn).toLong()
            val to = floor((column + 1) * blocksPerColumn).toLong().coerceAtLeast(from + 1)
            var peak = -1f
            for (block in from.coerceAtLeast(firstBlock) until to.coerceAtMost(waveform.endBlock)) {
                peak = maxOf(peak, waveform.peaks[(block - firstBlock).toInt()])
            }
            if (peak < 0f) 0 else (peak * halfRows).roundToInt().coerceIn(1, halfRows)
        }
    }

    /** The columns of [heights] with nothing heard yet that get a dot on the waveform's base line: one per cell, so it reads as dotted. */
    fun baseline(heights: List<Int>): List<Int> = heights.indices.filter { heights[it] == 0 && it % COLUMNS == 0 }

    /** The waveform's color step for the [row]th dot from the middle (0 = innermost): 0..3, inside out. */
    fun band(row: Int, halfRows: Int): Int {
        val distance = (row + 0.5f) / halfRows
        return when {
            distance < 0.25f -> 0
            distance < 0.50f -> 1
            distance < 0.70f -> 2
            else -> 3
        }
    }

    /**
     * Dots per column of a sparkline of percentages, newest at the right; 0
     * where there's no sample yet, at least 1 where there is. Full height is
     * the first of [SPARK_CEILINGS] that holds every value shown, not the
     * highest value itself: a steady load isn't drawn as a full one.
     */
    fun sparkline(values: List<Double>, columns: Int): List<Int> {
        val shown = values.takeLast(columns)
        val highest = shown.maxOrNull() ?: 0.0
        val ceiling = SPARK_CEILINGS.firstOrNull { highest <= it } ?: SPARK_CEILINGS.last()
        return List(columns - shown.size) { 0 } + shown.map { (it / ceiling * ROWS).roundToInt().coerceIn(1, ROWS) }
    }

    /** Lit cells of a job's bar; any progress lights one, and only 100% lights them all. */
    fun progress(percent: Int?): Int = when {
        percent == null || percent <= 0 -> 0
        percent >= 100 -> BAR_CELLS
        else -> (percent * BAR_CELLS / 100f).roundToInt().coerceIn(1, BAR_CELLS - 1)
    }

    private val SPARK_CEILINGS = listOf(10.0, 25.0, 50.0, 100.0)
}
