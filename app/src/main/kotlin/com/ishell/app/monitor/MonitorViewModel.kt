// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Process
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ishell.app.IshellApplication
import com.ishell.app.jobs.JobRow
import com.ishell.app.stats.StatsClock
import com.ishell.app.stats.StatsController
import com.ishell.coreffi.IshellCore
import com.ishell.player.monitor.NowPlayingTech
import com.ishell.player.monitor.OutputReading
import com.ishell.player.monitor.PlaybackProbe
import com.ishell.player.monitor.TrackTech
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/** The `output` pane's values; [cpuHistory] is [cpuPercent]'s last [CPU_HISTORY] samples, newest last. */
data class OutputState(
    val output: OutputReading = OutputReading(),
    val bufferAheadMs: Long? = null,
    val cpuPercent: Double? = null,
    val cpuHistory: List<Double> = emptyList(),
    val battery: BatteryReading = BatteryReading.Unknown,
)

/** One sample per dot column of the cpu sparkline: the last 12 s. */
const val CPU_HISTORY = 12

/** The playing item's format plus what was read from its file. */
data class TrackState(val tech: TrackTech, val file: AudioFileFacts)

/**
 * Mode `7` and the home's `monitor` pane (docs/design.md §6.7, §6.1). Every
 * flow is cold underneath and shared with no stop timeout: it works only
 * while one of those screens collects it (lifecycle-aware), so leaving them
 * or turning the screen off stops all sampling. None of it runs on the main thread, except the one read of
 * Media3's buffer, which its player only allows there.
 */
class MonitorViewModel(app: Application) : AndroidViewModel(app) {

    private val application = app as IshellApplication

    private val batteryManager = application.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val cpuMeter = CpuMeter(Runtime.getRuntime().availableProcessors())
    private val battery = BatteryEstimator()
    private var fullChargeUah: Double? = null

    val jobs: StateFlow<List<JobRow>> = application.jobs.jobs

    @OptIn(ExperimentalCoroutinesApi::class)
    val track: StateFlow<TrackState?> = NowPlayingTech.tech
        .mapLatest { tech ->
            tech?.let { TrackState(it, it.uri?.let { uri -> AudioFileFacts.read(application, uri, it.sampleMimeType) } ?: AudioFileFacts()) }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    val output: StateFlow<OutputState> = flow {
        val history = ArrayDeque<Double>()
        try {
            while (true) {
                val cpu = cpuMeter.sample(Process.getElapsedCpuTime(), SystemClock.elapsedRealtime())
                if (cpu != null) history.addLast(cpu)
                if (history.size > CPU_HISTORY) history.removeFirst()
                emit(
                    OutputState(
                        output = PlaybackProbe.readOutput(),
                        bufferAheadMs = PlaybackProbe.bufferedAheadMs(),
                        cpuPercent = cpu,
                        cpuHistory = history.toList(),
                        battery = sampleBattery(),
                    ),
                )
                delay(SAMPLE_INTERVAL_MS)
            }
        } finally {
            cpuMeter.reset()
            battery.pause()
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), OutputState())

    /** Today's plays from the local history: read again after each recorded play and when the day turns. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val today: StateFlow<IshellCore.ListeningSummary?> = combine(application.playHistory.changes, localDay()) { _, _ -> }
        .mapLatest {
            val now = System.currentTimeMillis()
            try {
                application.listeningStats().summary(StatsClock(now, StatsController.systemOffsetMinutes(now)).todayRange)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    private fun localDay(): Flow<LocalDate> = flow {
        while (true) {
            emit(LocalDate.now())
            delay(DAY_CHECK_MS)
        }
    }.distinctUntilChanged()

    private fun sampleBattery(): BatteryReading {
        val status = application.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = (status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val level = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 }
        // Integer.MIN_VALUE or 0 where the gauge has no coulomb counter.
        val charge = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.takeIf { it > 0 }
        if (fullChargeUah == null && charge != null && level != null) fullChargeUah = charge * 100.0 / level
        return battery.sample(SystemClock.elapsedRealtime(), BatteryEstimator.levelPercent(charge, fullChargeUah, level), plugged)
    }

    private companion object {
        const val SAMPLE_INTERVAL_MS = 1_000L
        const val DAY_CHECK_MS = 60_000L
    }
}
