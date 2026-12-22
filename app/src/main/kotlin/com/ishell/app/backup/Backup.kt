// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.backup

import com.ishell.app.config.ConfigCodec
import com.ishell.app.config.ConfigStore
import com.ishell.app.config.TomlParseException
import com.ishell.app.config.TomlParser
import com.ishell.coreffi.IshellCore
import com.ishell.player.history.PlayCheckpointFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Why an export or an import didn't happen, as the echo tells it. */
class BackupException(message: String) : Exception(message)

/**
 * `:export` and `:import` (docs/design.md §6.9): a zip with the core's
 * database (playlists with all their commits, the queue, the listening
 * history and the library they refer to), `config.toml`, and [MANIFEST] with
 * the format's version.
 *
 * The core keeps its database open for as long as the app runs, so an
 * import only leaves the checked files in [STAGED] ([stage]); they take the
 * place of the current ones the next time the app starts, before anything
 * is open ([applyStaged]).
 */
class Backup(
    private val filesDir: File,
    private val cacheDir: File,
    private val appVersion: String,
    /** Opens a database nobody else has open and closes it, leaving it whole in its one file; throws if it can't be read. */
    private val settle: suspend (File) -> Unit = ::settleWithCore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** The newest database the core knows. A newer one is refused; an older one is migrated by [settle]. */
    private val newestSchema: () -> Int = IshellCore::schemaVersion,
) {
    private val database = File(filesDir, DATABASE)

    suspend fun export(out: OutputStream, config: String) = withContext(io) {
        val copy = File(cacheDir, "export.sqlite3")
        try {
            snapshot(copy)
            settle(copy)
            ZipOutputStream(out).use { zip ->
                zip.file(MANIFEST, "format=$FORMAT\nschema=${schemaOf(copy)}\napp=$appVersion\n".byteInputStream())
                zip.file(ConfigStore.FILE_NAME, config.byteInputStream())
                copy.inputStream().use { zip.file(DATABASE, it) }
            }
        } finally {
            copy.deleteDatabase()
        }
    }

    /** Copies the database while the core has it open. Neither of its files may change meanwhile, or the copy starts over. */
    private suspend fun snapshot(copy: File) {
        fun state() = listOf(database, database.wal).map { it.length() to it.lastModified() }
        repeat(SNAPSHOT_TRIES) {
            val before = state()
            // Two writes right after one another may carry the same time: what was written just now isn't to be trusted.
            if (before.maxOf { it.second } < System.currentTimeMillis() - QUIET_MS) {
                copy.deleteDatabase()
                database.copyTo(copy)
                if (database.wal.exists()) database.wal.copyTo(copy.wal)
                if (state() == before) return
            }
            delay(QUIET_MS)
        }
        throw BackupException("a biblioteca está sendo atualizada; tente de novo")
    }

    /** Reads and checks an exported file, and leaves it ready for [applyStaged]. Nothing in use changes. */
    suspend fun stage(input: InputStream) = withContext(io) {
        val part = File(filesDir, "$STAGED.part")
        val staged = File(filesDir, STAGED)
        try {
            part.deleteRecursively()
            part.mkdirs()
            val manifest = unpack(input, part)
            check(manifest, part)
            staged.deleteRecursively()
            if (!part.renameTo(staged)) throw IOException("could not move $part")
        } finally {
            part.deleteRecursively()
        }
    }

    /** The three known entries into [into], the manifest returned instead; whatever else is in the file is left there. */
    private fun unpack(input: InputStream, into: File): Map<String, String> {
        var manifest = emptyMap<String, String>()
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when (entry.name) {
                        MANIFEST -> manifest = ByteArrayOutputStream().also { zip.copyAtMost(it, MAX_TEXT_BYTES) }.toString("UTF-8")
                            .lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
                        DATABASE, ConfigStore.FILE_NAME -> FileOutputStream(File(into, entry.name)).use { out ->
                            zip.copyAtMost(out, if (entry.name == DATABASE) MAX_DATABASE_BYTES else MAX_TEXT_BYTES)
                            out.fd.sync()
                        }
                    }
                }
            }
        } catch (_: java.util.zip.ZipException) {
            throw BackupException(NOT_AN_EXPORT)
        } catch (_: java.io.EOFException) {
            throw BackupException("o arquivo está incompleto")
        }
        return manifest
    }

    private suspend fun check(manifest: Map<String, String>, files: File) {
        val format = manifest["format"]?.toIntOrNull() ?: throw BackupException(NOT_AN_EXPORT)
        if (format > FORMAT) throw BackupException(TOO_NEW)
        val (copy, config) = File(files, DATABASE) to File(files, ConfigStore.FILE_NAME)
        if (!copy.isFile || !config.isFile) throw BackupException("o arquivo está incompleto")
        // The core refuses it too, but only as a database that doesn't open.
        if (schemaOf(copy) > newestSchema()) throw BackupException(TOO_NEW)
        try {
            settle(copy)
        } catch (_: IshellCore.LibraryError) {
            throw BackupException("o banco do arquivo não abre")
        }
        try {
            ConfigCodec.decode(TomlParser.parse(config.readText()))
        } catch (_: TomlParseException) {
            throw BackupException("o ${ConfigStore.FILE_NAME} do arquivo não abre")
        }
    }

    /**
     * Puts what [stage] left in the place of the current files; `true` if
     * there was something. Only before they are opened. Interrupted
     * halfway, it goes on from there the next time.
     */
    fun applyStaged(): Boolean {
        val staged = File(filesDir, STAGED)
        if (!staged.isDirectory) return false
        val newDatabase = File(staged, DATABASE)
        if (newDatabase.exists()) {
            // The old one's log, if left there, would be applied to the new one.
            database.wal.delete()
            database.shm.delete()
            newDatabase.moveOver(database)
        }
        File(staged, ConfigStore.FILE_NAME).let { if (it.exists()) it.moveOver(File(filesDir, ConfigStore.FILE_NAME)) }
        // A play cut short belongs to the history that has just left.
        File(filesDir, PlayCheckpointFile.FILE_NAME).delete()
        staged.deleteRecursively()
        return true
    }

    private fun File.moveOver(target: File) {
        if (!renameTo(target)) throw IOException("could not move $this")
    }

    private fun ZipOutputStream.file(name: String, content: InputStream) {
        putNextEntry(ZipEntry(name))
        content.copyTo(this)
        closeEntry()
    }

    private fun InputStream.copyAtMost(out: OutputStream, limit: Long) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) return
            total += read
            if (total > limit) throw BackupException(NOT_AN_EXPORT)
            out.write(buffer, 0, read)
        }
    }

    companion object {
        const val DATABASE = "library.sqlite3"
        const val MANIFEST = "ishell-export.txt"

        /** Of the file as a whole; goes up when an older app couldn't read it anymore. */
        const val FORMAT = 1

        private const val STAGED = "import"
        private const val SNAPSHOT_TRIES = 50
        private const val QUIET_MS = 100L
        private const val MAX_TEXT_BYTES = 1L shl 20
        private const val MAX_DATABASE_BYTES = 1L shl 30
        private const val NOT_AN_EXPORT = "não é um arquivo do :export"
        private const val TOO_NEW = "feito por um ishell mais novo; atualize o app"

        /** SQLite's `user_version`, where the core counts its migrations: bytes 60 to 63 of the file. */
        internal fun schemaOf(database: File): Int = RandomAccessFile(database, "r").use { file ->
            val magic = ByteArray(16)
            if (file.length() < 100 || file.read(magic) != 16 || String(magic, Charsets.US_ASCII) != "SQLite format 3\u0000") {
                throw BackupException("o banco do arquivo não abre")
            }
            file.seek(60)
            file.readInt()
        }
    }
}

private val File.wal get() = File("$path-wal")
private val File.shm get() = File("$path-shm")

private fun File.deleteDatabase() = listOf(this, wal, shm).forEach { it.delete() }

/** Closing the only connection brings the log into the file and deletes it. */
private suspend fun settleWithCore(database: File) {
    IshellCore.openLibrary(database.path).use {
        it.sources()
        it.artists()
    }
    if (database.wal.length() > 0) throw BackupException("não foi possível copiar a biblioteca")
}
