// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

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
            readOnly = mapOf("theme" to { "ishell" }, "viz" to { "mirror" }),
        )
    }

    @Test
    fun `valid values apply and echo the canonical command`() {
        val cases = listOf(
            Triple("density", "compact", ": set density=compact"),
            Triple("cover", "full", ": set cover=full"),
            Triple("wallpaper", "mountains", ": set wallpaper=mountains"),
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
                wallpaper = IshellConfig.Wallpaper.Mountains,
                fontSp = 14,
                panesPercent = 95,
                autosave = true,
                autosaveIntervalS = 60,
            ),
            config,
        )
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
            "autosave" to "maybe",
            "autosave_interval" to "130",
            "autosave_interval" to "15",
            "theme" to "dracula",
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
        assertEquals(": viz=mirror", commands.query("viz").commandText)
        assertEquals(IshellConfig(fontSp = 15), config)
    }

    @Test
    fun `read-only keys accept only their current value`() {
        val echo = commands.set("theme", "ishell")
        assertFalse(echo.isError)
        assertEquals(": set theme=ishell", echo.commandText)
    }

    @Test
    fun `announcements are sentences, not the raw command`() {
        assertEquals("panes 90%", commands.set("panes", "90").announcement)
        assertEquals("valor inválido para font: 99", commands.set("font", "99").announcement)
    }
}
