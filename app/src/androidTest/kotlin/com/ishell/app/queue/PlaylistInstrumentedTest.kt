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

    private fun fixtureTrack(uri: String, title: String, artist: String, album: String, trackNo: Int) = IshellCore.ScannedTrack(
        uri = uri,
        title = title,
        artist = artist,
        album = album,
        trackNo = trackNo,
        durationMs = 200_000L,
    )
}
