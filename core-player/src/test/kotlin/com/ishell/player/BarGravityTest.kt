// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DT = 1f / 30f

class BarGravityTest {

    @Test
    fun `a bar rises to a louder target immediately`() {
        val gravity = BarGravity(barCount = 1)
        val displayed = gravity.update(floatArrayOf(1f), DT)
        assertEquals(1f, displayed[0], 1e-6f)
    }

    @Test
    fun `a bar falls toward a quieter target, accelerating as it drops`() {
        val gravity = BarGravity(barCount = 1, fallAcceleration = 3.5f)
        gravity.update(floatArrayOf(1f), DT) // rise to the peak first

        val heights = mutableListOf(1f)
        repeat(10) { heights.add(gravity.update(floatArrayOf(0f), DT)[0]) }

        // Monotonically falling...
        for (i in 1 until heights.size) {
            assertTrue("step $i should be <= step ${i - 1}", heights[i] <= heights[i - 1])
        }

        // ...and accelerating: the per-step drop grows while still falling (before it
        // clamps at the 0f floor).
        val deltas = (1 until heights.size).map { heights[it - 1] - heights[it] }
        val stillFalling = deltas.indexOfFirst { it <= 1e-6f }.let { if (it == -1) deltas.size else it }
        assertTrue("need at least 3 non-clamped falling steps to see acceleration", stillFalling >= 3)
        for (i in 2 until stillFalling) {
            assertTrue("delta at step $i should exceed the previous one", deltas[i] > deltas[i - 1])
        }
    }

    @Test
    fun `falling never overshoots below the target`() {
        val gravity = BarGravity(barCount = 1, fallAcceleration = 50f) // aggressive, to try to overshoot
        gravity.update(floatArrayOf(1f), DT)
        val displayed = gravity.update(floatArrayOf(0.3f), DT)
        assertTrue(displayed[0] >= 0.3f)
    }
}
