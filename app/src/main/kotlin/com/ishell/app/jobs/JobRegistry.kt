// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.jobs

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app's real background jobs (docs/design.md §6.7); [label] is the `job` column. */
enum class JobKind(val label: String) {
    LibraryScan("library scan"),
    AudioHash("audio hash"),
    LyricsLoad("lyrics load"),
    PlaylistAutosave("playlist autosave"),
    HistoryCheckpoint("history checkpoint"),
    HistoryRecord("history record"),
}

enum class JobState(val token: String) {
    Run("run"),
    Wait("wait"),
    Done("done"),
}

/** One row of mode 7's `jobs`. [percent] is `null` when the job has no measurable progress. */
data class JobRow(val id: Int, val kind: JobKind, val state: JobState, val percent: Int?, val killable: Boolean)

enum class KillResult { Killed, NotKillable, Unknown }

/**
 * What the app is doing in the background, reported by the code that does
 * it: each job calls [start] and its [Handle], and nothing here runs or
 * schedules anything. [JobRow.id] is a sequence number, not a system pid.
 *
 * [jobs] is ordered `run`, `wait`, `done`, newest first in each. Of finished
 * jobs, only the latest of each [JobKind] is kept, so the checkpoint written
 * every 30 s doesn't push the others out.
 *
 * Thread-safe: jobs report from whatever thread they run on.
 */
class JobRegistry {
    internal class Entry(val id: Int, val kind: JobKind, var state: JobState, var percent: Int?, val onKill: (() -> Unit)?)

    private val lock = Any()
    private val entries = ArrayList<Entry>()
    private var lastId = 0

    private val _jobs = MutableStateFlow<List<JobRow>>(emptyList())
    val jobs: StateFlow<List<JobRow>> = _jobs.asStateFlow()

    /** Lists a new job. [onKill] makes it stoppable by `:kill`; it must only request the stop, the job still calls [Handle.finish]. */
    fun start(kind: JobKind, state: JobState = JobState.Run, onKill: (() -> Unit)? = null): Handle = synchronized(lock) {
        val entry = Entry(++lastId, kind, state, null, onKill)
        entries += entry
        publish()
        Handle(entry)
    }

    /** `:kill <id>`: asks a running or waiting job to stop. */
    fun kill(id: Int): KillResult {
        val stop = synchronized(lock) {
            val entry = entries.firstOrNull { it.id == id } ?: return KillResult.Unknown
            if (entry.state == JobState.Done) return KillResult.NotKillable
            entry.onKill ?: return KillResult.NotKillable
        }
        stop() // Outside the lock: cancelling may finish the job right here.
        return KillResult.Killed
    }

    inner class Handle internal constructor(private val entry: Entry) {
        val id: Int get() = entry.id

        /** A waiting job started working. */
        fun running() = update { entry.state = JobState.Run }

        /** [total] 0 is "not known (anymore)". */
        fun progress(done: Int, total: Int) = update {
            entry.percent = if (total > 0) (done.toLong() * 100 / total).toInt().coerceIn(0, 100) else null
        }

        /** Over; one that was [stopped] (or failed) keeps the percentage it got to. */
        fun finish(stopped: Boolean = false) = update {
            entry.state = JobState.Done
            if (!stopped) entry.percent = 100
            entries.removeAll { it !== entry && it.kind == entry.kind && it.state == JobState.Done }
        }

        /** It turned out there was nothing to do: no trace in the list. */
        fun drop() = update { entries.remove(entry) }

        /** Nothing changes once the job finished or was dropped. */
        private fun update(change: () -> Unit) {
            synchronized(lock) {
                if (entry.state == JobState.Done || entry !in entries) return
                change()
                publish()
            }
        }
    }

    private fun publish() {
        _jobs.value = entries
            .sortedWith(compareBy<Entry> { it.state.ordinal }.thenByDescending { it.id })
            .map { JobRow(it.id, it.kind, it.state, it.percent, killable = it.onKill != null && it.state != JobState.Done) }
    }
}
