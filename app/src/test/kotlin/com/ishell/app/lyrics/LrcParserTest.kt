// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Every lyric here is invented for these tests (never real song lyrics).
class LrcParserTest {

    private fun synced(text: String): Lyrics.Synced = LrcParser.parse(text) as Lyrics.Synced

    @Test
    fun `basic line times in every fraction width`() {
        val lyrics = synced(
            """
            [00:01]sem fração
            [00:02.5]décimos
            [00:03.25]centésimos
            [00:04.125]milésimos
            [00:05:50]dois pontos antes da fração
            [100:00.00]minutos com três dígitos
            """.trimIndent(),
        )
        assertEquals(listOf(1_000L, 2_500L, 3_250L, 4_125L, 5_500L, 6_000_000L), lyrics.lines.map { it.timeMs })
        assertEquals("décimos", lyrics.lines[1].text)
    }

    @Test
    fun `several times on one line emit the line once per time, sorted`() {
        val lyrics = synced(
            """
            [00:12.00][01:30.00]refrão inventado
            [00:20.00]verso do meio
            """.trimIndent(),
        )
        assertEquals(listOf(12_000L, 20_000L, 90_000L), lyrics.lines.map { it.timeMs })
        assertEquals(listOf("refrão inventado", "verso do meio", "refrão inventado"), lyrics.lines.map { it.text })
    }

    @Test
    fun `lines out of order in the file come back sorted, ties keep file order`() {
        val lyrics = synced("[00:10.00]b\n[00:05.00]a\n[00:10.00]c")
        assertEquals(listOf("a", "b", "c"), lyrics.lines.map { it.text })
    }

    @Test
    fun `offset tag is read with either sign`() {
        assertEquals(120L, synced("[offset:+120]\n[00:01.00]x").sourceOffsetMs)
        assertEquals(-80L, synced("[offset:-80]\n[00:01.00]x").sourceOffsetMs)
        assertEquals(250L, synced("[offset: 250]\n[00:01.00]x").sourceOffsetMs)
        assertEquals(0L, synced("[offset:abc]\n[00:01.00]x").sourceOffsetMs)
    }

    @Test
    fun `header tags fill the metadata and never become lines`() {
        val lyrics = synced(
            """
            [ar:Banda Exemplo]
            [ti:Fita Antiga]
            [al:Disco de Teste]
            [length: 3:40]
            [by:alguém]
            [00:01.00]primeira linha
            """.trimIndent(),
        )
        assertEquals(LrcMetadata(artist = "Banda Exemplo", title = "Fita Antiga", album = "Disco de Teste", lengthMs = 220_000L), lyrics.metadata)
        assertEquals(1, lyrics.lines.size)
    }

    @Test
    fun `enhanced LRC gives per-word times and the plain line text`() {
        val lyrics = synced("[00:12.00]<00:12.00>mas <00:12.40>eu <00:12.80>continuo<00:13.50>")
        val line = lyrics.lines.single()
        assertEquals("mas eu continuo", line.text)
        assertEquals(listOf(12_000L, 12_400L, 12_800L), line.words.map { it.startMs })
        assertEquals(listOf("mas ", "eu ", "continuo"), line.words.map { it.text })
        assertEquals(13_500L, line.words.last().endMs)
        assertTrue(lyrics.hasWordTiming)
    }

    @Test
    fun `text before the first word tag starts at the line time`() {
        val line = synced("[00:10.00]um <00:10.50>dois").lines.single()
        assertEquals(listOf(10_000L to "um ", 10_500L to "dois"), line.words.map { it.startMs to it.text })
    }

    @Test
    fun `a repeated word-timed line shifts its word times with each copy`() {
        val lyrics = synced("[00:10.00][01:10.00]<00:10.00>de <00:10.50>novo")
        assertEquals(listOf(10_000L, 10_500L), lyrics.lines[0].words.map { it.startMs })
        assertEquals(listOf(70_000L, 70_500L), lyrics.lines[1].words.map { it.startMs })
    }

    @Test
    fun `line-timed file has no word timing`() {
        assertTrue(!synced("[00:01.00]só linha").hasWordTiming)
    }

    @Test
    fun `a time with no text is kept as a blank line, a blank line is skipped`() {
        val lyrics = synced("[00:01.00]antes\n\n[00:05.00]\n[00:09.00]depois")
        assertEquals(listOf("antes", "", "depois"), lyrics.lines.map { it.text })
    }

    @Test
    fun `CRLF, CR and LF line ends all split lines`() {
        val lyrics = synced("[00:01.00]a\r\n[00:02.00]b\r[00:03.00]c\n[00:04.00]d")
        assertEquals(listOf("a", "b", "c", "d"), lyrics.lines.map { it.text })
    }

    @Test
    fun `UTF-8 BOM is dropped`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "[ti:canção]\n[00:01.00]ação".toByteArray(Charsets.UTF_8)
        val lyrics = LrcParser.parse(bytes) as Lyrics.Synced
        assertEquals("canção", lyrics.metadata.title)
        assertEquals("ação", lyrics.lines.single().text)
    }

    @Test
    fun `UTF-16 with BOM decodes`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "[00:01.00]coração".toByteArray(Charsets.UTF_16LE)
        assertEquals("coração", (LrcParser.parse(bytes) as Lyrics.Synced).lines.single().text)
    }

    @Test
    fun `bytes that are not valid UTF-8 fall back to Latin-1`() {
        val bytes = "[00:01.00]não há canção".toByteArray(Charsets.ISO_8859_1)
        assertEquals("não há canção", (LrcParser.parse(bytes) as Lyrics.Synced).lines.single().text)
    }

    @Test
    fun `invalid lines are skipped without failing the file`() {
        val lyrics = synced(
            """
            [00:01.00]válida um
            [00:75.00]segundos impossíveis
            [refrão]
            texto solto sem tempo
            [xx:yy]lixo
            <00:02.00>tag de palavra sem tempo de linha
            [00:03.00]válida dois
            """.trimIndent(),
        )
        assertEquals(listOf("válida um", "válida dois"), lyrics.lines.map { it.text })
    }

    @Test
    fun `a file with no time at all is plain text, blank edges trimmed`() {
        val lyrics = LrcParser.parse("\n\n[ar:Banda Exemplo]\nprimeira estrofe\n\nsegunda estrofe\n\n") as Lyrics.Plain
        assertEquals(listOf("primeira estrofe", "", "segunda estrofe"), lyrics.lines)
    }

    @Test
    fun `an empty or header-only file has no lyrics`() {
        assertNull(LrcParser.parse(""))
        assertNull(LrcParser.parse("[ar:Banda Exemplo]\n[ti:Fita Antiga]\n"))
    }
}
