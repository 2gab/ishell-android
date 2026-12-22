// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import com.ishell.app.command.Echo
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RelinkControllerTest {

    private class FakeLibrary(val missing: MutableList<IshellCore.MissingTrack>, val candidates: Map<String, List<String>>) : IshellCore.RelinkApi {
        val relinked = ArrayList<Pair<String, String>>()
        var failing = false

        override suspend fun missingTracks() = missing.toList()
        override suspend fun relinkCandidates(identityId: String) =
            candidates[identityId].orEmpty().map { IshellCore.RelinkCandidate(track(it), IshellCore.RelinkReason.Tags) }

        override suspend fun relink(identityId: String, recordingId: String): Int {
            if (failing) throw IshellCore.LibraryError.Database("gone")
            relinked += identityId to recordingId
            missing.removeAll { it.identityId == identityId }
            return 1
        }
    }

    private val echoes = ArrayList<Echo>()
    private var changes = 0

    private fun TestScope.controller(library: FakeLibrary) =
        RelinkController({ library }, places = { ids -> ids.associateWith { "Music/$it.mp3" } }, onRelinked = { changes++ }).also { controller ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { controller.echoes.collect(echoes::add) }
        }

    @Test
    fun `nothing missing opens nothing and says so`() = runTest {
        val controller = controller(FakeLibrary(mutableListOf(), emptyMap()))
        controller.open()
        assertNull(controller.state.value)
        assertEquals(": relink · nenhuma faixa sumida", echoes.single().commandText)
    }

    @Test
    fun `only the user's choice relinks, and the list goes on with what is left`() = runTest {
        val library = FakeLibrary(mutableListOf(missing("cais"), missing("farol")), mapOf("cais" to listOf("cais-1", "cais-2")))
        val controller = controller(library)
        controller.open()
        controller.choose("cais")
        assertEquals(listOf("Music/cais-1.mp3", "Music/cais-2.mp3"), controller.state.value!!.options.map { it.place })
        controller.back()
        assertNull(controller.state.value!!.chosen)
        assertTrue("looking changes nothing", library.relinked.isEmpty())

        controller.choose("cais")
        controller.relink("cais-2")
        controller.relink("cais-2") // The second of a double tap.
        assertEquals(listOf("cais" to "cais-2"), library.relinked)
        assertEquals(1, changes)
        assertEquals(listOf("farol"), controller.state.value!!.missing.map { it.identityId })
        assertNull(controller.state.value!!.chosen)
    }

    @Test
    fun `a track with no candidate still opens, and relinking the last one closes`() = runTest {
        val library = FakeLibrary(mutableListOf(missing("cais")), mapOf())
        val controller = controller(library)
        controller.open()
        controller.choose("cais")
        assertEquals("cais", controller.state.value!!.chosen!!.identityId)
        assertTrue(controller.state.value!!.options.isEmpty())
        controller.relink("other")
        assertTrue("not one of its candidates", library.relinked.isEmpty())
        controller.back()
        controller.back()
        assertNull(controller.state.value)
    }

    @Test
    fun `a failure closes the outdated list with an error`() = runTest {
        val library = FakeLibrary(mutableListOf(missing("cais")), mapOf("cais" to listOf("cais-1")))
        val controller = controller(library)
        controller.open()
        controller.choose("cais")
        library.failing = true
        controller.relink("cais-1")
        assertNull(controller.state.value)
        assertTrue(echoes.last().isError)
        assertEquals(0, changes)
    }

    @Test
    fun `the use of a missing track, and a scan's result, say only what there is`() {
        assertEquals("na fila · 1 playlist · 14 plays", missingUse(missing("cais").copy(inQueue = true, playlists = 1, plays = 14)))
        assertEquals("", missingUse(missing("cais")))
        assertEquals(": scan +1 ~0 -1", scanDoneEcho(IshellCore.ScanSummary(1, 0, 1)).commandText)
        assertEquals(": scan +1 ~0 -1 · 1 religada", scanDoneEcho(IshellCore.ScanSummary(1, 0, 1, relinked = 1)).commandText)
        assertEquals(": scan +1 ~0 -1 · 2 em dúvida, :relink", scanDoneEcho(IshellCore.ScanSummary(1, 0, 1, relinked = 1, doubtful = 2)).commandText)
    }

    @Test
    fun `a candidate says its format and only what differs from the missing track`() {
        val farol = missing("farol").copy(title = "Farol Aceso", artist = "Vela Norte", album = "Costa Clara", durationMs = 149_100)
        val same = track("a").copy(title = "Farol Aceso", artist = "Vela Norte", album = "Costa Clara", durationMs = 149_800, codec = "mp3", bitrate = 95_990)
        assertEquals("mp3 96k", candidateDetail(farol, same))
        assertEquals("flac · 3:01 · Costa Escura", candidateDetail(farol, same.copy(codec = "flac", bitrate = null, durationMs = 181_000, album = "Costa Escura")))
        assertEquals("mp3 96k · Farol Aceso (ao vivo) · Trio Cobalto", candidateDetail(farol, same.copy(title = "Farol Aceso (ao vivo)", artist = "Trio Cobalto")))
        assertEquals("a tag the file lacks is nothing to show", "", candidateDetail(farol, same.copy(artist = null, album = " ", durationMs = null, codec = null, bitrate = null)))
    }

    @Test
    fun `the number of candidates is in words`() =
        assertEquals(listOf("sem candidatos", "1 candidato", "2 candidatos"), listOf(0, 1, 2).map(::candidateCount))

    @Test
    fun `a candidate always has a place, its uri when there is no path`() = runTest {
        val library = FakeLibrary(mutableListOf(missing("cais")), mapOf("cais" to listOf("cais-1")))
        val controller = RelinkController({ library }, places = { emptyMap() }, onRelinked = {})
        controller.open()
        controller.choose("cais")
        assertEquals("content://cais-1", controller.state.value!!.options.single().place)
    }

    private companion object {
        fun missing(id: String) = IshellCore.MissingTrack(
            identityId = id, title = id, artist = null, album = null, durationMs = null, place = null,
            inQueue = false, playlists = 0, plays = 0, candidates = 0,
        )

        fun track(id: String) = IshellCore.TrackRow(
            id = id, title = id, artist = null, album = null, albumArtist = null, trackNo = null, discNo = null, year = null,
            durationMs = null, codec = null, bitrate = null, sampleRate = null, mbid = null, addedAtUnixMs = 0, updatedAtUnixMs = 0, uri = "content://$id",
        )
    }
}
