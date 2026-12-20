// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import com.ishell.app.ui.theme.IshellDensity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabBarFitTest {

    private fun fit(width: Float, font: Int = 13, fullscreen: Boolean = true) = TabBarFit.fit(
        widthDp = width, tabs = 8, volumeChars = 4, batteryChars = if (fullscreen) 4 else null, clockChars = if (fullscreen) 5 else null,
    ) { delta -> IshellDensity(fontSp = font).textSp(delta).value }

    @Test
    fun `without the system indicators there is room for the full size on a 360dp phone`() {
        assertEquals(TabBarFit.Fit(TabBarFit.LARGEST, showBattery = true), fit(348f, fullscreen = false))
    }

    @Test
    fun `everything fits at full size on a 360dp phone in fullscreen`() {
        assertEquals(TabBarFit.Fit(TabBarFit.LARGEST, showBattery = true), fit(348f))
    }

    @Test
    fun `a narrower bar gets smaller text before losing the battery`() {
        assertTrue(fit(300f).showBattery)
        assertTrue(fit(300f).textDelta < TabBarFit.LARGEST)
        assertEquals(TabBarFit.Fit(TabBarFit.SMALLEST, showBattery = false), fit(300f, font = 17))
    }

    @Test
    fun `past the battery, the volume's number goes before the clock`() {
        val smallest = TabBarFit.Fit(TabBarFit.SMALLEST, showBattery = false)
        assertEquals(smallest.copy(showVolumeText = false), fit(260f, font = 17))
        assertEquals(smallest.copy(showVolumeText = false, showClock = false), fit(215f, font = 17))
    }
}
