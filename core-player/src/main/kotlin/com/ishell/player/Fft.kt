// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Minimal iterative radix-2 Cooley-Tukey FFT, pure Kotlin, no dependencies.
 * Operates in place on a pair of same-sized, power-of-two-length arrays.
 */
object Fft {

    /** In-place FFT. [real]/[imag] must share the same power-of-two size. */
    fun transform(real: FloatArray, imag: FloatArray) {
        val n = real.size
        require(n > 0 && (n and (n - 1)) == 0) { "FFT size must be a power of two, was $n" }
        require(imag.size == n) { "real and imag must have the same size" }
        if (n == 1) return

        // Bit-reversal permutation.
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        // Iterative butterfly passes.
        var len = 2
        while (len <= n) {
            val halfLen = len / 2
            val angleStep = (-2.0 * Math.PI / len)
            var start = 0
            while (start < n) {
                for (k in 0 until halfLen) {
                    val angle = angleStep * k
                    val wr = cos(angle).toFloat()
                    val wi = sin(angle).toFloat()
                    val evenIndex = start + k
                    val oddIndex = evenIndex + halfLen
                    val tr = real[oddIndex] * wr - imag[oddIndex] * wi
                    val ti = real[oddIndex] * wi + imag[oddIndex] * wr
                    real[oddIndex] = real[evenIndex] - tr
                    imag[oddIndex] = imag[evenIndex] - ti
                    real[evenIndex] += tr
                    imag[evenIndex] += ti
                }
                start += len
            }
            len = len shl 1
        }
    }

    /**
     * Magnitude of each positive-frequency bin (size `real.size / 2`) after
     * [transform] has been applied to a real-valued input (imag all zero
     * before the call).
     */
    fun magnitudes(real: FloatArray, imag: FloatArray): FloatArray {
        val half = real.size / 2
        return FloatArray(half) { i -> hypot(real[i].toDouble(), imag[i].toDouble()).toFloat() }
    }

    /** A periodic Hann window of the given [size], for reducing spectral leakage. */
    fun hannWindow(size: Int): FloatArray = FloatArray(size) { i ->
        (0.5 - 0.5 * cos(2.0 * Math.PI * i / size)).toFloat()
    }
}
