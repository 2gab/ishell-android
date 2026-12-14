// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The user's lyrics offset per recording (docs/design.md §6.6), saved in
 * the app (`files/lyrics_offsets.tsv`), never next to the audio: the
 * `.lrc` may be read-only, shared with the desktop, or not exist at all.
 * Keyed by recording id, so every location/copy of the same recording
 * shares it and it comes back when that track plays again.
 *
 * One `recording_id<TAB>ms` per line; a zero offset is not stored. Writes
 * are atomic (temp file, fsync, rename), like `config.toml`. Plain class,
 * no Android types, tested against a temp dir. Not thread-safe on its own:
 * [LyricsController] calls it under its mutex.
 */
class LyricsOffsetStore(private val file: File) {

    /** Read on first use (off the main thread: [LyricsController] calls this on its I/O dispatcher). */
    private val offsets: MutableMap<String, Long> by lazy { load() }

    fun get(recordingId: String): Long = offsets[recordingId] ?: 0L

    /** Stores [offsetMs] for [recordingId] (removing it at 0) and writes the file. */
    fun set(recordingId: String, offsetMs: Long) {
        if (offsetMs == 0L) offsets.remove(recordingId) else offsets[recordingId] = offsetMs
        save()
    }

    private fun load(): MutableMap<String, Long> {
        val map = LinkedHashMap<String, Long>()
        val text = try {
            if (file.exists()) file.readText() else return map
        } catch (_: IOException) {
            return map
        }
        text.lineSequence().forEach { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0) return@forEach
            val value = line.substring(tab + 1).trim().toLongOrNull() ?: return@forEach
            if (value != 0L) map[line.substring(0, tab)] = value
        }
        return map
    }

    private fun save() {
        val text = offsets.entries.joinToString("") { (id, ms) -> "$id\t$ms\n" }
        try {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(temp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: IOException) {
            // Kept in memory for this session; the next change retries the write.
        }
    }

    companion object {
        const val FILE_NAME = "lyrics_offsets.tsv"
    }
}
