// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

/**
 * Lyrics as mode `6` shows them (docs/design.md §6.6). Pure Kotlin, no
 * Android types: this package is written so it can move to `ishell-core`
 * later (same contract, Rust side) without touching the UI.
 *
 * Times are milliseconds from the start of the track *as written in the
 * source*, before any offset. Offsets (the `.lrc`'s own `[offset:]` plus
 * the user's per-recording one) are applied only at lookup time, by
 * [LyricsTimeline], so changing an offset never re-parses anything.
 */
sealed interface Lyrics {

    /**
     * Time-stamped lines, sorted by [LyricLine.timeMs] (stable: lines with
     * the same time keep their order in the file). A line with several
     * time tags (`[00:12.00][01:30.00]refrão`) appears once per tag.
     */
    data class Synced(
        val lines: List<LyricLine>,
        /** The source's own `[offset:]`, in ms (0 if absent); see [LyricsTimeline] for its sign. */
        val sourceOffsetMs: Long = 0L,
        val metadata: LrcMetadata = LrcMetadata(),
    ) : Lyrics {
        /**
         * Whether the source has per-word times (enhanced LRC) — what
         * `typewriter` needs (§6.6). A line that has none in an otherwise
         * word-timed file is still drawn `cursor`-style: never interpolated.
         */
        val hasWordTiming: Boolean
            get() = lines.any { it.words.isNotEmpty() }
    }

    /** Text with no times at all: shown static and scrollable, offset disabled. */
    data class Plain(val lines: List<String>) : Lyrics
}

/** One line of [Lyrics.Synced]. [text] is the whole line with any word tags removed; blank for an instrumental break. */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    /** Per-word times from enhanced LRC (`<00:12.50>palavra`), in order; empty for a line-timed source. */
    val words: List<LyricWord> = emptyList(),
)

/**
 * One timed piece of a [LyricLine]: [text] starts at [startMs] and runs
 * until the next word's start (or the line's [endMs] if the source closes
 * it with a trailing tag, else the next line's time). The pieces' [text]
 * concatenated is exactly the line's text, spaces included.
 */
data class LyricWord(val startMs: Long, val text: String, val endMs: Long? = null)

/** The `[ar:]`/`[ti:]`/`[al:]`/`[length:]` header tags, kept for display/matching; none of them affects timing. */
data class LrcMetadata(
    val artist: String? = null,
    val title: String? = null,
    val album: String? = null,
    /** `[length:]` in ms, when it parses as a time. */
    val lengthMs: Long? = null,
)

/** Where the lyrics on screen came from, in priority order (docs/design.md §6.6). */
enum class LyricsOrigin {
    /** A `.lrc` next to the audio file. */
    LrcFile,

    /** Embedded and time-stamped: ID3 `SYLT`, or a lyrics tag whose text is itself LRC. */
    TagSynced,

    /** Embedded plain text: ID3 `USLT`, Vorbis `LYRICS`/`UNSYNCEDLYRICS`, MP4 `©lyr`. */
    TagPlain,
}

/** The lyrics picked for the current track and where they came from. */
data class LoadedLyrics(val origin: LyricsOrigin, val lyrics: Lyrics) {
    /**
     * The pane's corner (§6.6): `lrc · linha`, `lrc · palavra`, `tag · linha`,
     * `tag · palavra` or `plain` — so it's always clear whether `typewriter`
     * can actually follow words or has fallen back to `cursor`.
     */
    val cornerLabel: String
        get() = when (lyrics) {
            is Lyrics.Plain -> "plain"
            is Lyrics.Synced -> {
                val source = if (origin == LyricsOrigin.LrcFile) "lrc" else "tag"
                val grain = if (lyrics.hasWordTiming) "palavra" else "linha"
                "$source · $grain"
            }
        }
}
