// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What looking for a `.lrc` next to the audio found: the name it looked for (for the empty state) and the file's bytes, if any. */
data class LrcLookup(val expectedName: String?, val bytes: ByteArray?)

/** Everything mode `6` and the home's `lyrics` pane need about the current track's lyrics. */
data class LyricsState(
    /** The worktree item the state belongs to (docs/design.md §6.3); `null` when nothing is loaded. */
    val mediaId: String? = null,
    val recordingId: String? = null,
    val loaded: LoadedLyrics? = null,
    /** The user's own offset for [recordingId], in ms (see [LyricsTimeline] for the sign). */
    val userOffsetMs: Long = 0L,
    /** `<nome-do-arquivo>.lrc`, for the empty state's hint. */
    val expectedLrcName: String? = null,
    val loading: Boolean = false,
) {
    val synced: Lyrics.Synced? get() = loaded?.lyrics as? Lyrics.Synced

    /** `[offset:]` from the source plus [userOffsetMs] — what [LyricsTimeline] is given. */
    val totalOffsetMs: Long get() = (synced?.sourceOffsetMs ?: 0L) + userOffsetMs
}

/**
 * Bridges the three things lyrics depend on — the current track (from the
 * player), the `.lrc` lookup (I/O) and the embedded tags (from the playback
 * service, asynchronously and keyed by item) — into one [state]. A plain
 * class so the ordering is unit-tested with fakes; `LyricsViewModel` only
 * holds one and forwards to it.
 *
 * Every load runs one at a time behind [mutex], in arrival order, and a
 * finished load is only published if it still belongs to the latest track
 * requested: skipping tracks quickly never shows the previous track's
 * lyrics. The offset is read and written per recording through
 * [LyricsOffsetStore].
 */
class LyricsController(
    private val scope: CoroutineScope,
    private val findLrc: suspend (recordingId: String) -> LrcLookup,
    private val offsets: LyricsOffsetStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val jobs: JobRegistry = JobRegistry(),
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(LyricsState())
    val state: StateFlow<LyricsState> = _state.asStateFlow()

    /** The latest track asked for — set synchronously, checked after every suspend point. */
    @Volatile private var requested: Pair<String?, String?> = null to null

    /** Embedded tags of the latest item the player reported, decoded once. */
    private var embedded: Pair<String, DecodedEmbeddedLyrics>? = null

    /** The last `.lrc` lookup, kept so embedded tags arriving late don't re-read the file. */
    private var lrc: Pair<String, LrcLookup>? = null

    /** The player moved to [mediaId] (recording [recordingId]); a no-op if that's already the current one. */
    fun onTrackChanged(mediaId: String?, recordingId: String?) {
        if (requested == mediaId to recordingId) return
        requested = mediaId to recordingId
        scope.launch { mutex.withLock { reload(mediaId, recordingId, rereadLrc = true) } }
    }

    /** Looks for the `.lrc` again (mode 6 opening): picks up a file the user just put next to the audio. */
    fun refresh() {
        val (mediaId, recordingId) = requested
        scope.launch { mutex.withLock { reload(mediaId, recordingId, rereadLrc = true) } }
    }

    /** The playback service read [tags] for item [mediaId]. */
    fun onEmbeddedTags(mediaId: String, tags: EmbeddedLyricsTags) {
        scope.launch {
            mutex.withLock {
                embedded = mediaId to EmbeddedLyricsDecoder.decode(tags)
                val (currentMedia, currentRecording) = requested
                if (currentMedia == mediaId) reload(currentMedia, currentRecording, rereadLrc = false)
            }
        }
    }

    /**
     * `:lyrics offset ±N` / the `−100 ms`/`+100 ms` buttons: shifts the
     * user offset by [deltaMs]. Returns the new user offset, or `null` when
     * there are no synced lyrics to shift (plain text, none, no track).
     */
    fun adjustOffset(deltaMs: Long): Long? = setOffsetInternal { it + deltaMs }

    /** `:lyrics offset N` (and the middle button, which sends 0): sets the user offset outright. */
    fun setOffset(offsetMs: Long): Long? = setOffsetInternal { offsetMs }

    private fun setOffsetInternal(transform: (Long) -> Long): Long? {
        val current = _state.value
        val recordingId = current.recordingId ?: return null
        if (current.synced == null) return null
        val next = transform(current.userOffsetMs).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
        _state.update { if (it.recordingId == recordingId) it.copy(userOffsetMs = next) else it }
        scope.launch { mutex.withLock { withContext(io) { offsets.set(recordingId, next) } } }
        return next
    }

    private suspend fun reload(mediaId: String?, recordingId: String?, rereadLrc: Boolean) {
        if (mediaId == null || recordingId == null) {
            if (requested == mediaId to recordingId) _state.value = LyricsState(mediaId = mediaId, recordingId = recordingId)
            return
        }
        if (_state.value.mediaId != mediaId || _state.value.recordingId != recordingId) {
            _state.value = LyricsState(mediaId = mediaId, recordingId = recordingId, loading = true)
        }
        val job = jobs.start(JobKind.LyricsLoad)
        var completed = false
        val (stored, lookup) = try {
            val stored = withContext(io) { offsets.get(recordingId) }
            val lookup = lrc?.takeIf { !rereadLrc && it.first == recordingId }?.second
                ?: withContext(io) { findLrc(recordingId) }.also { lrc = recordingId to it }
            completed = true
            stored to lookup
        } finally {
            job.finish(stopped = !completed)
        }
        // A newer track was asked for while this one was loading: drop this result.
        if (requested != mediaId to recordingId) return
        val tags = embedded?.takeIf { it.first == mediaId }?.second
        // Reloading the track already on screen (refresh, late tags): its live offset may be
        // newer than the store's, whose write is still queued behind this load.
        val live = _state.value.takeIf { it.recordingId == recordingId && !it.loading }?.userOffsetMs
        _state.value = LyricsState(
            mediaId = mediaId,
            recordingId = recordingId,
            loaded = LyricsSources.resolve(lookup.bytes, tags),
            userOffsetMs = live ?: stored,
            expectedLrcName = lookup.expectedName,
            loading = false,
        )
    }

    companion object {
        /** The user offset is kept within ±30 s: past that it's the wrong file, not a sync problem. */
        const val MAX_OFFSET_MS = 30_000L
    }
}
