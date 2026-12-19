// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import com.ishell.app.command.Echo
import com.ishell.coreffi.IshellCore
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** `top artists` → `top albums` → `top tracks`: what the `top` pane ranks; the title tap cycles it. */
enum class StatsTopKind(val token: String) {
    Artists("artists"),
    Albums("albums"),
    Tracks("tracks"),
    ;

    fun next(): StatsTopKind = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromToken(token: String): StatsTopKind? = entries.firstOrNull { it.token == token }
    }
}

/** One row of the `top` pane, whatever [StatsTopKind] it ranks. */
data class TopRow(
    val label: String,
    val playCount: Int,
    /** Where a tap leads in the library, or `null` when the files are gone (`recording NULL`). */
    val target: LibraryTarget?,
)

/** One row of `mais puladas`. */
data class SkippedRow(val label: String, val skips: Int, val target: LibraryTarget?)

/** A place in the library a `top` or `mais puladas` row opens (docs/design.md §6.8). */
sealed interface LibraryTarget {
    data class Artist(val name: String) : LibraryTarget
    data class Album(val artist: String, val album: String) : LibraryTarget

    /** A track opens its album with the track focused. */
    data class Track(val recordingId: String) : LibraryTarget
}

/** Everything one load read, all with the same [clock] (one UTC offset for every query). */
data class StatsSnapshot(
    val clock: StatsClock,
    val period: StatsPeriod,
    val summary: IshellCore.ListeningSummary,
    val newRecordings: Int,
    val streak: IshellCore.ListeningStreak,
    val today: IshellCore.ListeningSummary,
    /** Every day with an event in the last [StatsController.HEATMAP_DAYS] days, by local date. */
    val days: Map<LocalDate, IshellCore.DayPlays>,
    /** All 24 local hours, zeros included, for [period]. */
    val hours: List<IshellCore.HourPlays>,
    val top: Map<StatsTopKind, List<TopRow>>,
    /** Counted plays per day of [period] so far. */
    val playsPerDay: Double,
    /** The time heard against the period before, or `null` with nothing to compare. */
    val versus: Versus?,
    val git: IshellCore.PlaylistActivity,
    val skipped: List<SkippedRow>,
    /** Whether the history has any event at all (any period). */
    val hasHistory: Boolean,
)

data class StatsUiState(
    val period: StatsPeriod = StatsPeriod.Year,
    val topKind: StatsTopKind = StatsTopKind.Artists,
    /** The last finished load; `null` until the first one ends. */
    val snapshot: StatsSnapshot? = null,
)

/**
 * Mode `8`'s data (docs/design.md §6.8), as a plain class so the loading
 * rules get JVM tests with a fake [IshellCore.ListeningStatsApi]; the
 * ViewModel only holds one and delegates.
 *
 * - Loads run only while the mode is on screen ([enter]/[leave]): on entering,
 *   on every period change, on every play recorded ([historyChanges]) and
 *   when the playlists change ([playlistsChanged]).
 *   A newer request cancels the load still running (`collectLatest`), so a
 *   fast tap through the periods never lets an older result land last.
 * - Every query of a load runs off the main thread (the facade's own IO
 *   dispatcher) with one UTC offset, read once per load.
 * - The first load after [enter] posts the entry echo: today's plays, or the
 *   empty / history-off notice.
 */
