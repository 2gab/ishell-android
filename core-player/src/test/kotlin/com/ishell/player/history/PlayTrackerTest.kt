// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlayTrackerTest {

    /** Wall and monotonic time move together unless a test says otherwise. */
    private class FakeClock(var wall: Long = 1_700_000_000_000L, var elapsed: Long = 50_000L) : PlayClock {
        override fun wallMs() = wall
        override fun elapsedMs() = elapsed
        fun advance(ms: Long) {
            wall += ms
            elapsed += ms
        }
    }

    private class FakeSink : PlayHistorySink {
        val finished = mutableListOf<TrackedPlay>()
        val checkpoints = mutableListOf<TrackedPlay>()
        override fun onCheckpoint(play: TrackedPlay) {
            checkpoints += play
        }
        override fun onFinished(play: TrackedPlay) {
            finished += play
        }
    }

    private val clock = FakeClock()
    private val sink = FakeSink()
    private var context: String? = "pl-1"
    private val tracker = PlayTracker(clock, sink) { context }

    private val songA = TrackedItem(itemKey = "item-a", recordingId = "rec-a", fallbackDurationMs = 200_000)
    private val songB = TrackedItem(itemKey = "item-b", recordingId = "rec-b", fallbackDurationMs = 180_000)

    @Test
    fun `pause time is not counted`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        val start = clock.wall
        clock.advance(40_000)
        tracker.onPlayingChanged(false)
        clock.advance(600_000) // ten minutes paused
        tracker.onPlayingChanged(true)
        clock.advance(20_000)
        tracker.onItemChanged(songB, PlayEndReason.Skipped)

        val play = sink.finished.single()
        assertEquals("rec-a", play.recordingId)
        assertEquals(60_000, play.playedMs)
        assertEquals(start, play.startedAtMs)
        assertEquals(start + 660_000, play.endedAtMs)
        assertEquals(PlayEndReason.Skipped, play.endReason)
        assertEquals("pl-1", play.contextPlaylistId)
    }

    @Test
    fun `seeking forward adds nothing for the skipped part and seeking back counts the replay`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(10_000)
        // A seek from 0:10 to 2:30 happens instantly: no listening time passes, and the
        // tracker is told nothing (it measures time playing, not position).
        clock.advance(20_000) // heard 2:30 -> 2:50
        // Seek back to 0:00 and hear the first 30 s again; the brief rebuffer pauses.
        tracker.onPlayingChanged(false)
        clock.advance(300)
        tracker.onPlayingChanged(true)
        clock.advance(30_000)
        tracker.end(PlayEndReason.Stopped)

        assertEquals(60_000, sink.finished.single().playedMs)
    }

    @Test
    fun `natural end, user skip and stop each get their own reason`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(200_000)
        tracker.onItemChanged(songB, PlayEndReason.Completed) // automatic transition
        clock.advance(15_000)
        tracker.onItemChanged(songA, PlayEndReason.Skipped) // :next
        clock.advance(5_000)
        tracker.end(PlayEndReason.Stopped) // stop

        assertEquals(
            listOf(
                Triple("rec-a", PlayEndReason.Completed, 200_000L),
                Triple("rec-b", PlayEndReason.Skipped, 15_000L),
                Triple("rec-a", PlayEndReason.Stopped, 5_000L),
            ),
            sink.finished.map { Triple(it.recordingId, it.endReason, it.playedMs) },
        )
    }

    @Test
    fun `an error ends the session with error`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(3_000)
        tracker.end(PlayEndReason.Error)
        tracker.onPlayingChanged(false)

        assertEquals(PlayEndReason.Error, sink.finished.single().endReason)
        assertFalse(tracker.hasOpenSession)
    }

    @Test
    fun `repeat one records every full loop as a separate play`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        repeat(3) {
            clock.advance(200_000)
            tracker.onItemChanged(songA, PlayEndReason.Completed) // MEDIA_ITEM_TRANSITION_REASON_REPEAT
        }
        clock.advance(50_000)
        tracker.onItemChanged(songB, PlayEndReason.Skipped)

        assertEquals(4, sink.finished.size)
        assertEquals(List(3) { PlayEndReason.Completed } + PlayEndReason.Skipped, sink.finished.map { it.endReason })
        assertEquals(listOf(200_000L, 200_000L, 200_000L, 50_000L), sink.finished.map { it.playedMs })
        // Back to back: each loop starts where the previous one ended.
        sink.finished.zipWithNext().forEach { (a, b) -> assertEquals(a.endedAtMs, b.startedAtMs) }
    }

    @Test
    fun `a short track is still recorded with its real length`() {
        val jingle = TrackedItem(itemKey = "item-j", recordingId = "rec-j", fallbackDurationMs = 20_000)
        tracker.onItemChanged(jingle, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(20_000)
        tracker.onItemChanged(songA, PlayEndReason.Completed)

        // Recorded as the raw event; the core's counts_as_play leaves it out of the counts (< 30 s).
        val play = sink.finished.single()
        assertEquals(20_000, play.trackMs)
        assertEquals(20_000, play.playedMs)
        assertEquals(PlayEndReason.Completed, play.endReason)
    }

    @Test
    fun `the player's duration wins over the library's`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onDurationKnown(201_337)
        tracker.onPlayingChanged(true)
        clock.advance(1_000)
        tracker.end(PlayEndReason.Stopped)

        assertEquals(201_337, sink.finished.single().trackMs)
    }

    @Test
    fun `a track loaded but never played records nothing, nor one the library doesn't know`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        clock.advance(10_000)
        tracker.onItemChanged(songB, PlayEndReason.Skipped)
        tracker.onItemChanged(TrackedItem(itemKey = "x", recordingId = null), PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(60_000)
        tracker.onItemChanged(null, PlayEndReason.Stopped)

        assertTrue(sink.finished.isEmpty())
    }

    @Test
    fun `an entry the player lands on already stopped records nothing until it is played`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(6_000)
        // The last track is removed: the player stops on the one before it.
        tracker.onPlayingChanged(false)
        tracker.onItemChanged(songB, PlayEndReason.Stopped)
        tracker.end(PlayEndReason.Completed) // STATE_ENDED
        assertEquals(listOf("rec-a" to PlayEndReason.Stopped), sink.finished.map { it.recordingId to it.endReason })
        assertEquals(6_000, sink.finished.single().playedMs)

        tracker.onPlayingChanged(true)
        clock.advance(4_000)
        tracker.end(PlayEndReason.Stopped)
        assertEquals("rec-b", sink.finished.last().recordingId)
    }

    @Test
    fun `the session opens when playback starts and captures the playlist checked out then`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        clock.advance(5_000)
        val playFrom = clock.wall
        tracker.onPlayingChanged(true)
        context = "pl-2" // checked out mid-track: the play keeps the one from its start
        clock.advance(10_000)
        tracker.end(PlayEndReason.Stopped)

        val play = sink.finished.single()
        assertEquals(playFrom, play.startedAtMs)
        assertEquals("pl-1", play.contextPlaylistId)
    }

    @Test
    fun `after the queue ends, playing again starts a new session`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(200_000)
        tracker.end(PlayEndReason.Completed) // STATE_ENDED
        tracker.onPlayingChanged(false)
        clock.advance(5_000)
        tracker.onPlayingChanged(true)
        clock.advance(7_000)
        tracker.end(PlayEndReason.Stopped)

        assertEquals(listOf(200_000L, 7_000L), sink.finished.map { it.playedMs })
    }

    @Test
    fun `played time never exceeds wall-clock time even if the wall clock jumps back`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.elapsed += 30_000
        clock.wall -= 10_000 // clock adjusted backwards mid-track
        tracker.end(PlayEndReason.Stopped)

        val play = sink.finished.single()
        assertTrue(play.endedAtMs >= play.startedAtMs)
        assertTrue(play.playedMs <= play.endedAtMs - play.startedAtMs)
    }

    @Test
    fun `checkpoint snapshots the open session as stopped, and nothing without one`() {
        tracker.checkpoint()
        assertTrue(sink.checkpoints.isEmpty())

        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(30_000)
        tracker.checkpoint()
        clock.advance(30_000)
        tracker.onPlayingChanged(false)
        tracker.checkpoint()

        assertEquals(listOf(30_000L, 60_000L), sink.checkpoints.map { it.playedMs })
        assertTrue(sink.checkpoints.all { it.endReason == PlayEndReason.Stopped && it.recordingId == "rec-a" })
        assertTrue(sink.finished.isEmpty())
        assertTrue(tracker.hasOpenSession)
    }

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `checkpoint file round-trips and recovery reads it back as stopped`() {
        tracker.onItemChanged(songA, PlayEndReason.Skipped)
        tracker.onPlayingChanged(true)
        clock.advance(95_000)
        tracker.checkpoint()

        val store = PlayCheckpointFile(tmp.root.resolve(PlayCheckpointFile.FILE_NAME))
        assertNull(store.read())
        store.write(sink.checkpoints.single())
        // ... the process is killed here; on the next start:
        val recovered = store.read()
        assertEquals(sink.checkpoints.single(), recovered)
        assertEquals(PlayEndReason.Stopped, recovered!!.endReason)
        assertEquals(95_000, recovered.playedMs)
        store.clear()
        assertNull(store.read())
        assertFalse(tmp.root.resolve("${PlayCheckpointFile.FILE_NAME}.tmp").exists())
    }

    @Test
    fun `a malformed or impossible checkpoint is dropped`() {
        val good = PlayCheckpointCodec.encode(
            TrackedPlay("rec-a", 1_000, 61_000, 60_000, 200_000, PlayEndReason.Stopped, null),
        )
        assertEquals(60_000L, PlayCheckpointCodec.decode(good)?.playedMs)
        assertNull(PlayCheckpointCodec.decode(""))
        assertNull(PlayCheckpointCodec.decode(good.lines().take(3).joinToString("\n"))) // cut mid-write
        assertNull(PlayCheckpointCodec.decode(good.replace("played_ms=60000", "played_ms=90000"))) // more than wall time
        assertNull(PlayCheckpointCodec.decode(good.replace("version=1", "version=2")))
    }
}
