// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.monitor

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The technical side of the item being played (mode 7's `track` pane), as
 * Media3's selected audio `Format` has it; `null` is "not known".
 */
data class TrackTech(
    /** The `MediaItem.mediaId` this describes. */
    val mediaId: String,
    val uri: String? = null,
    val sampleMimeType: String? = null,
    val bitrateBps: Int? = null,
    val sampleRateHz: Int? = null,
    val channelCount: Int? = null,
    /** Only for formats that have one (WAV, FLAC): a lossy stream has no bit depth. */
    val bitsPerSample: Int? = null,
    val hasMusicBrainzId: Boolean = false,
    val hasAcoustId: Boolean = false,
)

/** Process-wide handoff from the playback service to mode 7, like `NowPlayingLyricsTags`. */
object NowPlayingTech {
    private val _tech = MutableStateFlow<TrackTech?>(null)
    val tech: StateFlow<TrackTech?> = _tech.asStateFlow()

    internal fun publish(tech: TrackTech?) {
        _tech.value = tech
    }

    @UnstableApi
    internal fun describe(mediaId: String, uri: String?, format: Format?): TrackTech = TrackTech(
        mediaId = mediaId,
        uri = uri,
        sampleMimeType = format?.sampleMimeType,
        bitrateBps = format?.bitrate?.takeIf { it > 0 },
        sampleRateHz = format?.sampleRate?.takeIf { it > 0 },
        channelCount = format?.channelCount?.takeIf { it > 0 },
        bitsPerSample = format?.pcmEncoding?.let(::bitsOf),
        hasMusicBrainzId = IdentityTags.hasMusicBrainzTrackId(format?.metadata),
        hasAcoustId = IdentityTags.hasAcoustId(format?.metadata),
    )

    @OptIn(UnstableApi::class)
    private fun bitsOf(encoding: Int): Int? = when (encoding) {
        C.ENCODING_PCM_8BIT -> 8
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 32
        else -> null
    }
}

/**
 * Whether a file carries the identity tags taggers (Picard, beets) write.
 * Presence only, read from the tags playback already parsed: nothing is
 * looked up or fingerprinted.
 *
 * MusicBrainz track id: ID3 `UFID` owned by `http://musicbrainz.org` or a
 * `TXXX:MusicBrainz Track Id`, Vorbis `MUSICBRAINZ_TRACKID`, MP4
 * `----:com.apple.iTunes:MusicBrainz Track Id`. AcoustID: the same places as
 * `Acoustid Id`/`ACOUSTID_ID`; a stored fingerprint alone doesn't count.
 */
@UnstableApi
internal object IdentityTags {
    private const val UFID_OWNER = "http://musicbrainz.org"

    fun hasMusicBrainzTrackId(metadata: Metadata?): Boolean =
        metadata.hasTag("MUSICBRAINZTRACKID") || metadata.entries().any { it is BinaryFrame && it.id == "UFID" && isMusicBrainzUfid(it.data) }

    fun hasAcoustId(metadata: Metadata?): Boolean = metadata.hasTag("ACOUSTIDID")

    private fun Metadata?.hasTag(name: String): Boolean = entries().any { entry ->
        when (entry) {
            is TextInformationFrame -> entry.id == "TXXX" && normalize(entry.description) == name && entry.values.any { it.isNotBlank() }
            is VorbisComment -> normalize(entry.key) == name && entry.value.isNotBlank()
            is InternalFrame -> normalize(entry.description) == name && entry.text.isNotBlank()
            else -> false
        }
    }

    /** `MusicBrainz Track Id`, `MUSICBRAINZ_TRACKID`, `musicbrainz_track_id` are the same tag. */
    private fun normalize(name: String?): String = name.orEmpty().filter { it.isLetterOrDigit() }.uppercase()

    private fun isMusicBrainzUfid(data: ByteArray): Boolean {
        val end = data.indexOf(0)
        return end > 0 && end < data.lastIndex && String(data, 0, end, Charsets.ISO_8859_1) == UFID_OWNER
    }

    private fun Metadata?.entries(): List<Metadata.Entry> = if (this == null) emptyList() else List(length()) { get(it) }
}
