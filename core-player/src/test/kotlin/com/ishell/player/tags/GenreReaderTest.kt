// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.tags

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(UnstableApi::class)
class GenreReaderTest {

    private fun tcon(vararg values: String) = Metadata(TextInformationFrame("TCON", null, values.toList()))

    @Test
    fun `every value of a tag is a genre, and so is each part between semicolons`() {
        assertEquals(listOf("Samba", "Choro"), GenreReader.genresOf(tcon("Samba", "Choro")))
        assertEquals(listOf("Samba", "Choro"), GenreReader.genresOf(tcon("Samba; Choro;")))
        assertEquals(
            listOf("Samba", "Choro"),
            GenreReader.genresOf(Metadata(VorbisComment("genre", "Samba"), VorbisComment("GENRE", "Choro"), VorbisComment("TITLE", "Cais"))),
        )
    }

    @Test
    fun `ID3's numbers become names, and a repeated genre counts once`() {
        assertEquals(listOf("Rock"), GenreReader.genresOf(tcon("17")))
        assertEquals(listOf("Rock", "Jazz"), GenreReader.genresOf(tcon("(17)(8)")))
        assertEquals(listOf("Rock"), GenreReader.genresOf(tcon("(17)Rock")))
        assertEquals(listOf("(meu gênero)"), GenreReader.genresOf(tcon("((meu gênero)")))
    }

    @Test
    fun `a slash is part of the name, and no tag is no genre`() {
        assertEquals(listOf("Rock/Pop"), GenreReader.genresOf(tcon("Rock/Pop")))
        assertEquals(emptyList<String>(), GenreReader.genresOf(tcon(" ")))
        assertEquals(emptyList<String>(), GenreReader.genresOf(null))
    }
}
