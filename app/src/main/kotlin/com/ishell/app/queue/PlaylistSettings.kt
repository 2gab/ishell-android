// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import android.content.Context
import com.ishell.app.config.IshellConfig

private const val LEGACY_PREFS_NAME = "ishell_playlist"
private const val LEGACY_KEY_AUTOSAVE = "autosave"

/**
 * Playlist-mode settings (docs/design.md §6.3 item 5), read from the
 * `[playlist]` section of `config.toml` (mode `C`, §6.9): whether autosave
 * is on, and how long a dirty worktree waits before it's committed. A plain
 * wrapper over a config getter, so [QueueController] keeps taking simple
 * lambdas and a test can drive it from any [IshellConfig].
 */
class PlaylistSettings(private val config: () -> IshellConfig) {
    fun autosaveEnabled(): Boolean = config().autosave

    fun autosaveDelayMs(): Long = config().autosaveIntervalS * 1_000L

    companion object {
        /**
         * Before `config.toml`, autosave lived in SharedPreferences; on the
         * first run with a config file, carry a user's `off` over instead of
         * silently turning autosave back on.
         */
        fun migrateLegacy(context: Context, config: IshellConfig): IshellConfig {
            val prefs = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.contains(LEGACY_KEY_AUTOSAVE)) return config
            return config.copy(autosave = prefs.getBoolean(LEGACY_KEY_AUTOSAVE, true))
        }
    }
}
