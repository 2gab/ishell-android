// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import com.ishell.app.command.Echo

/**
 * The two playlist operations `ishell-core` cannot do yet (docs/design.md
 * §12): adding a track directly onto a playlist that isn't the checked-out
 * one, and creating a playlist with no tracks. Both would need a core
 * change — `PlaylistStoreApi` only mutates the live worktree (checked-out
 * playlist) and `PlaylistSource` only has `Worktree`/`Commit`, no `Empty` —
 * and `ishell-core` is a pinned submodule: that change is a separate task of
 * its own, in a clone of the `ishell-core` repo, never edited in place here.
 *
 * Kept as its own interface (rather than inlined into [QueueController] or
 * [com.ishell.app.modes.PlaylistViewModel]) so the touch UI can call a real
 * method today and swap in a working implementation later without touching
 * any call site — only [UnsupportedPlaylistOps] needs replacing, by a future
 * `PlaylistStoreApi`-backed implementation once the core exposes these.
 */
interface PlaylistOps {
    /** Adds [recordingId] directly onto the playlist [playlistId]/[playlistName] without touching the live worktree. */
    suspend fun appendToPlaylist(playlistId: String, playlistName: String, recordingId: String): Echo

    /** Creates a new, trackless playlist named [name]. */
    suspend fun createEmptyPlaylist(name: String): Echo
}

/**
 * Until `ishell-core` exposes the two operations above directly (tracked as
 * an open question in docs/design.md §12), both echo a clear "not yet"
 * message instead of silently no-opping or faking the result with a
 * checkout-and-back (explicitly ruled out for the add-to case — see the
 * etapa 4c task notes).
 */
class UnsupportedPlaylistOps : PlaylistOps {
    override suspend fun appendToPlaylist(playlistId: String, playlistName: String, recordingId: String): Echo = unsupportedEcho()

    override suspend fun createEmptyPlaylist(name: String): Echo = unsupportedEcho()

    private fun unsupportedEcho(): Echo = Echo(
        commandText = "requer ishell-core atualizado",
        announcement = "ainda não suportado, requer uma atualização do ishell-core",
        isError = true,
    )
}
