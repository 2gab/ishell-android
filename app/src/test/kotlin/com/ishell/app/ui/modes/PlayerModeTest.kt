// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [steppedVolumeIndex] is the one bit of volume-[Stepper] logic that isn't
 * already covered elsewhere: one tap moves the real `STREAM_MUSIC` index by
 * exactly one step, clamped to the device's own range (docs/design.md §6.2
 * 4d-fix) — never a percent jump that could round to 0 or 2 steps depending
 * on `getStreamMaxVolume`. The index-to-percent mapping itself, and its
 * round-trip, are `VolumeTest`'s job; the `:vol` echo is `CommandRouterTest`'s
 * (`vol dispatches the percent and echoes it`). The stepper and the cover's
 * vertical-drag gesture both call the same `onVolumeChange` callback
 * (`PlayerMode`'s own parameter, threaded into `PlayerDetails` and
 * `CoverPane` alike), so it's the one state both update.
 */
class PlayerModeTest {

    @Test
    fun `one tap of plus steps up by one index`() {
        assertEquals(12, steppedVolumeIndex(currentIndex = 11, maxIndex = 15, delta = 1))
    }

    @Test
    fun `one tap of minus steps down by one index`() {
        assertEquals(10, steppedVolumeIndex(currentIndex = 11, maxIndex = 15, delta = -1))
    }

    @Test
    fun `stepping up clamps at maxIndex instead of overshooting`() {
        assertEquals(15, steppedVolumeIndex(currentIndex = 15, maxIndex = 15, delta = 1))
    }

    @Test
    fun `stepping down clamps at 0 instead of going negative`() {
        assertEquals(0, steppedVolumeIndex(currentIndex = 0, maxIndex = 15, delta = -1))
    }
}

class TrackRowTest {

    @Test
    fun `track row appends the play count as in 02b-player-volume`() {
        assertEquals("1 / 14 · plays 14", trackRow(1, 14, 14))
        assertEquals("3 · plays 0", trackRow(3, null, 0))
        assertEquals("plays 2", trackRow(null, null, 2))
    }

    @Test
    fun `without a known count the row is unchanged`() {
        assertEquals("1 / 14", trackRow(1, 14))
        assertEquals("—", trackRow(null, 14))
    }
}
