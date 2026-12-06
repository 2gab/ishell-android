// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PcmRingBufferTest {

    @Test
    fun `reading before enough samples were written returns null`() {
        val ring = PcmRingBuffer(capacity = 8)
        ring.write(floatArrayOf(1f, 2f, 3f))

        assertNull(ring.readLatest(4))
    }

    @Test
    fun `order is preserved without wrap-around`() {
        val ring = PcmRingBuffer(capacity = 8)
        ring.write(floatArrayOf(1f, 2f, 3f, 4f, 5f))

        assertArrayEquals(floatArrayOf(3f, 4f, 5f), ring.readLatest(3), 0f)
    }

    @Test
    fun `wrap-around keeps only the most recent, correctly ordered samples`() {
        val ring = PcmRingBuffer(capacity = 4)
        ring.write(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f))

        assertArrayEquals(floatArrayOf(3f, 4f, 5f, 6f), ring.readLatest(4), 0f)
    }

    @Test
    fun `writes split across multiple calls still wrap correctly`() {
        val ring = PcmRingBuffer(capacity = 4)
        ring.write(floatArrayOf(1f, 2f))
        ring.write(floatArrayOf(3f, 4f))
        ring.write(floatArrayOf(5f, 6f))

        assertArrayEquals(floatArrayOf(3f, 4f, 5f, 6f), ring.readLatest(4), 0f)
    }

    @Test
    fun `reading fewer samples than written returns only the most recent ones`() {
        val ring = PcmRingBuffer(capacity = 8)
        ring.write(floatArrayOf(10f, 20f, 30f, 40f))

        assertArrayEquals(floatArrayOf(30f, 40f), ring.readLatest(2), 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `requesting more samples than capacity is rejected`() {
        PcmRingBuffer(capacity = 4).readLatest(5)
    }
}
