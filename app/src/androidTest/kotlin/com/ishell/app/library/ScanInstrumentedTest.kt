// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import com.ishell.app.TestFolder
import com.ishell.app.silentWav
import com.ishell.coreffi.IshellCore
import java.io.File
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
            app.contentResolver.openOutputStream(uri)!!.use { it.write(silentWav()) }
            await("the new file in the library") { name in titles() }
        } finally {
            app.contentResolver.delete(uri, null, null)
        }
        await("the deleted file to leave the library") { name !in titles() }
    }

    @Test
    fun anAddedFolderIsReadListedAndRemoved() {
        shell("pm grant ${app.packageName} android.permission.READ_MEDIA_AUDIO")
        val folder = TestFolder(app)
        folder.delete()
        folder.write("lado-b/cais.wav", silentWav())
        folder.grant()
        lateinit var model: LibraryViewModel
        scenario.onActivity { model = ViewModelProvider(it)[LibraryViewModel::class.java] }
        try {
            instrumentation.runOnMainSync { model.addFolder(folder.tree) }
            await("the folder among the roots, with its file") { model.rootRows().size == 2 && filesIn(folder) == 1 }

            folder.write("farol.wav", silentWav())
            typeCommand("scan")
            await("the new file") { filesIn(folder) == 2 }

            typeCommand("library%srm%s2")
            await("the folder to leave the library") { model.rootRows().size == 1 && filesIn(folder) == 0 }
            await("its permission to be given back") { app.contentResolver.persistedUriPermissions.none { it.uri == folder.tree } }
        } finally {
            instrumentation.runOnMainSync { model.removeRoot(FIRST_ADDED_ROOT) }
            folder.delete()
        }
    }

    private fun filesIn(folder: TestFolder): Int = tracks().count { it.uri.startsWith(folder.tree.toString()) }

    private fun titles(): List<String> = tracks().map { it.title }

    private fun tracks(): List<IshellCore.TrackRow> = runBlocking {
        val library = app.library()
        library.artists().flatMap { artist -> library.albums(artist.name).flatMap { library.tracks(artist.name, it.title) } }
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
}
