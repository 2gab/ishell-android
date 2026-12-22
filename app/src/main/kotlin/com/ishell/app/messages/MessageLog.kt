// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.messages

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A file the app couldn't read. */
data class UnreadableFile(val name: String, val source: Source) {
    enum class Source(val label: String) { Scan("scan"), Playback("play"), Wallpaper("wallpaper") }
}

/** What `:messages` lists. [unseen] is the modeline's `⚠ N`: files that failed since the list was last opened. */
data class Messages(val files: List<UnreadableFile> = emptyList(), val unseen: Int = 0)

/**
 * The files that failed to read, for `:messages` and the modeline's `⚠ N`
 * (docs/design.md §3.1). Kept in memory only. Thread-safe: scans report from
 * an IO thread, the player from Main.
 */
class MessageLog {
    private val _messages = MutableStateFlow(Messages())
    val messages: StateFlow<Messages> = _messages.asStateFlow()

    /** `:scan` tries again every file that couldn't be read, so the last answer no longer counts. */
    fun scanStarted() = forget(UnreadableFile.Source.Scan)

    /** Another picture took the place of [name], so it no longer matters that it couldn't be read. */
    fun wallpaperReplaced(name: String) = forget(UnreadableFile.Source.Wallpaper, name)

    private fun forget(source: UnreadableFile.Source, name: String? = null) = _messages.update { current ->
        val kept = current.files.filter { it.source != source || (name != null && it.name != name) }
        Messages(kept, current.unseen.coerceAtMost(kept.size))
    }

    /** The same file failing again in the same way isn't one more message. */
    fun report(file: UnreadableFile) = _messages.update { current ->
        if (file in current.files) current else Messages(current.files + file, current.unseen + 1)
    }

    /** `:messages` was opened: `⚠ N` goes away, the list stays. */
    fun markSeen() = _messages.update { it.copy(unseen = 0) }
}
