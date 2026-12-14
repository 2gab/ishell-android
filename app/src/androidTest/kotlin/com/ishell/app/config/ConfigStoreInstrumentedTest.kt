// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * `config.toml` on the device's real app storage (docs/design.md §6.9):
 * the atomic temp-file + rename write works on Android's filesystem, a
 * second store opened on the same file sees the change, and a corrupt file
 * falls back to defaults without throwing. Uses its own directory under
 * `filesDir`, never the app's real `config.toml`.
 */
@RunWith(AndroidJUnit4::class)
class ConfigStoreInstrumentedTest {

    private lateinit var dir: File
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        dir = File(context.filesDir, "config-instrumented-test-${System.nanoTime()}").apply { mkdirs() }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test
    fun change_is_written_atomically_and_reloaded() = runBlocking {
        val file = File(dir, ConfigStore.FILE_NAME)
        val store = ConfigStore.open(file, scope)
        store.update { it.copy(fontSp = 16, density = IshellConfig.Density.Compact) }

        withTimeout(5_000) {
            while (!file.exists() || ConfigCodec.decode(TomlParser.parse(file.readText())).config.fontSp != 16) {
                kotlinx.coroutines.delay(20)
            }
        }
        assertEquals(SaveState.Saved, withTimeout(5_000) { store.saveState.first { it == SaveState.Saved } })
        assertFalse(File(dir, ConfigStore.FILE_NAME + ".tmp").exists())

        val reopened = ConfigStore.open(file, scope)
        assertEquals(IshellConfig(fontSp = 16, density = IshellConfig.Density.Compact), reopened.current)
        assertTrue(reopened.loadWarnings.isEmpty())
    }

    @Test
    fun corrupt_file_opens_with_defaults() {
        val file = File(dir, ConfigStore.FILE_NAME).apply { writeText("[look\n") }
        val store = ConfigStore.open(file, scope)
        assertEquals(IshellConfig(), store.current)
        assertEquals(SaveState.UsingDefaults, store.saveState.value)
        assertEquals(1, store.loadWarnings.size)
        assertTrue(File(dir, ConfigStore.FILE_NAME + ConfigStore.CORRUPT_SUFFIX).exists())
    }
}
