// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.coreffi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.ishell_core_ffi.CoreEvent
import uniffi.ishell_core_ffi.EventListener as UniffiEventListener
import uniffi.ishell_core_ffi.audioHash as uniffiAudioHash
import uniffi.ishell_core_ffi.coreVersion as uniffiCoreVersion
import uniffi.ishell_core_ffi.countsAsPlay as uniffiCountsAsPlay
import uniffi.ishell_core_ffi.openListeningHistory as uniffiOpenListeningHistory
import uniffi.ishell_core_ffi.openLibrary as uniffiOpenLibrary
import uniffi.ishell_core_ffi.openPlaylistStore as uniffiOpenPlaylistStore
import uniffi.ishell_core_ffi.ping as uniffiPing
import uniffi.ishell_core_ffi.schemaVersion as uniffiSchemaVersion
import uniffi.ishell_core_ffi.AlbumRow as UniffiAlbumRow
import uniffi.ishell_core_ffi.ArtistRow as UniffiArtistRow
import uniffi.ishell_core_ffi.AudioHashException
import uniffi.ishell_core_ffi.CommitRow as UniffiCommitRow
import uniffi.ishell_core_ffi.Diff as UniffiDiff
import uniffi.ishell_core_ffi.DiffLine as UniffiDiffLine
import uniffi.ishell_core_ffi.DiffLineKind as UniffiDiffLineKind
import uniffi.ishell_core_ffi.EndReason as UniffiEndReason
import uniffi.ishell_core_ffi.FileDetails as UniffiFileDetails
import uniffi.ishell_core_ffi.FileRow as UniffiFileRow
import uniffi.ishell_core_ffi.HistoryException
import uniffi.ishell_core_ffi.ItemRow as UniffiItemRow
import uniffi.ishell_core_ffi.LibraryException
import uniffi.ishell_core_ffi.LocationRow as UniffiLocationRow
import uniffi.ishell_core_ffi.MissingTrack as UniffiMissingTrack
import uniffi.ishell_core_ffi.PlaylistException
import uniffi.ishell_core_ffi.PlaylistRef as UniffiPlaylistRef
import uniffi.ishell_core_ffi.PlaylistRow as UniffiPlaylistRow
import uniffi.ishell_core_ffi.PlaylistSource as UniffiPlaylistSource
import uniffi.ishell_core_ffi.PlayRecord as UniffiPlayRecord
import uniffi.ishell_core_ffi.RecordingStats as UniffiRecordingStats
import uniffi.ishell_core_ffi.RelinkCandidate as UniffiRelinkCandidate
import uniffi.ishell_core_ffi.RelinkReason as UniffiRelinkReason
import uniffi.ishell_core_ffi.ScanId as UniffiScanId
import uniffi.ishell_core_ffi.ScanSummary as UniffiScanSummary
import uniffi.ishell_core_ffi.ScannedTrack as UniffiScannedTrack
import uniffi.ishell_core_ffi.SourceDescriptor as UniffiSourceDescriptor
import uniffi.ishell_core_ffi.SourceKind as UniffiSourceKind
import uniffi.ishell_core_ffi.SourceRow as UniffiSourceRow
import uniffi.ishell_core_ffi.TimeRange as UniffiTimeRange
import uniffi.ishell_core_ffi.TrackRow as UniffiTrackRow
import uniffi.ishell_core_ffi.Worktree as UniffiWorktree

/**
 * Thin Kotlin facade over the uniffi-generated `uniffi.ishell_core_ffi` bindings.
 *
 * Callers outside this module should go through here rather than importing
 * `uniffi.ishell_core_ffi.*` directly, so the generated package stays an
 * implementation detail of :core-ffi.
 */
object IshellCore {

    fun version(): String = uniffiCoreVersion()

    fun interface EventListener {
        fun onEvent(event: Event)
    }

    sealed interface Event {
        data class Pong(val nonce: Long, val atUnixMs: Long) : Event
    }

    /**
     * Synchronous; the core delivers the event on the calling thread before
     * `ping` returns, including when called from a non-main thread.
     */
    fun ping(nonce: Long, listener: EventListener) {
        uniffiPing(
            object : UniffiEventListener {
                override fun onEvent(event: CoreEvent) {
                    listener.onEvent(event.toPublic())
                }
            },
            nonce.toULong(),
        )
    }

    private fun CoreEvent.toPublic(): Event =
        when (this) {
            is CoreEvent.Pong -> Event.Pong(nonce = nonce.toLong(), atUnixMs = atUnixMs.toLong())
        }

    /** The newest database schema this core knows, SQLite's `user_version`. One with a newer schema is refused by [openLibrary]. */
    fun schemaVersion(): Int = uniffiSchemaVersion().toInt()

