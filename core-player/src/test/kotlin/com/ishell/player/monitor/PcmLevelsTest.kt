// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.monitor

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class PcmLevelsTest {
    private val rate = 8_000
    private val blocks = mutableListOf<LevelBlock>()
    private val meter = LevelBlocks { blocks += it }

    private fun pcm16(frames: Int, channels: Int, sample: (frame: Int, channel: Int) -> Float): ByteBuffer {
        val buffer = ByteBuffer.allocate(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frames) for (c in 0 until channels) buffer.putShort((sample(f, c) * 32767).toInt().toShort())
        buffer.flip()
        return buffer
    }

    @Test
    fun `rms in dB of known signals`() {
        assertEquals(0f, StereoLevels.toDb(1.0), 0f)
        assertEquals(-6.02f, StereoLevels.toDb(0.25), 0.01f) // amplitude 0.5
        assertEquals(-20f, StereoLevels.toDb(0.01), 0.001f) // amplitude 0.1
        assertEquals(StereoLevels.FLOOR_DB, StereoLevels.toDb(0.0), 0f)
        // A full-scale sine is −3 dB.
        meter.add(pcm16(rate, 1) { f, _ -> sin(2 * PI * 100 * f / rate).toFloat() }, C.ENCODING_PCM_16BIT, 1, rate)
        val levels = StereoLevels.of(blocks)!!
        assertEquals(-3.01f, levels.rmsDb, 0.02f)
        assertEquals(levels.leftDb, levels.rightDb, 0f)
    }

    @Test
    fun `left and right are measured apart and rms is both`() {
        meter.add(pcm16(rate / 10, 2) { _, c -> if (c == 0) 0.5f else 0f }, C.ENCODING_PCM_16BIT, 2, rate)
        val levels = StereoLevels.of(blocks)!!
        assertEquals(-6.02f, levels.leftDb, 0.01f)
        assertEquals(StereoLevels.FLOOR_DB, levels.rightDb, 0f)
        assertEquals(-9.03f, levels.rmsDb, 0.01f)
        assertEquals(0.5f, blocks.single().peak, 0.001f)
    }

    @Test
    fun `blocks are 100 ms whatever the buffer sizes, and float works too`() {
        repeat(7) { meter.add(pcm16(250, 2) { _, _ -> 0.1f }, C.ENCODING_PCM_16BIT, 2, rate) }
        assertEquals(2, blocks.size) // 1750 frames = 2 × 800 and a rest
        meter.reset()
        val floats = ByteBuffer.allocate(800 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(800) { floats.putFloat(-0.25f) }
        floats.flip()
        meter.add(floats, C.ENCODING_PCM_FLOAT, 1, rate)
        assertEquals(3, blocks.size)
        assertEquals(0.25f, blocks.last().peak, 0f)
        // An encoding we don't read yields nothing rather than noise.
        meter.add(pcm16(rate, 1) { _, _ -> 0.5f }, C.ENCODING_PCM_24BIT, 1, rate)
        assertEquals(3, blocks.size)
    }

    @Test
    fun `no audio, no levels`() = assertNull(StereoLevels.of(emptyList()))

    @Test
    fun `bars go from −60 to 0 dB`() {
        assertEquals(0f, StereoLevels.fraction(-60f), 0f)
        assertEquals(0.5f, StereoLevels.fraction(-30f), 0.001f)
        assertEquals(1f, StereoLevels.fraction(0f), 0f)
    }

    @Test
    fun `peak is the highest sample of either side`() {
        meter.add(pcm16(rate / 10, 2) { f, c -> if (f == 10 && c == 1) -0.7f else 0.1f }, C.ENCODING_PCM_16BIT, 2, rate)
        val levels = StereoLevels.of(blocks)!!
        assertEquals(-3.1f, levels.peakDb, 0.01f)
        assertTrue(levels.rmsDb < -15f)
    }

    @Test
    fun `the waveform keeps every 100 ms peak of the last 30 s and counts them all`() {
        val window = WaveformWindow()
        assertEquals(Waveform(), window.snapshot())
        window.add(0.1f)
        window.add(0.9f)
        assertEquals(Waveform(listOf(0.1f, 0.9f), 2), window.snapshot())
        repeat(400) { window.add(it / 400f) }
        val full = window.snapshot()
        assertEquals(300, full.peaks.size)
        assertEquals(402L, full.endBlock)
        assertEquals(100 / 400f, full.peaks.first(), 0f)
        assertEquals(399 / 400f, full.peaks.last(), 0f)
        window.clear()
        assertEquals(Waveform(), window.snapshot())
    }
}
