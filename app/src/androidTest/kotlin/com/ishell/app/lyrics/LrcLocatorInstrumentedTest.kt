// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The `.lrc` next to an audio file on the device's real filesystem
 * (docs/design.md §6.6), for `file://` locations; the SAF/MediaStore paths
 * are covered by the emulator walkthrough in the PR. Uses its own folder
 * under `cacheDir`; the lyrics are invented.
 */
@RunWith(AndroidJUnit4::class)
class LrcLocatorInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = File(context.cacheDir, "lrc-locator-test").apply { deleteRecursively(); mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun findsTheSiblingLrcWithTheSameBaseName() {
        val audio = File(dir, "fita antiga.flac").apply { writeBytes(byteArrayOf(0)) }
        val lrc = "[00:01.00]linha inventada\n".toByteArray()
        File(dir, "fita antiga.lrc").writeBytes(lrc)

        val lookup = LrcLocator(context).find(Uri.fromFile(audio).toString())
        assertEquals("fita antiga.lrc", lookup.expectedName)
        assertArrayEquals(lrc, lookup.bytes)
        assertEquals("linha inventada", (LrcParser.parse(lookup.bytes!!) as Lyrics.Synced).lines.single().text)
    }

    @Test
    fun reportsTheExpectedNameWhenThereIsNoLrc() {
        val audio = File(dir, "sem letra.mp3").apply { writeBytes(byteArrayOf(0)) }
        val lookup = LrcLocator(context).find(Uri.fromFile(audio).toString())
        assertEquals("sem letra.lrc", lookup.expectedName)
        assertNull(lookup.bytes)
    }

    @Test
    fun ignoresAFileTooBigToBeLyrics() {
        val audio = File(dir, "grande.ogg").apply { writeBytes(byteArrayOf(0)) }
        File(dir, "grande.lrc").writeBytes(ByteArray(LrcLocator.MAX_LRC_BYTES + 1))
        assertNull(LrcLocator(context).find(Uri.fromFile(audio).toString()).bytes)
    }
}
