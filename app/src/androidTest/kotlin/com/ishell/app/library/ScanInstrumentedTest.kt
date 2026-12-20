// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import com.ishell.coreffi.IshellCore
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Music that comes and goes shows up in the library by itself, and a scan opens only what it has to (docs/design.md §6.4). */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class ScanInstrumentedTest : ScreenTest() {

    @Test
    fun aFileThatArrivesWithTheAppOpenIsIndexedByItself() {
        shell("pm grant ${app.packageName} android.permission.READ_MEDIA_AUDIO")
        val name = "ishell-scan-${System.nanoTime()}"
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/ishell-scan-test")
        }
        val uri = app.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
        try {
            app.contentResolver.openOutputStream(uri)!!.use { it.write(silence()) }
            await("the new file in the library") { name in titles() }
        } finally {
            app.contentResolver.delete(uri, null, null)
        }
        await("the deleted file to leave the library") { name !in titles() }
    }

    private fun titles(): List<String> = runBlocking {
        val library = app.library()
        library.artists().flatMap { artist ->
            library.albums(artist.name).flatMap { album -> library.tracks(artist.name, album.title).map { it.title } }
        }
    }

    @Test
    fun onlyNewAndChangedFilesAreOpened() = runBlocking {
        val database = File(app.cacheDir, "scan-test-${System.nanoTime()}.sqlite3")
        val prefs = app.getSharedPreferences("scan-instrumented-test", Context.MODE_PRIVATE)
        val scanner = LibraryScanner(app, IshellCore.openLibrary(database.absolutePath), ScanSignatures(prefs))
        val opened = ArrayList<String>()
        suspend fun scan(vararg files: ListedFile): IshellCore.ScanSummary {
            opened.clear()
            return scanner.scanFolder("content://invented/tree", files.toList()) { file ->
                opened += file.uri
                // `ruim` can't be read.
                if (file.uri.endsWith("ruim")) null else IshellCore.ScannedTrack(uri = file.uri, title = "Faixa ${file.uri}", artist = "Vela Norte", size = file.size, mtime = file.mtime)
            }
        }
        try {
            val cais = ListedFile("content://invented/cais", 10, 1)
            val farol = ListedFile("content://invented/farol", 20, 1)
            val unreadable = ListedFile("content://invented/ruim", 30, 1)

            assertEquals(IshellCore.ScanSummary(3, 0, 0), scan(cais, farol, unreadable))
            assertEquals(listOf(cais, farol, unreadable).map { it.uri }, opened)

            assertEquals(IshellCore.ScanSummary(0, 0, 0), scan(cais, farol, unreadable))
            assertEquals("only the one that couldn't be read is tried again", listOf(unreadable.uri), opened)

            val lanterna = ListedFile("content://invented/lanterna", 40, 1)
            assertEquals(IshellCore.ScanSummary(1, 1, 1), scan(cais, farol.copy(mtime = 2), lanterna))
            assertEquals(listOf(farol.uri, lanterna.uri), opened)
        } finally {
            prefs.edit().clear().commit()
            database.delete()
        }
    }

    /** One second of nothing. */
    private fun silence(): ByteArray {
        val samples = 8_000
        return ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
            putInt(16).putShort(1).putShort(1).putInt(samples).putInt(samples * 2).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(samples * 2)
        }.array()
    }
}