    /** Why a file has no [audioHash]. All but [Io] are about its content: trying again gives the same. */
    sealed class AudioHashError(message: String) : Exception(message) {
        data object Unsupported : AudioHashError("unsupported audio format")
        data object NoAudio : AudioHashError("no audio in the file")
        data object Truncated : AudioHashError("the audio file is truncated")
        data class Corrupt(val detail: String) : AudioHashError(detail)
        data class Io(val detail: String) : AudioHashError(detail)
    }

    /**
     * The hash of the audio in an open file, without its tags. [fd] stays
     * open, but its position moves. Blocks while it reads the whole file.
     */
    fun audioHash(fd: Int): String = try {
        uniffiAudioHash(fd)
    } catch (e: AudioHashException) {
        throw when (e) {
            is AudioHashException.Unsupported -> AudioHashError.Unsupported
            is AudioHashException.NoAudio -> AudioHashError.NoAudio
            is AudioHashException.Truncated -> AudioHashError.Truncated
            is AudioHashException.Corrupt -> AudioHashError.Corrupt(e.detail)
            is AudioHashException.Io -> AudioHashError.Io(e.detail)
        }
    }

    /** Opens (or creates) the on-device music library index at [dbPath]. */
    suspend fun openLibrary(dbPath: String): Library = withContext(Dispatchers.IO) {
        Library(uniffiOpenLibrary(dbPath))
    }

    enum class SourceKind {
        MediaStore,
        SafTree,
        File,
    }

    data class SourceDescriptor(val kind: SourceKind, val root: String)

    data class SourceRow(val id: String, val kind: SourceKind, val root: String, val addedAtUnixMs: Long)

    /** Opaque handle for an in-progress scan; pass it to [Library.upsertBatch] and [Library.finishScan]. */
    data class ScanId(internal val sourceId: String, internal val scanSeq: Long)

    /**
     * [relinked] are playlist items that got their track back, with no doubt
     * about it. [doubtful] are tracks missing from the queue or a playlist
     * that may be one of several files, for the user to choose ([RelinkApi]).
     */
    data class ScanSummary(val added: Int, val updated: Int, val removed: Int, val relinked: Int = 0, val doubtful: Int = 0)

    /** One file as reported by the Android-side scanner, not yet resolved to a recording. */
    data class ScannedTrack(
        val uri: String,
        val title: String,
        val artist: String? = null,
        val album: String? = null,
        val albumArtist: String? = null,
        val trackNo: Int? = null,
        val discNo: Int? = null,
        val year: Int? = null,
        val durationMs: Long? = null,
        val codec: String? = null,
        val bitrate: Int? = null,
        val sampleRate: Int? = null,
        val size: Long? = null,
        val mtime: Long? = null,
        val mbid: String? = null,
        /** Where the file is, when [uri] doesn't say it (MediaStore). */
        val path: String? = null,
    )

    /** A file of a source. [hasDetails] is whether its [FileDetails] are known, for the file as it is now. */
    data class FileRow(
        val recordingId: String,
        val title: String,
        val uri: String,
        val path: String?,
        val size: Long?,
        val mtime: Long?,
        val audioHash: String?,
        val hasDetails: Boolean,
    )

    /**
     * What can only be known by reading a whole file. [size] and [mtime] are
     * the [FileRow]'s: if the library has another version of the file by
     * then, this is ignored.
     */
    data class FileDetails(
        val uri: String,
        val size: Long?,
        val mtime: Long?,
        /** `null` if the file has none; it isn't asked for again until the file changes. */
        val audioHash: String?,
        /** `null` leaves the ones that are known; empty is that there are none. */
        val genres: List<String>?,
    )

    /** A track that the queue, a playlist or the history refers to and that isn't in the library. */
    data class MissingTrack(
        val identityId: String,
        val title: String,
        val artist: String?,
        val album: String?,
        val durationMs: Long?,
        /** Where it was: a path if there is one, else a uri. */
        val place: String?,
        val inQueue: Boolean,
        /** How many playlists have it now; older commits don't count. */
        val playlists: Int,
        val plays: Int,
        val candidates: Int,
    )

    /** Why a file may be the [MissingTrack], the strongest first. */
    enum class RelinkReason { Mbid, AudioHash, Tags, Place, Title, FileName }

    data class RelinkCandidate(val track: TrackRow, val reason: RelinkReason)

    data class ArtistRow(val name: String, val albumCount: Int, val trackCount: Int)

    data class AlbumRow(val title: String?, val year: Int?, val trackCount: Int, val durationMs: Long)

    data class TrackRow(
        val id: String,
        val title: String,
        val artist: String?,
        val album: String?,
        val albumArtist: String?,
        val trackNo: Int?,
        val discNo: Int?,
        val year: Int?,
        val durationMs: Long?,
        val codec: String?,
        val bitrate: Int?,
        val sampleRate: Int?,
        val mbid: String?,
        val addedAtUnixMs: Long,
        val updatedAtUnixMs: Long,
        /** Where to play/read this recording from — the preferred location when it has more than one. */
        val uri: String,
        val genres: List<String> = emptyList(),
    )

