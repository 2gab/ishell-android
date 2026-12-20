// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import com.ishell.app.ui.formatRelativeTime
import com.ishell.coreffi.IshellCore

/** The home's `playlist · git` (docs/design.md §6.1) in words; the pane only colors it. */
data class HomeGit(
    /** The playlist checked out, or the commit loaded read-only; `null` on a loose queue, which has [loose] instead. */
    val branch: String?,
    /** What the worktree changed since the last commit; `null` when it's clean. */
    val changes: Changes?,
    /** What happens to those changes; `null` when there are none. */
    val hint: String?,
    /** The last commit; `null` with no playlist checked out. */
    val head: Head?,
    /** `3 branches · 14 faixas`. */
    val counts: String,
    val loose: Loose? = null,
) {
    /** A queue on no playlist: what it is, and how to save it. */
    enum class Loose(val status: String, val hint: String) {
        Unedited("sem playlist", ":branch <nome> para salvar"),
        Edited("não salvo", ":branch <nome>"),
    }

    data class Changes(val added: Int, val removed: Int)

    data class Head(val short: String, val added: Int, val removed: Int, val age: String)

    companion object {
        const val UNCOMMITTED = "não commitado · :commit"

        /** Whole seconds until [atMs], rounded up so it reads `1s` until it's really over; never negative. */
        fun secondsLeft(atMs: Long, nowMs: Long): Long = ((atMs - nowMs).coerceAtLeast(0L) + 999) / 1_000

        fun of(
            worktree: IshellCore.Worktree,
            playlists: Int,
            commits: List<IshellCore.CommitRow>,
            diffVsBase: IshellCore.Diff?,
            readOnlyCommitLabel: String?,
            /** `QueueController.detachedEdited`. */
            detachedEdited: Boolean,
            autosave: Boolean,
            /** When the pending autosave fires, as `QueueController.autosaveAtMs`. */
            autosaveAtMs: Long?,
            nowMs: Long,
        ): HomeGit {
            val checkedOut = worktree.checkedOut
            // A loose queue has nothing to commit onto: it's never "uncommitted", only not saved.
            val dirty = checkedOut != null && worktree.dirty
            return HomeGit(
                branch = checkedOut?.name ?: readOnlyCommitLabel,
                changes = if (!dirty) {
                    null
                } else {
                    Changes(
                        added = diffVsBase?.lines.orEmpty().count { it.kind == IshellCore.DiffLineKind.Added },
                        removed = diffVsBase?.lines.orEmpty().count { it.kind == IshellCore.DiffLineKind.Removed },
                    )
                },
                hint = when {
                    !dirty -> null
                    autosave -> "autosave em ${secondsLeft(autosaveAtMs ?: nowMs, nowMs)}s"
                    else -> UNCOMMITTED
                },
                head = commits.firstOrNull()?.takeIf { checkedOut != null }?.let { commit ->
                    Head(commit.short, commit.added, commit.removed, formatRelativeTime(nowMs, commit.createdAtUnixMs))
                },
                counts = "${plural(playlists, "branch", "branches")} · ${plural(worktree.items.size, "faixa", "faixas")}",
                loose = when {
                    checkedOut != null || readOnlyCommitLabel != null -> null
                    detachedEdited -> Loose.Edited
                    else -> Loose.Unedited
                },
            )
        }

        private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
    }
}
