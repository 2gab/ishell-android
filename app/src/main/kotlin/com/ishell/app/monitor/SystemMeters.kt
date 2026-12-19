// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

/**
 * CPU use of this process between two readings, as a share of the whole
 * machine (all cores busy = 100%). Pure: the caller brings the clocks
 * (`Process.getElapsedCpuTime`, `SystemClock.elapsedRealtime`).
 */
class CpuMeter(private val cores: Int) {
    private var lastCpuMs = -1L
    private var lastWallMs = 0L

    /** `null` for the first reading, which has nothing to compare to. */
    fun sample(cpuMs: Long, wallMs: Long): Double? {
        val previousCpu = lastCpuMs
        val elapsed = wallMs - lastWallMs
        lastCpuMs = cpuMs
        lastWallMs = wallMs
        if (previousCpu < 0 || elapsed <= 0) return null
        return ((cpuMs - previousCpu) * 100.0 / elapsed / cores.coerceAtLeast(1)).coerceIn(0.0, 100.0)
    }

    /** Sampling stopped: the next reading starts over instead of averaging the gap. */
    fun reset() {
        lastCpuMs = -1L
    }
}

sealed interface BatteryReading {
    /** Less than 5 min of samples, or a device whose gauge says nothing. */
    data object Unknown : BatteryReading
    data object Charging : BatteryReading

    /** Battery drained by the *whole device*, in points of its capacity per hour. */
    data class Drain(val percentPerHour: Double) : BatteryReading
}

/**
 * Estimates `%/h` from the fuel gauge's remaining charge. Only time actually
 * sampled counts: leaving mode 7 ([pause]) closes the current stretch and
 * coming back adds a new one, so [MIN_SAMPLED_MS] can be reached over
 * several visits. Plugging in starts over.
 */
class BatteryEstimator {
    private var sampledMs = 0L
    private var drained = 0.0

    private var startMs = -1L
    private var startLevel = 0.0
    private var lastMs = 0L
    private var lastLevel = 0.0

    /** [levelPercent] is the remaining charge in % of capacity, as finely as the gauge reports it; `null` if it doesn't. */
    fun sample(nowMs: Long, levelPercent: Double?, plugged: Boolean): BatteryReading {
        if (plugged) {
            startMs = -1L
            sampledMs = 0L
            drained = 0.0
            return BatteryReading.Charging
        }
        if (levelPercent == null) return BatteryReading.Unknown
        if (startMs < 0) {
            startMs = nowMs
            startLevel = levelPercent
        }
        lastMs = nowMs
        lastLevel = levelPercent
        val totalMs = sampledMs + (lastMs - startMs)
        val totalDrained = drained + (startLevel - lastLevel)
        // A gauge that didn't move in 5 min with the screen on isn't reporting, it's not a zero drain.
        if (totalMs < MIN_SAMPLED_MS || totalDrained <= 0.0) return BatteryReading.Unknown
        return BatteryReading.Drain(totalDrained * MS_PER_HOUR / totalMs)
    }

    fun pause() {
        if (startMs < 0) return
        sampledMs += lastMs - startMs
        drained += startLevel - lastLevel
        startMs = -1L
    }

    companion object {
        const val MIN_SAMPLED_MS = 5 * 60_000L
        private const val MS_PER_HOUR = 3_600_000.0

        /**
         * Remaining charge in fractional percent: the charge counter (µAh)
         * against the full charge it implies at the first reading, or the
         * plain integer level where there's no counter.
         */
        fun levelPercent(chargeUah: Int?, fullUah: Double?, level: Int?): Double? = when {
            chargeUah != null && fullUah != null && fullUah > 0 -> chargeUah * 100.0 / fullUah
            else -> level?.toDouble()
        }
    }
}
