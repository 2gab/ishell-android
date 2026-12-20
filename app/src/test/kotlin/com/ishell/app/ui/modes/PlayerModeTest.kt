// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import com.ishell.app.config.IshellConfig
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.ui.components.WallpaperStyle
import com.ishell.app.ui.components.cavaOver
import com.ishell.app.ui.components.showsSystemWallpaper
import com.ishell.app.ui.components.wallpaperFor
import com.ishell.app.wallpaper.UserImage
import com.ishell.player.VizStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `player_cava puts the visualizer over any wallpaper, only in the player`() {
        IshellConfig.Wallpaper.entries.forEach { wallpaper ->
            val config = IshellConfig(playerWallpaper = wallpaper, playerCava = true)
            val style = wallpaperFor(config, ModeRegistry.PLAYER, UserImage.Ready(Unit))
            assertEquals("$wallpaper", wallpaper != IshellConfig.Wallpaper.Cava, cavaOver(config, ModeRegistry.PLAYER, style))
            assertFalse(cavaOver(config.copy(playerCava = false), ModeRegistry.PLAYER, style))
            assertFalse(cavaOver(config.copy(viz = VizStyle.Off), ModeRegistry.PLAYER, style))
            assertFalse(cavaOver(config, ModeRegistry.HOME, WallpaperStyle.Mountains))
        }
    }

    @Test
    fun `a picture that can't be read gives way to each key's default`() {
        val image = IshellConfig(wallpaper = IshellConfig.Wallpaper.Image, playerWallpaper = IshellConfig.Wallpaper.Image)
        assertEquals(WallpaperStyle.Image, wallpaperFor(image, ModeRegistry.HOME, UserImage.Ready(Unit)))
        assertEquals(WallpaperStyle.Image, wallpaperFor(image, ModeRegistry.PLAYER, UserImage.Ready(Unit)))
        assertEquals(WallpaperStyle.None, wallpaperFor(image, ModeRegistry.HOME, UserImage.Pending))
        assertEquals(WallpaperStyle.Mountains, wallpaperFor(image, ModeRegistry.HOME, UserImage.Unreadable))
        assertEquals(WallpaperStyle.Cava, wallpaperFor(image, ModeRegistry.PLAYER, UserImage.Unreadable))
        // The player's default is itself replaced when the visualizer is off.
        assertEquals(WallpaperStyle.Mountains, wallpaperFor(image.copy(viz = VizStyle.Off), ModeRegistry.PLAYER, UserImage.Unreadable))
    }

    @Test
    fun `the window lets the phone's wallpaper through only when a key asks for it`() {
        assertFalse(IshellConfig().showsSystemWallpaper)
        assertTrue(IshellConfig(wallpaper = IshellConfig.Wallpaper.System).showsSystemWallpaper)
        val player = IshellConfig(playerWallpaper = IshellConfig.Wallpaper.System)
        assertTrue(player.showsSystemWallpaper)
        assertEquals(WallpaperStyle.System, wallpaperFor(player, ModeRegistry.PLAYER, UserImage.Unreadable))
        assertEquals(WallpaperStyle.Mountains, wallpaperFor(player, ModeRegistry.HOME))
    }

    /** The decimal separator follows the machine's locale. */
    private fun String?.normalized() = this?.replace(',', '.')
}
