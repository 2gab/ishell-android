// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import com.ishell.app.command.Echo
import com.ishell.coreffi.IshellCore
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The controller's loads run in `backgroundScope`, which `advanceUntilIdle` skips — hence `runCurrent` throughout. */
@OptIn(ExperimentalCoroutinesApi::class)
class StatsControllerTest {

    /** A history with made-up numbers; every query notes the offset it was given and can be held back with [gate]. */
    private class FakeStats : IshellCore.ListeningStatsApi, IshellCore.PlaylistStatsApi {
        val gitRanges = mutableListOf<IshellCore.TimeRange>()
        val skipRanges = mutableListOf<IshellCore.TimeRange>()

        var calls = 0
        val offsetsSeen = mutableSetOf<Int>()
        var empty = false
        var gate: CompletableDeferred<Unit>? = null
        var fail = false
        val summaryRanges = mutableListOf<IshellCore.TimeRange>()

        private suspend fun hit(offset: Int? = null) {
            calls++
            offset?.let { offsetsSeen += it }
            gate?.await()
            if (fail) throw IshellCore.HistoryError.Database("disk on fire")
        }

        override suspend fun summary(range: IshellCore.TimeRange): IshellCore.ListeningSummary {
            hit()
            summaryRanges += range
            if (empty) return IshellCore.ListeningSummary(0, 0)
            // Wider ranges have more plays, so each period's totals tell it apart.
            val days = ((range.toUnixMs.coerceAtMost(4_000_000_000_000L) - range.fromUnixMs) / 86_400_000L).toInt()
            return IshellCore.ListeningSummary(days, days * 3_600_000L)
        }

        override suspend fun newRecordings(range: IshellCore.TimeRange): Int = hit().let { if (empty) 0 else 7 }

        override suspend fun listeningStreak(nowUnixMs: Long, utcOffsetMinutes: Int): IshellCore.ListeningStreak {
            hit(utcOffsetMinutes)
            return if (empty) IshellCore.ListeningStreak(0, 0) else IshellCore.ListeningStreak(6, 41)
        }

        override suspend fun playsByDay(range: IshellCore.TimeRange, utcOffsetMinutes: Int): List<IshellCore.DayPlays> {
            hit(utcOffsetMinutes)
            return if (empty) emptyList() else listOf(IshellCore.DayPlays("2026-12-12", 23, 6_000_000))
        }

        override suspend fun playsByHour(range: IshellCore.TimeRange, utcOffsetMinutes: Int): List<IshellCore.HourPlays> {
            hit(utcOffsetMinutes)
            return (0..23).map { IshellCore.HourPlays(it, if (empty || it != 22) 0 else 41, if (empty || it != 22) 0 else 7_800_000) }
        }

        override suspend fun topArtists(range: IshellCore.TimeRange, limit: Int) =
            hit().let { if (empty) emptyList() else listOf(IshellCore.ArtistPlays("Vela Norte", 214, 1), IshellCore.ArtistPlays("Os Faróis", 160, 1)) }

        override suspend fun topAlbums(range: IshellCore.TimeRange, limit: Int) =
            hit().let { if (empty) emptyList() else listOf(IshellCore.AlbumPlays("Maré Baixa", "Vela Norte", 90, 1)) }

        override suspend fun mostSkipped(range: IshellCore.TimeRange, limit: Int): List<IshellCore.RecordingSkips> {
            hit()
            skipRanges += range
            if (empty) return emptyList()
            return listOf(IshellCore.RecordingSkips("rec-7", "Ruído Branco", "Os Faróis", 14), IshellCore.RecordingSkips(null, "Faixa Sumida", "Os Faróis", 5))
        }

        override suspend fun playlistActivity(range: IshellCore.TimeRange): IshellCore.PlaylistActivity {
            hit()
            gitRanges += range
            return if (empty) IshellCore.PlaylistActivity(0, 0, 0, 0, 0) else IshellCore.PlaylistActivity(48, 0, 3, 212, 87)
        }

        override suspend fun topRecordings(range: IshellCore.TimeRange, limit: Int) = hit().let {
            if (empty) {
                emptyList()
            } else {
                listOf(
                    IshellCore.RecordingPlays("rec-1", "Farol Aceso", "Vela Norte", "Maré Baixa", 40, 1, available = true),
                    IshellCore.RecordingPlays(null, "Canção Apagada", "Os Faróis", null, 12, 1, available = false),
                    IshellCore.RecordingPlays("rec-3", "Fora do Ar", "Os Faróis", null, 9, 1, available = false),
                )
            }
        }
    }

