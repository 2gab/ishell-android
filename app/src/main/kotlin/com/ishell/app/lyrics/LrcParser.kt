// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * Parser for `.lrc` lyrics (docs/design.md §6.6), pure Kotlin with no
 * Android dependency so it runs on the JVM in unit tests and can be ported
 * to `ishell-core` as is. What it accepts:
 *
 * - **Line times**: `[mm:ss]`, `[mm:ss.x]`, `[mm:ss.xx]`, `[mm:ss.xxx]`
 *   (`:` also accepted before the fraction; minutes may exceed 99). One
 *   digit of fraction is tenths, two hundredths, three milliseconds.
 * - **Several times on one line** (`[00:12.00][01:30.00]refrão`): the line
 *   is emitted once per time, and the result is sorted by time (stable).
 * - **Word times** (enhanced LRC, `<00:12.50>palavra`): each tag starts a
 *   [LyricWord]; text before the first tag starts at the line's own time; a
 *   trailing tag with no text closes the last word ([LyricWord.endMs]). For
 *   a line with several line times, word times are shifted by the same
 *   distance as each copy of the line, so a repeated chorus stays word-timed.
 * - **Header tags**: `[ar:]`, `[ti:]`, `[al:]`, `[length:]` go to
 *   [LrcMetadata]; `[offset:+120]`/`[offset:-80]` (ms) to
 *   [Lyrics.Synced.sourceOffsetMs]. Other `[xx:…]` tags (`[by:]`, `[re:]`,
 *   `[ve:]`, …) are ignored.
 * - **Empty lines**: a time with no text is kept as a blank line (an
 *   instrumental break); a line with nothing at all is skipped.
 * - **Encodings**: CRLF, LF or CR line ends; a UTF-8 or UTF-16 BOM; UTF-8,
 *   falling back to Latin-1 when the bytes aren't valid UTF-8 (older
 *   Windows tools wrote `.lrc` in cp1252/Latin-1).
 * - **Invalid lines** (an unknown bracket, a broken time like `[00:75.00]`,
 *   stray text in a timed file) are skipped one by one: they never fail the
 *   whole file.
 *
 * A file with no time at all but some text is returned as [Lyrics.Plain]
 * (someone saved plain lyrics with a `.lrc` name); a file with neither
 * returns `null`.
 */
object LrcParser {

    private const val TIME = """(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?"""
    private val LINE_TIME = Regex("""^\[\s*$TIME\s*]""")
    private val WORD_TIME = Regex("""<\s*$TIME\s*>""")
    private val HEADER_TAG = Regex("""^\[([A-Za-z#]+)\s*:(.*)]$""")
    private val BARE_TIME = Regex("""^\s*$TIME\s*$""")

    /** Decodes [bytes] (see the class doc for encodings) and parses them. */
    fun parse(bytes: ByteArray): Lyrics? = parse(decode(bytes))

    fun parse(text: String): Lyrics? {
        var metadata = LrcMetadata()
        var offsetMs = 0L
        val timed = ArrayList<LyricLine>()
        val untimed = ArrayList<String>()

        for (rawLine in text.removePrefix("\uFEFF").split("\r\n", "\n", "\r")) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                untimed += ""
                continue
            }

            val times = ArrayList<Long>()
            var rest = line
            while (true) {
                val match = LINE_TIME.find(rest) ?: break
                val time = timeOf(match.groupValues[1], match.groupValues[2], match.groupValues[3]) ?: break
                times += time
                rest = rest.substring(match.range.last + 1)
            }

            if (times.isNotEmpty()) {
                timed += linesFor(times, rest.trim())
                continue
            }

            val header = HEADER_TAG.matchEntire(line)
            if (header != null) {
                val value = header.groupValues[2].trim()
                when (header.groupValues[1].lowercase()) {
                    "ar" -> metadata = metadata.copy(artist = value.ifEmpty { null })
                    "ti" -> metadata = metadata.copy(title = value.ifEmpty { null })
                    "al" -> metadata = metadata.copy(album = value.ifEmpty { null })
                    "length" -> metadata = metadata.copy(lengthMs = parseBareTime(value))
                    "offset" -> value.removePrefix("+").toLongOrNull()?.let { offsetMs = it }
                }
                continue
            }

            // A bracket that isn't a valid time or header (`[00:75.00]`, `[refrão]`) is
            // an invalid line in a timed file; in an untimed one it's just text.
            untimed += line
        }

        if (timed.isNotEmpty()) {
            return Lyrics.Synced(lines = timed.sortedBy { it.timeMs }, sourceOffsetMs = offsetMs, metadata = metadata)
        }
        val plain = untimed.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
        return if (plain.isEmpty()) null else Lyrics.Plain(plain)
    }

    /**
     * Bytes to text: a BOM wins; otherwise strict UTF-8, and Latin-1 when
     * that fails. Shared with the embedded-tag decoder for the same reason.
     */
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charsets.ISO_8859_1)
        }
    }

    /** `m:ss`, `mm:ss.xx`… on its own (the `[length:]` value), or `null`. */
    private fun parseBareTime(value: String): Long? {
        val match = BARE_TIME.matchEntire(value) ?: return null
        return timeOf(match.groupValues[1], match.groupValues[2], match.groupValues[3])
    }

    private fun timeOf(minutes: String, seconds: String, fraction: String): Long? {
        val s = seconds.toLong()
        if (s >= 60) return null
        val fractionMs = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100
            2 -> fraction.toLong() * 10
            else -> fraction.toLong()
        }
        return (minutes.toLong() * 60 + s) * 1000 + fractionMs
    }

    private fun linesFor(times: List<Long>, body: String): List<LyricLine> {
        val words = wordsOf(body, lineTimeMs = times.first())
        val text = if (words.isEmpty()) body else words.joinToString("") { it.text }.trim()
        return times.map { time ->
            val shift = time - times.first()
            LyricLine(
                timeMs = time,
                text = text,
                words = if (shift == 0L) words else words.map { it.copy(startMs = it.startMs + shift, endMs = it.endMs?.plus(shift)) },
            )
        }
    }

    /** Splits an enhanced-LRC body into [LyricWord]s; empty if it has no `<mm:ss.xx>` tag. */
    private fun wordsOf(body: String, lineTimeMs: Long): List<LyricWord> {
        val tags = WORD_TIME.findAll(body).mapNotNull { match ->
            timeOf(match.groupValues[1], match.groupValues[2], match.groupValues[3])?.let { match.range to it }
        }.toList()
        if (tags.isEmpty()) return emptyList()

        val words = ArrayList<LyricWord>()
        val lead = body.substring(0, tags.first().first.first)
        if (lead.isNotBlank()) words += LyricWord(lineTimeMs, lead.trimStart())
        tags.forEachIndexed { index, (range, start) ->
            val end = if (index + 1 < tags.size) tags[index + 1].first.first else body.length
            val piece = body.substring(range.last + 1, end)
            when {
                piece.isNotEmpty() -> words += LyricWord(start, piece)
                // A tag with no text closes the word before it (`…<00:13.50>` at the end).
                words.isNotEmpty() && words.last().endMs == null -> words[words.lastIndex] = words.last().copy(endMs = start)
            }
        }
        // Leading/trailing spaces belong to no word: trim the ends so the text matches the line.
        if (words.isNotEmpty()) {
            words[0] = words[0].copy(text = words[0].text.trimStart())
            words[words.lastIndex] = words.last().copy(text = words.last().text.trimEnd())
        }
        return words.filter { it.text.isNotEmpty() }
    }
}
