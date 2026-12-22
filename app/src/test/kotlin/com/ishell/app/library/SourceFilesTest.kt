// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SourceFilesTest {

    private val cais = ListedFile("content://invented/1", 10, 1, "Music/cais.mp3")
    private val farol = ListedFile("content://invented/2", 20, 1, "Music/farol.mp3")

    @Test
    fun `the order of the listing doesn't matter, a file moved to another folder does`() {
        val signature = signatureOf(listOf(cais, farol))
        assertEquals(signature, signatureOf(listOf(farol, cais)))
        assertNotEquals(signature, signatureOf(listOf(cais, farol.copy(path = "Music/costa/farol.mp3"))))
    }

    @Test
    fun `a place reads as a path whenever it has one`() {
        assertEquals("Music/cais.mp3", displayPlace("Music/cais.mp3"))
        assertEquals("content://media/external/audio/media/42", displayPlace("content://media/external/audio/media/42"))
        val tree = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/"
        assertEquals("Music/lado b/maré + cais.mp3", displayPlace(tree + "primary%3AMusic%2Flado%20b%2Fmar%C3%A9%20+%20cais.mp3"))
        assertEquals("cartão 1A2B-3C4D/cais.mp3", displayPlace(tree + "1A2B-3C4D%3Acais.mp3"))
    }
}
