// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class StepperTest {

    @Test
    fun `each held repeat is a bit faster than the last`() {
        val second = nextStepperRepeatDelayMs(STEPPER_INITIAL_REPEAT_DELAY_MS)
        val third = nextStepperRepeatDelayMs(second)

        assertEquals(true, second < STEPPER_INITIAL_REPEAT_DELAY_MS)
        assertEquals(true, third < second)
    }

    @Test
    fun `acceleration floors at the minimum repeat delay instead of going negative or zero`() {
        var delay = STEPPER_INITIAL_REPEAT_DELAY_MS
        repeat(100) { delay = nextStepperRepeatDelayMs(delay) }

        assertEquals(STEPPER_MIN_REPEAT_DELAY_MS, delay)
    }
}
