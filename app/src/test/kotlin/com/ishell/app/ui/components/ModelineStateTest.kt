// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import com.ishell.app.library.LibraryLevel
import com.ishell.app.library.LibraryUiState
import com.ishell.app.library.ScanState
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.modes.PlaylistUiState
import com.ishell.app.stats.StatsPeriod
import com.ishell.app.ui.components.ModelineState.Chip
import com.ishell.app.ui.components.ModelineState.Transient
import com.ishell.coreffi.IshellCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelineStateTest {

    private fun context(mode: Int, library: LibraryUiState = LibraryUiState(), period: StatsPeriod = StatsPeriod.Month) =
        ModelineState.context(mode, library, PlaylistUiState(), checkedOutId = null, period = period, year = 2026)

    @Test
    fun `the chip names the mode, then CMD while typing, and LOCKED over both`() {
        assertEquals(
            listOf("HOME", "PLAYER", "PLAYLIST", "LIBRARY", "LYRICS", "MONITOR", "STATS", "CONFIG"),
            ModeRegistry.statusLine.map { ModelineState.chip(it.number, editing = false, locked = false).label },
        )
        assertEquals(Chip("CMD", Chip.Kind.Command), ModelineState.chip(2, editing = true, locked = false))
        assertEquals(Chip("LOCKED", Chip.Kind.Locked), ModelineState.chip(2, editing = true, locked = true))
    }

    @Test
    fun `playback shows only where the screen doesn't already say it`() {
        fun at(mode: Int, hasTrack: Boolean = true) = ModelineState.transients(mode, ScanState.Idle, 0, hasTrack, isPlaying = true)
        assertEquals(emptyList<Transient>(), at(ModeRegistry.HOME))
        assertEquals(emptyList<Transient>(), at(ModeRegistry.PLAYER))
        assertEquals(listOf(Transient.Playback(true)), at(ModeRegistry.STATS))
        assertEquals(emptyList<Transient>(), at(ModeRegistry.STATS, hasTrack = false))
    }

    @Test
    fun `scan and unreadable files show only while there are any`() {
        fun of(scan: ScanState, unreadable: Int) = ModelineState.transients(ModeRegistry.HOME, scan, unreadable, hasTrack = true, isPlaying = true)
        assertEquals(listOf(Transient.Scan(42), Transient.Unreadable(2)), of(ScanState.Scanning(42, 100), 2))
        assertEquals(listOf(Transient.Scan(null)), of(ScanState.Scanning(0, 0), 0))
        assertEquals(emptyList<Transient>(), of(ScanState.Failed("x"), 0))
    }

    @Test
    fun `home, player and the modes with nothing to add have no context`() {
        listOf(ModeRegistry.HOME, ModeRegistry.PLAYER, ModeRegistry.PLAYLIST, ModeRegistry.LYRICS, ModeRegistry.MONITOR, ModeRegistry.CONFIG)
            .forEach { assertNull(context(it)) }
    }

    @Test
    fun `stats adds the period and library the level and its count`() {
        assertEquals(listOf("7d", "30d", "2026", "all"), StatsPeriod.entries.map { context(ModeRegistry.STATS, period = it) })
        val artists = List(3) { IshellCore.ArtistRow(name = "Artista $it", albumCount = 1, trackCount = 1) }
        assertEquals("artistas · 3", context(ModeRegistry.LIBRARY, LibraryUiState(artists = artists)))
        assertEquals("álbuns · 0", context(ModeRegistry.LIBRARY, LibraryUiState(artists = artists, level = LibraryLevel.Albums("Artista 1"))))
        assertNull(context(ModeRegistry.LIBRARY))
    }

    @Test
    fun `the playlist segment - checked out, loose and loose with edits`() {
        val row = IshellCore.PlaylistRow("pl-1", "mare-cheia", 1, "7c4d0", 0L)
        fun of(checkedOut: IshellCore.PlaylistRow?, dirty: Boolean, edited: Boolean) =
            ModelineState.playlist(IshellCore.Worktree(checkedOut, emptyList(), dirty), edited)
        assertEquals(ModelineState.Playlist("mare-cheia", dirty = false), of(row, dirty = false, edited = false))
        assertEquals(ModelineState.Playlist("mare-cheia", dirty = true), of(row, dirty = true, edited = false))
        assertNull("an album just played is dirty to the core", of(null, dirty = true, edited = false))
        assertEquals(ModelineState.Playlist("detached", dirty = true, detached = true), of(null, dirty = true, edited = true))
    }

    @Test
    fun `with little room whole segments go, the least important first`() {
        val full = ModelineState(
            user = "2gab",
            chip = ModelineState.Chip("LIBRARY"),
            playlist = ModelineState.Playlist("uma playlist comprida", dirty = true),
            transients = listOf(ModelineState.Transient.Scan(50), ModelineState.Transient.Unreadable(2), ModelineState.Transient.Playback(true)),
            context = "faixas · 7",
        )
        fun at(width: Float) = full.fitting(width, charDp = 14f, iconDp = 26f)

        assertEquals(full, at(900f))
        val noUser = full.copy(user = null)
        val noContext = noUser.copy(context = null)
        val noPlayback = noContext.copy(transients = full.transients.dropLast(1))
        val least = noPlayback.copy(playlist = null)
        // Each step is what's left when the one before doesn't fit.
        val steps = (900 downTo 100).map { at(it.toFloat()) }.distinct()
        assertEquals(listOf(full, noUser, noContext, noPlayback, least), steps)
    }
}
