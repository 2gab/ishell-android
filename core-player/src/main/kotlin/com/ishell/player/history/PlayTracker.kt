// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.history

/** Why a play session ended — mirrors the core's `EndReason` (docs/design.md §6.8, "histórico"). */
enum class PlayEndReason {
    /** The track reached its natural end (an automatic transition, `repeat one` looping, or the end of the queue). */
    Completed,

    /** The user skipped the track: next, previous, or another track chosen. Nothing else (see [PlayEndings]). */
    Skipped,

    /** The track was interrupted without being skipped: stop, the track removed, another playlist checked out, the service shut down, or the app killed. */
    Stopped,

    /** The player failed on this track. */
    Error,
}

/** One finished (or, for a checkpoint, in-progress) play, ready for the core's `record_play`. Times are Unix ms, UTC. */
data class TrackedPlay(
    val recordingId: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val playedMs: Long,
    val trackMs: Long,
    val endReason: PlayEndReason,
    val contextPlaylistId: String?,
)

/**
 * The queue item [PlayTracker] is following. [itemKey] identifies the
 * *queue entry* (the worktree `item_id`, unique even for a track queued
 * twice); [recordingId] is `null` for anything the core's library doesn't
 * know, which is never recorded. [pickId]: set when the user chose this very
 * track, replacing the queue with it; every choice has its own (see [PlayEndings]).
 */
data class TrackedItem(val itemKey: String, val recordingId: String?, val fallbackDurationMs: Long? = null, val pickId: Long? = null)

/** Two clocks: wall time for `started_at`/`ended_at`, a monotonic one for measuring how long audio actually played. */
interface PlayClock {
    fun wallMs(): Long
    fun elapsedMs(): Long
}

/**
 * Where [PlayTracker] hands its output. Called on the tracker's own thread
 * (the main thread in [com.ishell.player.PlaybackService]); implementations
 * must not block and must keep these calls in order — a checkpoint written
 * after the session's [onFinished] would be recovered as a second play.
 */
interface PlayHistorySink {
    /** A snapshot of the session still in progress, to survive the process being killed (see [PlayCheckpointCodec]). */
    fun onCheckpoint(play: TrackedPlay)

    /** The session is over: drop its checkpoint, then record [play]. */
    fun onFinished(play: TrackedPlay)

    /** Implemented by the `Application` so the playback service can find the sink without depending on the app module. */
    interface Provider {
        val playHistorySink: PlayHistorySink
    }

    object None : PlayHistorySink {
        override fun onCheckpoint(play: TrackedPlay) = Unit
        override fun onFinished(play: TrackedPlay) = Unit
    }
}

/**
 * Turns player events into listening-history plays (docs/design.md §6.8,
 * "o que o tracker grava"). Pure and single-threaded, so it is unit-tested
 * with a fake [PlayClock]; [com.ishell.player.PlaybackService] feeds it from
 * its `Player.Listener`, which is what makes it work with the app in the
 * background.
 *
 * - One session per track: it opens the first time the track is actually
 *   playing (a track loaded but never played records nothing) and its
 *   `started_at` is that moment.
 * - `played_ms` is the monotonic time spent *playing*: pauses and buffering
 *   add nothing, a seek forward adds nothing for the skipped part (no time
 *   passed), seeking back and hearing it again adds it again.
 * - Every session is recorded, however short: whether it *counts* as a
 *   play is the core's `counts_as_play`, decided when reading.
 */
class PlayTracker(
    private val clock: PlayClock,
    private val sink: PlayHistorySink,
    /** The playlist checked out when a session opens (`context_playlist_id`), or `null`. */
    private val contextPlaylistId: () -> String? = { null },
) {
    private class Session(val recordingId: String, val startedAtWallMs: Long, val contextPlaylistId: String?) {
        var playedMs = 0L
        var runningSinceElapsedMs: Long? = null
    }

    private var item: TrackedItem? = null
    private var playing = false
    private var durationMs: Long? = null
    private var session: Session? = null

    /** Whether a session is open (for tests and the service's own checks). */
    val hasOpenSession: Boolean get() = session != null

    /**
     * The player moved to [newItem] (`null`: nothing loaded any more). The
     * open session, if any, ends with [endReason]; if audio is still
     * playing, a session for [newItem] opens right away — which is how each
     * loop of `repeat one` becomes its own play.
     */
    fun onItemChanged(newItem: TrackedItem?, endReason: PlayEndReason) {
        closeSession(endReason)
        item = newItem
        durationMs = newItem?.fallbackDurationMs
        if (playing) openSession()
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        if (isPlaying == playing) return
        playing = isPlaying
        val now = clock.elapsedMs()
        if (isPlaying) {
            val current = session
            if (current == null) openSession() else current.runningSinceElapsedMs = now
        } else {
            session?.let { pauseAccumulating(it, now) }
        }
    }

    /** The player learned the current track's real duration (it prefers it over the library's). */
    fun onDurationKnown(ms: Long) {
        if (ms > 0) durationMs = ms
    }

    /** Ends the open session without changing track (stop, end of queue, error, service shutdown). The next play of the same item opens a new one. */
    fun end(endReason: PlayEndReason) = closeSession(endReason)

    /** Hands the open session's state so far to [PlayHistorySink.onCheckpoint]; no-op without one. */
    fun checkpoint() {
        val current = session ?: return
        sink.onCheckpoint(snapshot(current, PlayEndReason.Stopped))
    }

    private fun openSession() {
        val recordingId = item?.recordingId ?: return
        session = Session(recordingId, clock.wallMs(), contextPlaylistId()).apply {
            runningSinceElapsedMs = clock.elapsedMs()
        }
    }

    private fun closeSession(endReason: PlayEndReason) {
        val current = session ?: return
        session = null
        sink.onFinished(snapshot(current, endReason))
    }

    private fun pauseAccumulating(session: Session, nowElapsedMs: Long) {
        val since = session.runningSinceElapsedMs ?: return
        session.playedMs += (nowElapsedMs - since).coerceAtLeast(0L)
        session.runningSinceElapsedMs = null
    }

    private fun snapshot(session: Session, endReason: PlayEndReason): TrackedPlay {
        val since = session.runningSinceElapsedMs
        val played = session.playedMs + if (since != null) (clock.elapsedMs() - since).coerceAtLeast(0L) else 0L
        // The core rejects an end before the start, or more listening than wall-clock
        // time -- both possible if the wall clock is adjusted mid-track.
        val endedAt = maxOf(clock.wallMs(), session.startedAtWallMs)
        return TrackedPlay(
            recordingId = session.recordingId,
            startedAtMs = session.startedAtWallMs,
            endedAtMs = endedAt,
            playedMs = played.coerceIn(0L, endedAt - session.startedAtWallMs),
            trackMs = (durationMs ?: 0L).coerceAtLeast(0L),
            endReason = endReason,
            contextPlaylistId = session.contextPlaylistId,
        )
    }
}
