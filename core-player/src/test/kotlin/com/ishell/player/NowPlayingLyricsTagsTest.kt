// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which Media3 metadata entries count as lyrics (invented text only). */
@OptIn(UnstableApi::class)
class NowPlayingLyricsTagsTest {

    @Test
    fun `picks USLT and SYLT frames, Vorbis lyrics comments and MP4 lyr, nothing else`() {
        val uslt = byteArrayOf(3, 'p'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 0, 'x'.code.toByte())
        val sylt = byteArrayOf(3, 1, 2, 3, 2, 1, 0)
        val metadata = Metadata(
            BinaryFrame("USLT", uslt),
            BinaryFrame("SYLT", sylt),
            BinaryFrame("PRIV", byteArrayOf(1)),
            TextInformationFrame("TIT2", null, listOf("título")),
            TextInformationFrame("USLT", null, listOf("letra do mp4")),
            VorbisComment("lyrics", "letra vorbis"),
            VorbisComment("UNSYNCEDLYRICS", "outra letra"),
            VorbisComment("ARTIST", "Banda Exemplo"),
        )
        val tags = NowPlayingLyricsTags.extract("item-1", metadata)
        assertEquals("item-1", tags.mediaId)
        assertEquals(listOf("USLT", "SYLT"), tags.id3Frames.map { it.first })
        assertArrayEquals(uslt, tags.id3Frames[0].second)
        assertEquals(
            listOf("©lyr" to "letra do mp4", "LYRICS" to "letra vorbis", "UNSYNCEDLYRICS" to "outra letra"),
            tags.texts,
        )
    }

    @Test
    fun `no metadata means no tags`() {
        val tags = NowPlayingLyricsTags.extract("item-2", null)
        assertTrue(tags.id3Frames.isEmpty() && tags.texts.isEmpty())
    }
}
