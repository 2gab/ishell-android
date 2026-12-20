// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Stepper limits of mode C (docs/design.md §6.9). */
class IshellConfigTest {

    @Test
    fun `documented ranges and defaults`() {
        assertEquals(IshellConfig.StepRange(11, 17, 1, 13), IshellConfig.FONT)
        assertEquals(IshellConfig.StepRange(60, 100, 5, 80), IshellConfig.PANES)
        assertEquals(IshellConfig.StepRange(10, 120, 10, 30), IshellConfig.AUTOSAVE_INTERVAL)
        val defaults = IshellConfig()
        assertEquals(13, defaults.fontSp)
        assertEquals(80, defaults.panesPercent)
        assertEquals(30, defaults.autosaveIntervalS)
        assertTrue(defaults.autosave)
        assertTrue(defaults.fullscreen)
        assertEquals(IshellConfig.Wallpaper.Mountains, defaults.wallpaper)
        assertEquals(40, defaults.wallpaperDimPercent)
        assertEquals(IshellConfig.Wallpaper.Cava, defaults.playerWallpaper)
        assertEquals(IshellConfig.Density.Comfortable, defaults.density)
        assertEquals(IshellConfig.Cover.Pixel, defaults.cover)
    }

    @Test
    fun `steps walk the grid and stop at both ends`() {
        val panes = IshellConfig.PANES
        assertEquals(85, panes.increment(80))
        assertEquals(75, panes.decrement(80))
        assertEquals(100, panes.increment(100))
        assertEquals(60, panes.decrement(60))
        assertTrue(panes.canIncrement(95))
        assertFalse(panes.canIncrement(100))
        assertTrue(panes.canDecrement(65))
        assertFalse(panes.canDecrement(60))
    }

    @Test
    fun `walking the whole range visits every grid value exactly once`() {
        listOf(IshellConfig.FONT, IshellConfig.PANES, IshellConfig.AUTOSAVE_INTERVAL).forEach { range ->
            val up = generateSequence(range.min) { v -> range.increment(v).takeIf { it != v } }.toList()
            assertEquals((range.min..range.max step range.step).toList(), up)
            val down = generateSequence(range.max) { v -> range.decrement(v).takeIf { it != v } }.toList()
            assertEquals(up.reversed(), down)
        }
    }

    @Test
    fun `an off-grid value snaps to the neighbouring grid point`() {
        val interval = IshellConfig.AUTOSAVE_INTERVAL
        assertEquals(40, interval.increment(35))
        assertEquals(30, interval.decrement(35))
        assertFalse(interval.accepts(35))
        assertTrue(interval.accepts(120))
        assertFalse(interval.accepts(130))
    }

    @Test
    fun `ranged options step a config without touching other keys`() {
        val base = IshellConfig(autosave = false)
        assertEquals(base.copy(fontSp = 14), ConfigOptions.font.increment(base))
        val atMax = base.copy(fontSp = 17)
        assertFalse(ConfigOptions.font.canIncrement(atMax))
        assertEquals(atMax, ConfigOptions.font.increment(atMax))
    }
}
