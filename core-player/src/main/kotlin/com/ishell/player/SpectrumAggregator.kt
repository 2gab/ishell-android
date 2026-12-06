// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * Groups FFT magnitude bins into a fixed number of bars on a dB scale,
 * normalized to `0f..1f` for drawing.
 */
object SpectrumAggregator {

    /** dB floor mapped to `0f`; `0 dB` (or louder) maps to `1f`. */
    private const val MIN_DB = -60f

    /**
     * Splits [magnitudes] into [barCount] contiguous, equal-width groups
     * (one group can be empty only if there are fewer magnitude bins than
     * bars, in which case trailing bars are zero), converts each group's
     * peak magnitude to dB, and normalizes to `0f..1f` against [MIN_DB].
     */
    fun toBars(magnitudes: FloatArray, barCount: Int): FloatArray {
        require(barCount > 0) { "barCount must be positive" }
        val bars = FloatArray(barCount)
        if (magnitudes.isEmpty()) return bars

        val binsPerBar = magnitudes.size.toDouble() / barCount
        for (bar in 0 until barCount) {
            val from = (bar * binsPerBar).toInt()
            val to = max(from + 1, ((bar + 1) * binsPerBar).toInt()).coerceAtMost(magnitudes.size)
            if (from >= magnitudes.size) {
                bars[bar] = 0f
                continue
            }
            var peak = 0f
            for (i in from until to) peak = max(peak, magnitudes[i])
            bars[bar] = magnitudeToUnit(peak)
        }
        return bars
    }

    private fun magnitudeToUnit(magnitude: Float): Float {
        if (magnitude <= 0f) return 0f
        val db = 20f * log10(magnitude)
        val clamped = db.coerceIn(MIN_DB, 0f)
        return min(1f, (clamped - MIN_DB) / -MIN_DB)
    }
}
