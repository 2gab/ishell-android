// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ishell.coreffi.IshellCore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives a real `IshellCore.PlaylistStore` (docs/design.md §6.3) through the
 * core's actual SQLite-backed implementation, not a fake — queue -> `:branch`
 * -> queue add -> dirty -> `:w` -> `log` shows the commit -> `diff`. Exercises
 * the `core-ffi` wrapper (`IshellCore.kt`), not the Compose UI.
 */
@RunWith(AndroidJUnit4::class)
class PlaylistInstrumentedTest {

    @Test
    fun queue_branch_commit_log_diff_flow() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "playlist-instrumented-test-${System.nanoTime()}.sqlite3")
        val library = IshellCore.openLibrary(dbFile.absolutePath)
        try {
            val scan = library.beginScan(IshellCore.SourceDescriptor(kind = IshellCore.SourceKind.MediaStore, root = "external"))
            library.upsertBatch(
                scan,
                listOf(
                    fixtureTrack("content://fixture/1", "One More Time", "Daft Punk", "Discovery", 1),
                    fixtureTrack("content://fixture/2", "Aerodynamic", "Daft Punk", "Discovery", 2),
                    fixtureTrack("content://fixture/3", "Harder, Better, Faster, Stronger", "Daft Punk", "Human After All", 1),
                ),
            )
            library.finishScan(scan)
            val tracks = library.tracks("Daft Punk", "Discovery")
            val extraTrack = library.tracks("Daft Punk", "Human After All").single()

            val store = library.openPlaylistStore()

            // queue: play the two Discovery tracks (worktree starts detached).
            store.worktreeReplace(tracks.map { it.id })
            val afterQueue = store.worktree()
            assertEquals(listOf("One More Time", "Aerodynamic"), afterQueue.items.map { it.title })
            assertTrue(afterQueue.checkedOut == null)

            // :branch road-trip — snapshots the worktree into a new playlist, auto-checked-out.
            val playlist = store.createPlaylist("road-trip", IshellCore.PlaylistSource.Worktree)
            assertEquals("road-trip", playlist.name)
            assertEquals(playlist.id, store.worktree().checkedOut?.id)
            assertTrue(!store.worktree().dirty)

            // queue add — appends a track, which dirties the checked-out playlist.
            val lastItemId = store.worktree().items.last().itemId
            store.worktreeInsert(afterItemId = lastItemId, recordingIds = listOf(extraTrack.id))
            val dirtyWorktree = store.worktree()
            assertTrue(dirtyWorktree.dirty)
            assertEquals(3, dirtyWorktree.items.size)

            // :w — commits the dirty worktree onto road-trip.
            val commit = store.commit("add Harder Better Faster Stronger")
            assertEquals("add Harder Better Faster Stronger", commit.message)
            assertEquals(1, commit.added)
            assertEquals(0, commit.removed)
            assertTrue(!store.worktree().dirty)

            // log shows the commit, newest first -- plus the implicit one `createPlaylist`
            // itself made to snapshot the worktree as road-trip's initial head.
            val log = store.log(playlist.id)
            assertEquals(2, log.size)
            assertEquals(commit.id, log.first().id)
            assertEquals("add Harder Better Faster Stronger", log.first().message)

            // diff: worktree vs. its own just-committed head has no changes.
            val diff = store.diff(IshellCore.PlaylistRef.Worktree, IshellCore.PlaylistRef.Head(playlist.id))
            assertTrue(diff.lines.isEmpty())
            assertEquals(3, diff.unchanged)
        } finally {
            library.removeSource(library.sources().first().id)
            dbFile.delete()
        }
    }

    /** What `:branch` saves after the queue came loose from a playlist with pending changes: all of it, and the playlist stays as it was. */
    @Test
    fun detach_keeps_the_queue_and_its_changes_and_leaves_the_playlist_alone() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "playlist-instrumented-test-${System.nanoTime()}.sqlite3")
        val library = IshellCore.openLibrary(dbFile.absolutePath)
        try {
            val scan = library.beginScan(IshellCore.SourceDescriptor(kind = IshellCore.SourceKind.MediaStore, root = "external"))
            library.upsertBatch(
                scan,
                listOf("Farol Aceso", "Maré Baixa", "Rua Sete").mapIndexed { i, title ->
                    fixtureTrack("content://fixture/detach/$i", title, "Vela Norte", "Costa Clara", i + 1)
                },
            )
            library.finishScan(scan)
            val tracks = library.tracks("Vela Norte", "Costa Clara")
            val store = library.openPlaylistStore()
            store.worktreeReplace(tracks.take(2).map { it.id })
            val playlist = store.createPlaylist("mare-cheia", IshellCore.PlaylistSource.Worktree)
            store.worktreeInsert(afterItemId = store.worktree().items.last().itemId, recordingIds = listOf(tracks[2].id))
            val before = store.worktree()

            store.detach()

            assertEquals(before.copy(checkedOut = null), store.worktree())
            assertTrue(store.worktree().dirty)
            assertEquals(1, store.log(playlist.id).size)

            val saved = store.createPlaylist("mare-vazante", IshellCore.PlaylistSource.Worktree)
            assertEquals(3, saved.trackCount)
            assertEquals(2, store.playlists().single { it.id == playlist.id }.trackCount)
            assertEquals("the new playlist starts from the old one's history", 2, store.log(saved.id).size)
        } finally {
            library.removeSource(library.sources().first().id)
            dbFile.delete()
        }
    }

    private fun fixtureTrack(uri: String, title: String, artist: String, album: String, trackNo: Int) = IshellCore.ScannedTrack(
        uri = uri,
        title = title,
        artist = artist,
        album = album,
        trackNo = trackNo,
        durationMs = 200_000L,
    )
}
