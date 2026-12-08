// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import kotlin.math.exp

/**
 * Peak-normalizes a stream of frame magnitudes into `0f..1f` with a fast
 * attack and a slow release (docs/design.md §7's "auto gain"): the envelope
 * jumps toward a louder peak quickly, but only drifts toward a quieter one
 * gradually, over [releaseSeconds] — so gain doesn't visibly pump on every
 * beat. [noiseFloor] is where the envelope bottoms out, so near-silence
 * isn't amplified into visible bars.
 *
 * Not thread-safe; confine calls to a single thread/coroutine (same
 * constraint as [VisualizerEngine]).
 */
class AutoGain(
    private val attackSeconds: Float = 0.05f,
    private val releaseSeconds: Float = 1.5f,
    private val noiseFloor: Float = 0.01f,
) {
    var envelope: Float = noiseFloor
        private set

    /** Updates the envelope from this frame's peak magnitude and returns [magnitudes] normalized by it. */
    fun apply(magnitudes: FloatArray, dtSeconds: Float): FloatArray {
        val framePeak = magnitudes.maxOrNull() ?: 0f
        val timeConstant = if (framePeak > envelope) attackSeconds else releaseSeconds
        val alpha = 1f - exp(-dtSeconds / timeConstant)
        envelope = (envelope + (framePeak - envelope) * alpha).coerceAtLeast(noiseFloor)

        val gain = 1f / envelope
        return FloatArray(magnitudes.size) { i -> (magnitudes[i] * gain).coerceIn(0f, 1f) }
    }
}
