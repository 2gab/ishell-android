// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCodecTest {

    private val custom = IshellConfig(
        density = IshellConfig.Density.Compact,
        cover = IshellConfig.Cover.Full,
        wallpaper = IshellConfig.Wallpaper.Mountains,
        fontSp = 16,
        panesPercent = 95,
        autosave = false,
        autosaveIntervalS = 60,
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
            density = "comfortable"
            cover = "pixel"
            wallpaper = "none"
            font = 13
            panes = 80

            [playlist]
            autosave = true
            intervalo = 30

            """.trimIndent(),
            TomlWriter.write(ConfigCodec.encode(IshellConfig())),
        )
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
                density = "roomy"
                font = 40
                panes = 82
                cover = 1

                [playlist]
                autosave = "yes"
                intervalo = 45
                """.trimIndent(),
            ),
        )
        assertEquals(IshellConfig(), decoded.config)
        assertEquals(6, decoded.warnings.size)
        assertTrue(decoded.warnings.any { it.startsWith("look.font inválido") })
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
}