    data class LocationRow(
        val sourceId: String,
        val sourceKind: SourceKind,
        val uri: String,
        val size: Long?,
        val mtime: Long?,
    )

    sealed class LibraryError(message: String) : Exception(message) {
        data class Database(val detail: String) : LibraryError(detail)
        data object UnknownScan : LibraryError("unknown or already-finished scan id")
    }

    /** What [Library] needs to be told about its files after a scan, split out so the app can fake it in JVM unit tests. */
    interface FileDetailsApi {
        suspend fun sources(): List<SourceRow>

        /** At most [limit] files with no [FileDetails] yet, first those that playlists, the queue or the history need. */
        suspend fun filesNeedingDetails(sourceId: String, limit: Int): List<FileRow>

        /** Returns how many playlist items got their track back with it. */
        suspend fun addFileDetails(sourceId: String, files: List<FileDetails>): Int
    }

    /** [Library]'s missing tracks, split out like [FileDetailsApi]. */
    interface RelinkApi {
        /** First what the queue and the playlists have now. */
        suspend fun missingTracks(): List<MissingTrack>

        /** The most likely first. */
        suspend fun relinkCandidates(identityId: String): List<RelinkCandidate>

        /** Every item and play of [identityId] becomes [recordingId]. Returns how many playlist items, in every commit. */
        suspend fun relink(identityId: String, recordingId: String): Int
    }

    /**
     * Suspending facade over the generated `uniffi.ishell_core_ffi.LibraryIndex`
     * (named that on the Rust side, not `Library`, to avoid colliding with
     * `com.sun.jna.Library` in the generated Kotlin — see that module's doc):
     * every method hops to [Dispatchers.IO] since the Rust side does blocking
     * SQLite I/O, and generated types never escape this class's boundary.
     * One instance is meant to be opened at app startup and shared — see
     * `IshellApplication` in the `:app` module.
     */
    class Library internal constructor(private val inner: uniffi.ishell_core_ffi.LibraryIndex) : AutoCloseable, FileDetailsApi, RelinkApi {

        /** Closes the database, once the stores opened from it are gone too. The app's own is never closed. */
        override fun close() = inner.close()

        suspend fun beginScan(source: SourceDescriptor): ScanId = io {
            inner.beginScan(source.toUniffi()).toPublic()
        }

        suspend fun upsertBatch(scan: ScanId, tracks: List<ScannedTrack>) = io {
            inner.upsertBatch(scan.toUniffi(), tracks.map { it.toUniffi() })
        }

        suspend fun finishScan(scan: ScanId): ScanSummary = io {
            inner.finishScan(scan.toUniffi()).toPublic()
        }

        suspend fun artists(): List<ArtistRow> = io { inner.artists().map { it.toPublic() } }

        suspend fun albums(artist: String): List<AlbumRow> = io { inner.albums(artist).map { it.toPublic() } }

        suspend fun tracks(artist: String, album: String?): List<TrackRow> =
            io { inner.tracks(artist, album).map { it.toPublic() } }

        suspend fun track(id: String): TrackRow? = io { inner.track(id)?.toPublic() }

        suspend fun locations(recordingId: String): List<LocationRow> =
            io { inner.locations(recordingId).map { it.toPublic() } }

        override suspend fun sources(): List<SourceRow> = io { inner.sources().map { it.toPublic() } }

        /** Every file of a source. */
        suspend fun files(sourceId: String): List<FileRow> = io { inner.files(sourceId).map { it.toPublic() } }

        override suspend fun filesNeedingDetails(sourceId: String, limit: Int): List<FileRow> =
            io { inner.filesNeedingDetails(sourceId, limit.toUInt()).map { it.toPublic() } }

        override suspend fun addFileDetails(sourceId: String, files: List<FileDetails>): Int =
            io { inner.addFileDetails(sourceId, files.map { it.toUniffi() }).toInt() }

        override suspend fun missingTracks(): List<MissingTrack> = io { inner.missingTracks().map { it.toPublic() } }

        override suspend fun relinkCandidates(identityId: String): List<RelinkCandidate> =
            io { inner.relinkCandidates(identityId).map { it.toPublic() } }

        override suspend fun relink(identityId: String, recordingId: String): Int = io { inner.relink(identityId, recordingId).toInt() }

        suspend fun removeSource(id: String) = io { inner.removeSource(id) }

        /**
         * Opens the playlist store sharing this library's own connection
         * (see `core-ffi::playlist`'s module doc on the Rust side for why
         * it's a sibling handle rather than more methods on this class).
         */
        suspend fun openPlaylistStore(): PlaylistStore = io { PlaylistStore(uniffiOpenPlaylistStore(inner)) }

        /** Opens the listening history stored in this library's database, sharing its connection (same arrangement as [openPlaylistStore]). */
        suspend fun openListeningHistory(): ListeningHistory = io { ListeningHistory(uniffiOpenListeningHistory(inner)) }

