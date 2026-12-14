// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

// Frames are built byte by byte here; all lyric text is invented.
class EmbeddedLyricsTest {

    private fun uslt(text: String, encoding: Int = 3, descriptor: String = ""): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(encoding)
        out.write("por".toByteArray(Charsets.ISO_8859_1))
        out.write(encode(descriptor, encoding))
        out.write(terminator(encoding))
        out.write(encode(text, encoding))
        return out.toByteArray()
    }

    private fun sylt(entries: List<Pair<String, Long>>, encoding: Int = 3, timestampFormat: Int = 2): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(encoding)
        out.write("por".toByteArray(Charsets.ISO_8859_1))
        out.write(timestampFormat)
        out.write(1) // content type: lyrics
        out.write(terminator(encoding)) // empty descriptor
        entries.forEach { (text, time) ->
            out.write(encode(text, encoding))
            out.write(terminator(encoding))
            out.write(byteArrayOf((time shr 24).toByte(), (time shr 16).toByte(), (time shr 8).toByte(), time.toByte()))
        }
        return out.toByteArray()
    }

    private fun encode(text: String, encoding: Int): ByteArray = when (encoding) {
        0 -> text.toByteArray(Charsets.ISO_8859_1)
        1 -> byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        2 -> text.toByteArray(Charsets.UTF_16BE)
        else -> text.toByteArray(Charsets.UTF_8)
    }

    private fun terminator(encoding: Int): ByteArray = if (encoding == 1 || encoding == 2) byteArrayOf(0, 0) else byteArrayOf(0)

    @Test
    fun `USLT decodes in every text encoding`() {
        for (encoding in 0..3) {
            assertEquals("encoding $encoding", "letra simples\nsegunda linha", EmbeddedLyricsDecoder.decodeUslt(uslt("letra simples\nsegunda linha", encoding, "desc")))
        }
    }

    @Test
    fun `malformed USLT is ignored`() {
        assertNull(EmbeddedLyricsDecoder.decodeUslt(byteArrayOf(3, 'p'.code.toByte())))
        assertNull(EmbeddedLyricsDecoder.decodeUslt(byteArrayOf(9, 1, 2, 3, 0, 65)))
    }

    @Test
    fun `SYLT in milliseconds becomes line-timed lyrics`() {
        val lyrics = EmbeddedLyricsDecoder.decodeSylt(sylt(listOf("primeira" to 1_000L, "segunda" to 4_500L)))!!
        assertEquals(listOf(1_000L to "primeira", 4_500L to "segunda"), lyrics.lines.map { it.timeMs to it.text })
        assertTrue(!lyrics.hasWordTiming)
    }

    @Test
    fun `SYLT with UTF-16 text decodes`() {
        val lyrics = EmbeddedLyricsDecoder.decodeSylt(sylt(listOf("canção" to 2_000L), encoding = 1))!!
        assertEquals("canção", lyrics.lines.single().text)
    }

    @Test
    fun `SYLT syllables grouped by line breaks keep word times`() {
        val lyrics = EmbeddedLyricsDecoder.decodeSylt(
            sylt(listOf("luz " to 1_000L, "da " to 1_300L, "rua" to 1_600L, "\noutra " to 3_000L, "vez" to 3_400L)),
        )!!
        assertEquals(listOf("luz da rua", "outra vez"), lyrics.lines.map { it.text })
        assertEquals(listOf(1_000L, 1_300L, 1_600L), lyrics.lines[0].words.map { it.startMs })
        assertTrue(lyrics.hasWordTiming)
    }

    @Test
    fun `SYLT in MPEG frames is not supported`() {
        assertNull(EmbeddedLyricsDecoder.decodeSylt(sylt(listOf("x" to 10L), timestampFormat = 1)))
    }

    @Test
    fun `decode picks SYLT as synced and USLT as plain`() {
        val decoded = EmbeddedLyricsDecoder.decode(
            EmbeddedLyricsTags(id3Frames = listOf("USLT" to uslt("texto simples"), "SYLT" to sylt(listOf("cronometrada" to 500L)))),
        )
        assertEquals("cronometrada", decoded.synced!!.lines.single().text)
        assertEquals(listOf("texto simples"), decoded.plain!!.lines)
    }

    @Test
    fun `Vorbis and MP4 lyrics text are plain, unless the text itself is LRC`() {
        val plain = EmbeddedLyricsDecoder.decode(EmbeddedLyricsTags(texts = listOf("LYRICS" to "só texto\nsem tempo")))
        assertNull(plain.synced)
        assertEquals(listOf("só texto", "sem tempo"), plain.plain!!.lines)

        val lrcInTag = EmbeddedLyricsDecoder.decode(EmbeddedLyricsTags(texts = listOf("©lyr" to "[00:01.00]dentro da tag")))
        assertEquals("dentro da tag", lrcInTag.synced!!.lines.single().text)
    }

    @Test
    fun `blank tags count as nothing`() {
        val decoded = EmbeddedLyricsDecoder.decode(EmbeddedLyricsTags(texts = listOf("UNSYNCEDLYRICS" to "  \n ")))
        assertNull(decoded.synced)
        assertNull(decoded.plain)
    }

    private val lrcBytes = "[00:01.00]do arquivo".toByteArray()
    private val embeddedSynced = Lyrics.Synced(listOf(LyricLine(1_000, "da tag cronometrada")))
    private val embeddedPlain = Lyrics.Plain(listOf("da tag simples"))

    @Test
    fun `source priority is lrc, then embedded synced, then embedded plain`() {
        val both = DecodedEmbeddedLyrics(embeddedSynced, embeddedPlain)
        assertEquals(LyricsOrigin.LrcFile, LyricsSources.resolve(lrcBytes, both)!!.origin)
        assertEquals(LyricsOrigin.TagSynced, LyricsSources.resolve(null, both)!!.origin)
        assertEquals(LyricsOrigin.TagPlain, LyricsSources.resolve(null, DecodedEmbeddedLyrics(null, embeddedPlain))!!.origin)
        assertNull(LyricsSources.resolve(null, DecodedEmbeddedLyrics(null, null)))
        assertNull(LyricsSources.resolve(null, null))
    }

    @Test
    fun `an unreadable lrc falls through to the tags`() {
        val resolved = LyricsSources.resolve("[ar:só cabeçalho]".toByteArray(), DecodedEmbeddedLyrics(embeddedSynced, null))!!
        assertEquals(LyricsOrigin.TagSynced, resolved.origin)
    }

    @Test
    fun `corner label names the source and the grain`() {
        val wordTimed = LrcParser.parse("[00:01.00]<00:01.00>a <00:01.50>b")!!
        assertEquals("lrc · linha", LoadedLyrics(LyricsOrigin.LrcFile, embeddedSynced).cornerLabel)
        assertEquals("lrc · palavra", LoadedLyrics(LyricsOrigin.LrcFile, wordTimed).cornerLabel)
        assertEquals("tag · linha", LoadedLyrics(LyricsOrigin.TagSynced, embeddedSynced).cornerLabel)
        assertEquals("plain", LoadedLyrics(LyricsOrigin.TagPlain, embeddedPlain).cornerLabel)
    }
}