    // 2026-12-14 12:00 UTC.
    private val now = 1_797_249_600_000L

    private class Harness(
        val fake: FakeStats,
        val changes: MutableStateFlow<Long>,
        val controller: StatsController,
        val echoes: MutableList<Echo>,
        var historyOn: Boolean,
        val saved: MutableList<Pair<StatsPeriod, StatsTopKind>>,
    )

    private fun TestScope.harness(offsetMinutes: Int = -180): Harness {
        val fake = FakeStats()
        val changes = MutableStateFlow(0L)
        val echoes = mutableListOf<Echo>()
        val saved = mutableListOf<Pair<StatsPeriod, StatsTopKind>>()
        lateinit var harness: Harness
        val controller = StatsController(
            stats = { fake },
            playlists = { fake },
            historyChanges = changes,
            historyEnabled = { harness.historyOn },
            scope = backgroundScope,
            nowUnixMs = { now },
            utcOffsetMinutes = { offsetMinutes },
            onSelectionChanged = { period, kind -> saved += period to kind },
        )
        harness = Harness(fake, changes, controller, echoes, historyOn = true, saved = saved)
        backgroundScope.launch { controller.echoes.collect { echoes += it } }
        runCurrent()
        return harness
    }

    @Test
    fun `nothing loads until the mode is on screen`() = runTest {
        val h = harness()
        assertEquals(0, h.fake.calls)
        assertNull(h.controller.state.value.snapshot)
    }

    @Test
    fun `entering loads every pane with one offset and echoes today`() = runTest {
        val h = harness(offsetMinutes = -180)
        h.controller.enter()
        runCurrent()

        val snapshot = h.controller.state.value.snapshot!!
        assertEquals(StatsPeriod.Year, snapshot.period)
        assertEquals(setOf(-180), h.fake.offsetsSeen)
        assertEquals(-180, snapshot.clock.utcOffsetMinutes)
        assertEquals(LocalDate.of(2026, 12, 14), snapshot.clock.today)
        assertEquals(24, snapshot.hours.size)
        assertEquals(41, snapshot.hours[22].playCount)
        assertEquals(23, snapshot.days.getValue(LocalDate.of(2026, 12, 12)).playCount)
        assertEquals(IshellCore.ListeningStreak(6, 41), snapshot.streak)
        assertEquals(7, snapshot.newRecordings)
        assertTrue(snapshot.hasHistory)
        // Today's summary is asked for today's local day.
        assertTrue(snapshot.clock.todayRange in h.fake.summaryRanges)
        assertEquals(listOf(StatsFormat.todayEcho(1, 3_600_000, 6)), h.echoes.map { it.commandText })
    }

    @Test
    fun `top rows open the library, except plays of files that are gone`() = runTest {
        val h = harness()
        h.controller.enter()
        runCurrent()
        val top = h.controller.state.value.snapshot!!.top
        assertEquals(LibraryTarget.Artist("Vela Norte"), top.getValue(StatsTopKind.Artists).first().target)
        assertEquals(LibraryTarget.Album("Vela Norte", "Maré Baixa"), top.getValue(StatsTopKind.Albums).first().target)
        val tracks = top.getValue(StatsTopKind.Tracks)
        assertEquals(LibraryTarget.Track("rec-1"), tracks[0].target)
        assertNull("recording NULL: shown from the snapshot, opens nothing", tracks[1].target)
        assertNull("not available: opens nothing", tracks[2].target)
        assertEquals("Canção Apagada", tracks[1].label)
    }

    @Test
    fun `a fast period change cancels the load still running`() = runTest {
        val h = harness()
        h.controller.enter()
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        h.fake.gate = gate
        h.controller.setPeriod(StatsPeriod.Week)
        runCurrent()
        h.controller.setPeriod(StatsPeriod.Month)
        runCurrent()
        h.controller.setPeriod(StatsPeriod.All)
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        val snapshot = h.controller.state.value.snapshot!!
        assertEquals(StatsPeriod.All, snapshot.period)
        assertEquals(StatsPeriod.All, h.controller.state.value.period)
        // Only the entry echo: period changes don't repeat it.
        assertEquals(1, h.echoes.size)
        assertEquals(listOf(StatsPeriod.Week, StatsPeriod.Month, StatsPeriod.All), h.saved.map { it.first })
    }

