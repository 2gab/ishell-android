// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import android.content.Context
import androidx.core.content.edit

private const val PREFS_NAME = "ishell_playlist"
private const val KEY_AUTOSAVE = "autosave"

/**
 * The autosave preference (docs/design.md §6.3 item 5): on by default, a
 * dirty worktree with a checked-out playlist gets committed automatically
 * instead of requiring manual `:w`. Backed by plain [android.content.SharedPreferences]
 * (same pattern as `LibraryViewModel`'s own scan-timestamp prefs) rather than
 * `ishell-core`'s own config store, since mode `C`/`config.toml` (docs/design.md
 * §6.9) isn't wired up to this app yet — this is a placeholder for the single
 * key that future config mode should read/write once it exists; replace this
 * object wholesale when it does, not extend it.
 */
object PlaylistSettings {
    fun autosaveEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_AUTOSAVE, true)

    fun setAutosaveEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putBoolean(KEY_AUTOSAVE, enabled) }
    }
}
