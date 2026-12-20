// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** What mode `C`'s header says about the file on disk. */
sealed interface SaveState {
    /** Disk matches [ConfigStore.config] (`salvo`, in `ok`). */
    data object Saved : SaveState

    /** The last write failed (`erro ao salvar`, in `err`); the next change retries. */
    data class Failed(val reason: String) : SaveState

    /** The file was unreadable, defaults are in use and nothing has been written over it yet. */
    data object UsingDefaults : SaveState
}

/**
 * Owns `config.toml` (in the app's `filesDir`) and the [IshellConfig] read
 * from it — a plain class, no Android types, so load/save/corruption are
 * unit-tested against a temp dir.
 *
 * "Salvar na hora": [update] changes [config] synchronously (the UI
 * reflects it on the next frame) and queues a write. Writes run one at a
 * time on a single worker reading a conflated signal, so a burst of Stepper
 * repeats collapses into as few writes as the disk allows and the last one
 * always carries the latest state. Each write is atomic: a sibling temp
 * file, `fsync`, then a rename over the real file — a crash mid-write leaves
 * the previous complete file, never a truncated one.
 *
 * Unknown keys/sections found on load are kept in [base] and written back
 * on every save (see [ConfigCodec.encode]).
 */
class ConfigStore private constructor(
    private val file: File,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher,
    private val writeFile: (File, String) -> Unit,
    initial: IshellConfig,
    private val base: TomlDocument,
    initialSaveState: SaveState,
    /** Problems found while loading (corrupt file, invalid values) — shown once in the echo area. */
    val loadWarnings: List<String>,
    writeOnOpen: Boolean,
) {
    private val _config = MutableStateFlow(initial)
    val config: StateFlow<IshellConfig> = _config.asStateFlow()

    private val _saveState = MutableStateFlow(initialSaveState)
    val saveState: StateFlow<SaveState> = _saveState.asStateFlow()

    private val writeRequests = Channel<Unit>(Channel.CONFLATED)
    private var lastWritten: IshellConfig? = if (writeOnOpen) null else initial

    init {
        scope.launch(ioDispatcher) {
            for (request in writeRequests) persistLatest()
        }
        if (writeOnOpen) writeRequests.trySend(Unit)
    }

    /** The current config — same as `config.value`, for non-UI callers like autosave. */
    val current: IshellConfig get() = _config.value

    /** Applies [transform] now and persists the result in the background; returns the new config. */
    fun update(transform: (IshellConfig) -> IshellConfig): IshellConfig {
        _config.update(transform)
        writeRequests.trySend(Unit)
        return _config.value
    }

    /** What the file holds, or will as soon as it's written: for `:export`. */
    fun text(): String = TomlWriter.write(ConfigCodec.encode(_config.value, base))

    /** `:set all&`: every known key back to its default. Unknown keys in the file are left alone. */
    fun reset(): IshellConfig = update { IshellConfig() }

    private fun persistLatest() {
        val snapshot = _config.value
        if (snapshot == lastWritten) {
            _saveState.value = SaveState.Saved
            return
        }
        try {
            writeFile(file, TomlWriter.write(ConfigCodec.encode(snapshot, base)))
            lastWritten = snapshot
            _saveState.value = SaveState.Saved
        } catch (e: IOException) {
            _saveState.value = SaveState.Failed(e.message ?: e.javaClass.simpleName)
        } catch (e: SecurityException) {
            _saveState.value = SaveState.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    companion object {
        const val FILE_NAME = "config.toml"

        /** Where an unreadable `config.toml` is copied before defaults take over, so hand edits aren't lost. */
        const val CORRUPT_SUFFIX = ".corrupt"

        /**
         * Reads [file] synchronously (it's a few hundred bytes, and the very
         * first frame already needs the font size and density) and returns a
         * store whose background writes run in [scope] on [ioDispatcher].
         *
         * - Missing file: defaults (passed through [firstRun], for migrating
         *   older settings), written out right away.
         * - A key renamed since ([ConfigOptions.renamed], e.g. `intervalo` →
         *   `autosave_interval`): its value is read and the file rewritten at
         *   once with the new name only.
         * - Unreadable/corrupt file: copied aside to `config.toml.corrupt`,
         *   defaults used, a warning in [loadWarnings]; the file is only
         *   overwritten on the first change. Never throws.
         */
        fun open(
            file: File,
            scope: CoroutineScope,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
            writeFile: (File, String) -> Unit = ::writeAtomically,
            firstRun: (IshellConfig) -> IshellConfig = { it },
        ): ConfigStore {
            if (!file.exists()) {
                return ConfigStore(file, scope, ioDispatcher, writeFile, firstRun(IshellConfig()), TomlDocument(), SaveState.Saved, emptyList(), writeOnOpen = true)
            }
            val text = try {
                file.readText()
            } catch (e: IOException) {
                return ConfigStore(
                    file, scope, ioDispatcher, writeFile, IshellConfig(), TomlDocument(), SaveState.UsingDefaults,
                    listOf("não deu para ler $FILE_NAME (${e.message}); usando padrões"), writeOnOpen = false,
                )
            }
            val document = try {
                TomlParser.parse(text)
            } catch (e: TomlParseException) {
                val backup = File(file.parentFile, file.name + CORRUPT_SUFFIX)
                val backedUp = runCatching { file.copyTo(backup, overwrite = true) }.isSuccess
                val where = if (backedUp) "; cópia em ${backup.name}" else ""
                return ConfigStore(
                    file, scope, ioDispatcher, writeFile, IshellConfig(), TomlDocument(), SaveState.UsingDefaults,
                    listOf("$FILE_NAME inválido (${e.message}); usando padrões$where"), writeOnOpen = false,
                )
            }
            val decoded = ConfigCodec.decode(document)
            // A renamed key is migrated on disk right away, not only on the next change.
            return ConfigStore(
                file, scope, ioDispatcher, writeFile, decoded.config, document, SaveState.Saved, decoded.warnings,
                writeOnOpen = decoded.migrated,
            )
        }

        /** Temp file in the same directory + `fsync` + atomic rename over [target]. */
        fun writeAtomically(target: File, text: String) {
            val temp = File(target.parentFile, target.name + ".tmp")
            try {
                FileOutputStream(temp).use { out ->
                    out.write(text.toByteArray(Charsets.UTF_8))
                    out.fd.sync()
                }
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: IOException) {
                temp.delete()
                throw e
            }
        }
    }
}
