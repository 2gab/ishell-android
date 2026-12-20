// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import com.ishell.app.config.IshellConfig
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.ui.components.WallpaperStyle
import com.ishell.app.ui.components.wallpaperFor
import com.ishell.player.VizStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerModeTest {

    @Test
    fun `the technical line leaves out what isn't known`() {
        assertEquals("mp3 320k 44.1k · plays 9", technicalLine("mp3", 320, 44_100, 9).normalized())
        assertEquals("plays 0", technicalLine(null, null, null, 0))
        assertEquals("flac", technicalLine("flac", null, null, null))
        assertNull(technicalLine(null, null, null, null))
    }

    @Test
    fun `cava is the default wallpaper, the player's only, and gone with the visualizer off`() {
        val config = IshellConfig()
        assertEquals(WallpaperStyle.Cava, wallpaperFor(config, ModeRegistry.PLAYER))
        assertEquals(WallpaperStyle.None, wallpaperFor(config, ModeRegistry.HOME))
        assertEquals(WallpaperStyle.None, wallpaperFor(config.copy(viz = VizStyle.Off), ModeRegistry.PLAYER))
        val mountains = config.copy(wallpaper = IshellConfig.Wallpaper.Mountains)
        ModeRegistry.statusLine.forEach { assertEquals(WallpaperStyle.Mountains, wallpaperFor(mountains, it.number)) }
    }

    /** The decimal separator follows the machine's locale. */
    private fun String?.normalized() = this?.replace(',', '.')
}
