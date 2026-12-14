// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualizerGateTest {

    private class FakeCapture : VisualizerCapture {
        var starts = 0
        var stops = 0
        val running get() = starts > stops
        override fun start() { starts++ }
        override fun stop() { stops++ }
    }

    @Test
    fun `runs only while playing and observed`() {
        val capture = FakeCapture()
        val gate = VisualizerGate(capture)
        gate.update(playing = true)
        assertFalse(capture.running)
        gate.update(subscribers = 1)
        assertTrue(capture.running)
        gate.update(subscribers = 0)
        assertFalse(capture.running)
        assertEquals(1, capture.starts)
        assertEquals(1, capture.stops)
    }

    @Test
    fun `viz off releases a running capture and keeps it released`() {
        val capture = FakeCapture()
        val gate = VisualizerGate(capture)
        gate.update(playing = true, subscribers = 2)
        assertTrue(capture.running)

        gate.update(enabled = false)
        assertFalse(capture.running)
        assertFalse(gate.isRunning)
        assertEquals(1, capture.stops)

        // A pane still subscribing (or a new one) and playback toggling never restart it while off.
        gate.update(subscribers = 3)
        gate.update(playing = false)
        gate.update(playing = true)
        assertEquals(1, capture.starts)
        assertFalse(capture.running)

        gate.update(enabled = true)
        assertTrue(capture.running)
        assertEquals(2, capture.starts)
    }

    @Test
    fun `no redundant start or stop calls`() {
        val capture = FakeCapture()
        val gate = VisualizerGate(capture)
        gate.update(enabled = false)
        gate.update(enabled = false)
        assertEquals(0, capture.stops)
        gate.update(enabled = true, playing = true, subscribers = 1)
        gate.update(subscribers = 2)
        assertEquals(1, capture.starts)
    }

    @Test
    fun `clearing the ring buffer drops the buffered window`() {
        val ring = PcmRingBuffer(capacity = 8)
        ring.write(FloatArray(8) { 1f })
        ring.clear()
        assertNull(ring.readLatest(4))
    }
}