        private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
            try {
                block()
            } catch (e: LibraryException) {
                throw e.toPublic()
            }
        }
    }

    enum class DiffLineKind { Added, Removed, Moved }

    data class PlaylistRow(val id: String, val name: String, val trackCount: Int, val headShort: String, val updatedAtUnixMs: Long)

    data class CommitRow(
        val id: String,
        val short: String,
        val message: String,
        val createdAtUnixMs: Long,
        val added: Int,
        val removed: Int,
    )

    data class ItemRow(
        val itemId: String,
        /** `null` when the recording this item pointed at has left the library — see [available]. */
        val recordingId: String?,
        val title: String,
        val artist: String?,
        val album: String?,
        val durationMs: Long?,
        val available: Boolean,
    )

    data class Worktree(val checkedOut: PlaylistRow?, val items: List<ItemRow>, val dirty: Boolean)

    /** What to create a new playlist from — see [PlaylistStore.createPlaylist]. */
    sealed interface PlaylistSource {
        data object Worktree : PlaylistSource
        data class Commit(val id: String) : PlaylistSource
        data object Empty : PlaylistSource
    }

    /** A point in playlist history to diff or load — see [PlaylistStore.diff]. */
    sealed interface PlaylistRef {
        data object Worktree : PlaylistRef
        data class Head(val playlistId: String) : PlaylistRef
        data class Commit(val id: String) : PlaylistRef
    }

    data class DiffLine(val kind: DiffLineKind, val item: ItemRow)

    data class Diff(val lines: List<DiffLine>, val unchanged: Int)

    sealed class PlaylistError(message: String) : Exception(message) {
        data class Database(val detail: String) : PlaylistError(detail)
        data object DirtyWorktree : PlaylistError("worktree has uncommitted changes")
        data object DetachedWorktree : PlaylistError("no playlist is checked out")
        data object NoChanges : PlaylistError("nothing to commit")
        data object UnknownItem : PlaylistError("unknown item")
        data object UnknownPlaylist : PlaylistError("unknown playlist")
        data object UnknownCommit : PlaylistError("unknown commit")
        data object UnknownRecording : PlaylistError("unknown recording")
        data object DuplicateName : PlaylistError("a playlist with that name already exists")
        data object PlaylistCheckedOut : PlaylistError("playlist is checked out; use worktreeInsert and commit instead")
        data object InvalidRange : PlaylistError("time range starts after it ends")
    }

    /**
     * [PlaylistStore]'s public contract, split out so callers that need to
     * fake it in a JVM unit test (no real uniffi object involved — see
     * `app`'s `QueueControllerTest`) can implement this interface directly;
     * [PlaylistStore] itself is the only real implementation.
     */
    interface PlaylistStoreApi {
        suspend fun worktree(): Worktree
        suspend fun worktreeReplace(recordingIds: List<String>)
        suspend fun worktreeInsert(afterItemId: String?, recordingIds: List<String>)
        suspend fun worktreeRemove(itemId: String)
        suspend fun worktreeMove(itemId: String, afterItemId: String?)
        suspend fun commit(message: String): CommitRow
        suspend fun playlists(): List<PlaylistRow>
        suspend fun createPlaylist(name: String, from: PlaylistSource): PlaylistRow

        /**
         * Appends [recordingIds] to the end of the playlist [playlistId] as one
         * new commit, without touching the live worktree — for a playlist that
         * is **not** the checked-out one. Throws [PlaylistError.PlaylistCheckedOut]
         * for the checked-out playlist; use [worktreeInsert] + [commit] there.
         */
        suspend fun appendToPlaylist(playlistId: String, recordingIds: List<String>): CommitRow

        suspend fun renamePlaylist(id: String, name: String)
        suspend fun deletePlaylist(id: String)
        suspend fun checkout(playlistId: String, force: Boolean)
        suspend fun checkoutCommit(commitId: String)

        /**
         * Unlinks the worktree from the checked-out playlist, like `git checkout
         * --detach`: items, base commit and uncommitted changes stay, and the
         * playlist isn't touched. Does nothing if none is checked out. From then
         * on only [createPlaylist] from the worktree can save the queue.
         */
        suspend fun detach()
        suspend fun log(playlistId: String): List<CommitRow>
        suspend fun diff(a: PlaylistRef, b: PlaylistRef): Diff
    }

    /**
     * What happened to every playlist in a range. [commits] includes [merges];
     * [branches] are playlists created, deleted ones too; [added]/[removed]
     * are tracks.
     */
    data class PlaylistActivity(val commits: Int, val merges: Int, val branches: Int, val added: Int, val removed: Int)

    /** [PlaylistStore]'s read-only query for the stats mode (docs/design.md §6.8), split like [ListeningStatsApi]. */
    interface PlaylistStatsApi {
        suspend fun playlistActivity(range: TimeRange): PlaylistActivity
    }

    /**
     * Suspending facade over the generated `PlaylistStoreHandle` — same
     * shape/reasoning as [Library]: every method hops to [Dispatchers.IO]
     * and generated types never escape this class's boundary. Obtained via
     * [Library.openPlaylistStore], sharing that library's connection.
     */
    class PlaylistStore internal constructor(private val inner: uniffi.ishell_core_ffi.PlaylistStoreHandle) : PlaylistStoreApi, PlaylistStatsApi {

        override suspend fun worktree(): Worktree = io { inner.worktree().toPublic() }

        override suspend fun worktreeReplace(recordingIds: List<String>) = io { inner.worktreeReplace(recordingIds) }

        override suspend fun worktreeInsert(afterItemId: String?, recordingIds: List<String>) =
            io { inner.worktreeInsert(afterItemId, recordingIds) }

        override suspend fun worktreeRemove(itemId: String) = io { inner.worktreeRemove(itemId) }

        override suspend fun worktreeMove(itemId: String, afterItemId: String?) = io { inner.worktreeMove(itemId, afterItemId) }

        override suspend fun commit(message: String): CommitRow = io { inner.commit(message).toPublic() }

        override suspend fun playlists(): List<PlaylistRow> = io { inner.playlists().map { it.toPublic() } }

        override suspend fun createPlaylist(name: String, from: PlaylistSource): PlaylistRow =
            io { inner.createPlaylist(name, from.toUniffi()).toPublic() }

        override suspend fun appendToPlaylist(playlistId: String, recordingIds: List<String>): CommitRow =
            io { inner.appendToPlaylist(playlistId, recordingIds).toPublic() }

        override suspend fun renamePlaylist(id: String, name: String) = io { inner.renamePlaylist(id, name) }

        override suspend fun deletePlaylist(id: String) = io { inner.deletePlaylist(id) }

        override suspend fun checkout(playlistId: String, force: Boolean) = io { inner.checkout(playlistId, force) }

        override suspend fun checkoutCommit(commitId: String) = io { inner.checkoutCommit(commitId) }

        override suspend fun detach() = io { inner.detach() }

        override suspend fun log(playlistId: String): List<CommitRow> = io { inner.log(playlistId).map { it.toPublic() } }

        override suspend fun diff(a: PlaylistRef, b: PlaylistRef): Diff = io { inner.diff(a.toUniffi(), b.toUniffi()).toPublic() }

        override suspend fun playlistActivity(range: TimeRange): PlaylistActivity = io {
            inner.playlistActivity(range.toUniffi()).let {
                PlaylistActivity(it.commits.toInt(), it.merges.toInt(), it.branches.toInt(), it.added.toInt(), it.removed.toInt())
            }
        }

        private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
            try {
                block()
            } catch (e: PlaylistException) {
                throw e.toPublic()
            }
        }
    }

    /**
     * The core's single "counts as a play" rule (scrobble-style thresholds:
     * the track is at least 30 s long, and half of it or 4 min was heard).
     * History stores every raw event; only counts follow this rule, times
     * are always raw — see `core-ffi::history`'s module doc.
     */
    fun countsAsPlay(playedMs: Long, trackMs: Long): Boolean = uniffiCountsAsPlay(playedMs, trackMs)

    enum class EndReason { Completed, Skipped, Stopped, Error }

    /** One raw playback event for [ListeningHistoryApi.recordPlay]. Times are Unix ms, UTC. */
    data class PlayRecord(
        val recordingId: String,
        val startedAtUnixMs: Long,
        val endedAtUnixMs: Long,
        val playedMs: Long,
        val trackMs: Long,
        val endReason: EndReason,
        val contextPlaylistId: String?,
    )

    /** [playCount] counts only plays passing [countsAsPlay]; [lastPlayedAtUnixMs] is the latest of those. */
    data class RecordingStats(val playCount: Int, val lastPlayedAtUnixMs: Long?)

    sealed class HistoryError(message: String) : Exception(message) {
        data class Database(val detail: String) : HistoryError(detail)

        /** The recording isn't in the library (never indexed, or removed since). */
        data object UnknownRecording : HistoryError("unknown recording")
        data class InvalidPlay(val detail: String) : HistoryError(detail)
        data object InvalidRange : HistoryError("time range starts after it ends")
        data object InvalidUtcOffset : HistoryError("utc offset must be between -720 and 840 minutes")
    }

    /** [ListeningHistory]'s contract, split out so the app can fake it in JVM unit tests (same reason as [PlaylistStoreApi]). */
    interface ListeningHistoryApi {
        /** Records one raw event; returns the new play's id. */
        suspend fun recordPlay(play: PlayRecord): String
        suspend fun recordingStats(recordingId: String): RecordingStats

        /** Deletes every play; returns how many there were. */
        suspend fun deleteAllHistory(): Int
    }

    /** `[fromUnixMs, toUnixMs)` of a play's start, Unix ms UTC. */
    data class TimeRange(val fromUnixMs: Long, val toUnixMs: Long)

    /** Counted plays and raw listening time (every `playedMs`, skips included) for a range. */
    data class ListeningSummary(val playCount: Int, val listeningMs: Long)

    /** Runs of local days with a counted play: [current] ends today (or yesterday, if today has none yet). */
    data class ListeningStreak(val current: Int, val best: Int)

    /** One local day ([day] is `YYYY-MM-DD` in the requested offset) with at least one event. */
    data class DayPlays(val day: String, val playCount: Int, val listeningMs: Long)

    /** One local hour (0–23); a play belongs wholly to the hour it started in. */
    data class HourPlays(val hour: Int, val playCount: Int, val listeningMs: Long)

    data class ArtistPlays(val artist: String, val playCount: Int, val listeningMs: Long)

    data class AlbumPlays(val album: String, val artist: String, val playCount: Int, val listeningMs: Long)

    /**
     * A recording's plays, by the history's own snapshot of its tags. [recordingId]
     * is `null` once the file left the library (the plays stay); [available] is
     * whether the recording can still be played.
     */
    data class RecordingPlays(
        val recordingId: String?,
        val title: String,
        val artist: String,
        val album: String?,
        val playCount: Int,
        val listeningMs: Long,
        val available: Boolean,
    )

    /** A track the user skipped at least twice before it counted as a play. [recordingId] is `null` once the file left the library. */
    data class RecordingSkips(val recordingId: String?, val title: String, val artist: String, val skips: Int)

    /**
     * The history's read-only queries for the stats mode (docs/design.md §6.8),
     * split from [ListeningHistoryApi] so the stats code can be faked on the JVM
     * without the recorder's fakes having to implement them. Times are always
     * raw, counts follow [countsAsPlay]; `top*` leave out groups with no counted play.
     */
    interface ListeningStatsApi {
        suspend fun summary(range: TimeRange): ListeningSummary
        suspend fun newRecordings(range: TimeRange): Int
        suspend fun listeningStreak(nowUnixMs: Long, utcOffsetMinutes: Int): ListeningStreak
        suspend fun playsByDay(range: TimeRange, utcOffsetMinutes: Int): List<DayPlays>
        suspend fun playsByHour(range: TimeRange, utcOffsetMinutes: Int): List<HourPlays>
        suspend fun topArtists(range: TimeRange, limit: Int): List<ArtistPlays>
        suspend fun topAlbums(range: TimeRange, limit: Int): List<AlbumPlays>
        suspend fun topRecordings(range: TimeRange, limit: Int): List<RecordingPlays>

        /** Most skips first; only [EndReason.Skipped] plays that don't count, of tracks of 30 s or more. */
        suspend fun mostSkipped(range: TimeRange, limit: Int): List<RecordingSkips>
    }

    /** Suspending facade over the generated `ListeningHistoryHandle` — same shape as [PlaylistStore]. Obtained via [Library.openListeningHistory]. */
    class ListeningHistory internal constructor(private val inner: uniffi.ishell_core_ffi.ListeningHistoryHandle) : ListeningHistoryApi, ListeningStatsApi {

        override suspend fun recordPlay(play: PlayRecord): String = io { inner.recordPlay(play.toUniffi()) }

        override suspend fun recordingStats(recordingId: String): RecordingStats = io { inner.recordingStats(recordingId).toPublic() }

        override suspend fun deleteAllHistory(): Int = io { inner.deleteAllHistory().toInt() }

        override suspend fun summary(range: TimeRange): ListeningSummary = io {
            inner.summary(range.toUniffi()).let { ListeningSummary(it.playCount.toInt(), it.listeningMs) }
        }

        override suspend fun newRecordings(range: TimeRange): Int = io { inner.newRecordings(range.toUniffi()).toInt() }

        override suspend fun listeningStreak(nowUnixMs: Long, utcOffsetMinutes: Int): ListeningStreak = io {
            inner.listeningStreak(nowUnixMs, utcOffsetMinutes).let { ListeningStreak(it.current.toInt(), it.best.toInt()) }
        }

        override suspend fun playsByDay(range: TimeRange, utcOffsetMinutes: Int): List<DayPlays> = io {
            inner.playsByDay(range.toUniffi(), utcOffsetMinutes).map { DayPlays(it.day, it.playCount.toInt(), it.listeningMs) }
        }

        override suspend fun playsByHour(range: TimeRange, utcOffsetMinutes: Int): List<HourPlays> = io {
            inner.playsByHour(range.toUniffi(), utcOffsetMinutes).map { HourPlays(it.hour.toInt(), it.playCount.toInt(), it.listeningMs) }
        }

        override suspend fun topArtists(range: TimeRange, limit: Int): List<ArtistPlays> = io {
            inner.topArtists(range.toUniffi(), limit.toUInt()).map { ArtistPlays(it.artist, it.playCount.toInt(), it.listeningMs) }
        }

        override suspend fun topAlbums(range: TimeRange, limit: Int): List<AlbumPlays> = io {
            inner.topAlbums(range.toUniffi(), limit.toUInt()).map { AlbumPlays(it.album, it.artist, it.playCount.toInt(), it.listeningMs) }
        }

        override suspend fun topRecordings(range: TimeRange, limit: Int): List<RecordingPlays> = io {
            inner.topRecordings(range.toUniffi(), limit.toUInt()).map {
                RecordingPlays(it.recordingId, it.title, it.artist, it.album, it.playCount.toInt(), it.listeningMs, it.available)
            }
        }

        override suspend fun mostSkipped(range: TimeRange, limit: Int): List<RecordingSkips> = io {
            inner.mostSkipped(range.toUniffi(), limit.toUInt()).map { RecordingSkips(it.recordingId, it.title, it.artist, it.skips.toInt()) }
        }

        private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
            try {
                block()
            } catch (e: HistoryException) {
                throw e.toPublic()
            }
        }
    }

    private fun EndReason.toUniffi(): UniffiEndReason = when (this) {
        EndReason.Completed -> UniffiEndReason.COMPLETED
        EndReason.Skipped -> UniffiEndReason.SKIPPED
        EndReason.Stopped -> UniffiEndReason.STOPPED
        EndReason.Error -> UniffiEndReason.ERROR
    }

    private fun PlayRecord.toUniffi() = UniffiPlayRecord(
        recordingId = recordingId,
        startedAt = startedAtUnixMs,
        endedAt = endedAtUnixMs,
        playedMs = playedMs,
        trackMs = trackMs,
        endReason = endReason.toUniffi(),
        contextPlaylistId = contextPlaylistId,
    )

    private fun TimeRange.toUniffi() = UniffiTimeRange(fromMs = fromUnixMs, toMs = toUnixMs)

    private fun UniffiRecordingStats.toPublic() = RecordingStats(playCount = playCount.toInt(), lastPlayedAtUnixMs = lastPlayedAt)

    private fun HistoryException.toPublic(): HistoryError = when (this) {
        is HistoryException.Database -> HistoryError.Database(detail)
        is HistoryException.UnknownRecording -> HistoryError.UnknownRecording
        is HistoryException.InvalidPlay -> HistoryError.InvalidPlay(detail)
        is HistoryException.InvalidRange -> HistoryError.InvalidRange
        is HistoryException.InvalidUtcOffset -> HistoryError.InvalidUtcOffset
    }

    private fun SourceKind.toUniffi(): UniffiSourceKind = when (this) {
        SourceKind.MediaStore -> UniffiSourceKind.MEDIA_STORE
        SourceKind.SafTree -> UniffiSourceKind.SAF_TREE
        SourceKind.File -> UniffiSourceKind.FILE
    }

    private fun UniffiSourceKind.toPublic(): SourceKind = when (this) {
        UniffiSourceKind.MEDIA_STORE -> SourceKind.MediaStore
        UniffiSourceKind.SAF_TREE -> SourceKind.SafTree
        UniffiSourceKind.FILE -> SourceKind.File
    }

    private fun SourceDescriptor.toUniffi() = UniffiSourceDescriptor(kind = kind.toUniffi(), root = root)

    private fun UniffiSourceRow.toPublic() =
        SourceRow(id = id, kind = kind.toPublic(), root = root, addedAtUnixMs = addedAt)

    private fun ScanId.toUniffi() = UniffiScanId(sourceId = sourceId, scanSeq = scanSeq)

    private fun UniffiScanId.toPublic() = ScanId(sourceId = sourceId, scanSeq = scanSeq)

    private fun UniffiScanSummary.toPublic() =
        ScanSummary(added.toInt(), updated.toInt(), removed.toInt(), relinked = relinked.toInt(), doubtful = doubtful.toInt())

    private fun ScannedTrack.toUniffi() = UniffiScannedTrack(
        uri = uri,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        trackNo = trackNo?.toLong(),
        discNo = discNo?.toLong(),
        year = year?.toLong(),
        durationMs = durationMs,
        codec = codec,
        bitrate = bitrate?.toLong(),
        sampleRate = sampleRate?.toLong(),
        size = size,
        mtime = mtime,
        mbid = mbid,
        path = path,
    )

    private fun UniffiFileRow.toPublic() = FileRow(
        recordingId = recordingId,
        title = title,
        uri = uri,
        path = path,
        size = size,
        mtime = mtime,
        audioHash = audioHash,
        hasDetails = hasDetails,
    )

    private fun FileDetails.toUniffi() =
        UniffiFileDetails(uri = uri, size = size, mtime = mtime, audioHash = audioHash, genres = genres)

    private fun UniffiMissingTrack.toPublic() = MissingTrack(
        identityId = identityId,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        place = place,
        inQueue = inQueue,
        playlists = playlists.toInt(),
        plays = plays.toInt(),
        candidates = candidates.toInt(),
    )

    private fun UniffiRelinkCandidate.toPublic() = RelinkCandidate(
        track = track.toPublic(),
        reason = when (reason) {
            UniffiRelinkReason.MBID -> RelinkReason.Mbid
            UniffiRelinkReason.AUDIO_HASH -> RelinkReason.AudioHash
            UniffiRelinkReason.TAGS -> RelinkReason.Tags
            UniffiRelinkReason.PLACE -> RelinkReason.Place
            UniffiRelinkReason.TITLE -> RelinkReason.Title
            UniffiRelinkReason.FILE_NAME -> RelinkReason.FileName
        },
    )

    private fun UniffiArtistRow.toPublic() =
        ArtistRow(name = name, albumCount = albumCount.toInt(), trackCount = trackCount.toInt())

    private fun UniffiAlbumRow.toPublic() =
        AlbumRow(title = title, year = year?.toInt(), trackCount = trackCount.toInt(), durationMs = durationMs)

    private fun UniffiTrackRow.toPublic() = TrackRow(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        trackNo = trackNo?.toInt(),
        discNo = discNo?.toInt(),
        year = year?.toInt(),
        durationMs = durationMs,
        codec = codec,
        bitrate = bitrate?.toInt(),
        sampleRate = sampleRate?.toInt(),
        mbid = mbid,
        addedAtUnixMs = addedAt,
        updatedAtUnixMs = updatedAt,
        uri = uri,
        genres = genres,
    )

    private fun UniffiLocationRow.toPublic() =
        LocationRow(sourceId = sourceId, sourceKind = sourceKind.toPublic(), uri = uri, size = size, mtime = mtime)

    private fun LibraryException.toPublic(): LibraryError = when (this) {
        is LibraryException.Database -> LibraryError.Database(detail)
        is LibraryException.UnknownScan -> LibraryError.UnknownScan
    }

    private fun UniffiPlaylistRow.toPublic() =
        PlaylistRow(id = id, name = name, trackCount = trackCount.toInt(), headShort = headShort, updatedAtUnixMs = updatedAt)

    private fun UniffiCommitRow.toPublic() = CommitRow(
        id = id,
        short = short,
        message = message,
        createdAtUnixMs = createdAt,
        added = added.toInt(),
        removed = removed.toInt(),
    )

    private fun UniffiItemRow.toPublic() = ItemRow(
        itemId = itemId,
        recordingId = recordingId,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        available = available,
    )

    private fun UniffiWorktree.toPublic() = Worktree(checkedOut = checkedOut?.toPublic(), items = items.map { it.toPublic() }, dirty = dirty)

    private fun UniffiDiffLineKind.toPublic(): DiffLineKind = when (this) {
        UniffiDiffLineKind.ADDED -> DiffLineKind.Added
        UniffiDiffLineKind.REMOVED -> DiffLineKind.Removed
        UniffiDiffLineKind.MOVED -> DiffLineKind.Moved
    }

    private fun UniffiDiffLine.toPublic() = DiffLine(kind = kind.toPublic(), item = item.toPublic())

    private fun UniffiDiff.toPublic() = Diff(lines = lines.map { it.toPublic() }, unchanged = unchanged.toInt())

    private fun PlaylistSource.toUniffi(): UniffiPlaylistSource = when (this) {
        PlaylistSource.Worktree -> UniffiPlaylistSource.Worktree
        is PlaylistSource.Commit -> UniffiPlaylistSource.Commit(id)
        PlaylistSource.Empty -> UniffiPlaylistSource.Empty
    }

    private fun PlaylistRef.toUniffi(): UniffiPlaylistRef = when (this) {
        PlaylistRef.Worktree -> UniffiPlaylistRef.Worktree
        is PlaylistRef.Head -> UniffiPlaylistRef.Head(playlistId)
        is PlaylistRef.Commit -> UniffiPlaylistRef.Commit(id)
    }

    private fun PlaylistException.toPublic(): PlaylistError = when (this) {
        is PlaylistException.Database -> PlaylistError.Database(detail)
        is PlaylistException.DirtyWorktree -> PlaylistError.DirtyWorktree
        is PlaylistException.DetachedWorktree -> PlaylistError.DetachedWorktree
        is PlaylistException.NoChanges -> PlaylistError.NoChanges
        is PlaylistException.UnknownItem -> PlaylistError.UnknownItem
        is PlaylistException.UnknownPlaylist -> PlaylistError.UnknownPlaylist
        is PlaylistException.UnknownCommit -> PlaylistError.UnknownCommit
        is PlaylistException.UnknownRecording -> PlaylistError.UnknownRecording
        is PlaylistException.DuplicateName -> PlaylistError.DuplicateName
        is PlaylistException.PlaylistCheckedOut -> PlaylistError.PlaylistCheckedOut
        is PlaylistException.InvalidRange -> PlaylistError.InvalidRange
    }
}
