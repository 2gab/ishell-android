// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import com.ishell.app.library.LibraryLevel
import com.ishell.app.library.LibraryUiState
import com.ishell.app.library.ScanState
import com.ishell.app.modes.ContextPanel
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.modes.PlaylistSelection
import com.ishell.app.modes.PlaylistUiState
import com.ishell.app.stats.StatsPeriod
import com.ishell.coreffi.IshellCore

/**
 * What the modeline says (docs/design.md §3.1). One rule decides what may be
 * here: it never repeats something the mode's own screen already shows, so
 * there is no track title, time, queue or volume.
 */
data class ModelineState(
    /** `nick` from the config; `null` hides the segment. */
    val user: String?,
    val chip: Chip,
    val playlist: Playlist?,
    val transients: List<Transient>,
    /** The right end: what the mode has to add, or `null`. */
    val context: String?,
) {
    data class Chip(val label: String, val kind: Kind = Kind.Mode) {
        enum class Kind { Mode, Command, Locked }
    }

    /** [detached]: no playlist at all, but a loose queue with edits that only `:branch` saves. */
    data class Playlist(val name: String, val dirty: Boolean, val detached: Boolean = false)

    /** Shown only while it's happening. */
    sealed interface Transient {
        /** [percent] is `null` until the scan knows how many files there are. */
        data class Scan(val percent: Int?) : Transient
        data class Unreadable(val count: Int) : Transient
        data class Playback(val playing: Boolean) : Transient
    }

    /**
     * What fits in [widthDp], pure so it's unit-testable: the playlist's name
     * shrinks first (down to [NAME_MIN_CHARS]); then whole segments go, the
     * least important first: user, context, the play icon, the playlist. The
     * mode, a scan and files that can't be read always stay.
     */
    fun fitting(widthDp: Float, charDp: Float, iconDp: Float): ModelineState {
        fun ModelineState.fits(): Boolean {
            val name = playlist?.let { iconDp + ICON_GAP_DP + charDp * (minOf(it.name.length, NAME_MIN_CHARS) + if (it.dirty) 1 else 0) }
            val segments = listOfNotNull(user?.let { it.length * charDp }, chip.label.length * charDp, name, context?.let { it.length * charDp })
            val temporaries = transients.sumOf {
                val content = when (it) {
                    is Transient.Scan -> iconDp + ICON_GAP_DP + charDp * ("scan".length + (it.percent?.let { percent -> " $percent%".length } ?: 0))
                    is Transient.Unreadable -> charDp * (UNREADABLE_CHARS + it.count.toString().length)
                    is Transient.Playback -> iconDp
                }
                (content + TRANSIENT_PADDING_DP * 2).toDouble()
            }
            return segments.sum() + segments.size * (SEGMENT_PADDING_DP * 2 + ARROW_DP) + temporaries <= widthDp
        }
        val inOrder = listOf<ModelineState.() -> ModelineState>(
            { copy(user = null) },
            { copy(context = null) },
            { copy(transients = transients.filterNot { it is Transient.Playback }) },
            { copy(playlist = null) },
        )
        return inOrder.fold(this) { state, shorter -> if (state.fits()) state else state.shorter() }
    }

    companion object {
        const val SEGMENT_PADDING_DP = 7f
        const val ARROW_DP = 9f
        const val TRANSIENT_PADDING_DP = 5f
        private const val ICON_GAP_DP = 5f
        private const val NAME_MIN_CHARS = 4

        /** `⚠ `: the sign is wider than a character. */
        private const val UNREADABLE_CHARS = 3

        fun chip(mode: Int, editing: Boolean, locked: Boolean): Chip = when {
            locked -> Chip("LOCKED", Chip.Kind.Locked)
            editing -> Chip("CMD", Chip.Kind.Command)
            else -> Chip(ModeRegistry.chipOf(mode))
        }

        /** A loose queue nobody edited has nothing to say. */
        fun playlist(worktree: IshellCore.Worktree, detachedEdited: Boolean): Playlist? {
            val checkedOut = worktree.checkedOut
            return when {
                checkedOut != null -> Playlist(checkedOut.name, worktree.dirty)
                detachedEdited -> Playlist("detached", dirty = true, detached = true)
                else -> null
            }
        }

        fun transients(mode: Int, scan: ScanState, unreadable: Int, hasTrack: Boolean, isPlaying: Boolean): List<Transient> = buildList {
            if (scan is ScanState.Scanning) {
                add(Transient.Scan(if (scan.total > 0) (scan.scanned.toLong() * 100 / scan.total).toInt().coerceIn(0, 100) else null))
            }
            if (unreadable > 0) add(Transient.Unreadable(unreadable))
            // The home and the player show the track themselves.
            if (hasTrack && mode != ModeRegistry.HOME && mode != ModeRegistry.PLAYER) add(Transient.Playback(isPlaying))
        }

        fun context(mode: Int, library: LibraryUiState, playlists: PlaylistUiState, checkedOutId: String?, period: StatsPeriod, year: Int): String? = when (mode) {
            ModeRegistry.LIBRARY -> libraryContext(library)
            ModeRegistry.PLAYLIST -> comparedPlaylist(playlists, checkedOutId)?.let { "vs $it" }
            ModeRegistry.STATS -> when (period) {
                StatsPeriod.Week -> "7d"
                StatsPeriod.Month -> "30d"
                StatsPeriod.Year -> year.toString()
                StatsPeriod.All -> "all"
            }
            else -> null
        }

        /** Where in the library and how many there: the names themselves are in the screen's own path. */
        private fun libraryContext(library: LibraryUiState): String? {
            if (!library.permissionGranted || library.artists.isEmpty()) return null
            return when (library.level) {
                LibraryLevel.Artists -> "artistas · ${library.artists.size}"
                is LibraryLevel.Albums -> "álbuns · ${library.albums.size}"
                is LibraryLevel.Tracks -> "faixas · ${library.tracks.size}"
            }
        }

        private fun comparedPlaylist(state: PlaylistUiState, checkedOutId: String?): String? {
            val selected = (state.selection as? PlaylistSelection.PlaylistSel)?.playlistId ?: return null
            if (selected == checkedOutId || state.contextPanel !is ContextPanel.DiffView) return null
            return state.playlists.firstOrNull { it.id == selected }?.name
        }
    }
}
