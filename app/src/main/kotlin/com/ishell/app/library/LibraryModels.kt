// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import com.ishell.app.command.Echo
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
 * [LibraryLevel.Albums]); [albums] is the current column at
 * [LibraryLevel.Albums] (and the parent column at [LibraryLevel.Tracks]);
 * [tracks] is the current column at [LibraryLevel.Tracks]. [playingTrackId]/
 * [playingArtist]/[playingAlbum] identify whatever the player is currently on
 * — possibly in a different artist/album than the one being browsed — so the
 * tracks column can mark it with `▶` and the artist/album columns with a
 * discrete `•`, docs/design.md §6.4.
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
    val playingTrackId: String? = null,
    val playingArtist: String? = null,
    val playingAlbum: String? = null,
    /** Play count/last play for the preview pane (docs/design.md §6.4) — for [PreviewPlays.recordingId], which may lag [previewTrack] for a moment. */
    val previewPlays: PreviewPlays? = null,
) {
    val breadcrumb: String
        get() = when (val level = level) {
            LibraryLevel.Artists -> "~/music"
            is LibraryLevel.Albums -> "~/music/${level.artist}"
            is LibraryLevel.Tracks -> "~/music/${level.artist}/${level.album ?: "unknown album"}"
        }

    /** Echo for landing here from another mode (a `stats` top row): the same path the library's breadcrumb shows. */
    val openedEcho: Echo
        get() = Echo(commandText = ": $breadcrumb", announcement = "library, $breadcrumb")

    /** The track the bottom `preview` pane shows — only meaningful once a track is actually selected. */
    val previewTrack: IshellCore.TrackRow?
        get() = if (level is LibraryLevel.Tracks) tracks.getOrNull(selectedIndex) else null

    val isLibraryEmpty: Boolean
        get() = level == LibraryLevel.Artists && scanState !is ScanState.Scanning && artists.isEmpty()

    /** The folders the user added, in the order of `:library ls`. The device's own music comes before them, as 1. */
    val addedRoots: List<IshellCore.SourceRow>
        get() = sources.filter { it.kind == IshellCore.SourceKind.SafTree }
}

/** The number of the first added folder in `:library ls`. */
const val FIRST_ADDED_ROOT = 2

/** `:library ls`: name and description of each root, numbered as `:library rm` takes them. */
fun rootRows(addedPaths: List<String>): List<Pair<String, String>> =
    listOf("1 · música do aparelho" to "padrão: Music/ e o que mais o Android lista como música") +
        addedPaths.mapIndexed { index, path ->
            val number = index + FIRST_ADDED_ROOT
            "$number · $path" to "pasta adicionada · :library rm $number"
        }

/** A folder's document id as a path: `primary:Music/vinis` → `Music/vinis`, `1A2B-3C4D:Music` → `cartão 1A2B-3C4D/Music`. */
fun rootPath(documentId: String): String {
    val volume = documentId.substringBefore(':')
    val path = documentId.substringAfter(':', missingDelimiterValue = "")
    return when {
        ':' !in documentId -> documentId
        volume == "primary" -> path.ifEmpty { "armazenamento interno" }
        else -> "cartão $volume/$path".trimEnd('/')
    }
}

/** `plays N · last 2d` in the library preview: counted plays of [recordingId] and the latest one (Unix ms). */
data class PreviewPlays(val recordingId: String, val playCount: Int, val lastPlayedAtUnixMs: Long?)

/**
 * Mirrors `ishell-core`'s own `effective_artist` fallback (album_artist, else
 * artist, else "unknown artist") so a playing compilation track can be
 * matched back to its [IshellCore.ArtistRow.name] grouping, not just its own
 * (track-level) artist tag.
 */
fun effectiveArtist(track: IshellCore.TrackRow): String =
    track.albumArtist?.takeIf { it.isNotBlank() }
        ?: track.artist?.takeIf { it.isNotBlank() }
        ?: "unknown artist"
