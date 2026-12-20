// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Every way back up the library's levels (docs/design.md §6.4), on an invented artist. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class LibraryUpInstrumentedTest : ScreenTest() {

    private lateinit var model: LibraryViewModel
    private val source = IshellCore.SourceDescriptor(IshellCore.SourceKind.File, "library-up-instrumented-test")

    @Before
    fun openAnAlbum() {
        shell("pm grant ${app.packageName} android.permission.READ_MEDIA_AUDIO")
        runBlocking {
            val library = app.library()
            val scan = library.beginScan(source)
            library.upsertBatch(
                scan,
                listOf("Cais" to "Ilha Interior", "Farol Aceso" to "Costa Clara").map { (title, album) ->
                    IshellCore.ScannedTrack(uri = "file:///invented/$title", title = title, artist = ARTIST, album = album, durationMs = 180_000)
                },
            )
            library.finishScan(scan)
        }
        scenario.onActivity { model = ViewModelProvider(it)[LibraryViewModel::class.java] }
        typeCommand("4")
        await("mode 4") { node("modo 4, library")?.isSelected == true }
        runBlocking { model.revealAlbum(ARTIST, "Costa Clara") }
        awaitPath("~/music/$ARTIST/Costa Clara")
    }

    @After
    fun forget() {
        runBlocking {
            val library = app.library()
            library.sources().filter { it.root == source.root }.forEach { library.removeSource(it.id) }
        }
    }

    @Test
    fun tappingTheUpperColumnGoesUpOneLevel() {
        tap(boundsOfText("Costa Clara"))
        awaitPath("~/music/$ARTIST")
        tap(boundsOfText(ARTIST))
        awaitPath("~/music")
    }

    @Test
    fun tappingThePathGoesUpOneLevel() {
        tap(boundsOf("caminho ~/music/$ARTIST/Costa Clara"))
        awaitPath("~/music/$ARTIST")
        tap(boundsOf("caminho ~/music/$ARTIST"))
        awaitPath("~/music")
    }

    @Test
    fun backGoesUpToTheRootAndThenHome() {
        shell("input keyevent KEYCODE_BACK")
        awaitPath("~/music/$ARTIST")
        shell("input keyevent KEYCODE_BACK")
        awaitPath("~/music")
        shell("input keyevent KEYCODE_BACK")
        await("the home") { node("modo 1, ishell")?.isSelected == true }
    }

    private fun awaitPath(path: String) = await(path) { node("caminho $path") != null }

    private companion object {
        const val ARTIST = "Vela Norte"
    }
}