    @Test
    fun `a play recorded while open reloads, but not after leaving`() = runTest {
        val h = harness()
        h.controller.enter()
        runCurrent()
        val afterEnter = h.fake.calls
        h.changes.value = 1
        runCurrent()
        assertTrue(h.fake.calls > afterEnter)
        val afterPlay = h.fake.calls

        h.controller.leave()
        h.changes.value = 2
        h.controller.setPeriod(StatsPeriod.Week)
        runCurrent()
        assertEquals(afterPlay, h.fake.calls)

        // Back on screen: the period chosen meanwhile is loaded, and the entry echo comes again.
        h.controller.enter()
        runCurrent()
        assertEquals(StatsPeriod.Week, h.controller.state.value.snapshot!!.period)
        assertEquals(2, h.echoes.size)
    }

    @Test
    fun `an empty history keeps the layout and says where it starts`() = runTest {
        val h = harness()
        h.fake.empty = true
        h.controller.enter()
        runCurrent()
        val snapshot = h.controller.state.value.snapshot!!
        assertFalse(snapshot.hasHistory)
        assertEquals(24, snapshot.hours.size)
        assertTrue(snapshot.top.values.all { it.isEmpty() })
        assertEquals(": toque play — o histórico começa aqui", h.echoes.single().commandText)
    }

    @Test
    fun `history off still shows what exists and warns`() = runTest {
        val h = harness()
        h.historyOn = false
        h.controller.enter()
        runCurrent()
        assertTrue(h.controller.state.value.snapshot!!.hasHistory)
        val echo = h.echoes.single()
        assertEquals(": histórico desligado · :set history=on", echo.commandText)
        assertTrue(echo.isWarn)
    }

    @Test
    fun `entering through stats with an argument keeps that command's echo`() = runTest {
        val h = harness()
        h.controller.skipEntryEcho()
        h.controller.setPeriod(StatsPeriod.Month)
        h.controller.enter()
        runCurrent()
        assertEquals(StatsPeriod.Month, h.controller.state.value.snapshot!!.period)
        assertTrue(h.echoes.isEmpty())
    }

    @Test
    fun `the top kind is kept for the session and needs no reload`() = runTest {
        val h = harness()
        h.controller.enter()
        runCurrent()
        val calls = h.fake.calls
        h.controller.setTopKind(StatsTopKind.Albums)
        runCurrent()
        assertEquals(StatsTopKind.Albums, h.controller.state.value.topKind)
        assertEquals(calls, h.fake.calls)
        assertEquals(StatsPeriod.Year to StatsTopKind.Albums, h.saved.last())
    }

    @Test
    fun `a failed load is an error echo and keeps the last snapshot`() = runTest {
        val h = harness()
        h.controller.enter()
        runCurrent()
        val before = h.controller.state.value.snapshot
        h.fake.fail = true
        h.controller.setPeriod(StatsPeriod.Week)
        runCurrent()
        assertEquals(before, h.controller.state.value.snapshot)
        assertTrue(h.echoes.last().isError)
    }

    @Test
    fun `the period's totals come from the period's range`() = runTest {
        val h = harness()
        h.controller.setPeriod(StatsPeriod.Week)
        h.controller.enter()
        runCurrent()
        assertEquals(7, h.controller.state.value.snapshot!!.summary.playCount)
        h.controller.setPeriod(StatsPeriod.Month)
        runCurrent()
        assertEquals(30, h.controller.state.value.snapshot!!.summary.playCount)
    }

    @Test
    fun `git, skips, average and versus follow the period`() = runTest {
        val h = harness()
        h.controller.setPeriod(StatsPeriod.Month)
        h.controller.enter()
        runCurrent()
        val month = h.controller.state.value.snapshot!!
        assertEquals(1.0, month.playsPerDay, 0.0) // the fake has one play a day
        assertEquals(0, month.versus!!.percent)
        assertEquals(48, month.git.commits)
        assertEquals(listOf(LibraryTarget.Track("rec-7"), null), month.skipped.map { it.target })

        h.controller.setPeriod(StatsPeriod.All)
        runCurrent()
        val all = h.controller.state.value.snapshot!!
        assertNull("all has nothing before it", all.versus)
        // Its average starts on the first day with a play, December 12th: 3 days.
        assertEquals(all.summary.playCount / 3.0, all.playsPerDay, 0.001)
        val ranges = listOf(month.clock.rangeOf(StatsPeriod.Month), StatsClock.ALL_TIME)
        assertEquals(ranges, h.fake.gitRanges)
        assertEquals(ranges, h.fake.skipRanges)
    }

    @Test
    fun `a commit made while open reloads`() = runTest {
        val h = harness()
        h.controller.enter()
        runCurrent()
        val calls = h.fake.calls
        h.controller.playlistsChanged()
        runCurrent()
        assertTrue(h.fake.calls > calls)
        assertEquals("the entry echo isn't repeated", 1, h.echoes.size)
    }
}
