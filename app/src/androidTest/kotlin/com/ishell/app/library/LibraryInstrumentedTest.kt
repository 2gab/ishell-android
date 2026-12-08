// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ishell.coreffi.IshellCore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryInstrumentedTest {

    @Test
    fun scanning_a_fixture_and_browsing_artists_albums_tracks() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "library-instrumented-test-${System.nanoTime()}.sqlite3")
        val library = IshellCore.openLibrary(dbFile.absolutePath)
        try {
            val scan = library.beginScan(IshellCore.SourceDescriptor(kind = IshellCore.SourceKind.MediaStore, root = "external"))
            library.upsertBatch(
                scan,
                listOf(
                    fixtureTrack("content://fixture/1", "One More Time", "Daft Punk", "Discovery", 1),
                    fixtureTrack("content://fixture/2", "Aerodynamic", "Daft Punk", "Discovery", 2),
                    fixtureTrack("content://fixture/3", "Harder, Better, Faster, Stronger", "Daft Punk", "Human After All", 1),
                ),
            )
            val summary = library.finishScan(scan)
            assertEquals(3, summary.added)

            val artists = library.artists()
            assertEquals(listOf("Daft Punk"), artists.map { it.name })
            assertEquals(2, artists.single().albumCount)
            assertEquals(3, artists.single().trackCount)

            val albums = library.albums("Daft Punk")
            assertEquals(setOf("Discovery", "Human After All"), albums.mapNotNull { it.title }.toSet())

            val discoveryTracks = library.tracks("Daft Punk", "Discovery")
            assertEquals(listOf("One More Time", "Aerodynamic"), discoveryTracks.map { it.title })
            assertTrue(discoveryTracks[0].uri.startsWith("content://fixture/"))

            val byId = library.track(discoveryTracks[0].id)
            assertEquals("One More Time", byId?.title)

            val locations = library.locations(discoveryTracks[0].id)
            assertEquals(1, locations.size)
            assertEquals(IshellCore.SourceKind.MediaStore, locations.single().sourceKind)
        } finally {
            library.removeSource(library.sources().first().id)
            dbFile.delete()
        }
    }

    private fun fixtureTrack(uri: String, title: String, artist: String, album: String, trackNo: Int) = IshellCore.ScannedTrack(
        uri = uri,
        title = title,
        artist = artist,
        album = album,
        trackNo = trackNo,
        durationMs = 200_000L,
    )
}
