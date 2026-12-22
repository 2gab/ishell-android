// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import com.ishell.app.codecLabel
import com.ishell.coreffi.IshellCore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** Batch size for `Library.upsertBatch` (docs/design.md library scanner spec, level 1). */
private const val SCAN_BATCH_SIZE = 500

/** The fewest files between two progress reports. */
private const val PROGRESS_STEP = 10

// "external", same value as MediaStore.VOLUME_EXTERNAL -- that constant is API 29+
// (lint: InlinedApi) and this module's minSdk is 26; the literal is exactly as stable.
private val MEDIA_STORE = IshellCore.SourceDescriptor(kind = IshellCore.SourceKind.MediaStore, root = "external")

/** What makes a file's path: folder, ending in `/`, and name; before API 29, only the whole of it. */
@Suppress("DEPRECATION")
private val PATH_COLUMNS = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    arrayOf(MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.DISPLAY_NAME)
} else {
    arrayOf(MediaStore.Audio.Media.DATA)
}

/** A source to scan, its files already listed. [scan] writes them to the index. */
class PendingScan internal constructor(
    val source: IshellCore.SourceDescriptor,
    private val write: suspend (onProgress: suspend (scanned: Int, total: Int) -> Unit) -> IshellCore.ScanSummary,
) {
    suspend fun scan(onProgress: suspend (scanned: Int, total: Int) -> Unit): IshellCore.ScanSummary = write(onProgress)
}

/**
 * Reads MediaStore and the folders the user added, feeding [IshellCore.Library]
 * in batches of [SCAN_BATCH_SIZE] (docs/adr/0006 level 1).
 *
 * Incremental in two steps (docs/design.md §6.4). [pending] only lists the
 * files, and drops the sources that look as they did in their last scan. In
 * the others, only the new or changed files are opened for their tags.
 *
 * Cooperatively cancellable: every file checks [coroutineContext], so a
 * caller that cancels this coroutine stops promptly.
 */
