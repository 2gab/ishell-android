// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.monitor

import androidx.media3.common.C
import com.ishell.player.VisualizerDisplay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MonitorMeterTest {
    private val rate = 8_000

    /** [blocks] × 100 ms of a constant 0.5 (−6 dB). */
    private fun pcm(blocks: Int = 1): ByteBuffer {
        val buffer = ByteBuffer.allocate(rate / 10 * blocks * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(rate / 10 * blocks) { buffer.putShort(16_384) }
        buffer.flip()
        return buffer
    }

    @Test
    fun `it measures only while watched, even with viz off, and empties the bars on pause`() = runBlocking {
        val scope = CoroutineScope(Job() + Dispatchers.Default)
        val meter = MonitorMeter(scope)
        VisualizerDisplay.setEnabled(false)
        try {
            meter.setPlaying(true)
            assertFalse(MonitorMeterDisplay.isCapturing)
            meter.onPcm(pcm(), C.ENCODING_PCM_16BIT, 1, rate) // Nobody looking: dropped.

            val watcher = scope.launch { MonitorMeterDisplay.frame.collect {} }
            withTimeout(5_000) { while (!MonitorMeterDisplay.isCapturing) delay(5) }
            val feeder = scope.launch {
                while (true) {
                    meter.onPcm(pcm(), C.ENCODING_PCM_16BIT, 1, rate)
                    delay(50)
                }
            }
            val frame = withTimeout(5_000) { MonitorMeterDisplay.frame.first { it.levels != null } }
            assertEquals(-6.02f, frame.levels!!.rmsDb, 0.01f)
            assertEquals(0.5f, frame.waveform.peaks.last(), 0.001f)

            meter.setPlaying(false)
            val paused = withTimeout(5_000) { MonitorMeterDisplay.frame.first { it.levels == null } }
            assertTrue("the waveform stays where it stopped", paused.waveform.peaks.isNotEmpty())

            feeder.cancelAndJoin()
            watcher.cancelAndJoin()
            assertFalse(MonitorMeterDisplay.isCapturing)
        } finally {
            VisualizerDisplay.setEnabled(true)
            meter.shutdown()
            scope.cancel()
        }
        assertNull(MonitorMeterDisplay.frame.value.levels)
    }
}
