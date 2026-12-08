// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

/**
 * Per-bar display ballistics, `cava`-style (docs/design.md §7): a bar jumps
 * up to a louder target instantly, but a quieter target is only approached
 * by falling — accelerating as it falls, like something actually dropping,
 * instead of snapping straight down or sliding at a constant speed.
 *
 * Not thread-safe; confine calls to a single thread/coroutine (same
 * constraint as [VisualizerEngine]). Must be recreated if the bar count
 * changes (see `VisualizerDisplay.requestedBarCount`).
 */
class BarGravity(
    private val barCount: Int,
    private val fallAcceleration: Float = 3.5f,
) {
    private val displayed = FloatArray(barCount)
    private val fallVelocity = FloatArray(barCount)

    /** Advances every bar by [dtSeconds] toward [targets] and returns the new displayed values. */
    fun update(targets: FloatArray, dtSeconds: Float): FloatArray {
        for (i in 0 until barCount) {
            val target = targets.getOrElse(i) { 0f }
            if (target >= displayed[i]) {
                displayed[i] = target
                fallVelocity[i] = 0f
            } else {
                fallVelocity[i] += fallAcceleration * dtSeconds
                displayed[i] = (displayed[i] - fallVelocity[i] * dtSeconds).coerceAtLeast(target)
            }
        }
        return displayed.copyOf()
    }
}
