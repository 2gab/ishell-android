// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import com.ishell.coreffi.IshellCore

/** Where `+ adicionar a…` (docs/design.md §5.1) should send a track, once [AddToResolver.resolve] has matched its target text against the known playlists. */
sealed interface AddToResolution {
    /** `target == "queue"`, or `target` names the checked-out playlist — both append to the live worktree the same way (`QueueController.queueAddRecording`). */
    data object ToQueue : AddToResolution

    /** `target` names an existing playlist that isn't checked out — appended via `QueueController.appendToPlaylist`, as a new commit directly onto that playlist's history, without touching the worktree. */
    data class ToPlaylist(val id: String, val name: String) : AddToResolution

    /** `target` matches neither `"queue"` nor any known playlist name. */
    data object Unknown : AddToResolution
}

/**
 * Pure resolution for `:add-to <target>`/the "adicionar a…" picker (docs/design.md
 * §5.1) — no Compose/Android dependency, so it's unit-testable on the JVM
 * (see `AddToResolverTest`).
 */
object AddToResolver {
    fun resolve(target: String, playlists: List<IshellCore.PlaylistRow>, checkedOutId: String?): AddToResolution {
        if (target == "queue") return AddToResolution.ToQueue
        val playlist = playlists.firstOrNull { it.name == target } ?: return AddToResolution.Unknown
        return if (playlist.id == checkedOutId) AddToResolution.ToQueue else AddToResolution.ToPlaylist(playlist.id, playlist.name)
    }
}
