// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.coreffi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.ishell_core_ffi.CoreEvent
import uniffi.ishell_core_ffi.EventListener as UniffiEventListener
import uniffi.ishell_core_ffi.coreVersion as uniffiCoreVersion
import uniffi.ishell_core_ffi.openLibrary as uniffiOpenLibrary
import uniffi.ishell_core_ffi.ping as uniffiPing
import uniffi.ishell_core_ffi.AlbumRow as UniffiAlbumRow
import uniffi.ishell_core_ffi.ArtistRow as UniffiArtistRow
import uniffi.ishell_core_ffi.LibraryException
import uniffi.ishell_core_ffi.LocationRow as UniffiLocationRow
import uniffi.ishell_core_ffi.ScanId as UniffiScanId
import uniffi.ishell_core_ffi.ScanSummary as UniffiScanSummary
import uniffi.ishell_core_ffi.ScannedTrack as UniffiScannedTrack
import uniffi.ishell_core_ffi.SourceDescriptor as UniffiSourceDescriptor
import uniffi.ishell_core_ffi.SourceKind as UniffiSourceKind
import uniffi.ishell_core_ffi.SourceRow as UniffiSourceRow
import uniffi.ishell_core_ffi.TrackRow as UniffiTrackRow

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

    data class ScanSummary(val added: Int, val updated: Int, val removed: Int)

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
    )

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

    /**
     * Suspending facade over the generated `uniffi.ishell_core_ffi.LibraryIndex`
     * (named that on the Rust side, not `Library`, to avoid colliding with
     * `com.sun.jna.Library` in the generated Kotlin — see that module's doc):
     * every method hops to [Dispatchers.IO] since the Rust side does blocking
     * SQLite I/O, and generated types never escape this class's boundary.
     * One instance is meant to be opened at app startup and shared — see
     * `IshellApplication` in the `:app` module.
     */
    class Library internal constructor(private val inner: uniffi.ishell_core_ffi.LibraryIndex) {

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

        suspend fun sources(): List<SourceRow> = io { inner.sources().map { it.toPublic() } }

        suspend fun removeSource(id: String) = io { inner.removeSource(id) }

        private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
            try {
                block()
            } catch (e: LibraryException) {
                throw e.toPublic()
            }
        }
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
        ScanSummary(added = added.toInt(), updated = updated.toInt(), removed = removed.toInt())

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
    )

    private fun UniffiLocationRow.toPublic() =
        LocationRow(sourceId = sourceId, sourceKind = sourceKind.toPublic(), uri = uri, size = size, mtime = mtime)

    private fun LibraryException.toPublic(): LibraryError = when (this) {
        is LibraryException.Database -> LibraryError.Database(detail)
        is LibraryException.UnknownScan -> LibraryError.UnknownScan
    }
}
