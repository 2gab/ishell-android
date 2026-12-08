// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max

/**
 * Aggregates linear FFT bin magnitudes into log-spaced frequency bands,
 * `cava`-style (docs/design.md §7): `30 Hz – 16 kHz`, band count driven by
 * the pane's width (see `VisualizerDisplay.requestedBarCount`), not fixed.
 */
object LogBands {

    /** [bandCount] + 1 log-spaced edges in Hz, from [minHz] to [maxHz]. */
    fun edgesHz(bandCount: Int, minHz: Float = 30f, maxHz: Float = 16_000f): FloatArray {
        require(bandCount > 0) { "bandCount must be positive" }
        val logMin = ln(minHz)
        val logMax = ln(maxHz)
        return FloatArray(bandCount + 1) { i -> exp(logMin + (logMax - logMin) * i / bandCount) }
    }

    /**
     * Aggregates [magnitudes] (FFT bin magnitudes, index `0` until
     * `fftSize / 2`, from a transform of size [fftSize] over
     * [sampleRateHz]-rate audio) into [bandCount] log-spaced bands.
     *
     * At the high end, several bins can fall inside one band — they're
     * reduced to their peak. At the low end, the reverse is common (log
     * band spacing is narrower than the linear bin spacing there): rather
     * than several consecutive bands repeating the same single bin's value
     * flat, a band narrower than one bin is linearly interpolated between
     * its two neighboring bins.
     */
    fun aggregate(
        magnitudes: FloatArray,
        bandCount: Int,
        sampleRateHz: Int,
        fftSize: Int,
        minHz: Float = 30f,
        maxHz: Float = 16_000f,
    ): FloatArray {
        require(bandCount > 0) { "bandCount must be positive" }
        if (magnitudes.isEmpty() || sampleRateHz <= 0) return FloatArray(bandCount)

        val edges = edgesHz(bandCount, minHz, maxHz)
        val hzPerBin = sampleRateHz.toFloat() / fftSize
        val maxBinIndex = magnitudes.size - 1

        fun interpolatedMagnitudeAt(fractionalBin: Float): Float {
            val clamped = fractionalBin.coerceIn(0f, maxBinIndex.toFloat())
            val lo = floor(clamped).toInt()
            val hi = ceil(clamped).toInt().coerceAtMost(maxBinIndex)
            val t = clamped - lo
            return magnitudes[lo] * (1 - t) + magnitudes[hi] * t
        }

        return FloatArray(bandCount) { band ->
            val loBin = edges[band] / hzPerBin
            val hiBin = edges[band + 1] / hzPerBin
            // Bins are assigned to exactly one band each, by whether a bin's own (integer)
            // index falls in this band's half-open [loBin, hiBin) range -- ceil()/ceil()-1
            // on both ends, consistently, so neighboring bands partition the bin axis
            // without double-counting a shared boundary bin (floor/ceil expanding outward
            // on both sides, the previous approach, let adjacent bands both claim it).
            val fromBin = ceil(loBin).toInt()
            val toBinExclusive = ceil(hiBin).toInt()
            if (toBinExclusive - fromBin < 1) {
                interpolatedMagnitudeAt((loBin + hiBin) / 2f)
            } else {
                val from = fromBin.coerceIn(0, maxBinIndex)
                val to = (toBinExclusive - 1).coerceIn(from, maxBinIndex)
                var peak = 0f
                for (i in from..to) peak = max(peak, magnitudes[i])
                peak
            }
        }
    }
}
