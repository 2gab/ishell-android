// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.content.ContentResolver
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobRegistry
import com.ishell.coreffi.IshellCore
import com.ishell.player.tags.GenreReader
import java.io.FileNotFoundException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How many files are read before what was found is written: what closing the app can waste. */
private const val DETAILS_BATCH = 16

/**
 * Reads what a scan leaves out because it takes the whole file: the audio's
 * hash and all of its genres (docs/design.md §6.4). One file at a time, and
 * only those the core still wants, so it goes on from where it stopped.
 *
 * [start] and [stop] are for one thread (Main); the reading happens on [io].
 */
class FileDetailsJob(
    private val library: suspend () -> IshellCore.FileDetailsApi,
    /** `null` is a file to try again next time: it can't be opened now, or isn't the one the library knows. */
    private val read: (IshellCore.FileRow) -> IshellCore.FileDetails?,
    private val jobs: JobRegistry,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Playlist items got their track back with what was read. */
    private val onRelinked: () -> Unit,
) {
    private var job: Job? = null

    /** Does nothing if it's already going. */
    fun start() {
        val previous = job
        if (previous?.isActive == true) return
        job = scope.launch {
            previous?.join() // One that was stopped may still be writing its last batch.
            run()
        }
    }

    /** What was read so far is kept. */
    fun stop() {
        job?.cancel()
    }

    private suspend fun run() {
        var row: JobRegistry.Handle? = null
        var completed = false
        val self = currentCoroutineContext()[Job]
        try {
            withContext(io) {
                val library = library()
                val pending = library.sources().map { it.id to library.filesNeedingDetails(it.id, Int.MAX_VALUE) }
                val total = pending.sumOf { it.second.size }
                if (total == 0) return@withContext
                val listed = jobs.start(JobKind.AudioHash, onKill = { self?.cancel() }).also { row = it }
                var done = 0
                for ((sourceId, files) in pending) {
                    for (batch in files.chunked(DETAILS_BATCH)) {
                        readBatch(library, sourceId, batch) { listed.progress(++done, total) }
                    }
                }
            }
            completed = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The library couldn't be read or written. Nothing depends on this, and the next start tries again.
        } finally {
            row?.finish(stopped = !completed)
        }
    }

    private suspend fun readBatch(library: IshellCore.FileDetailsApi, sourceId: String, batch: List<IshellCore.FileRow>, onFile: () -> Unit) {
        val details = ArrayList<IshellCore.FileDetails>(batch.size)
        try {
            for (file in batch) {
                currentCoroutineContext().ensureActive()
                read(file)?.let(details::add)
                onFile()
            }
        } finally {
            if (details.isNotEmpty()) withContext(NonCancellable) {
                if (library.addFileDetails(sourceId, details) > 0) onRelinked()
            }
        }
    }
}

/**
 * Opens [file] and reads its details. A file with no hash (not a format the
 * core knows, cut short, or a provider that only streams) is recorded as
 * such, so that it isn't read again until it changes. No failure is reported:
 * the file plays and is found as before.
 */
fun readFileDetails(resolver: ContentResolver, file: IshellCore.FileRow): IshellCore.FileDetails? {
    val descriptor = try {
        resolver.openFileDescriptor(file.uri.toUri(), "r")
    } catch (_: FileNotFoundException) {
        null
    } catch (_: RuntimeException) { // SecurityException, IllegalArgumentException: the provider's way of saying it's gone.
        null
    } ?: return null
    return descriptor.use { open -> detailsOf(open, file) }
}

private fun detailsOf(open: ParcelFileDescriptor, file: IshellCore.FileRow): IshellCore.FileDetails? {
    val details = IshellCore.FileDetails(file.uri, file.size, file.mtime, audioHash = null, genres = null)
    if (open.statSize < 0) return details // A pipe: it can't be read twice, nor sought.
    if (file.size != null && open.statSize != file.size) return null // Changed since the scan.
    val hash = try {
        IshellCore.audioHash(open.fd)
    } catch (_: IshellCore.AudioHashError.Io) {
        return null
    } catch (_: IshellCore.AudioHashError) {
        null
    }
    return details.copy(audioHash = hash, genres = GenreReader.read(open.fileDescriptor))
}
