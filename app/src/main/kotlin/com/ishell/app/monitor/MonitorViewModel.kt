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
import com.ishell.player.monitor.NowPlayingTech
import com.ishell.player.monitor.OutputReading
import com.ishell.player.monitor.PlaybackProbe
import com.ishell.player.monitor.TrackTech
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/** The `output` pane's values. */
data class OutputState(
    val output: OutputReading = OutputReading(),
    val bufferPercent: Int? = null,
    val cpuPercent: Double? = null,
    val battery: BatteryReading = BatteryReading.Unknown,
)

/** The playing item's format plus what was read from its file. */
data class TrackState(val tech: TrackTech, val file: AudioFileFacts)

/**
 * Mode `7` (docs/design.md §6.7). Both flows are cold underneath and shared
 * with no stop timeout: they work only while the screen collects them
 * (lifecycle-aware), so leaving the mode or turning the screen off stops all
 * sampling. None of it runs on the main thread, except the one read of
 * Media3's buffer, which its player only allows there.
 */
class MonitorViewModel(application: Application) : AndroidViewModel(application) {

    private val batteryManager = application.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val cpuMeter = CpuMeter(Runtime.getRuntime().availableProcessors())
    private val battery = BatteryEstimator()
    private var fullChargeUah: Double? = null

    val jobs: StateFlow<List<JobRow>> = (application as IshellApplication).jobs.jobs

    @OptIn(ExperimentalCoroutinesApi::class)
    val track: StateFlow<TrackState?> = NowPlayingTech.tech
        .mapLatest { tech ->
            tech?.let { TrackState(it, it.uri?.let { uri -> AudioFileFacts.read(application, uri, it.sampleMimeType) } ?: AudioFileFacts()) }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    val output: StateFlow<OutputState> = flow {
        try {
            while (true) {
                emit(
                    OutputState(
                        output = PlaybackProbe.readOutput(),
                        bufferPercent = PlaybackProbe.bufferedPercent(),
                        cpuPercent = cpuMeter.sample(Process.getElapsedCpuTime(), SystemClock.elapsedRealtime()),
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

    private fun sampleBattery(): BatteryReading {
        val status = getApplication<Application>().registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = (status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val level = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 }
        // Integer.MIN_VALUE or 0 where the gauge has no coulomb counter.
        val charge = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.takeIf { it > 0 }
        if (fullChargeUah == null && charge != null && level != null) fullChargeUah = charge * 100.0 / level
        return battery.sample(SystemClock.elapsedRealtime(), BatteryEstimator.levelPercent(charge, fullChargeUah, level), plugged)
    }

    private companion object {
        const val SAMPLE_INTERVAL_MS = 1_000L
    }
}
