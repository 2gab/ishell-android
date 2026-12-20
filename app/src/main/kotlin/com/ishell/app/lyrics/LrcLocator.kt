// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Finds the `.lrc` with the same base name as an audio file, in the same
 * folder (docs/design.md §6.6), through the access the library already
 * has — never a new permission:
 *
 * - **SAF tree** tracks (`content://…/tree/…/document/…`): the sibling is
 *   looked up among the parent folder's children under the same persisted
 *   tree grant the scanner uses.
 * - **MediaStore** tracks: the file's path is mapped into any persisted
 *   SAF tree that covers its folder (external storage provider ids are
 *   `volume:relative/path`); failing that, a direct file read, which only
 *   succeeds where the storage permission still covers non-media files
 *   (API ≤ 32). On API 33+ a MediaStore-only library therefore needs the
 *   folder added once via `:library add` for `.lrc` files to be visible —
 *   `READ_MEDIA_AUDIO` deliberately doesn't cover text files.
 * - `file://` URIs: read directly.
 *
 * Reads at most [MAX_LRC_BYTES]; anything bigger isn't lyrics.
 */
class LrcLocator(private val context: Context) {

    fun find(audioUri: String): LrcLookup {
        val uri = audioUri.toUri()
        return try {
            when {
                uri.scheme == "file" -> fromFile(File(uri.path ?: return LrcLookup(null, null)))
                isTreeDocument(uri) -> fromTreeDocument(uri)
                uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY -> fromMediaStore(uri)
                else -> LrcLookup(null, null)
            }
        } catch (_: SecurityException) {
            LrcLookup(null, null)
        } catch (_: IOException) {
            LrcLookup(null, null)
        } catch (_: IllegalArgumentException) {
            LrcLookup(null, null)
        }
    }

    /**
     * `content://…/tree/<id>/document/<id>`. `DocumentsContract.isDocumentUri`
     * won't do: since Android 11 it answers no for a provider that belongs to
     * an app this one can't see, even with the folder's grant in hand.
     */
    private fun isTreeDocument(uri: Uri): Boolean = uri.scheme == "content" &&
        uri.pathSegments.let { it.size == 4 && it[0] == "tree" && it[2] == "document" }

    private fun fromTreeDocument(uri: Uri): LrcLookup {
        val resolver = context.contentResolver
        val treeUri = DocumentsContract.buildTreeDocumentUri(uri.authority, DocumentsContract.getTreeDocumentId(uri))
        val name = queryDisplayName(uri) ?: DocumentsContract.getDocumentId(uri).substringAfterLast('/')
        val expected = lrcNameFor(name)
        val parentId = DocumentsContract.findDocumentPath(resolver, uri)?.path?.dropLast(1)?.lastOrNull()
            ?: DocumentsContract.getDocumentId(uri).takeIf { '/' in it }?.substringBeforeLast('/')
            ?: return LrcLookup(expected, null)
        return LrcLookup(expected, readChild(treeUri, parentId, expected))
    }

    private fun fromMediaStore(uri: Uri): LrcLookup {
        @Suppress("DEPRECATION") // DATA is still readable and the only full path MediaStore gives.
        val projection = arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DISPLAY_NAME)
        val (path, name) = context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return LrcLookup(null, null)
            cursor.getString(0) to cursor.getString(1)
        } ?: return LrcLookup(null, null)
        val expected = (name ?: path?.substringAfterLast('/'))?.let(::lrcNameFor)
        if (path == null || expected == null) return LrcLookup(expected, null)
        val folder = path.substringBeforeLast('/')
        fromPersistedTrees(folder, expected)?.let { return LrcLookup(expected, it) }
        return LrcLookup(expected, readFile(File(folder, expected)))
    }

    private fun fromFile(file: File): LrcLookup {
        val expected = lrcNameFor(file.name)
        return LrcLookup(expected, readFile(File(file.parentFile, expected)))
    }

    /** Maps `/storage/emulated/0/Music/x` onto a persisted `primary:Music` tree (external storage provider), if there is one. */
    private fun fromPersistedTrees(folder: String, lrcName: String): ByteArray? {
        for (permission in context.contentResolver.persistedUriPermissions) {
            if (!permission.isReadPermission) continue
            val tree = permission.uri
            if (tree.authority != EXTERNAL_STORAGE_AUTHORITY) continue
            val treeId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: continue
            val volume = treeId.substringBefore(':')
            val root = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
            val treePath = treeId.substringAfter(':', "").trim('/')
            val treeFolder = if (treePath.isEmpty()) root else "$root/$treePath"
            if (folder != treeFolder && !folder.startsWith("$treeFolder/")) continue
            val relative = folder.removePrefix(root).trim('/')
            val parentId = if (relative.isEmpty()) "$volume:" else "$volume:$relative"
            readChild(tree, parentId, lrcName)?.let { return it }
        }
        return null
    }

    /** The bytes of [parentId]'s child named [name] (case-insensitive) in [treeUri], or `null`. */
    private fun readChild(treeUri: Uri, parentId: String, name: String): ByteArray? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val childId = context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
            var found: String? = null
            while (found == null && cursor.moveToNext()) {
                if (cursor.getString(1).equals(name, ignoreCase = true)) found = cursor.getString(0)
            }
            found
        } ?: return null
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
        return context.contentResolver.openInputStream(documentUri)?.use(::readCapped)
    }

    private fun queryDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun readFile(file: File): ByteArray? =
        try {
            if (file.isFile && file.canRead()) file.inputStream().use(::readCapped) else null
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }

    private fun readCapped(input: InputStream): ByteArray? {
        // Not InputStream.readNBytes: that's API 33, minSdk is 26.
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > MAX_LRC_BYTES) return null
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_LRC_BYTES = 512 * 1024
        private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

        /** `faixa.flac` → `faixa.lrc`; a name with no extension just gains one. */
        fun lrcNameFor(audioName: String): String {
            val dot = audioName.lastIndexOf('.')
            val base = if (dot > 0) audioName.substring(0, dot) else audioName
            return "$base.lrc"
        }
    }
}
