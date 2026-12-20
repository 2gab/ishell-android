// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import com.ishell.app.lyrics.LyricsStyle
import com.ishell.player.VizStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCodecTest {

    private val custom = IshellConfig(
        theme = IshellConfig.Theme.Catppuccin,
        viz = VizStyle.Off,
        density = IshellConfig.Density.Compact,
        cover = IshellConfig.Cover.Full,
        wallpaper = IshellConfig.Wallpaper.None,
        playerWallpaper = IshellConfig.Wallpaper.System,
        playerCava = true,
        wallpaperDimPercent = 70,
        fontSp = 16,
        panesPercent = 95,
        autosave = false,
        autosaveIntervalS = 60,
        lyricsStyle = LyricsStyle.Typewriter,
        history = false,
        fullscreen = false,
        lockOnScreenOff = true,
        nick = "2gab",
    )

    @Test
    fun `config round-trips through TOML text`() {
        val text = TomlWriter.write(ConfigCodec.encode(custom))
        val decoded = ConfigCodec.decode(TomlParser.parse(text))
        assertEquals(custom, decoded.config)
        assertTrue(decoded.warnings.isEmpty())
    }

    @Test
    fun `defaults are written in the documented layout`() {
        assertEquals(
            """
            schema_version = 1

            [look]
            theme = "ishell"
            density = "comfortable"
            viz = "bars"
            cover = "pixel"
            wallpaper = "mountains"
            player_wallpaper = "cava"
            player_cava = false
            wallpaper_dim = 40
            lyrics_style = "cursor"
            font = 13
            panes = 80
            fullscreen = true

            [playlist]
            autosave = true
            autosave_interval = 30

            [history]
            history = true

            [lock]
            lock_on_screen_off = false

            [profile]
            nick = ""

            """.trimIndent(),
            TomlWriter.write(ConfigCodec.encode(IshellConfig())),
        )
    }

    @Test
    fun `every lyrics style round-trips and an unknown one falls back to cursor`() {
        LyricsStyle.entries.forEach { style ->
            val config = IshellConfig(lyricsStyle = style)
            assertEquals(config, ConfigCodec.decode(TomlParser.parse(TomlWriter.write(ConfigCodec.encode(config)))).config)
        }
        val decoded = ConfigCodec.decode(TomlParser.parse("[look]\nlyrics_style = \"karaoke\"\n"))
        assertEquals(LyricsStyle.Cursor, decoded.config.lyricsStyle)
        assertEquals(1, decoded.warnings.size)
    }

    @Test
    fun `every theme and viz style round-trips`() {
        IshellConfig.Theme.entries.forEach { theme ->
            VizStyle.entries.forEach { viz ->
                val config = IshellConfig(theme = theme, viz = viz)
                assertEquals(config, ConfigCodec.decode(TomlParser.parse(TomlWriter.write(ConfigCodec.encode(config)))).config)
            }
        }
    }

    @Test
    fun `a file from before player_wallpaper keeps its wallpaper and gets the player's default`() {
        val decoded = ConfigCodec.decode(TomlParser.parse("[look]\nwallpaper = \"none\"\n"))
        assertEquals(IshellConfig(wallpaper = IshellConfig.Wallpaper.None, playerWallpaper = IshellConfig.Wallpaper.Cava), decoded.config)
        assertTrue(decoded.warnings.isEmpty())
    }

    @Test
    fun `unknown keys and sections survive encode`() {
        val base = TomlParser.parse(
            """
            schema_version = 1
            future_root = "x"

            [look]
            font = 12
            layout = "tiles"

            [statusline]
            clock = true
            """.trimIndent(),
        )
        val encoded = ConfigCodec.encode(custom, base)
        assertEquals(TomlValue.Str("x"), encoded[TomlDocument.ROOT, "future_root"])
        assertEquals(TomlValue.Str("tiles"), encoded["look", "layout"])
        assertEquals(TomlValue.Bool(true), encoded["statusline", "clock"])
        assertEquals(TomlValue.Integer(16), encoded["look", "font"])
        assertEquals(custom, ConfigCodec.decode(encoded).config)
    }

    @Test
    fun `a missing file section or key falls back to defaults silently`() {
        val decoded = ConfigCodec.decode(TomlParser.parse("[look]\nfont = 15\n"))
        assertEquals(IshellConfig(fontSp = 15), decoded.config)
        assertTrue(decoded.warnings.isEmpty())
    }

    @Test
    fun `invalid known values fall back to their default with a warning each`() {
        val decoded = ConfigCodec.decode(
            TomlParser.parse(
                """
                [look]
                theme = "solarized"
                viz = 3
                density = "roomy"
                font = 40
                panes = 82
                cover = 1

                [playlist]
                autosave = "yes"
                autosave_interval = 45
                """.trimIndent(),
            ),
        )
        assertEquals(IshellConfig(), decoded.config)
        assertEquals(8, decoded.warnings.size)
        assertTrue(decoded.warnings.any { it.startsWith("look.font inválido") })
        assertTrue(decoded.warnings.any { it == "look.theme inválido, usando ishell" })
        assertTrue(decoded.warnings.any { it == "look.viz inválido, usando bars" })
    }

    @Test
    fun `schema_version newer than the app is read best-effort, warned about and never downgraded`() {
        val base = TomlParser.parse("schema_version = 7\n[look]\nfont = 14\n")
        val decoded = ConfigCodec.decode(base)
        assertEquals(14, decoded.config.fontSp)
        assertEquals(1, decoded.warnings.size)
        assertTrue(decoded.warnings.single().contains("schema 7"))
        assertEquals(TomlValue.Integer(7), ConfigCodec.encode(decoded.config, base)[TomlDocument.ROOT, "schema_version"])
    }

    @Test
    fun `schema_version that is not a positive integer is warned about and rewritten as current`() {
        listOf("schema_version = \"one\"", "schema_version = 0").forEach { text ->
            val base = TomlParser.parse(text)
            assertEquals(text, 1, ConfigCodec.decode(base).warnings.size)
            assertEquals(
                TomlValue.Integer(IshellConfig.SCHEMA_VERSION.toLong()),
                ConfigCodec.encode(IshellConfig(), base)[TomlDocument.ROOT, "schema_version"],
            )
        }
    }

    @Test
    fun `a file without schema_version is read as current and gets one on save`() {
        val base = TomlParser.parse("[look]\nfont = 12\n")
        assertTrue(ConfigCodec.decode(base).warnings.isEmpty())
        assertEquals(TomlValue.Integer(1), ConfigCodec.encode(IshellConfig(), base)[TomlDocument.ROOT, "schema_version"])
    }

    // --- `intervalo` → `autosave_interval` ---------------------------------

    @Test
    fun `legacy intervalo is read as autosave_interval and flagged for rewrite`() {
        val decoded = ConfigCodec.decode(TomlParser.parse("[playlist]\nautosave = false\nintervalo = 60\n"))
        assertEquals(IshellConfig(autosave = false, autosaveIntervalS = 60), decoded.config)
        assertTrue(decoded.migrated)
        assertTrue(decoded.warnings.isEmpty())
    }

    @Test
    fun `encode writes autosave_interval and drops intervalo, keeping the other keys`() {
        val base = TomlParser.parse("[playlist]\nintervalo = 60\nfuture = \"x\"\n")
        val encoded = ConfigCodec.encode(ConfigCodec.decode(base).config, base)
        assertEquals(TomlValue.Integer(60), encoded["playlist", "autosave_interval"])
        assertEquals(null, encoded["playlist", "intervalo"])
        assertEquals(TomlValue.Str("x"), encoded["playlist", "future"])
        assertFalse(TomlWriter.write(encoded).contains("intervalo"))
        assertFalse("the rewritten file needs no further migration", ConfigCodec.decode(encoded).migrated)
    }

    @Test
    fun `when both names are present the new one wins`() {
        val decoded = ConfigCodec.decode(TomlParser.parse("[playlist]\nintervalo = 60\nautosave_interval = 90\n"))
        assertEquals(90, decoded.config.autosaveIntervalS)
        assertTrue(decoded.migrated)
    }

    @Test
    fun `an invalid legacy intervalo falls back to the default with a warning, and is still dropped`() {
        val base = TomlParser.parse("[playlist]\nintervalo = 45\n")
        val decoded = ConfigCodec.decode(base)
        assertEquals(30, decoded.config.autosaveIntervalS)
        assertEquals(listOf("playlist.intervalo inválido, usando 30"), decoded.warnings)
        assertEquals(null, ConfigCodec.encode(decoded.config, base)["playlist", "intervalo"])
    }

    @Test
    fun `a file with only the new name is not flagged`() {
        assertFalse(ConfigCodec.decode(TomlParser.parse("[playlist]\nautosave_interval = 60\n")).migrated)
    }
}