class StatsController(
    private val stats: suspend () -> IshellCore.ListeningStatsApi,
    private val playlists: suspend () -> IshellCore.PlaylistStatsApi,
    private val historyChanges: Flow<Long>,
    private val historyEnabled: () -> Boolean,
    private val scope: CoroutineScope,
    private val nowUnixMs: () -> Long = System::currentTimeMillis,
    private val utcOffsetMinutes: (Long) -> Int = { now -> systemOffsetMinutes(now) },
    initialPeriod: StatsPeriod = StatsPeriod.Year,
    initialTopKind: StatsTopKind = StatsTopKind.Artists,
    private val onSelectionChanged: (StatsPeriod, StatsTopKind) -> Unit = { _, _ -> },
) {
    private val _state = MutableStateFlow(StatsUiState(period = initialPeriod, topKind = initialTopKind))
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    private val _echoes = MutableSharedFlow<Echo>(extraBufferCapacity = 8)

    /** The entry echo and load failures. */
    val echoes: SharedFlow<Echo> = _echoes

    private val playlistChanges = MutableStateFlow(0L)

    private var loader: Job? = null
    private var announcePending = false
    private var skipNextEntryEcho = false

    /** The mode came on screen: start loading (and keep reloading) until [leave]. */
    fun enter() {
        if (loader?.isActive == true) return
        announcePending = !skipNextEntryEcho
        skipNextEntryEcho = false
        loader = scope.launch {
            combine(_state.map { it.period }.distinctUntilChanged(), historyChanges, playlistChanges) { period, _, _ -> period }
                .collectLatest { period -> load(period) }
        }
    }

    /** The mode left the screen: stop reloading. */
    fun leave() {
        loader?.cancel()
        loader = null
    }

    /** The queue was edited or committed: leaving mode 3 commits it while this mode is already loading. */
    fun playlistsChanged() {
        playlistChanges.value++
    }

    /**
     * Entering through `:stats <arg>`: that command's own echo stays instead
     * of the entry summary. Call before the mode switch; it has no effect
     * when the mode is already on screen.
     */
    fun skipEntryEcho() {
        if (loader?.isActive != true) skipNextEntryEcho = true
    }

    fun setPeriod(period: StatsPeriod) {
        if (_state.value.period == period) return
        _state.value = _state.value.copy(period = period)
        onSelectionChanged(period, _state.value.topKind)
    }

    fun setTopKind(kind: StatsTopKind) {
        _state.value = _state.value.copy(topKind = kind)
        onSelectionChanged(_state.value.period, kind)
    }

    private suspend fun load(period: StatsPeriod) {
        val snapshot = try {
            read(period)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _echoes.emit(Echo(": stats · falha ao ler o histórico", "não foi possível ler o histórico", isError = true))
            return
        }
        _state.value = _state.value.copy(snapshot = snapshot)
        if (announcePending) {
            announcePending = false
            _echoes.emit(entryEcho(snapshot, historyEnabled()))
        }
    }

    private suspend fun read(period: StatsPeriod): StatsSnapshot {
        val api = stats()
        val now = nowUnixMs()
        val clock = StatsClock(now, utcOffsetMinutes(now))
        val range = clock.rangeOf(period)
        val heatmapRange = clock.days(clock.today.minusDays(HEATMAP_DAYS - 1L), clock.today)
        val allTime = if (period == StatsPeriod.All) null else api.summary(StatsClock.ALL_TIME)
        val summary = api.summary(range)
        val hours = api.playsByHour(range, clock.utcOffsetMinutes).associateBy { it.hour }
        val previous = clock.previousRangeOf(period)?.let { api.summary(it) }
        val firstDay = if (period == StatsPeriod.All) {
            api.playsByDay(range, clock.utcOffsetMinutes).minOfOrNull { LocalDate.parse(it.day) }
        } else {
            null
        }
        return StatsSnapshot(
            clock = clock,
            period = period,
            summary = summary,
            newRecordings = api.newRecordings(range),
            streak = api.listeningStreak(now, clock.utcOffsetMinutes),
            today = api.summary(clock.todayRange),
            days = api.playsByDay(heatmapRange, clock.utcOffsetMinutes).associateBy { LocalDate.parse(it.day) },
            hours = (0..23).map { hours[it] ?: IshellCore.HourPlays(it, 0, 0) },
            top = mapOf(
                StatsTopKind.Artists to api.topArtists(range, TOP_LIMIT).map { TopRow(it.artist, it.playCount, LibraryTarget.Artist(it.artist)) },
                StatsTopKind.Albums to api.topAlbums(range, TOP_LIMIT).map { TopRow(it.album, it.playCount, LibraryTarget.Album(it.artist, it.album)) },
                StatsTopKind.Tracks to api.topRecordings(range, TOP_LIMIT).map { row ->
                    TopRow(row.title, row.playCount, row.recordingId?.takeIf { row.available }?.let(LibraryTarget::Track))
                },
            ),
            playsPerDay = summary.playCount.toDouble() / clock.daysIn(period, firstDay),
            versus = Versus.of(summary.listeningMs, previous?.listeningMs ?: 0),
            git = playlists().playlistActivity(range),
            skipped = api.mostSkipped(range, SKIPPED_LIMIT).map { SkippedRow(it.title, it.skips, it.recordingId?.let(LibraryTarget::Track)) },
            hasHistory = (allTime ?: summary).let { it.playCount > 0 || it.listeningMs > 0 },
        )
    }

    companion object {
        /** Rows in the `top` pane. */
        const val TOP_LIMIT = 5

        /** Rows in `mais puladas`. */
        const val SKIPPED_LIMIT = 4

        /** Days the heatmap reads: enough for the landscape grid's 52 weeks plus a partial one. */
        const val HEATMAP_DAYS = HeatmapGrid.LANDSCAPE_WEEKS * 7 + 7

        fun systemOffsetMinutes(nowUnixMs: Long): Int =
            ZoneId.systemDefault().rules.getOffset(java.time.Instant.ofEpochMilli(nowUnixMs)).totalSeconds / 60

        /** What entering the mode says: history off first, then empty, then today's numbers. */
        fun entryEcho(snapshot: StatsSnapshot, historyEnabled: Boolean): Echo = when {
            !historyEnabled -> Echo(
                ": histórico desligado · :set history=on",
                "histórico desligado; use set history igual a on para voltar a gravar",
                isWarn = true,
            )
            !snapshot.hasHistory -> Echo(": toque play — o histórico começa aqui", "sem histórico ainda; toque play e o histórico começa aqui")
            else -> Echo(
                StatsFormat.todayEcho(snapshot.today.playCount, snapshot.today.listeningMs, snapshot.streak.current),
                "${snapshot.today.playCount} plays hoje, ${StatsFormat.clockTime(snapshot.today.listeningMs)}, sequência de ${snapshot.streak.current} dias",
            )
        }
    }
}
