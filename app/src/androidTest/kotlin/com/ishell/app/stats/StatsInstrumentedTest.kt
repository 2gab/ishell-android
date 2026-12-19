// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ishell.app.command.CommandRouter
import com.ishell.app.command.Echo
import com.ishell.app.command.PlayerActions
import com.ishell.app.command.RepeatMode
import com.ishell.app.modes.ModeRegistry
import com.ishell.coreffi.IshellCore
import java.io.File
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Mode 8 against the real core: a fixture library with invented artists and a
 * listening history, opened through the same `:` commands the status line and
 * the buttons run, with the period switched and `top` cycled — and an empty
 * history, which keeps the panes and says where the history starts.
 */
@RunWith(AndroidJUnit4::class)
class StatsInstrumentedTest {

    private val offset = -180
    private val zone = ZoneOffset.ofTotalSeconds(offset * 60)

    /** 2026-12-14 15:00 in -03:00, a Monday. */
    private val now = OffsetDateTime.of(2026, 12, 14, 15, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).toInstant(zone).toEpochMilli()

    private class QuietActions : PlayerActions {
        override fun play() {}
        override fun pause() {}
        override fun togglePlayPause() {}
        override fun next() {}
        override fun previous() {}
        override fun seekTo(ms: Long) {}
        override fun setVolumePercent(percent: Int): Int = percent
        override fun isPlaying(): Boolean = false
        override fun cycleRepeat(): RepeatMode = RepeatMode.Off
        override fun toggleShuffle(): Boolean = false
    }

    /** The app's wiring of mode 8, minus Compose: the router switches modes, entering 8 starts the controller. */
    private class Mode8(history: IshellCore.ListeningStatsApi, playlists: IshellCore.PlaylistStatsApi, now: Long, offset: Int, val scope: CoroutineScope) {
        var mode = ModeRegistry.HOME
        val echoes: MutableList<Echo> = Collections.synchronizedList(mutableListOf())
        val controller = StatsController(
            stats = { history },
            playlists = { playlists },
            historyChanges = MutableStateFlow(0L),
            historyEnabled = { true },
            scope = scope,
            nowUnixMs = { now },
            utcOffsetMinutes = { offset },
        )
        val router = CommandRouter(
            actions = QuietActions(),
            switchMode = { number ->
                ModeRegistry.exists(number).also {
                    if (it) {
                        mode = number
                        if (number == ModeRegistry.STATS) controller.enter() else controller.leave()
                    }
                }
            },
            onQuit = { mode = ModeRegistry.HOME },
            onStats = { period, kind ->
                if (period != null || kind != null) controller.skipEntryEcho()
                period?.let(controller::setPeriod)
                kind?.let(controller::setTopKind)
            },
        )

        init {
            scope.launch { controller.echoes.collect { echoes += it } }
        }

        suspend fun awaitSnapshot(period: StatsPeriod): StatsSnapshot =
            withTimeout(10_000) { controller.state.first { it.snapshot?.period == period }.snapshot!! }

        suspend fun awaitEcho(): Echo = withTimeout(10_000) {
            while (echoes.isEmpty()) delay(10)
            echoes.last()
        }
    }

    private fun track(uri: String, title: String, artist: String, album: String, durationMs: Long) =
        IshellCore.ScannedTrack(uri = uri, title = title, artist = artist, album = album, durationMs = durationMs)

