// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Embedded cover art, read lazily and cached (docs/design.md §6.4 preview
 * pane) — reading every track's art eagerly would stall a 10k-track scroll.
 * Keyed by the track's location URI, not its recording id, since that's what
 * [MediaMetadataRetriever] actually opens.
 */
object LibraryCoverCache {

    /** Wraps the (possibly-null) art so [LruCache] — which can't store a `null` value itself — still distinguishes "no art" from "not cached yet". */
    private class Entry(val bytes: ByteArray?)

    private val cache = LruCache<String, Entry>(64)

    suspend fun load(context: Context, trackUri: String): ByteArray? {
        cache.get(trackUri)?.let { return it.bytes }
        return withContext(Dispatchers.IO) {
            cache.get(trackUri)?.bytes ?: readEmbeddedArt(context, trackUri).also { cache.put(trackUri, Entry(it)) }
        }
    }

    private fun readEmbeddedArt(context: Context, trackUri: String): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, trackUri.toUri())
            retriever.embeddedPicture
        } catch (e: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
    }
}