class LibraryScanner(
    private val context: Context,
    private val library: IshellCore.Library,
    private val signatures: ScanSignatures,
    private val onUnreadable: (name: String) -> Unit = {},
) {
    /**
     * MediaStore and every added folder, with [force]; else only the ones that changed.
     * A folder that can't be listed (its card is out) stays as it is in the index, and [force] reports it.
     */
    suspend fun pending(force: Boolean): List<PendingScan> {
        val sources = library.sources()
        val pending = ArrayList<PendingScan>()
        mediaStore().let { (scan, signature) ->
            if (force || changed(sources, scan.source, signature)) pending += scan
        }
        for (source in sources) {
            if (source.kind != IshellCore.SourceKind.SafTree) continue
            val files = listFolder(source.root.toUri())
            if (files == null) {
                if (force) onUnreadable(documentName(source.root))
            } else if (force || signatures[source.id] != signatureOf(files)) {
                pending += folder(source.root, files)
            }
        }
        return pending
    }

    private fun changed(sources: List<IshellCore.SourceRow>, of: IshellCore.SourceDescriptor, signature: String): Boolean {
        val known = sources.firstOrNull { it.kind == of.kind && it.root == of.root } ?: return true
        return signatures[known.id] != signature
    }

    private suspend fun mediaStore(): Pair<PendingScan, String> {
        val tracks = queryMediaStoreAudio().use { cursor ->
            ArrayList<IshellCore.ScannedTrack>(cursor.count).apply {
                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    add(cursor.toMediaStoreColumns().toScannedTrack())
                }
            }
        }
        val signature = signatureOf(tracks.map { ListedFile(it.uri, it.size, it.mtime, it.path) })
        val scan = PendingScan(MEDIA_STORE) { onProgress -> index(MEDIA_STORE, signature, tracks.size, onProgress) { tracks[it] } }
        return scan to signature
    }

    /** The folder the user just added; `null` if it can't be listed. */
    suspend fun newFolder(treeUri: Uri): PendingScan? {
        val files = listFolder(treeUri)
        if (files == null) onUnreadable(documentName(treeUri.toString()))
        return files?.let { folder(treeUri.toString(), it) }
    }

    private fun folder(root: String, files: List<ListedFile>) =
        PendingScan(IshellCore.SourceDescriptor(IshellCore.SourceKind.SafTree, root)) { onProgress -> scanFolder(root, files, onProgress) { readTags(it) } }

    /** Opens, through [readTags], only the files whose tags the index doesn't have yet; `null` from it is a file that couldn't be read. */
    internal suspend fun scanFolder(
        root: String,
        files: List<ListedFile>,
        onProgress: suspend (scanned: Int, total: Int) -> Unit = { _, _ -> },
        readTags: (ListedFile) -> IshellCore.ScannedTrack?,
    ): IshellCore.ScanSummary {
        val source = IshellCore.SourceDescriptor(IshellCore.SourceKind.SafTree, root)
        val known = library.sources().firstOrNull { it.kind == source.kind && it.root == root }?.let { library.filesWithTags(it.id) }.orEmpty()
        return index(source, signatureOf(files), files.size, onProgress) { position ->
            val file = files[position]
            // The core only marks an unchanged file as seen, so what goes in as its title doesn't matter.
            // One that can't be read is still indexed, untagged, rather than dropped.
            val unread = IshellCore.ScannedTrack(uri = file.uri, title = UNKNOWN_TITLE, size = file.size, mtime = file.mtime)
            if (file in known) unread else readTags(file) ?: unread
        }
    }

    private suspend fun index(
        source: IshellCore.SourceDescriptor,
        signature: String,
        total: Int,
        onProgress: suspend (scanned: Int, total: Int) -> Unit,
        track: (Int) -> IshellCore.ScannedTrack,
    ): IshellCore.ScanSummary {
        val scan = library.beginScan(source)
        val progressStep = maxOf(PROGRESS_STEP, total / 100)
        val batch = ArrayList<IshellCore.ScannedTrack>(SCAN_BATCH_SIZE)
        repeat(total) { position ->
            coroutineContext.ensureActive()
            batch += track(position)
            val scanned = position + 1
            if (batch.size == SCAN_BATCH_SIZE || scanned == total) {
                library.upsertBatch(scan, batch)
                batch.clear()
            }
            if (scanned % progressStep == 0 || scanned == total) onProgress(scanned, total)
        }
        val summary = library.finishScan(scan)
        library.sources().firstOrNull { it.kind == source.kind && it.root == source.root }?.let { signatures[it.id] = signature }
        return summary
    }

    /** Every audio file under [treeUri], subfolders included; `null` if any folder of it can't be listed, since what's missing would count as deleted. */
    private suspend fun listFolder(treeUri: Uri): List<ListedFile>? {
        val files = ArrayList<ListedFile>()
        val folders = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(treeUri)))
        while (folders.isNotEmpty()) {
            coroutineContext.ensureActive()
            val cursor = try {
                queryChildren(treeUri, folders.removeFirst())
            } catch (_: RuntimeException) { // SecurityException, IllegalArgumentException: the provider's way of saying it's gone.
                null
            } ?: return null
            cursor.use {
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    val mime = cursor.getStringOrNull(1) ?: continue
                    when {
                        mime == DocumentsContract.Document.MIME_TYPE_DIR -> folders += id
                        mime.startsWith("audio/") -> files += ListedFile(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString(),
                            size = cursor.getLongOrNull(2),
                            mtime = cursor.getLongOrNull(3)?.div(1000),
                        )
                    }
                }
            }
        }
        return files
    }

    private fun queryChildren(treeUri: Uri, docId: String): Cursor? =
        context.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId),
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null,
            null,
            null,
        )

    /** Tags read here, and only here (ADR 0006 level 1 / docs/design.md scanner spec) — MediaStore's own columns cover the MediaStore path above. */
    private fun readTags(file: ListedFile): IshellCore.ScannedTrack? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, file.uri.toUri())
            fun meta(key: Int): String? = retriever.extractMetadata(key)
            val mime = meta(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            IshellCore.ScannedTrack(
                uri = file.uri,
                title = meta(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: UNKNOWN_TITLE,
                artist = meta(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() },
                album = meta(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() },
                albumArtist = meta(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.takeIf { it.isNotBlank() },
                trackNo = meta(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore("/")?.toIntOrNull(),
                discNo = meta(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)?.substringBefore("/")?.toIntOrNull(),
                year = meta(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull()
                    ?: meta(MediaMetadataRetriever.METADATA_KEY_DATE)?.take(4)?.toIntOrNull(),
                durationMs = meta(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                codec = codecLabel(mime),
                bitrate = meta(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull(),
                sampleRate = null, // MediaMetadataRetriever has no reliable sample-rate key either.
                size = file.size,
                mtime = file.mtime,
                mbid = null,
            )
        } catch (_: RuntimeException) {
            onUnreadable(documentName(file.uri))
            null
        } finally {
            retriever.release()
        }
    }

    private fun queryMediaStoreAudio(): Cursor {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.BITRATE,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
        ) + PATH_COLUMNS
        return requireNotNull(
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null,
            ),
        ) { "MediaStore query returned null — missing READ_MEDIA_AUDIO/READ_EXTERNAL_STORAGE?" }
    }

    private fun Cursor.toMediaStoreColumns(): MediaStoreTrackColumns = MediaStoreTrackColumns(
        id = getLong(getColumnIndexOrThrow(MediaStore.Audio.Media._ID)),
        title = getStringOrNull(getColumnIndex(MediaStore.Audio.Media.TITLE)),
        artist = getStringOrNull(getColumnIndex(MediaStore.Audio.Media.ARTIST)),
        album = getStringOrNull(getColumnIndex(MediaStore.Audio.Media.ALBUM)),
        albumArtist = getStringOrNull(getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)),
        track = getIntOrNull(getColumnIndex(MediaStore.Audio.Media.TRACK)),
        year = getIntOrNull(getColumnIndex(MediaStore.Audio.Media.YEAR)),
        durationMs = getLongOrNull(getColumnIndex(MediaStore.Audio.Media.DURATION)),
        mimeType = getStringOrNull(getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)),
        bitrate = getIntOrNull(getColumnIndex(MediaStore.Audio.Media.BITRATE)),
        size = getLongOrNull(getColumnIndex(MediaStore.Audio.Media.SIZE)),
        dateModifiedSeconds = getLongOrNull(getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)),
        path = PATH_COLUMNS.joinToString("") { getStringOrNull(getColumnIndex(it)).orEmpty() },
    )

    private fun Cursor.getStringOrNull(index: Int): String? = if (index < 0 || isNull(index)) null else getString(index)
    private fun Cursor.getIntOrNull(index: Int): Int? = if (index < 0 || isNull(index)) null else getInt(index)
    private fun Cursor.getLongOrNull(index: Int): Long? = if (index < 0 || isNull(index)) null else getLong(index)
}
