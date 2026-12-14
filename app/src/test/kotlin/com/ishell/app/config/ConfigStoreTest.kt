// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ConfigStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val file: File get() = File(temp.root, ConfigStore.FILE_NAME)

    private fun TestScope.open(
        writeFile: (File, String) -> Unit = ConfigStore::writeAtomically,
        firstRun: (IshellConfig) -> IshellConfig = { it },
    ) = ConfigStore.open(file, backgroundScope, StandardTestDispatcher(testScheduler), writeFile, firstRun)

    @Test
    fun `missing file - defaults (after firstRun) are used and written out`() = runTest {
        val store = open(firstRun = { it.copy(autosave = false) })
        runCurrent()

        assertEquals(IshellConfig(autosave = false), store.current)
        assertEquals(SaveState.Saved, store.saveState.value)
        assertEquals(IshellConfig(autosave = false), ConfigCodec.decode(TomlParser.parse(file.readText())).config)
    }

    @Test
    fun `update applies immediately and is persisted`() = runTest {
        val store = open()
        val applied = store.update { it.copy(fontSp = 15) }

        assertEquals("visible before any write happened", 15, applied.fontSp)
        assertEquals(15, store.config.value.fontSp)
        runCurrent()
        assertEquals(15, ConfigCodec.decode(TomlParser.parse(file.readText())).config.fontSp)
        assertEquals(SaveState.Saved, store.saveState.value)
    }

    @Test
    fun `a burst of updates coalesces and the file ends with the last state`() = runTest {
        val writes = mutableListOf<String>()
        val store = open(writeFile = { target, text -> writes += text; ConfigStore.writeAtomically(target, text) })
        runCurrent()
        writes.clear()

        repeat(5) { store.update { config -> ConfigOptions.panes.increment(config) } }
        runCurrent()

        assertEquals(100, store.current.panesPercent)
        assertTrue("coalesced, got ${writes.size} writes", writes.size in 1..2)
        assertEquals(100, ConfigCodec.decode(TomlParser.parse(file.readText())).config.panesPercent)
    }

    @Test
    fun `existing file is loaded and its unknown keys survive saves and reset`() = runTest {
        file.writeText(
            """
            schema_version = 1
            [look]
            font = 16
            layout = "tiles"
            [statusline]
            clock = true
            """.trimIndent(),
        )
        val store = open()
        assertEquals(16, store.current.fontSp)

        store.update {
            it.copy(density = IshellConfig.Density.Compact, theme = IshellConfig.Theme.Gruvbox, viz = com.ishell.player.VizStyle.Wave)
        }
        runCurrent()
        assertEquals(IshellConfig.Theme.Gruvbox, ConfigCodec.decode(TomlParser.parse(file.readText())).config.theme)
        store.reset()
        runCurrent()

        // Restoring defaults includes theme and viz (C2 item 3).
        val saved = TomlParser.parse(file.readText())
        assertEquals(IshellConfig(), ConfigCodec.decode(saved).config)
        assertEquals(TomlValue.Str("ishell"), saved["look", "theme"])
        assertEquals(TomlValue.Str("bars"), saved["look", "viz"])
        assertEquals(TomlValue.Str("tiles"), saved["look", "layout"])
        assertEquals(TomlValue.Bool(true), saved["statusline", "clock"])
    }

    @Test
    fun `corrupt file - defaults, a warning, a backup copy, and no overwrite until a change`() = runTest {
        val garbage = "[look\nfont = ???\n"
        file.writeText(garbage)

        val store = open()
        runCurrent()

        assertEquals(IshellConfig(), store.current)
        assertEquals(SaveState.UsingDefaults, store.saveState.value)
        assertEquals(1, store.loadWarnings.size)
        assertTrue(store.loadWarnings.single(), store.loadWarnings.single().contains("linha 1"))
        assertEquals(garbage, File(temp.root, ConfigStore.FILE_NAME + ConfigStore.CORRUPT_SUFFIX).readText())
        assertEquals("left alone until the user changes something", garbage, file.readText())

        store.update { it.copy(fontSp = 12) }
        runCurrent()
        assertEquals(SaveState.Saved, store.saveState.value)
        assertEquals(12, ConfigCodec.decode(TomlParser.parse(file.readText())).config.fontSp)
    }

    @Test
    fun `failed write - state says so, and the next change retries`() = runTest {
        var failing = true
        val store = open(writeFile = { target, text ->
            if (failing) throw IOException("disk full")
            ConfigStore.writeAtomically(target, text)
        })
        store.update { it.copy(fontSp = 14) }
        runCurrent()
        assertEquals(SaveState.Failed("disk full"), store.saveState.value)
        assertEquals("in-memory change is kept", 14, store.current.fontSp)

        failing = false
        store.update { it.copy(fontSp = 15) }
        runCurrent()
        assertEquals(SaveState.Saved, store.saveState.value)
        assertEquals(15, ConfigCodec.decode(TomlParser.parse(file.readText())).config.fontSp)
    }

    @Test
    fun `atomic write leaves no temp file behind and replaces the old content`() {
        file.writeText("old")
        ConfigStore.writeAtomically(file, "new")
        assertEquals("new", file.readText())
        assertFalse(File(temp.root, ConfigStore.FILE_NAME + ".tmp").exists())
    }

    @Test
    fun `opening a file with the legacy intervalo key rewrites it as autosave_interval at once`() = runTest {
        file.writeText("schema_version = 1\n[playlist]\nautosave = true\nintervalo = 90\n[statusline]\nclock = true\n")

        val store = open()
        assertEquals(90, store.current.autosaveIntervalS)
        runCurrent()

        val text = file.readText()
        assertFalse(text, text.contains("intervalo"))
        val saved = TomlParser.parse(text)
        assertEquals(TomlValue.Integer(90), saved["playlist", "autosave_interval"])
        assertEquals(TomlValue.Bool(true), saved["statusline", "clock"])
        assertEquals(SaveState.Saved, store.saveState.value)
        assertTrue(store.loadWarnings.isEmpty())
    }

    @Test
    fun `a file without legacy keys is not rewritten on open`() = runTest {
        val original = "[playlist]\nautosave_interval = 90\n"
        file.writeText(original)
        open()
        runCurrent()
        assertEquals(original, file.readText())
    }
}
