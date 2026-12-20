// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.content.SharedPreferences
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import com.ishell.coreffi.IshellCore
import java.security.MessageDigest

/** A file as a listing shows it, without opening it. [mtime] in seconds. */
data class ListedFile(val uri: String, val size: Long?, val mtime: Long?)

/** The same for the same files, whatever order they are listed in. */
internal fun signatureOf(files: List<ListedFile>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    files.sortedBy { it.uri }.forEach { digest.update("${it.uri}\t${it.size}\t${it.mtime}\n".toByteArray()) }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * What each source looked like in its last finished scan, by source id: an
 * automatic scan leaves alone the sources that still look the same.
 */
class ScanSignatures(private val prefs: SharedPreferences) {
    operator fun get(sourceId: String): String? = prefs.getString(PREFIX + sourceId, null)

    operator fun set(sourceId: String, signature: String) = prefs.edit { putString(PREFIX + sourceId, signature) }

    fun forget(sourceId: String) = prefs.edit { remove(PREFIX + sourceId) }

    private companion object {
        const val PREFIX = "signature_"
    }
}

/**
 * The files of [sourceId] already in the index with their tags. The core has
 * no query for it, so this walks the artists; it only runs when a folder
 * changed. A file that couldn't be read isn't in here: each scan tries it again.
 */
internal suspend fun IshellCore.Library.filesWithTags(sourceId: String): Set<ListedFile> = buildSet {
    for (artist in artists()) {
        for (album in albums(artist.name)) {
            for (track in tracks(artist.name, album.title)) {
                if (track.title == UNKNOWN_TITLE) continue
                locations(track.id).forEach { if (it.sourceId == sourceId) add(ListedFile(it.uri, it.size, it.mtime)) }
            }
        }
    }
}

/** The title of a file without one, or that couldn't be read. */
internal const val UNKNOWN_TITLE = "unknown title"

/** The last name in a document's (or a folder's) id: `1A2B-3C4D:Music/vinis` → `vinis`; a whole card, `1A2B-3C4D:`, stays as it is. */
internal fun documentName(uri: String): String = nameInDocumentId(
    runCatching {
        val parsed = uri.toUri()
        if (parsed.pathSegments.size > 2) DocumentsContract.getDocumentId(parsed) else DocumentsContract.getTreeDocumentId(parsed)
    }.getOrDefault(uri),
)

internal fun nameInDocumentId(id: String): String {
    val last = id.trimEnd('/').substringAfterLast('/')
    return last.substringAfter(':').ifEmpty { last }
}
