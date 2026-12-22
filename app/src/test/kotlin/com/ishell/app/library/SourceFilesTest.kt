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
}
