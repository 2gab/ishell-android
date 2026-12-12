// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import androidx.media3.common.MimeTypes

/**
 * Pure (no-Android-dependency) helpers for turning raw Media3/tag data into
 * the strings docs/design.md §6.2's metadata block shows. Kept separate from
 * [PlayerViewModel] so the fallback rules are unit-testable on the JVM.
 */

/**
 * [tagTitle] wins whenever the file actually carries a title tag; [fileName]
 * (the display name from the content resolver / file path) is only a
 * fallback for files with no title tag at all (docs/design.md §6.2).
 */
fun resolveTitle(tagTitle: String?, fileName: String): String =
    tagTitle?.takeIf { it.isNotBlank() } ?: fileName

/**
 * The status line's title (docs/design.md §5.1 review): `null` when nothing's
 * loaded ([worktreeItemTitle] absent), distinct from a loaded track whose own
 * title just happens to be blank — callers must not fall back to a `"?"`
 * placeholder in the "nothing loaded" case, since that would make the status
 * line's `hasTrack` check think a track is playing.
 */
fun resolveCurrentTitle(tagTitle: String?, worktreeItemTitle: String?): String? =
    worktreeItemTitle?.let { resolveTitle(tagTitle, it) }

/** Short codec label (`mp3`, `flac`, ...) for a track's `sampleMimeType`, or `null` if unrecognized. */
fun codecLabel(sampleMimeType: String?): String? = when (sampleMimeType) {
    MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L1, MimeTypes.AUDIO_MPEG_L2 -> "mp3"
    MimeTypes.AUDIO_FLAC -> "flac"
    MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_MP4 -> "aac"
    MimeTypes.AUDIO_VORBIS -> "vorbis"
    MimeTypes.AUDIO_OPUS -> "opus"
    MimeTypes.AUDIO_OGG -> "ogg"
    MimeTypes.AUDIO_WAV, MimeTypes.AUDIO_RAW -> "wav"
    MimeTypes.AUDIO_ALAC -> "alac"
    else -> null
}

/** `"mp3 320k 44.1k"`-style summary (docs/design.md §6.2); omits any part that isn't known. */
fun formatCodecSummary(codec: String?, bitrateKbps: Int?, sampleRateHz: Int?): String {
    val parts = buildList {
        codec?.let { add(it) }
        bitrateKbps?.takeIf { it > 0 }?.let { add("${it}k") }
        sampleRateHz?.takeIf { it > 0 }?.let { add("%.1fk".format(it / 1000f)) }
    }
    return if (parts.isEmpty()) "—" else parts.joinToString(" ")
}
