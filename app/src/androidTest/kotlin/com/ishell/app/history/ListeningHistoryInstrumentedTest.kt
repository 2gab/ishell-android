// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.history

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ishell.coreffi.IshellCore
import com.ishell.player.history.PlayCheckpointFile
import com.ishell.player.history.PlayClock
import com.ishell.player.history.PlayEndReason
import com.ishell.player.history.PlayTracker
import com.ishell.player.history.TrackedItem
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole history path against the real core: [PlayTracker] → [PlayHistoryRecorder]
 * → `record_play`, with the core's own counting rule deciding the counts.
 */
@RunWith(AndroidJUnit4::class)
class ListeningHistoryInstrumentedTest {

    private class ManualClock(var wall: Long = 1_700_000_000_000L, var elapsed: Long = 1_000L) : PlayClock {
        override fun wallMs() = wall
        override fun elapsedMs() = elapsed
        fun advance(ms: Long) {
            wall += ms
            elapsed += ms
        }
    }

    @Test
    fun tracked_plays_are_recorded_counted_by_the_core_recovered_and_deleted() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "history-instrumented-test-${System.nanoTime()}.sqlite3")
        val checkpointFile = File(context.cacheDir, "history-instrumented-checkpoint-${System.nanoTime()}.txt")
        val library = IshellCore.openLibrary(dbFile.absolutePath)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val scan = library.beginScan(IshellCore.SourceDescriptor(IshellCore.SourceKind.MediaStore, "external"))
            library.upsertBatch(
                scan,
                listOf(
                    IshellCore.ScannedTrack(uri = "content://fixture/song", title = "Song", artist = "Artist", album = "Album", durationMs = 200_000L),
                    IshellCore.ScannedTrack(uri = "content://fixture/jingle", title = "Jingle", artist = "Artist", album = "Album", durationMs = 20_000L),
                ),
            )
            library.finishScan(scan)
            val tracks = library.tracks("Artist", "Album").associateBy { it.title }
            val song = tracks.getValue("Song")
            val jingle = tracks.getValue("Jingle")
            val history = library.openListeningHistory()

            var enabled = true
            val recorder = PlayHistoryRecorder(
                history = { history },
                checkpoints = PlayCheckpointFile(checkpointFile),
                enabled = { enabled },
                scope = scope,
            )
            suspend fun awaitChanges(expected: Long) = withTimeout(5_000) { recorder.changes.first { it >= expected } }

            val clock = ManualClock()
            val tracker = PlayTracker(clock, recorder) { null }
            val songItem = TrackedItem("item-song", song.id, song.durationMs)
            val jingleItem = TrackedItem("item-jingle", jingle.id, jingle.durationMs)

            // A full play, then the jingle played to the end, then a skip after 10 s.
            tracker.onItemChanged(songItem, PlayEndReason.Skipped)
            tracker.onPlayingChanged(true)
            clock.advance(200_000)
            tracker.onItemChanged(jingleItem, PlayEndReason.Completed)
            clock.advance(20_000)
            tracker.onItemChanged(songItem, PlayEndReason.Completed)
            clock.advance(10_000)
            tracker.onItemChanged(null, PlayEndReason.Skipped)
            awaitChanges(3)

            // Every event was stored, but only the full play counts: the jingle is under 30 s,
            // the skip under half the track.
            assertEquals(1, history.recordingStats(song.id).playCount)
            assertEquals(1_700_000_000_000L, history.recordingStats(song.id).lastPlayedAtUnixMs)
            assertEquals(0, history.recordingStats(jingle.id).playCount)
            assertFalse(IshellCore.countsAsPlay(20_000, 20_000))

            // The app dies 2 min into the song: the last checkpoint is all that's left...
            tracker.onItemChanged(songItem, PlayEndReason.Skipped)
            clock.advance(120_000)
            tracker.checkpoint()
            withTimeout(5_000) { while (!checkpointFile.exists()) delay(10) }
            // ...and the next start records it as `stopped` (2 of 3:20 heard: it counts).
            recorder.recoverPending()
            awaitChanges(4)
            assertFalse(checkpointFile.exists())
            assertEquals(2, history.recordingStats(song.id).playCount)

            // history = off: nothing more is recorded.
            enabled = false
            tracker.onItemChanged(null, PlayEndReason.Stopped)
            tracker.onItemChanged(songItem, PlayEndReason.Skipped)
            clock.advance(200_000)
            tracker.end(PlayEndReason.Completed)
            delay(300)
            assertEquals(2, history.recordingStats(song.id).playCount)

            // `✕ apagar histórico`: every event, counted or not.
            assertEquals(4, recorder.clearAll())
            assertEquals(0, history.recordingStats(song.id).playCount)
            assertNull(history.recordingStats(song.id).lastPlayedAtUnixMs)
            assertTrue(library.artists().isNotEmpty()) // the library is untouched
        } finally {
            scope.cancel()
            library.removeSource(library.sources().first().id)
            dbFile.delete()
            checkpointFile.delete()
        }
    }
}
