// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import com.ishell.coreffi.IshellCore
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGitTest {
    private val now = 1_000_000_000L
    private val item = IshellCore.ItemRow("item-1", "rec-1", "Farol Aceso", "Vela Norte", "Costa Clara", 162_000L, true)
    private val branch = IshellCore.PlaylistRow("pl-1", "mare-cheia", 14, "7c4d0", 0L)
    private val commits = listOf(
        IshellCore.CommitRow("c2", "7c4d0", "+3 -0", now - 2 * 3_600_000L, 3, 0),
        IshellCore.CommitRow("c1", "1a2b3", "+11 -0", now - 9 * 3_600_000L, 11, 0),
    )
    private val diff = IshellCore.Diff(
        listOf(IshellCore.DiffLineKind.Added, IshellCore.DiffLineKind.Added, IshellCore.DiffLineKind.Removed).map { IshellCore.DiffLine(it, item) },
        unchanged = 11,
    )

    private fun of(
        dirty: Boolean,
        autosave: Boolean = true,
        atMs: Long? = null,
        checkedOut: IshellCore.PlaylistRow? = branch,
        items: Int = 14,
        playlists: Int = 3,
        readOnly: String? = null,
        edited: Boolean = false,
    ) = HomeGit.of(
        IshellCore.Worktree(checkedOut, List(items) { item }, dirty), playlists, commits, diff, readOnly, edited, autosave, atMs, now,
    )

    @Test
    fun `a clean worktree is only its name`() {
        val git = of(dirty = false, atMs = now + 5_000)
        assertEquals("mare-cheia", git.branch)
        assertEquals(null, git.changes)
        assertEquals(null, git.hint)
    }

    @Test
    fun `a dirty one with autosave on counts down to it`() {
        val git = of(dirty = true, atMs = now + 12_000)
        assertEquals(HomeGit.Changes(added = 2, removed = 1), git.changes)
        assertEquals("autosave em 12s", git.hint)
    }

    @Test
    fun `a dirty one with autosave off says how to commit`() {
        val git = of(dirty = true, autosave = false)
        assertEquals(HomeGit.Changes(added = 2, removed = 1), git.changes)
        assertEquals("não commitado · :commit", git.hint)
    }

    @Test
    fun `the countdown rounds up and stops at zero`() {
        assertEquals(listOf(30L, 30L, 29L, 1L, 0L, 0L), listOf(30_000L, 29_001L, 29_000L, 1L, 0L, -4_000L).map { HomeGit.secondsLeft(now + it, now) })
        assertEquals("autosave em 0s", of(dirty = true, atMs = null).hint)
    }

    @Test
    fun `the second line is the last commit and the counts`() {
        val git = of(dirty = false)
        assertEquals(HomeGit.Head("7c4d0", 3, 0, "2h"), git.head)
        assertEquals("3 branches · 14 faixas", git.counts)
        assertEquals("1 branch · 1 faixa", of(dirty = false, items = 1, playlists = 1).counts)
    }

    @Test
    fun `a loose queue says how to save it, and never counts down to an autosave`() {
        for (edited in listOf(false, true)) {
            val git = of(dirty = true, atMs = now + 12_000, checkedOut = null, edited = edited)
            val loose = if (edited) HomeGit.Loose.Edited else HomeGit.Loose.Unedited
            assertEquals(HomeGit(null, null, null, null, "3 branches · 14 faixas", loose), git)
        }
        assertEquals("sem playlist · :branch <nome> para salvar", HomeGit.Loose.Unedited.run { "$status · $hint" })
        assertEquals("não salvo · :branch <nome>", HomeGit.Loose.Edited.run { "$status · $hint" })
    }

    @Test
    fun `a commit loaded read-only is no loose queue`() {
        val git = of(dirty = false, checkedOut = null, readOnly = "1a2b3")
        assertEquals("1a2b3", git.branch)
        assertEquals(null, git.loose)
    }
}
