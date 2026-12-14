// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

/**
 * Lyrics found in the audio file's own tags, as the player's extractors
 * (Media3, the tag reading the app already does for playback) hand them
 * over — still raw, decoded here so the rules are pure and unit-tested:
 *
 * - [id3Frames]: ID3v2 frames Media3 doesn't decode itself, by frame id —
 *   `USLT` (plain) and `SYLT` (synced), each the frame body as bytes.
 * - [texts]: lyrics already decoded to text, keyed by where they came from
 *   — Vorbis/FLAC/Opus comments `LYRICS`/`UNSYNCEDLYRICS`, and MP4 `©lyr`
 *   (which Media3 reports as a text frame with id `USLT`).
 */
data class EmbeddedLyricsTags(
    val id3Frames: List<Pair<String, ByteArray>> = emptyList(),
    val texts: List<Pair<String, String>> = emptyList(),
) {
    val isEmpty: Boolean get() = id3Frames.isEmpty() && texts.isEmpty()
}

/** The best embedded lyrics of each kind; either can be `null`. */
data class DecodedEmbeddedLyrics(val synced: Lyrics.Synced?, val plain: Lyrics.Plain?)

object EmbeddedLyricsDecoder {

    /** ID3 `SYLT` time stamp format 2: absolute milliseconds (format 1, MPEG frames, needs the frame rate and isn't supported). */
    private const val SYLT_MILLISECONDS = 2

    /**
     * Picks the synced and plain candidates from [tags]: `SYLT` first for
     * synced; then any plain-text tag whose text is itself LRC (taggers
     * often store an `.lrc` in `LYRICS`/`USLT`) also counts as synced.
     * Plain is the first non-blank `USLT`/`LYRICS`/`UNSYNCEDLYRICS`/`©lyr`.
     */
    fun decode(tags: EmbeddedLyricsTags): DecodedEmbeddedLyrics {
        val texts = buildList {
            tags.id3Frames.filter { it.first == "USLT" }.forEach { (_, body) -> decodeUslt(body)?.let { add(it) } }
            tags.texts.forEach { (_, text) -> add(text) }
        }.filter { it.isNotBlank() }

        val parsed = texts.mapNotNull { LrcParser.parse(it) }
        val synced = tags.id3Frames.filter { it.first == "SYLT" }.firstNotNullOfOrNull { (_, body) -> decodeSylt(body) }
            ?: parsed.filterIsInstance<Lyrics.Synced>().firstOrNull()
        val plain = parsed.filterIsInstance<Lyrics.Plain>().firstOrNull()
        return DecodedEmbeddedLyrics(synced, plain)
    }

    /** `USLT` body: encoding, language (3), descriptor (terminated), text. Returns the text, or `null` if malformed. */
    fun decodeUslt(body: ByteArray): String? {
        if (body.size < 4) return null
        val encoding = body[0].toInt()
        if (encoding !in 0..3) return null
        val descriptorEnd = terminatorIndex(body, 4, encoding) ?: return null
        val textStart = descriptorEnd + terminatorLength(encoding)
        if (textStart > body.size) return null
        val textEnd = terminatorIndex(body, textStart, encoding) ?: body.size
        return decodeString(body, textStart, textEnd, encoding)
    }

    /**
     * `SYLT` body: encoding, language (3), time stamp format, content type,
     * descriptor (terminated), then (text, terminator, 32-bit time) pairs.
     *
     * Entries are lines unless some entry after the first starts with a
     * line break: then entries are syllables/words, a break starts a new
     * line, and each line keeps its pieces as [LyricWord]s (so `typewriter`
     * can follow them). `null` for a malformed frame, MPEG-frame time
     * stamps, or no entries.
     */
    fun decodeSylt(body: ByteArray): Lyrics.Synced? {
        if (body.size < 6) return null
        val encoding = body[0].toInt()
        if (encoding !in 0..3) return null
        if (body[4].toInt() != SYLT_MILLISECONDS) return null
        val descriptorEnd = terminatorIndex(body, 6, encoding) ?: return null
        var position = descriptorEnd + terminatorLength(encoding)

        val entries = ArrayList<Pair<String, Long>>()
        while (position < body.size) {
            val textEnd = terminatorIndex(body, position, encoding) ?: break
            val text = decodeString(body, position, textEnd, encoding)
            val timeAt = textEnd + terminatorLength(encoding)
            if (timeAt + 4 > body.size) break
            val time = ((body[timeAt].toLong() and 0xFF) shl 24) or
                ((body[timeAt + 1].toLong() and 0xFF) shl 16) or
                ((body[timeAt + 2].toLong() and 0xFF) shl 8) or
                (body[timeAt + 3].toLong() and 0xFF)
            entries += text to time
            position = timeAt + 4
        }
        if (entries.isEmpty()) return null

        fun String.startsLine() = startsWith("\n") || startsWith("\r")
        val syllables = entries.drop(1).any { it.first.startsLine() }
        val lines = if (!syllables) {
            entries.map { (text, time) -> LyricLine(time, text.trim()) }
        } else {
            val groups = ArrayList<MutableList<Pair<String, Long>>>()
            entries.forEach { entry ->
                if (groups.isEmpty() || entry.first.startsLine()) groups += mutableListOf(entry) else groups.last() += entry
            }
            groups.map { group ->
                val words = group.map { (text, time) -> LyricWord(time, text.trimStart('\r', '\n')) }.filter { it.text.isNotEmpty() }
                val text = words.joinToString("") { it.text }.trim()
                LyricLine(group.first().second, text, if (words.size > 1) words else emptyList())
            }
        }
        return Lyrics.Synced(lines.sortedBy { it.timeMs })
    }

    private fun terminatorLength(encoding: Int): Int = if (encoding == 1 || encoding == 2) 2 else 1

    /** Index of the string terminator at or after [from], honoring UTF-16's two-byte, aligned `00 00`. */
    private fun terminatorIndex(data: ByteArray, from: Int, encoding: Int): Int? {
        if (terminatorLength(encoding) == 1) {
            for (i in from until data.size) if (data[i] == 0.toByte()) return i
            return null
        }
        var i = from
        while (i + 1 < data.size) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) return i
            i += 2
        }
        return null
    }

    private fun decodeString(data: ByteArray, from: Int, to: Int, encoding: Int): String {
        if (to <= from) return ""
        val charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16 // BOM-led; big-endian when it has none
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return String(data, from, to - from, charset).removePrefix("\uFEFF")
    }
}

/**
 * The source priority of docs/design.md §6.6: a `.lrc` next to the audio
 * file, then embedded synced lyrics, then embedded plain text. The `.lrc`
 * wins even when it has no times (it was put there on purpose).
 */
object LyricsSources {
    fun resolve(lrcFile: ByteArray?, embedded: DecodedEmbeddedLyrics?): LoadedLyrics? {
        lrcFile?.let(LrcParser::parse)?.let { return LoadedLyrics(LyricsOrigin.LrcFile, it) }
        embedded?.synced?.let { return LoadedLyrics(LyricsOrigin.TagSynced, it) }
        embedded?.plain?.let { return LoadedLyrics(LyricsOrigin.TagPlain, it) }
        return null
    }
}
