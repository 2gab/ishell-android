// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Mp3BitrateModeTest {

    /** An MPEG-1 Layer III frame start with [marker] at [at]. */
    private fun frame(marker: String, at: Int = 36, mono: Boolean = false): ByteArray = ByteArray(200).also { bytes ->
        bytes[0] = 0xFF.toByte()
        bytes[1] = 0xFB.toByte()
        bytes[2] = 0x90.toByte()
        bytes[3] = if (mono) 0xC0.toByte() else 0
        marker.forEachIndexed { i, c -> bytes[at + i] = c.code.toByte() }
    }

    private fun id3(bodySize: Int): ByteArray =
        byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0, 0, 0, (bodySize shr 7).toByte(), (bodySize and 0x7F).toByte()) +
            ByteArray(bodySize) { 0x55 }

    private fun mode(bytes: ByteArray) = Mp3BitrateMode.read(bytes.inputStream())

    @Test
    fun `Info is cbr, Xing and VBRI are vbr`() {
        assertEquals(BitrateMode.Constant, mode(frame("Info")))
        assertEquals(BitrateMode.Variable, mode(frame("Xing")))
        assertEquals(BitrateMode.Variable, mode(frame("VBRI")))
        assertEquals(BitrateMode.Constant, mode(frame("Info", at = 21, mono = true)))
    }

    @Test
    fun `the ID3 tag before the audio is skipped`() {
        assertEquals(BitrateMode.Constant, mode(id3(1_000) + frame("Info")))
    }

    @Test
    fun `no header, no claim`() {
        assertNull(mode(frame("")))
        assertNull(mode(ByteArray(0)))
        assertNull(mode(ByteArray(300)))
        assertNull(mode(id3(500)))
    }
}
