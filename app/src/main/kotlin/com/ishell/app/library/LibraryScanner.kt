// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.ishell.app.codecLabel
import com.ishell.coreffi.IshellCore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** Batch size for `Library.upsertBatch` (docs/design.md library scanner spec, level 1). */
private const val SCAN_BATCH_SIZE = 500

/** Files read between two progress reports of a SAF scan, where each file is opened for its tags. */
private const val SAF_PROGRESS_STEP = 10

/**
 * Walks MediaStore and SAF-tree sources, feeding [IshellCore.Library] in
 * batches of [SCAN_BATCH_SIZE] (docs/adr/0006 level 1). Cooperatively
 * cancellable: every row checks [coroutineContext] so a caller that cancels
 * this coroutine (e.g. a newer scan request superseding this one — see
 * `LibraryViewModel`) stops promptly instead of finishing an in-flight walk.
 */
object LibraryScanner {

    suspend fun scanMediaStore(
        context: Context,
        library: IshellCore.Library,
        onProgress: suspend (scanned: Int, total: Int) -> Unit,
    ): IshellCore.ScanSummary {
        val scan = library.beginScan(
            // "external", same value as MediaStore.VOLUME_EXTERNAL -- that constant is API 29+
            // (lint: InlinedApi) and this module's minSdk is 26; the literal is exactly as stable.
            IshellCore.SourceDescriptor(kind = IshellCore.SourceKind.MediaStore, root = "external"),
        )
        var scanned = 0
        queryMediaStoreAudio(context).use { cursor ->
            val total = cursor.count
            val batch = ArrayList<IshellCore.ScannedTrack>(SCAN_BATCH_SIZE)
            while (cursor.moveToNext()) {
                coroutineContext.ensureActive()
                batch += cursor.toMediaStoreColumns().toScannedTrack()
                if (batch.size >= SCAN_BATCH_SIZE) {
                    library.upsertBatch(scan, batch)
                    scanned += batch.size
                    batch.clear()
                    onProgress(scanned, total)
                }
            }
            if (batch.isNotEmpty()) {
                library.upsertBatch(scan, batch)
                scanned += batch.size
                onProgress(scanned, total)
            }
        }
        return library.finishScan(scan)
    }

    suspend fun scanSafTree(
        context: Context,
        library: IshellCore.Library,
        treeUri: Uri,
        onUnreadable: (name: String) -> Unit = {},
        onProgress: suspend (scanned: Int, total: Int) -> Unit,
    ): IshellCore.ScanSummary {
        val total = countSafAudioFiles(context, treeUri)
        val scan = library.beginScan(
            IshellCore.SourceDescriptor(kind = IshellCore.SourceKind.SafTree, root = treeUri.toString()),
        )
        var scanned = 0
        val batch = ArrayList<IshellCore.ScannedTrack>(SCAN_BATCH_SIZE)

        suspend fun walk(docId: String) {
            coroutineContext.ensureActive()
            queryChildren(context, treeUri, docId)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modifiedIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    val childId = cursor.getString(idIdx)
                    val mime = cursor.getString(mimeIdx)
                    when {
                        mime == DocumentsContract.Document.MIME_TYPE_DIR -> walk(childId)
                        mime != null && mime.startsWith("audio/") -> {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val size = cursor.getLongOrNull(sizeIdx)
                            val modifiedMs = cursor.getLongOrNull(modifiedIdx)
                            batch += readSafTrack(context, docUri, size, modifiedMs?.div(1000)) { onUnreadable(childId.substringAfterLast('/')) }
                            if (batch.size >= SCAN_BATCH_SIZE) {
                                library.upsertBatch(scan, batch)
                                scanned += batch.size
                                batch.clear()
                                onProgress(scanned, total)
                            } else if (batch.size % SAF_PROGRESS_STEP == 0) {
                                onProgress(scanned + batch.size, total)
                            }
                        }
                    }
                }
            }
        }

        walk(DocumentsContract.getTreeDocumentId(treeUri))
        if (batch.isNotEmpty()) {
            library.upsertBatch(scan, batch)
            scanned += batch.size
            onProgress(scanned, total)
        }
        return library.finishScan(scan)
    }

    /** Counts audio documents under [treeUri] up front, so SAF progress can show "scanned/total" like MediaStore's. */
    private suspend fun countSafAudioFiles(context: Context, treeUri: Uri): Int {
        var count = 0
        suspend fun walk(docId: String) {
            coroutineContext.ensureActive()
            queryChildren(context, treeUri, docId)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(idIdx)
                    val mime = cursor.getString(mimeIdx)
                    when {
                        mime == DocumentsContract.Document.MIME_TYPE_DIR -> walk(childId)
                        mime != null && mime.startsWith("audio/") -> count++
                    }
                }
            }
        }
        walk(DocumentsContract.getTreeDocumentId(treeUri))
        return count
    }

    private fun queryChildren(context: Context, treeUri: Uri, docId: String): Cursor? =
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
    private fun readSafTrack(context: Context, uri: Uri, size: Long?, mtimeSeconds: Long?, onUnreadable: () -> Unit): IshellCore.ScannedTrack {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            fun meta(key: Int): String? = retriever.extractMetadata(key)
            val mime = meta(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            IshellCore.ScannedTrack(
                uri = uri.toString(),
                title = meta(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: "unknown title",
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
                size = size,
                mtime = mtimeSeconds,
                mbid = null,
            )
        } catch (e: RuntimeException) {
            // A file MediaMetadataRetriever can't parse is still indexed, untagged, rather than dropped.
            onUnreadable()
            IshellCore.ScannedTrack(uri = uri.toString(), title = "unknown title", size = size, mtime = mtimeSeconds)
        } finally {
            retriever.release()
        }
    }

    private fun queryMediaStoreAudio(context: Context): Cursor {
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
        )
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
    )

    private fun Cursor.getStringOrNull(index: Int): String? = if (index < 0 || isNull(index)) null else getString(index)
    private fun Cursor.getIntOrNull(index: Int): Int? = if (index < 0 || isNull(index)) null else getInt(index)
    private fun Cursor.getLongOrNull(index: Int): Long? = if (index < 0 || isNull(index)) null else getLong(index)
}
