// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ishell.app.IshellApplication
import com.ishell.app.command.Echo
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

private const val KEY_PERIOD = "stats_period"
private const val KEY_TOP = "stats_top"

/**
 * Mode `8` (docs/design.md §6.8): holds one [StatsController] and delegates
 * to it. The chosen period and top kind live in [SavedStateHandle] — kept for
 * the session (rotation, process death), never written to `config.toml`.
 */
class StatsViewModel(application: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(application) {

    private val app = application as IshellApplication

    private val controller = StatsController(
        stats = { app.listeningStats() },
        playlists = { app.playlistStats() },
        historyChanges = app.playHistory.changes,
        historyEnabled = { app.configStore.current.history },
        scope = viewModelScope,
        initialPeriod = savedStateHandle.get<String>(KEY_PERIOD)?.let(StatsPeriod::fromToken) ?: StatsPeriod.Year,
        initialTopKind = savedStateHandle.get<String>(KEY_TOP)?.let(StatsTopKind::fromToken) ?: StatsTopKind.Artists,
        onSelectionChanged = { period, kind ->
            savedStateHandle[KEY_PERIOD] = period.token
            savedStateHandle[KEY_TOP] = kind.token
        },
    )

    val state: StateFlow<StatsUiState> = controller.state
    val echoes: SharedFlow<Echo> = controller.echoes

    fun enter() = controller.enter()
    fun leave() = controller.leave()
    fun playlistsChanged() = controller.playlistsChanged()
    fun skipEntryEcho() = controller.skipEntryEcho()
    fun setPeriod(period: StatsPeriod) = controller.setPeriod(period)
    fun setTopKind(kind: StatsTopKind) = controller.setTopKind(kind)
}
