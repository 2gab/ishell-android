// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DT = 1f / 30f // one frame at ~30fps

class AutoGainTest {

    @Test
    fun `envelope converges to a stable level under constant-amplitude input`() {
        val autoGain = AutoGain(attackSeconds = 0.05f, releaseSeconds = 1.5f, noiseFloor = 0.01f)
        val frame = floatArrayOf(0.5f, 0.3f, 0.1f)

        repeat(300) { autoGain.apply(frame, DT) } // 10 simulated seconds, well past the 0.05s attack

        assertEquals(0.5f, autoGain.envelope, 0.01f)
        val normalized = autoGain.apply(frame, DT)
        assertEquals(1f, normalized[0], 0.02f) // the loudest bin normalizes to (near) the 1f ceiling
    }

    @Test
    fun `envelope decays gradually, not instantly, into silence`() {
        val autoGain = AutoGain(attackSeconds = 0.05f, releaseSeconds = 1.5f, noiseFloor = 0.01f)
        repeat(300) { autoGain.apply(floatArrayOf(0.5f), DT) }
        val envelopeAtSilenceStart = autoGain.envelope

        autoGain.apply(floatArrayOf(0f), DT)
        val envelopeOneFrameIntoSilence = autoGain.envelope

        // One frame in: it has dropped, but gradually -- nowhere near the floor yet.
        assertTrue(envelopeOneFrameIntoSilence < envelopeAtSilenceStart)
        assertTrue(envelopeOneFrameIntoSilence > envelopeAtSilenceStart * 0.9f)

        repeat(300) { autoGain.apply(floatArrayOf(0f), DT) } // 10 more seconds of silence
        assertEquals(0.01f, autoGain.envelope, 1e-4f) // settles at the noise floor, never below it
    }

    @Test
    fun `never amplifies silence above the noise floor`() {
        val autoGain = AutoGain(noiseFloor = 0.02f)
        val normalized = autoGain.apply(floatArrayOf(0f, 0f, 0f), DT)
        normalized.forEach { assertEquals(0f, it, 1e-6f) }
    }
}
