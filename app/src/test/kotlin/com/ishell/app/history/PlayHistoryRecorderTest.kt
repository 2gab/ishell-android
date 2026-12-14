// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.history

import com.ishell.app.command.Echo
import com.ishell.coreffi.IshellCore
import com.ishell.player.history.PlayCheckpointStore
import com.ishell.player.history.PlayEndReason
import com.ishell.player.history.TrackedPlay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The recorder's queue runs in `backgroundScope`, which `advanceUntilIdle` skips — hence `runCurrent` throughout. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayHistoryRecorderTest {

    private class FakeHistory : IshellCore.ListeningHistoryApi {
        val plays = mutableListOf<IshellCore.PlayRecord>()
        val known = mutableSetOf("rec-a", "rec-b")
        var failWith: Exception? = null
        /** Suspends every call until completed, to check ordering across suspensions. */
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun recordPlay(play: IshellCore.PlayRecord): String {
            gate?.await()
            failWith?.let { throw it }
            if (play.recordingId !in known) throw IshellCore.HistoryError.UnknownRecording
            plays += play
            return "play-${plays.size}"
        }

        override suspend fun recordingStats(recordingId: String): IshellCore.RecordingStats {
            val mine = plays.filter { it.recordingId == recordingId && countsAsPlay(it) }
            return IshellCore.RecordingStats(mine.size, mine.maxOfOrNull { it.startedAtUnixMs })
        }

        override suspend fun deleteAllHistory(): Int = plays.size.also { plays.clear() }

        // The real rule lives in the core; this fake only needs something deterministic.
        private fun countsAsPlay(play: IshellCore.PlayRecord) = play.trackMs >= 30_000 && play.playedMs * 2 >= play.trackMs
    }

    private class FakeCheckpoints : PlayCheckpointStore {
        var stored: TrackedPlay? = null
        val log = mutableListOf<String>()
        override fun write(play: TrackedPlay) {
            stored = play
            log += "write ${play.playedMs}"
        }
        override fun read(): TrackedPlay? = stored
        override fun clear() {
            stored = null
            log += "clear"
        }
    }

    private val history = FakeHistory()
    private val checkpoints = FakeCheckpoints()
    private var enabled = true

    private fun TestScope.recorder() = PlayHistoryRecorder(
        history = { history },
        checkpoints = checkpoints,
        enabled = { enabled },
        scope = backgroundScope,
        dispatcher = StandardTestDispatcher(testScheduler),
    )

    private fun play(recordingId: String = "rec-a", playedMs: Long = 150_000, reason: PlayEndReason = PlayEndReason.Completed) =
        TrackedPlay(recordingId, 1_000_000, 1_000_000 + playedMs, playedMs, 200_000, reason, "pl-1")

    @Test
    fun `a finished play clears its checkpoint and is recorded`() = runTest {
        val recorder = recorder()
        recorder.onCheckpoint(play(playedMs = 30_000))
        recorder.onFinished(play())
        runCurrent()

        assertEquals(listOf("write 30000", "clear"), checkpoints.log)
        val recorded = history.plays.single()
        assertEquals("rec-a", recorded.recordingId)
        assertEquals(IshellCore.EndReason.Completed, recorded.endReason)
        assertEquals("pl-1", recorded.contextPlaylistId)
        assertEquals(1L, recorder.changes.value)
    }

    @Test
    fun `history off records and checkpoints nothing, and deletes nothing`() = runTest {
        val recorder = recorder()
        recorder.onFinished(play())
        runCurrent()
        assertEquals(1, history.plays.size)

        enabled = false
        recorder.onCheckpoint(play(playedMs = 30_000))
        recorder.onFinished(play(recordingId = "rec-b"))
        runCurrent()

        assertEquals(listOf("rec-a"), history.plays.map { it.recordingId })
        assertNull(checkpoints.stored)
        assertTrue(checkpoints.log.none { it.startsWith("write") })

        enabled = true
        recorder.onFinished(play(recordingId = "rec-b"))
        runCurrent()
        assertEquals(listOf("rec-a", "rec-b"), history.plays.map { it.recordingId })
    }

    @Test
    fun `a pending checkpoint is recovered as stopped and then deleted`() = runTest {
        checkpoints.stored = play(playedMs = 90_000, reason = PlayEndReason.Stopped)
        val recorder = recorder()
        recorder.recoverPending()
        runCurrent()

        val recovered = history.plays.single()
        assertEquals(IshellCore.EndReason.Stopped, recovered.endReason)
        assertEquals(90_000, recovered.playedMs)
        assertNull(checkpoints.stored)
    }

    @Test
    fun `with history off a pending checkpoint is dropped, not recorded`() = runTest {
        checkpoints.stored = play(playedMs = 90_000)
        enabled = false
        recorder().recoverPending()
        runCurrent()

        assertTrue(history.plays.isEmpty())
        assertNull(checkpoints.stored)
    }

    @Test
    fun `jobs stay in order even when one suspends`() = runTest {
        val gate = CompletableDeferred<Unit>()
        history.gate = gate
        val recorder = recorder()
        recorder.onFinished(play(recordingId = "rec-a"))
        recorder.onCheckpoint(play(recordingId = "rec-b", playedMs = 30_000))
        runCurrent()
        // The record is stuck waiting for the core; the next session's checkpoint waits behind it.
        assertEquals(listOf("clear"), checkpoints.log)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf("clear", "write 30000"), checkpoints.log)
        assertEquals(listOf("rec-a"), history.plays.map { it.recordingId })
    }

    @Test
    fun `a failed write becomes a warn echo, an unknown recording is silent`() = runTest {
        val recorder = recorder()
        val echoes = mutableListOf<Echo>()
        val collector = launch { recorder.echoes.toList(echoes) }
        runCurrent()

        recorder.onFinished(play(recordingId = "not-indexed"))
        runCurrent()
        assertTrue(echoes.isEmpty())

        history.failWith = IshellCore.HistoryError.Database("disk I/O error")
        recorder.onFinished(play())
        runCurrent()

        assertTrue(echoes.single().isWarn)
        assertTrue(history.plays.isEmpty())
        assertEquals(0L, recorder.changes.value)
        collector.cancel()
    }

    @Test
    fun `clearing the history deletes every play and bumps changes`() = runTest {
        val recorder = recorder()
        recorder.onFinished(play())
        recorder.onFinished(play(recordingId = "rec-b", playedMs = 5_000, reason = PlayEndReason.Skipped))
        runCurrent()
        assertEquals(1, recorder.recordingStats("rec-a")?.playCount)

        assertEquals(2, recorder.clearAll())
        assertEquals(3L, recorder.changes.value)
        assertEquals(0, recorder.recordingStats("rec-a")?.playCount)
        assertNull(recorder.recordingStats("rec-a")?.lastPlayedAtUnixMs)
    }

    @Test
    fun `a failed clear returns null and changes nothing`() = runTest {
        val recorder = recorder()
        val failing = object : IshellCore.ListeningHistoryApi by history {
            override suspend fun deleteAllHistory(): Int = throw IshellCore.HistoryError.Database("locked")
        }
        val broken = PlayHistoryRecorder(
            history = { failing },
            checkpoints = checkpoints,
            enabled = { true },
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
        )
        assertNull(broken.clearAll())
        assertEquals(0L, broken.changes.value)
        assertEquals(0L, recorder.changes.value)
    }
}
