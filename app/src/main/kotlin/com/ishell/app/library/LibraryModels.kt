// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import com.ishell.coreffi.IshellCore

/** Where in the artists -> albums -> tracks hierarchy the library mode's cursor currently is (docs/design.md §6.4). */
sealed interface LibraryLevel {
    data object Artists : LibraryLevel
    data class Albums(val artist: String) : LibraryLevel
    data class Tracks(val artist: String, val album: String?) : LibraryLevel
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Scanning(val scanned: Int, val total: Int) : ScanState
    data class Done(val summary: IshellCore.ScanSummary) : ScanState
    data class Failed(val message: String) : ScanState
}

/**
 * Everything [com.ishell.app.ui.modes.LibraryMode] needs to render. [artists]
 * is always the full top-level list (doubles as the parent column at
 * [LibraryLevel.Albums]); [albums] is either the current column
 * ([LibraryLevel.Albums]) or the landscape "next" peek column at
 * [LibraryLevel.Artists]; [tracks] is either the current column
 * ([LibraryLevel.Tracks]) or the peek column at [LibraryLevel.Albums] — same
 * lazy-one-level-ahead shape `ranger` itself uses.
 */
data class LibraryUiState(
    val permissionGranted: Boolean = true,
    val scanState: ScanState = ScanState.Idle,
    val level: LibraryLevel = LibraryLevel.Artists,
    val artists: List<IshellCore.ArtistRow> = emptyList(),
    val albums: List<IshellCore.AlbumRow> = emptyList(),
    val tracks: List<IshellCore.TrackRow> = emptyList(),
    val selectedIndex: Int = 0,
    val sources: List<IshellCore.SourceRow> = emptyList(),
) {
    val breadcrumb: String
        get() = when (val level = level) {
            LibraryLevel.Artists -> "~/music"
            is LibraryLevel.Albums -> "~/music/${level.artist}"
            is LibraryLevel.Tracks -> "~/music/${level.artist}/${level.album ?: "unknown album"}"
        }

    /** The track the bottom `preview` pane shows — only meaningful once a track is actually selected. */
    val previewTrack: IshellCore.TrackRow?
        get() = if (level is LibraryLevel.Tracks) tracks.getOrNull(selectedIndex) else null

    val isLibraryEmpty: Boolean
        get() = level == LibraryLevel.Artists && scanState !is ScanState.Scanning && artists.isEmpty()

    /** One-line summary for the `:sources` echo/pane. */
    val sourcesSummary: String
        get() = sources.joinToString(", ") { source ->
            when (source.kind) {
                IshellCore.SourceKind.MediaStore -> "mediastore"
                IshellCore.SourceKind.SafTree -> "folder:${source.root.substringAfterLast('/')}"
                IshellCore.SourceKind.File -> "file:${source.root.substringAfterLast('/')}"
            }
        }
}
