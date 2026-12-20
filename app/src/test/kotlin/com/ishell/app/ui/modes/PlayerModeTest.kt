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
    fun `the player has its own wallpaper and the other modes share theirs`() {
        val others = ModeRegistry.statusLine.map { it.number } - ModeRegistry.PLAYER
        val config = IshellConfig()
        assertEquals(WallpaperStyle.Cava, wallpaperFor(config, ModeRegistry.PLAYER))
        others.forEach { assertEquals(WallpaperStyle.Mountains, wallpaperFor(config, it)) }

        val swapped = config.copy(wallpaper = IshellConfig.Wallpaper.Cava, playerWallpaper = IshellConfig.Wallpaper.None)
        assertEquals(WallpaperStyle.None, wallpaperFor(swapped, ModeRegistry.PLAYER))
        others.forEach { assertEquals(WallpaperStyle.Cava, wallpaperFor(swapped, it)) }
    }

    @Test
    fun `cava gives way to the mountains with the visualizer off, none stays none`() {
        val off = IshellConfig(viz = VizStyle.Off, wallpaper = IshellConfig.Wallpaper.Cava)
        ModeRegistry.statusLine.forEach { assertEquals(WallpaperStyle.Mountains, wallpaperFor(off, it.number)) }
        val none = off.copy(wallpaper = IshellConfig.Wallpaper.None, playerWallpaper = IshellConfig.Wallpaper.None)
        ModeRegistry.statusLine.forEach { assertEquals(WallpaperStyle.None, wallpaperFor(none, it.number)) }
    }

    /** The decimal separator follows the machine's locale. */
    private fun String?.normalized() = this?.replace(',', '.')
}
