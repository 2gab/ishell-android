// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ishell.app.TestFolder
import com.ishell.app.silentWav
import com.ishell.coreffi.IshellCore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The real hash and the real tags, through a document provider as a folder of the user's is read. */
@RunWith(AndroidJUnit4::class)
class FileDetailsInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = TestFolder(context)

    @Before
    fun grant() = folder.grant()

    @After
    fun clean() = folder.delete()

    private fun file(name: String, size: Int?) = IshellCore.FileRow(
        recordingId = "r",
        title = name,
        uri = DocumentsContract.buildDocumentUriUsingTree(folder.tree, "raiz:$name").toString(),
        path = null,
        size = size?.toLong(),
        mtime = 1,
        audioHash = null,
        hasDetails = false,
    )

    private fun read(name: String, bytes: ByteArray): IshellCore.FileDetails? {
        folder.write(name, bytes)
        return readFileDetails(context.contentResolver, file(name, bytes.size))
    }

    @Test
    fun theHashIsOfTheAudioAndTheGenresAreAllOfThem() {
        val untagged = read("cais.mp3", mp3())!!
        val tagged = read("farol.mp3", id3("TCON", "Samba\u0000Choro; Jazz") + mp3())!!
        assertTrue(untagged.audioHash!!.startsWith("a1:"))
        assertEquals("tags don't change it", untagged.audioHash, tagged.audioHash)
        assertEquals(emptyList<String>(), untagged.genres)
        assertEquals(listOf("Samba", "Choro", "Jazz"), tagged.genres)
        assertNotNull(read("vento.wav", silentWav())!!.audioHash)
    }

    @Test
    fun whatIsNotAudioHasNoHashAndWhatIsGoneOrChangedWaits() {
        val text = read("nota.mp3", "isto não é áudio".toByteArray())!!
        assertNull(text.audioHash)
        assertNull("another size than the scan's", readFileDetails(context.contentResolver, file("nota.mp3", 1)))
        folder.delete("nota.mp3")
        assertNull(readFileDetails(context.contentResolver, file("nota.mp3", 17)))
    }

    /** Ten silent frames, 128 kbit/s at 44.1 kHz. */
    private fun mp3(): ByteArray {
        val frame = ByteArray(417).also { byteArrayOf(-1, 0xfb.toByte(), 0x90.toByte(), 0).copyInto(it) }
        return (1..10).fold(ByteArray(0)) { all, _ -> all + frame }
    }

    /** An ID3v2.4 tag with one UTF-8 text frame. */
    private fun id3(id: String, text: String): ByteArray {
        val body = byteArrayOf(3) + text.toByteArray()
        fun size(value: Int) = byteArrayOf(0, 0, (value shr 7).toByte(), (value and 0x7f).toByte())
        val frame = id.toByteArray() + size(body.size) + byteArrayOf(0, 0) + body
        return "ID3".toByteArray() + byteArrayOf(4, 0, 0) + size(frame.size) + frame
    }
}
