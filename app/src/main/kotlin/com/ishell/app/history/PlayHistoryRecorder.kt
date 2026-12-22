// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.history

import com.ishell.app.command.Echo
import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobRegistry
import com.ishell.coreffi.IshellCore
import com.ishell.player.history.PlayCheckpointStore
import com.ishell.player.history.PlayEndReason
import com.ishell.player.history.PlayHistorySink
import com.ishell.player.history.TrackedPlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The app's [PlayHistorySink] (docs/design.md §6.8): takes the playback
 * service's finished plays and checkpoints and turns them into core
 * `record_play` calls and checkpoint-file writes — never on the main thread.
 *
 * Every piece of I/O goes through one queue consumed by a single coroutine,
 * strictly in order, even across suspensions (waiting for the library to
 * open, say): a checkpoint can never land after its own session's clear,
 * nor the startup recovery after a newer session's checkpoint.
 *
 * `[history] history = off` ([enabled]) stops recording and checkpointing;
 * it deletes nothing. A failed write becomes a `warn` echo ([echoes]),
 * never a crash; a track the library doesn't know is silently not recorded.
 */
class PlayHistoryRecorder(
    private val history: suspend () -> IshellCore.ListeningHistoryApi,
    private val checkpoints: PlayCheckpointStore,
    private val enabled: () -> Boolean,
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val logWarn: (String) -> Unit = {},
    private val jobs: JobRegistry = JobRegistry(),
) : PlayHistorySink {

    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private val _echoes = MutableSharedFlow<Echo>(extraBufferCapacity = 8)

    /** `warn` echoes for plays that couldn't be written; the player collects these into the echo area. */
    val echoes: SharedFlow<Echo> = _echoes

    private val _changes = MutableStateFlow(0L)

    /** Bumped after every play recorded and after the history is cleared, so screens showing plays re-read them. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    init {
        scope.launch(dispatcher) {
            for (job in queue) {
                try {
                    job()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logWarn("history job failed: $e")
                }
            }
        }
    }

    override fun onCheckpoint(play: TrackedPlay) {
        if (!enabled()) return
        enqueue { listed(JobKind.HistoryCheckpoint) { checkpoints.write(play) } }
    }

    override fun onFinished(play: TrackedPlay) {
        // Decided when the play ends, on the tracker's thread: what `history` is right now.
        val record = enabled()
        enqueue {
            checkpoints.clear()
            if (record) listed(JobKind.HistoryRecord) { record(play) }
        }
    }

    /**
     * At startup: a checkpoint left behind means the app died mid-track. It's
     * recorded as `stopped` with the time heard up to the last checkpoint,
     * then the file is deleted (also when `history` is off — it's dropped).
     */
    fun recoverPending() = enqueue {
        val pending = runCatching { checkpoints.read() }.getOrNull()
        checkpoints.clear()
        if (pending != null && enabled()) listed(JobKind.HistoryRecord) { record(pending.copy(endReason = PlayEndReason.Stopped)) }
    }

    /** `:history clear` (mode `C`): every play, counted or not. Returns how many were deleted, or `null` on failure. */
    suspend fun clearAll(): Int? {
        val result = CompletableDeferred<Int?>()
        enqueue {
            val deleted = try {
                history().deleteAllHistory()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarn("delete_all_history failed: $e")
                null
            }
            if (deleted != null) _changes.update { it + 1 }
            result.complete(deleted)
        }
        return result.await()
    }

    /** Plays changed track: the library put a missing one back. */
    fun relinked() = _changes.update { it + 1 }

    /** Counted plays and the last one for [recordingId], or `null` if the history can't be read. */
    suspend fun recordingStats(recordingId: String): IshellCore.RecordingStats? = try {
        history().recordingStats(recordingId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Runs [work] as a row of mode 7's job list. */
    private suspend fun listed(kind: JobKind, work: suspend () -> Unit) {
        val job = jobs.start(kind)
        var completed = false
        try {
            work()
            completed = true
        } finally {
            job.finish(stopped = !completed)
        }
    }

    private fun enqueue(job: suspend () -> Unit) {
        queue.trySend(job)
    }

    private suspend fun record(play: TrackedPlay) {
        try {
            history().recordPlay(play.toRecord())
            _changes.update { it + 1 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IshellCore.HistoryError.UnknownRecording) {
            // Not in the library (never indexed, or removed since): such tracks don't generate plays.
            logWarn("play of unknown recording ${play.recordingId} not recorded")
        } catch (e: Exception) {
            logWarn("record_play failed: $e")
            _echoes.emit(Echo(": history · falha ao gravar o play", "não foi possível gravar o play no histórico", isWarn = true))
        }
    }
}

internal fun TrackedPlay.toRecord() = IshellCore.PlayRecord(
    recordingId = recordingId,
    startedAtUnixMs = startedAtMs,
    endedAtUnixMs = endedAtMs,
    playedMs = playedMs,
    trackMs = trackMs,
    endReason = when (endReason) {
        PlayEndReason.Completed -> IshellCore.EndReason.Completed
        PlayEndReason.Skipped -> IshellCore.EndReason.Skipped
        PlayEndReason.Stopped -> IshellCore.EndReason.Stopped
        PlayEndReason.Error -> IshellCore.EndReason.Error
    },
    contextPlaylistId = contextPlaylistId,
)
