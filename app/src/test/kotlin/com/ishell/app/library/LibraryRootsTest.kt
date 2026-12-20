// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryRootsTest {

    @Test
    fun `a folder is named by its path, and a card by its id`() {
        assertEquals("Music/vinis", rootPath("primary:Music/vinis"))
        assertEquals("armazenamento interno", rootPath("primary:"))
        assertEquals("cartão 1A2B-3C4D/Music", rootPath("1A2B-3C4D:Music"))
        assertEquals("cartão 1A2B-3C4D", rootPath("1A2B-3C4D:"))
        assertEquals("outro-id", rootPath("outro-id"))
    }

    @Test
    fun `the device's music is root 1 and the added ones follow`() {
        val rows = rootRows(listOf("Music/vinis", "cartão 1A2B-3C4D/fitas"))
        assertEquals(listOf("1 · música do aparelho", "2 · Music/vinis", "3 · cartão 1A2B-3C4D/fitas"), rows.map { it.first })
        assertEquals("pasta adicionada · :library rm 3", rows.last().second)
    }
}
