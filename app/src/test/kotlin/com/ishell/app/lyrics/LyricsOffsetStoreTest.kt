// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LyricsOffsetStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val file get() = File(tmp.root, LyricsOffsetStore.FILE_NAME)

    @Test
    fun `unknown recordings have no offset`() {
        assertEquals(0L, LyricsOffsetStore(file).get("rec"))
    }

    @Test
    fun `offsets persist per recording across instances`() {
        val store = LyricsOffsetStore(file)
        store.set("rec-a", 120)
        store.set("rec-b", -300)
        val reopened = LyricsOffsetStore(file)
        assertEquals(120L, reopened.get("rec-a"))
        assertEquals(-300L, reopened.get("rec-b"))
    }

    @Test
    fun `a zero offset is removed from the file`() {
        val store = LyricsOffsetStore(file)
        store.set("rec-a", 120)
        store.set("rec-a", 0)
        assertFalse(file.readText().contains("rec-a"))
        assertEquals(0L, LyricsOffsetStore(file).get("rec-a"))
    }

    @Test
    fun `garbage lines in the file are skipped`() {
        file.writeText("rec-a\t100\nsem tab\nrec-b\tabc\n\trec-c\n")
        val store = LyricsOffsetStore(file)
        assertEquals(100L, store.get("rec-a"))
        assertEquals(0L, store.get("rec-b"))
    }
}