    @Test
    fun mode_8_shows_the_fixture_history_switches_period_and_cycles_top() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "stats-instrumented-test-${System.nanoTime()}.sqlite3")
        val library = IshellCore.openLibrary(dbFile.absolutePath)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val source = IshellCore.SourceDescriptor(IshellCore.SourceKind.MediaStore, "external")
            val farol = track("content://fixture/farol", "Farol Aceso", "Vela Norte", "Maré Baixa", 200_000)
            val rua = track("content://fixture/rua", "Rua Sete", "Os Faróis", "Noite Clara", 180_000)
            val apagada = track("content://fixture/apagada", "Canção Apagada", "Os Faróis", "Noite Clara", 240_000)
            library.beginScan(source).let { scan ->
                library.upsertBatch(scan, listOf(farol, rua, apagada))
                library.finishScan(scan)
            }
            val ids = library.artists().flatMap { artist -> library.albums(artist.name).flatMap { library.tracks(artist.name, it.title) } }
                .associate { it.title to it.id }
            val history = library.openListeningHistory()
            suspend fun play(title: String, startedAt: Long, playedMs: Long, trackMs: Long) {
                history.recordPlay(
                    IshellCore.PlayRecord(ids.getValue(title), startedAt, startedAt + playedMs, playedMs, trackMs, IshellCore.EndReason.Completed, null),
                )
            }
            val today = LocalDate.of(2026, 12, 14)
            // Today: 3 + 2 counted plays, and a 10 s skip (time, but no play).
            repeat(3) { play("Farol Aceso", at(today, 9 + it), 200_000, 200_000) }
            repeat(2) { play("Rua Sete", at(today, 13), 180_000, 180_000) }
            play("Rua Sete", at(today, 14), 10_000, 180_000)
            // Earlier: yesterday, 20 days ago, March, and last year.
            play("Farol Aceso", at(today.minusDays(1), 22), 200_000, 200_000)
            play("Canção Apagada", at(today.minusDays(20), 22), 240_000, 240_000)
            play("Canção Apagada", at(today.minusDays(20), 23), 240_000, 240_000)
            play("Farol Aceso", at(LocalDate.of(2026, 3, 2), 8), 200_000, 200_000)
            play("Rua Sete", at(LocalDate.of(2025, 7, 1), 8), 180_000, 180_000)
            // "Canção Apagada"'s file is gone: its plays stay, with no recording.
            library.beginScan(source).let { scan ->
                library.upsertBatch(scan, listOf(farol, rua))
                library.finishScan(scan)
            }

            val mode8 = Mode8(history, library.openPlaylistStore(), now, offset, scope)

            // Tapping the 8 runs `:8`: mode 8 opens on the session's period (the year) and echoes today.
            assertEquals(": 8", mode8.router.switchToMode(ModeRegistry.STATS).commandText)
            val year = mode8.awaitSnapshot(StatsPeriod.Year)
            assertEquals(": 5 plays today · 16m · streak 2d", mode8.awaitEcho().commandText)
            assertEquals(9, year.summary.playCount)
            assertEquals(IshellCore.ListeningStreak(current = 2, best = 2), year.streak)
            // Only "Farol Aceso" was first heard this year ("Rua Sete" in 2025; the deleted file is ignored).
            assertEquals(1, year.newRecordings)
            assertTrue(year.hasHistory)
            assertEquals(5, year.today.playCount)
            assertEquals(5, year.days.getValue(today).playCount)
            assertEquals(2, year.hours[13].playCount)
            assertEquals(listOf("Vela Norte", "Os Faróis"), year.top.getValue(StatsTopKind.Artists).map { it.label })
            assertEquals(LibraryTarget.Artist("Vela Norte"), year.top.getValue(StatsTopKind.Artists).first().target)

            // The week button: only the last 7 days count; the heatmap is the same.
            assertEquals(": stats week", mode8.router.statsPeriod(StatsPeriod.Week).commandText)
            val week = mode8.awaitSnapshot(StatsPeriod.Week)
            assertEquals(6, week.summary.playCount)
            assertEquals(year.days, week.days)
            assertEquals("19m", StatsFormat.totalTime(week.summary.listeningMs))

            // All: last year's play too.
            mode8.router.dispatch(":stats all")
            assertEquals(10, mode8.awaitSnapshot(StatsPeriod.All).summary.playCount)

            // The top title cycles artists → albums → tracks.
            assertEquals(": stats top albums", mode8.router.statsTop(mode8.controller.state.value.topKind.next()).commandText)
            assertEquals(StatsTopKind.Albums, mode8.controller.state.value.topKind)
            val all = mode8.controller.state.value.snapshot!!
            assertEquals(LibraryTarget.Album("Vela Norte", "Maré Baixa"), all.top.getValue(StatsTopKind.Albums).first { it.label == "Maré Baixa" }.target)
            mode8.router.statsTop(mode8.controller.state.value.topKind.next())
            assertEquals(StatsTopKind.Tracks, mode8.controller.state.value.topKind)
            val tracks = all.top.getValue(StatsTopKind.Tracks)
            assertEquals(LibraryTarget.Track(ids.getValue("Farol Aceso")), tracks.first { it.label == "Farol Aceso" }.target)
            // The deleted file's plays are listed from the snapshot, and open nothing.
            assertNull(tracks.first { it.label == "Canção Apagada" }.target)

            // A bad argument changes nothing.
            assertTrue(mode8.router.dispatch(":stats fortnight").isError)
            assertEquals(StatsPeriod.All, mode8.controller.state.value.period)
        } finally {
            scope.cancel()
            library.sources().forEach { library.removeSource(it.id) }
            dbFile.delete()
        }
    }

    @Test
    fun an_empty_history_keeps_the_panes_and_says_where_it_starts() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "stats-empty-test-${System.nanoTime()}.sqlite3")
        val library = IshellCore.openLibrary(dbFile.absolutePath)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val mode8 = Mode8(library.openListeningHistory(), library.openPlaylistStore(), now, offset, scope)
            assertEquals(": stats", mode8.router.dispatch(":stats").commandText)
            val snapshot = mode8.awaitSnapshot(StatsPeriod.Year)
            assertEquals(": toque play — o histórico começa aqui", mode8.awaitEcho().commandText)
            assertFalse(snapshot.hasHistory)
            assertEquals(24, snapshot.hours.size)
            assertTrue(snapshot.days.isEmpty())
            assertTrue(snapshot.top.values.all { it.isEmpty() })
            assertTrue(snapshot.skipped.isEmpty())
            assertEquals(IshellCore.PlaylistActivity(0, 0, 0, 0, 0), snapshot.git)
            assertNull(snapshot.versus)
            assertEquals("0m", StatsFormat.totalTime(snapshot.summary.listeningMs))
            assertEquals("0d · best 0", StatsFormat.streak(snapshot.streak.current, snapshot.streak.best))
        } finally {
            scope.cancel()
            dbFile.delete()
        }
    }

    @Test
    fun git_and_most_skipped_follow_the_period() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "stats-git-test-${System.nanoTime()}.sqlite3")
        val library = IshellCore.openLibrary(dbFile.absolutePath)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            library.beginScan(IshellCore.SourceDescriptor(IshellCore.SourceKind.MediaStore, "external")).let { scan ->
                library.upsertBatch(
                    scan,
                    listOf("Ruído Branco", "Intro Longa", "Remix Ruim").map { track("content://fixture/$it", it, "Fita Cassete", "Lado B", 200_000) },
                )
                library.finishScan(scan)
            }
            val ids = library.tracks("Fita Cassete", "Lado B").associate { it.title to it.id }

            // One playlist, then 3 tracks added and 1 removed: the core dates these commits itself, now.
            val playlists = library.openPlaylistStore()
            val mix = playlists.createPlaylist("mix", IshellCore.PlaylistSource.Empty)
            playlists.checkout(mix.id, force = false)
            playlists.worktreeInsert(null, ids.values.toList())
            playlists.commit("")
            playlists.worktreeRemove(playlists.worktree().items.first().itemId)
            playlists.commit("")

            // So mode 8 is opened ten days later: the playlists are out of its week, inside its month.
            val day = 86_400_000L
            val later = System.currentTimeMillis() + 10 * day
            val history = library.openListeningHistory()
            suspend fun end(title: String, startedAt: Long, reason: IshellCore.EndReason) {
                history.recordPlay(IshellCore.PlayRecord(ids.getValue(title), startedAt, startedAt + 9_000, 9_000, 200_000, reason, null))
            }
            repeat(3) { end("Ruído Branco", later - (it + 1) * day, IshellCore.EndReason.Skipped) }
            repeat(2) { end("Intro Longa", later - (it + 20) * day, IshellCore.EndReason.Skipped) }
            repeat(5) { end("Remix Ruim", later - (it + 1) * day, IshellCore.EndReason.Stopped) }

            val mode8 = Mode8(history, playlists, later, offset, scope)
            mode8.router.dispatch(":stats week")
            val week = mode8.awaitSnapshot(StatsPeriod.Week)
            assertEquals(IshellCore.PlaylistActivity(0, 0, 0, 0, 0), week.git)
            assertEquals(listOf("Ruído Branco" to 3), week.skipped.map { it.label to it.skips })
            assertEquals(LibraryTarget.Track(ids.getValue("Ruído Branco")), week.skipped.single().target)

            mode8.router.statsPeriod(StatsPeriod.Month)
            val month = mode8.awaitSnapshot(StatsPeriod.Month)
            assertEquals(IshellCore.PlaylistActivity(commits = 3, merges = 0, branches = 1, added = 3, removed = 1), month.git)
            // "Remix Ruim" was only ever stopped, never skipped.
            assertEquals(listOf("Ruído Branco" to 3, "Intro Longa" to 2), month.skipped.map { it.label to it.skips })
        } finally {
            scope.cancel()
            dbFile.delete()
        }
    }
}
