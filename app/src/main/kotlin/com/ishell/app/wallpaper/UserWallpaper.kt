// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.wallpaper

import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The picture behind `wallpaper = image`. */
sealed interface UserImage<out T> {
    /** Not read yet. */
    data object Pending : UserImage<Nothing>
    data class Ready<T>(val image: T) : UserImage<T>

    /** Gone or corrupted: the key's default wallpaper takes its place. */
    data object Unreadable : UserImage<Nothing>
}

/**
 * The app's own copy of the picture chosen with `:wallpaper pick`
 * (docs/design.md §2), one for each key that can be `image`. Copied, so it
 * needs no permission and outlives the original. [decode] returns `null` (or throws) for a file that isn't a
 * picture; [report] gets the name of a copy that can't be read.
 */
class UserWallpaper<T : Any>(
    private val file: File,
    private val decode: (File) -> T?,
    private val report: (name: String) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Up to rc2 both keys shared one picture: a key that is `image` without its own starts from a copy of this one. */
    private val inheritFrom: File? = null,
) {
    /** What [report] calls it. */
    val name: String get() = file.name

    private val mutex = Mutex()
    private val _image = MutableStateFlow<UserImage<T>>(UserImage.Pending)
    val image: StateFlow<UserImage<T>> = _image.asStateFlow()

    /** Whether a picture was ever chosen (and its copy is still there). */
    val exists: Boolean get() = file.isFile

    /** Reads the copy, unless it is already in memory and still on disk. */
    suspend fun load() = mutex.withLock {
        withContext(io) {
            if (_image.value is UserImage.Ready && file.isFile) return@withContext
            if (!file.isFile) inherit()
            val decoded = decodeOrNull(file)
            _image.value = if (decoded != null) UserImage.Ready(decoded) else UserImage.Unreadable
            if (decoded == null) report(file.name)
        }
    }

    private fun inherit() {
        val source = inheritFrom?.takeIf { it.isFile } ?: return
        val incoming = File(file.parentFile, "${file.name}.new")
        try {
            source.copyTo(incoming, overwrite = true)
            incoming.renameTo(file)
        } catch (_: IOException) {
            // No space: reported as a picture that can't be read.
        } finally {
            incoming.delete()
        }
    }

    /** Copies the picture [open] gives. `false`, with the previous one kept, if it can't be read. */
    suspend fun replace(open: () -> InputStream?): Boolean = mutex.withLock {
        withContext(io) {
            val incoming = File(file.parentFile, "${file.name}.new")
            try {
                val input = open() ?: return@withContext false
                input.use { source -> incoming.outputStream().use { source.copyTo(it) } }
                val decoded = decodeOrNull(incoming) ?: return@withContext false
                if (!incoming.renameTo(file)) return@withContext false
                _image.value = UserImage.Ready(decoded)
                true
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false // the picker's grant was withdrawn
            } finally {
                incoming.delete()
            }
        }
    }

    private fun decodeOrNull(source: File): T? = try {
        if (source.isFile) decode(source) else null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    companion object {
        const val FILE_NAME = "wallpaper"
        const val PLAYER_FILE_NAME = "wallpaper-player"
    }
}
