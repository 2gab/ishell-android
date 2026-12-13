// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [steppedVolumePercent] is the one bit of volume-[Stepper] logic that isn't
 * already covered by `CommandRouterTest`'s `:vol` tests: the step size and
 * clamping. The stepper and the cover's vertical-drag gesture both call the
 * same `onVolumeChange` callback (`PlayerMode`'s own parameter, threaded
 * into `PlayerDetails` and `CoverPane` alike) which `IshellApp` wires to
 * `CommandRouter.setVolume` — so the one state they update, and the `:vol`
 * echo it produces, is already exercised by `CommandRouterTest`.
 */
class PlayerModeTest {

    @Test
    fun `one tap of plus steps up by the volume step size`() {
        assertEquals(77, steppedVolumePercent(72, VOLUME_STEP_PERCENT))
    }

    @Test
    fun `one tap of minus steps down by the volume step size`() {
        assertEquals(67, steppedVolumePercent(72, -VOLUME_STEP_PERCENT))
    }

    @Test
    fun `stepping up clamps at 100 instead of overshooting`() {
        assertEquals(100, steppedVolumePercent(98, VOLUME_STEP_PERCENT))
    }

    @Test
    fun `stepping down clamps at 0 instead of going negative`() {
        assertEquals(0, steppedVolumePercent(3, -VOLUME_STEP_PERCENT))
    }

    @Test
    fun `already at the limit stays at the limit`() {
        assertEquals(100, steppedVolumePercent(100, VOLUME_STEP_PERCENT))
        assertEquals(0, steppedVolumePercent(0, -VOLUME_STEP_PERCENT))
    }
}
