// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemMetersTest {

    @Test
    fun `cpu is normalized by the number of cores`() {
        val meter = CpuMeter(cores = 8)
        assertNull(meter.sample(cpuMs = 1_000, wallMs = 10_000))
        // 250 ms of CPU in 1 s is 25% of one core, 3.1% of eight.
        assertEquals(3.125, meter.sample(cpuMs = 1_250, wallMs = 11_000)!!, 1e-9)
        assertEquals(100.0, meter.sample(cpuMs = 9_250, wallMs = 12_000)!!, 1e-9)
        meter.reset()
        assertNull(meter.sample(cpuMs = 9_300, wallMs = 60_000))
    }

    private val minute = 60_000L

    @Test
    fun `battery says nothing before 5 minutes, then the hourly drain`() {
        val battery = BatteryEstimator()
        assertEquals(BatteryReading.Unknown, battery.sample(0, 80.0, plugged = false))
        assertEquals(BatteryReading.Unknown, battery.sample(5 * minute - 1, 79.8, plugged = false))
        val drain = battery.sample(6 * minute, 79.8, plugged = false) as BatteryReading.Drain
        assertEquals(2.0, drain.percentPerHour, 1e-6)
    }

    @Test
    fun `charging shows at once and starts the estimate over`() {
        val battery = BatteryEstimator()
        battery.sample(0, 80.0, plugged = false)
        battery.sample(6 * minute, 79.0, plugged = false)
        assertEquals(BatteryReading.Charging, battery.sample(7 * minute, 79.0, plugged = true))
        assertEquals(BatteryReading.Unknown, battery.sample(8 * minute, 79.5, plugged = false))
        assertEquals(BatteryReading.Unknown, battery.sample(12 * minute, 79.4, plugged = false))
        assertEquals(1.2, (battery.sample(13 * minute, 79.4, plugged = false) as BatteryReading.Drain).percentPerHour, 1e-6)
    }

    @Test
    fun `time away from the mode counts neither as samples nor as drain`() {
        val battery = BatteryEstimator()
        battery.sample(0, 80.0, plugged = false)
        battery.sample(3 * minute, 79.9, plugged = false)
        battery.pause()
        assertEquals(BatteryReading.Unknown, battery.sample(60 * minute, 60.0, plugged = false))
        assertEquals(2.0, (battery.sample(63 * minute, 59.9, plugged = false) as BatteryReading.Drain).percentPerHour, 1e-6)
    }

    @Test
    fun `a gauge that never moves or doesn't exist stays unknown`() {
        val battery = BatteryEstimator()
        battery.sample(0, 80.0, plugged = false)
        assertEquals(BatteryReading.Unknown, battery.sample(10 * minute, 80.0, plugged = false))
        assertEquals(BatteryReading.Unknown, BatteryEstimator().sample(0, null, plugged = false))
    }

    @Test
    fun `the level comes from the charge counter when there is one`() {
        assertEquals(49.5, BatteryEstimator.levelPercent(chargeUah = 1_980_000, fullUah = 4_000_000.0, level = 50)!!, 1e-9)
        assertEquals(50.0, BatteryEstimator.levelPercent(chargeUah = null, fullUah = null, level = 50)!!, 1e-9)
        assertNull(BatteryEstimator.levelPercent(null, null, null))
    }
}
