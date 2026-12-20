// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.PlayerViewModel
import com.ishell.app.ScreenTest
import com.ishell.app.TestFolder
import com.ishell.app.library.FIRST_ADDED_ROOT
import com.ishell.app.library.LibraryViewModel
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A track whose embedded lyrics have no times (docs/design.md §6.6), in an
 * added folder: they say so, and a `.lrc` put next to the file takes their
 * place. `lyrics-untimed.m4a` is generated silence with an invented `©lyr`.
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class LyricsModeInstrumentedTest : ScreenTest() {

    @Test
    fun untimedLyricsSaySoAndALrcNextToTheAudioWins() {
        val folder = TestFolder(app)
        folder.delete()
        folder.write("vidro.m4a", instrumentation.context.assets.open("lyrics-untimed.m4a").use { it.readBytes() })
        folder.grant()
        lateinit var library: LibraryViewModel
        lateinit var player: PlayerViewModel
        scenario.onActivity {
            library = ViewModelProvider(it)[LibraryViewModel::class.java]
            player = ViewModelProvider(it)[PlayerViewModel::class.java]
        }
        try {
            instrumentation.runOnMainSync { library.addFolder(folder.tree) }
            await("the file in the library") { trackIn(folder) != null }
            instrumentation.runOnMainSync { player.playFromLibrary(listOf(trackIn(folder)!!), 0, force = true) }

            typeCommand("lyr")
            await("the embedded lyrics, said to be untimed") { shows("lyrics · sem sincronia") && shows("acende a luz do farol") }

            folder.write("vidro.lrc", "[00:00.00]linha com tempo\n[00:20.00]outra inventada\n".toByteArray())
            typeCommand("1")
            await("the home") { node("modo 1, ishell")?.isSelected == true }
            typeCommand("lyr")
            await("the .lrc, synced") { shows("lyrics · synced") && shows("lrc · linha") }
        } finally {
            instrumentation.runOnMainSync {
                player.togglePlayPause()
                library.removeRoot(FIRST_ADDED_ROOT)
            }
            folder.delete()
        }
    }

    private fun shows(text: String) = find { it.text?.toString() == text } != null

    private fun trackIn(folder: TestFolder): IshellCore.TrackRow? = runBlocking {
        val tracks = app.library()
        tracks.artists().flatMap { artist -> tracks.albums(artist.name).flatMap { tracks.tracks(artist.name, it.title) } }
            .firstOrNull { it.uri.startsWith(folder.tree.toString()) }
    }
}
