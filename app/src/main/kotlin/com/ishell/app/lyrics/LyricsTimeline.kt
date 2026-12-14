// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

/** `[look] lyrics_style` (docs/design.md §6.6, §6.9): how the current line is drawn. */
enum class LyricsStyle(val token: String) {
    /** `> ` before the line, accent bold, a blinking `█` at its end (06a). The default. */
    Cursor("cursor"),

    /** The line fills faint → accent following each word's time, `█` at the tip (06b). Needs word times. */
    Typewriter("typewriter"),
    ;

    companion object {
        fun fromToken(token: String): LyricsStyle? = entries.firstOrNull { it.token == token }
    }
}

/**
 * Timing math for synced lyrics, pure so every edge is unit-tested.
 *
 * **Offset sign** (same as the LRC `[offset:]` convention): a positive
 * offset shows lyrics *earlier*. The effective offset is the source's own
 * `[offset:]` plus the user's per-recording one, and a line counts as
 * started once `positionMs + offset >= line.timeMs`. Seeking to a line
 * ([seekTargetMs]) undoes the same shift, so tapping a line always lands
 * exactly where it becomes current.
 */
object LyricsTimeline {

    /** Without an end time, the last word of a line fills over at most this long. */
    private const val LAST_WORD_MAX_MS = 800L

    /**
     * Index of the line being sung at [positionMs], or `-1` before the
     * first line. After the last line it stays on the last one. When
     * several lines share a time, the last of them in file order is current
     * (they all started; the latest one written is the one to show).
     */
    fun currentLineIndex(lines: List<LyricLine>, positionMs: Long, offsetMs: Long): Int {
        val t = positionMs + offsetMs
        var low = 0
        var high = lines.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= t) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    /** The player position at which [line] becomes current with [offsetMs] applied (never negative). */
    fun seekTargetMs(line: LyricLine, offsetMs: Long): Long = (line.timeMs - offsetMs).coerceAtLeast(0L)

    /**
     * The style actually drawn: `typewriter` only when the lyrics carry
     * per-word times; otherwise `cursor`, never an interpolated fill
     * (docs/design.md §6.6, fallback).
     */
    fun effectiveStyle(requested: LyricsStyle, lyrics: Lyrics?): LyricsStyle =
        if (requested == LyricsStyle.Typewriter && lyrics is Lyrics.Synced && lyrics.hasWordTiming) {
            LyricsStyle.Typewriter
        } else {
            LyricsStyle.Cursor
        }

    /**
     * How many characters of [line]'s text are filled at [positionMs] for
     * `typewriter`, or `null` if the line has no word times (draw it
     * `cursor`-style instead). Inside a word the fill advances smoothly
     * from its start to its end (the next word's start, its own end tag,
     * or [nextLineTimeMs]); with [stepped] (system animations off) whole
     * words appear at once, with no transition.
     */
    fun filledChars(line: LyricLine, nextLineTimeMs: Long?, positionMs: Long, offsetMs: Long, stepped: Boolean): Int? {
        if (line.words.isEmpty()) return null
        val t = positionMs + offsetMs
        var chars = 0
        line.words.forEachIndexed { index, word ->
            if (t < word.startMs) return chars
            val end = word.endMs
                ?: line.words.getOrNull(index + 1)?.startMs
                ?: minOf(nextLineTimeMs ?: Long.MAX_VALUE, word.startMs + LAST_WORD_MAX_MS)
            if (stepped || t >= end || end <= word.startMs) {
                chars += word.text.length
            } else {
                val fraction = (t - word.startMs).toDouble() / (end - word.startMs)
                return chars + (word.text.length * fraction).toInt().coerceIn(0, word.text.length)
            }
        }
        return chars.coerceAtMost(line.text.length)
    }
}
