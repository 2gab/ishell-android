// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Whether the loose queue was edited by hand, kept across launches like the
 * queue itself (docs/design.md §6.3). The core can't tell: its `dirty`
 * compares with the base commit, so an album just played is dirty too.
 */
interface DetachedEdits {
    suspend fun load(): Boolean
    suspend fun save(edited: Boolean)

    /** Forgets everything; for tests that don't care. */
    object None : DetachedEdits {
        override suspend fun load() = false
        override suspend fun save(edited: Boolean) = Unit
    }
}

class PrefsDetachedEdits(context: Context) : DetachedEdits {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override suspend fun load() = withContext(Dispatchers.IO) { prefs.getBoolean(KEY, false) }

    /** On disk before returning, as the core's own writes are. */
    override suspend fun save(edited: Boolean) {
        withContext(Dispatchers.IO) { prefs.edit(commit = true) { putBoolean(KEY, edited) } }
    }

    companion object {
        const val PREFS_NAME = "ishell_queue"
        private const val KEY = "detached_edited"
    }
}
