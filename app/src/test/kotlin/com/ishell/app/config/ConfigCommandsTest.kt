// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import com.ishell.player.VizStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConfigCommandsTest {

    private var config = IshellConfig()
    private lateinit var commands: ConfigCommands

    @Before
    fun setUp() {
        config = IshellConfig()
        commands = ConfigCommands(
            current = { config },
            update = { transform -> config = transform(config); config },
        )
    }

    @Test
    fun `valid values apply and echo the canonical command`() {
        val cases = listOf(
            Triple("density", "compact", ": set density=compact"),
            Triple("cover", "full", ": set cover=full"),
            Triple("wallpaper", "none", ": set wallpaper=none"),
            Triple("player_wallpaper", "mountains", ": set player_wallpaper=mountains"),
            Triple("player_cava", "on", ": set player_cava=on"),
            Triple("wallpaper", "system", ": set wallpaper=system"),
            Triple("wallpaper", "image", ": set wallpaper=image"),
            Triple("wallpaper_dim", "0", ": set wallpaper_dim=0"),
            Triple("wallpaper_dim", "90%", ": set wallpaper_dim=90"),
            Triple("lyrics_style", "typewriter", ": set lyrics_style=typewriter"),
            Triple("lyrics_style", "cursor", ": set lyrics_style=cursor"),
            Triple("font", "14", ": set font=14"),
            Triple("panes", "95%", ": set panes=95"),
            Triple("autosave", "off", ": set autosave=off"),
            Triple("autosave", "true", ": set autosave=on"),
            Triple("autosave_interval", "60s", ": set autosave_interval=60"),
        )
        cases.forEach { (key, value, expected) ->
            val echo = commands.set(key, value)
            assertFalse("$key=$value", echo.isError)
            assertEquals(expected, echo.commandText)
        }
        assertEquals(
            IshellConfig(
                density = IshellConfig.Density.Compact,
                cover = IshellConfig.Cover.Full,
                wallpaper = IshellConfig.Wallpaper.Image,
                wallpaperDimPercent = 90,
                playerWallpaper = IshellConfig.Wallpaper.Mountains,
                playerCava = true,
                fontSp = 14,
                panesPercent = 95,
                autosave = true,
                autosaveIntervalS = 60,
            ),
            config,
        )
    }

    @Test
    fun `history is on by default, set history=off stops it and restoring defaults turns it back on`() {
        assertTrue(config.history)
        val echo = commands.set("history", "off")
        assertFalse(echo.isError)
        assertEquals(": set history=off", echo.commandText)
        assertFalse(config.history)
        assertEquals(": history=off", commands.query("history").commandText)
        assertTrue("maybe is not a toggle value", commands.set("history", "maybe").isError)
        // `:set all&` is `IshellConfig()`: history goes back to on (and nothing about the
        // recorded history itself lives in config.toml, so it can't be touched by a reset).
        assertTrue(IshellConfig().history)
        assertEquals(ConfigOptions.HISTORY, ConfigOptions.history.section)
    }

    @Test
    fun `invalid values are E474 errors and change nothing`() {
        listOf(
            "density" to "roomy",
            "font" to "18",
            "font" to "10",
            "font" to "big",
            "panes" to "82",
            "panes" to "55",
            "wallpaper_dim" to "100",
            "wallpaper_dim" to "45",
            "autosave" to "maybe",
            "autosave_interval" to "130",
            "autosave_interval" to "15",
            "theme" to "solarized",
            "viz" to "sparkles",
        ).forEach { (key, value) ->
            val echo = commands.set(key, value)
            assertTrue("$key=$value", echo.isError)
            assertEquals("E474: Invalid argument: $key=$value", echo.commandText)
        }
        assertEquals(IshellConfig(), config)
    }

    @Test
    fun `unknown keys are E518 errors, for set and query`() {
        assertEquals("E518: Unknown option: colour", commands.set("colour", "red").commandText)
        assertTrue(commands.set("colour", "red").isError)
        assertEquals("E518: Unknown option: colour", commands.query("colour").commandText)
        assertTrue(commands.query("colour").isError)
    }

    @Test
    fun `query shows the current value without changing it`() {
        config = config.copy(fontSp = 15)
        assertEquals(": font=15", commands.query("font").commandText)
        assertEquals(": panes=80", commands.query("panes").commandText)
        assertEquals(": autosave=on", commands.query("autosave").commandText)
        assertEquals(": theme=ishell", commands.query("theme").commandText)
        assertEquals(": viz=bars", commands.query("viz").commandText)
        assertEquals(IshellConfig(fontSp = 15), config)
    }

    @Test
    fun `theme accepts every theme, case-insensitively, and echoes it`() {
        IshellConfig.Theme.entries.forEach { theme ->
            val echo = commands.set("theme", theme.token.uppercase())
            assertFalse(theme.token, echo.isError)
            assertEquals(": set theme=${theme.token}", echo.commandText)
            assertEquals(theme, config.theme)
            assertEquals(": theme=${theme.token}", commands.query("theme").commandText)
        }
    }

    @Test
    fun `viz accepts every style including off, and echoes it`() {
        VizStyle.entries.forEach { style ->
            val echo = commands.set("viz", style.token)
            assertFalse(style.token, echo.isError)
            assertEquals(": set viz=${style.token}", echo.commandText)
            assertEquals(style, config.viz)
            assertEquals(": viz=${style.token}", commands.query("viz").commandText)
        }
    }

    @Test
    fun `invalid theme or viz keeps the current value`() {
        commands.set("theme", "gruvbox")
        commands.set("viz", "wave")
        listOf("theme" to "solarized", "theme" to "", "theme" to "gruvbox-light", "viz" to "spectrum", "viz" to "none").forEach { (key, value) ->
            val echo = commands.set(key, value)
            assertTrue("$key=$value", echo.isError)
            assertEquals("E474: Invalid argument: $key=$value", echo.commandText)
        }
        assertEquals(IshellConfig.Theme.Gruvbox, config.theme)
        assertEquals(VizStyle.Wave, config.viz)
    }

    @Test
    fun `announcements are sentences, not the raw command`() {
        assertEquals("panes 90%", commands.set("panes", "90").announcement)
        assertEquals("valor inválido para font: 99", commands.set("font", "99").announcement)
    }

    @Test
    fun `lyrics_style defaults to cursor, rejects unknown values and is restored by reset`() {
        assertEquals(": lyrics_style=cursor", commands.query("lyrics_style").commandText)
        assertTrue(commands.set("lyrics_style", "karaoke").isError)
        commands.set("lyrics_style", "typewriter")
        assertEquals(com.ishell.app.lyrics.LyricsStyle.Typewriter, config.lyricsStyle)
        // `:set all&` is literally IshellConfig() (IshellConfig's KDoc).
        assertEquals(com.ishell.app.lyrics.LyricsStyle.Cursor, IshellConfig().lyricsStyle)
    }

    @Test
    fun `nick takes one short word, and an empty value clears it`() {
        var config = IshellConfig()
        val commands = ConfigCommands({ config }) { change -> change(config).also { config = it } }
        assertEquals(": set nick=2gab", commands.set("nick", " 2gab ").commandText)
        assertEquals("2gab", config.nick)
        listOf("two words", "x".repeat(IshellConfig.NICK_MAX_CHARS + 1)).forEach { bad ->
            assertEquals("E474: Invalid argument: nick=$bad", commands.set("nick", bad).commandText)
        }
        assertEquals("2gab", config.nick)
        commands.set("nick", "")
        assertEquals("", config.nick)
    }
}
