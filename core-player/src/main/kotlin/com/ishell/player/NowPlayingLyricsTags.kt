// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lyrics-related tags of the item [PlaybackService] is playing, as raw as
 * Media3's extractors leave them (docs/design.md §6.6). The app decodes
 * them (`EmbeddedLyricsDecoder`); this module only picks them out of the
 * selected audio [Format]'s [Metadata] — the same tag reading playback
 * already does, so no file is opened twice and no extra library is needed.
 *
 * - [id3Frames]: ID3 `USLT`/`SYLT` frame bodies (Media3 keeps frames it
 *   doesn't decode as [BinaryFrame]).
 * - [texts]: Vorbis/FLAC/Opus `LYRICS`/`UNSYNCEDLYRICS` comments, and MP4
 *   `©lyr` (a [TextInformationFrame] with id `USLT`).
 */
class LyricsTags(
    /** The `MediaItem.mediaId` these tags belong to. */
    val mediaId: String,
    val id3Frames: List<Pair<String, ByteArray>>,
    val texts: List<Pair<String, String>>,
)

/** Process-wide handoff from [PlaybackService] (same process as the UI) to the app. */
object NowPlayingLyricsTags {
    private val _tags = MutableStateFlow<LyricsTags?>(null)
    val tags: StateFlow<LyricsTags?> = _tags.asStateFlow()

    internal fun publish(tags: LyricsTags?) {
        _tags.value = tags
    }

    private val ID3_LYRICS = setOf("USLT", "SYLT")
    private val VORBIS_LYRICS = setOf("LYRICS", "UNSYNCEDLYRICS")

    /** Picks the lyrics entries out of [metadata]. */
    @UnstableApi
    internal fun extract(mediaId: String, metadata: Metadata?): LyricsTags {
        val frames = ArrayList<Pair<String, ByteArray>>()
        val texts = ArrayList<Pair<String, String>>()
        if (metadata != null) {
            for (i in 0 until metadata.length()) {
                when (val entry = metadata.get(i)) {
                    is BinaryFrame -> if (entry.id in ID3_LYRICS) frames += entry.id to entry.data
                    is TextInformationFrame -> if (entry.id == "USLT") entry.values.forEach { texts += "©lyr" to it }
                    is VorbisComment -> if (entry.key.uppercase() in VORBIS_LYRICS) texts += entry.key.uppercase() to entry.value
                }
            }
        }
        return LyricsTags(mediaId, frames, texts)
    }
}
