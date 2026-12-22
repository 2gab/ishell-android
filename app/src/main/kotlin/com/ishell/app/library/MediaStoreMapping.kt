// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import com.ishell.app.codecLabel
import com.ishell.coreffi.IshellCore

/** `content://media/external/audio/media/<id>` — stable across API levels, built without needing a real `Uri`. */
const val MEDIA_STORE_AUDIO_CONTENT_PATH = "content://media/external/audio/media"

/**
 * The MediaStore columns this scanner reads for one audio row, as plain
 * Kotlin values — kept free of `android.database.Cursor`/`android.net.Uri` so
 * [toScannedTrack] is unit-testable on the JVM (those classes are stub-only
 * in local unit tests). The real `Cursor` → [MediaStoreTrackColumns] read
 * lives in [MediaStoreScanner], exercised only by the instrumented test.
 */
data class MediaStoreTrackColumns(
    val id: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    /** Raw `MediaStore.Audio.AudioColumns.TRACK`: `discNumber * 1000 + trackNumber`, or `null`/`0` if untagged. */
    val track: Int?,
    val year: Int?,
    val durationMs: Long?,
    val mimeType: String?,
    /** Bits per second, matching `MediaStore.Audio.AudioColumns.BITRATE` and `androidx.media3.common.Format.bitrate`. */
    val bitrate: Int?,
    val size: Long?,
    /** `MediaStore.MediaColumns.DATE_MODIFIED`, seconds since epoch — an opaque change-detection value, never reinterpreted as ms. */
    val dateModifiedSeconds: Long?,
    /** Folder and name, `Music/vinis/farol.mp3`: the uri is only a number, so this is what tells where the file was once it's gone. */
    val path: String? = null,
)

/**
 * Maps one MediaStore row to the [IshellCore.ScannedTrack] the library index
 * expects (docs/adr/0006 level 1). Every tag field is nullable here exactly
 * as MediaStore reports it — an untagged file still gets indexed (as
 * "unknown artist"/no album, per `ishell-core`'s own fallback), never
 * dropped.
 */
fun MediaStoreTrackColumns.toScannedTrack(): IshellCore.ScannedTrack {
    val rawTrack = track?.takeIf { it > 0 }
    return IshellCore.ScannedTrack(
        uri = "$MEDIA_STORE_AUDIO_CONTENT_PATH/$id",
        title = title?.takeIf { it.isNotBlank() } ?: "unknown title",
        artist = artist?.takeIf { it.isNotBlank() },
        album = album?.takeIf { it.isNotBlank() },
        albumArtist = albumArtist?.takeIf { it.isNotBlank() },
        trackNo = rawTrack?.rem(1000)?.takeIf { it > 0 },
        discNo = rawTrack?.div(1000)?.takeIf { it > 0 },
        year = year?.takeIf { it > 0 },
        durationMs = durationMs?.takeIf { it > 0 },
        codec = codecLabel(mimeType),
        bitrate = bitrate?.takeIf { it > 0 },
        sampleRate = null, // MediaStore has no sample-rate column (ADR 0006 level 1 note).
        size = size,
        mtime = dateModifiedSeconds,
        mbid = null, // MediaStore never carries an MBID; resolved later (docs/core.md §2), out of scope here.
        path = path?.takeIf { it.isNotBlank() },
    )
}
