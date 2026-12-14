// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Invented lyrics only.
class LyricsTimelineTest {

    private val lines = listOf(
        LyricLine(10_000, "um"),
        LyricLine(20_000, "dois"),
        LyricLine(30_000, "três"),
    )

    @Test
    fun `before the first line there is no current line`() {
        assertEquals(-1, LyricsTimeline.currentLineIndex(lines, 0, 0))
        assertEquals(-1, LyricsTimeline.currentLineIndex(lines, 9_999, 0))
    }

    @Test
    fun `a line becomes current exactly at its time`() {
        assertEquals(0, LyricsTimeline.currentLineIndex(lines, 10_000, 0))
        assertEquals(0, LyricsTimeline.currentLineIndex(lines, 19_999, 0))
        assertEquals(1, LyricsTimeline.currentLineIndex(lines, 20_000, 0))
    }

    @Test
    fun `after the last line it stays on the last one`() {
        assertEquals(2, LyricsTimeline.currentLineIndex(lines, 600_000, 0))
    }

    @Test
    fun `a positive offset shows lines earlier, a negative one later`() {
        assertEquals(1, LyricsTimeline.currentLineIndex(lines, 19_900, 100))
        assertEquals(0, LyricsTimeline.currentLineIndex(lines, 20_050, -100))
        assertEquals(-1, LyricsTimeline.currentLineIndex(lines, 10_050, -100))
    }

    @Test
    fun `repeated time marks - the chorus is current at each of its times`() {
        val lyrics = LrcParser.parse("[00:10.00][00:30.00]refrão\n[00:20.00]verso") as Lyrics.Synced
        assertEquals("refrão", lyrics.lines[LyricsTimeline.currentLineIndex(lyrics.lines, 12_000, 0)].text)
        assertEquals("verso", lyrics.lines[LyricsTimeline.currentLineIndex(lyrics.lines, 25_000, 0)].text)
        assertEquals("refrão", lyrics.lines[LyricsTimeline.currentLineIndex(lyrics.lines, 31_000, 0)].text)
    }

    @Test
    fun `lines sharing a time - the last of them is current`() {
        val tied = listOf(LyricLine(5_000, "a"), LyricLine(5_000, "b"), LyricLine(9_000, "c"))
        assertEquals(1, LyricsTimeline.currentLineIndex(tied, 5_000, 0))
    }

    @Test
    fun `empty lyrics never have a current line`() {
        assertEquals(-1, LyricsTimeline.currentLineIndex(emptyList(), 5_000, 0))
    }

    @Test
    fun `seeking to a line undoes the offset and never goes negative`() {
        assertEquals(19_880L, LyricsTimeline.seekTargetMs(lines[1], 120))
        assertEquals(20_080L, LyricsTimeline.seekTargetMs(lines[1], -80))
        assertEquals(0L, LyricsTimeline.seekTargetMs(LyricLine(50, "x"), 120))
        // Seeking there makes that very line current.
        assertEquals(1, LyricsTimeline.currentLineIndex(lines, LyricsTimeline.seekTargetMs(lines[1], 120), 120))
    }

    private val wordTimed = LrcParser.parse("[00:10.00]<00:10.00>mas <00:11.00>eu <00:12.00>sigo<00:13.00>") as Lyrics.Synced
    private val lineTimed = LrcParser.parse("[00:10.00]mas eu sigo") as Lyrics.Synced

    @Test
    fun `typewriter is used only when the lyrics have word times`() {
        assertEquals(LyricsStyle.Typewriter, LyricsTimeline.effectiveStyle(LyricsStyle.Typewriter, wordTimed))
        assertEquals(LyricsStyle.Cursor, LyricsTimeline.effectiveStyle(LyricsStyle.Typewriter, lineTimed))
        assertEquals(LyricsStyle.Cursor, LyricsTimeline.effectiveStyle(LyricsStyle.Typewriter, Lyrics.Plain(listOf("x"))))
        assertEquals(LyricsStyle.Cursor, LyricsTimeline.effectiveStyle(LyricsStyle.Typewriter, null))
        assertEquals(LyricsStyle.Cursor, LyricsTimeline.effectiveStyle(LyricsStyle.Cursor, wordTimed))
    }

    @Test
    fun `a line without word times is never filled by interpolation`() {
        assertNull(LyricsTimeline.filledChars(lineTimed.lines.single(), null, 10_500, 0, stepped = false))
    }

    @Test
    fun `the fill follows each word's time`() {
        val line = wordTimed.lines.single() // "mas " 10.0, "eu " 11.0, "sigo" 12.0–13.0
        assertEquals(0, LyricsTimeline.filledChars(line, null, 9_000, 0, stepped = false))
        assertEquals(0, LyricsTimeline.filledChars(line, null, 10_000, 0, stepped = false))
        assertEquals(2, LyricsTimeline.filledChars(line, null, 10_500, 0, stepped = false)) // half of "mas "
        assertEquals(4, LyricsTimeline.filledChars(line, null, 11_000, 0, stepped = false))
        assertEquals(9, LyricsTimeline.filledChars(line, null, 12_500, 0, stepped = false)) // "mas eu " + half "sigo"
        assertEquals(11, LyricsTimeline.filledChars(line, null, 13_000, 0, stepped = false))
        assertEquals(11, LyricsTimeline.filledChars(line, null, 60_000, 0, stepped = false))
    }

    @Test
    fun `stepped fill (animations off) shows whole words, no transition`() {
        val line = wordTimed.lines.single()
        assertEquals(4, LyricsTimeline.filledChars(line, null, 10_500, 0, stepped = true))
        assertEquals(7, LyricsTimeline.filledChars(line, null, 11_001, 0, stepped = true))
    }

    @Test
    fun `the fill honors the offset`() {
        val line = wordTimed.lines.single()
        assertEquals(4, LyricsTimeline.filledChars(line, null, 10_900, 100, stepped = false))
    }

    @Test
    fun `a last word with no end fills within the next line or a short cap`() {
        val line = LyricLine(0, "a b", listOf(LyricWord(0, "a "), LyricWord(1_000, "b")))
        assertEquals(3, LyricsTimeline.filledChars(line, 1_200, 1_200, 0, stepped = false))
        assertEquals(3, LyricsTimeline.filledChars(line, null, 1_800, 0, stepped = false))
    }
}
