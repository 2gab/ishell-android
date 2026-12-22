// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.content.SharedPreferences
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import com.ishell.coreffi.IshellCore
import java.net.URLDecoder
import java.security.MessageDigest

/** A file as a listing shows it, without opening it. [mtime] in seconds; [path] only where the uri doesn't say it. */
data class ListedFile(val uri: String, val size: Long?, val mtime: Long?, val path: String? = null)

/** The same for the same files, whatever order they are listed in. */
internal fun signatureOf(files: List<ListedFile>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    files.sortedBy { it.uri }.forEach { digest.update("${it.uri}\t${it.size}\t${it.mtime}${it.path?.let { path -> "\t$path" }.orEmpty()}\n".toByteArray()) }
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

/** Where the file of each of [recordingIds] is, as the user would say it. */
internal suspend fun IshellCore.Library.placesOf(recordingIds: Set<String>): Map<String, String> =
    if (recordingIds.isEmpty()) {
        emptyMap()
    } else {
        sources().flatMap { files(it.id) }.filter { it.recordingId in recordingIds }.mapNotNull { file -> (file.path ?: displayPlace(file.uri))?.let { file.recordingId to it } }.toMap()
    }

/** A place as the core keeps it, a path or a uri: a document's uri becomes its path; `null` for any other uri, which says nothing. */
fun displayPlace(place: String): String? {
    if (!place.startsWith("content://")) return place
    val document = place.substringAfterLast("/document/", missingDelimiterValue = "").ifEmpty { return null }
    return rootPath(URLDecoder.decode(document.replace("+", "%2B"), "UTF-8"))
}

/** The files of [sourceId] already in the index with their tags. One that couldn't be read isn't in here: each scan tries it again. */
internal suspend fun IshellCore.Library.filesWithTags(sourceId: String): Set<ListedFile> =
    files(sourceId).filter { it.title != UNKNOWN_TITLE }.mapTo(HashSet()) { ListedFile(it.uri, it.size, it.mtime) }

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
