// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.coreffi

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IshellCoreInstrumentedTest {

    @Test
    fun coreVersionIsNotEmpty() {
        assertTrue(IshellCore.version().isNotEmpty())
    }

    @Test
    fun pingDeliversPongWithSameNonceOnCallingThread() {
        val nonce = 42L
        var received: IshellCore.Event? = null

        IshellCore.ping(nonce) { event -> received = event }

        val pong = received as? IshellCore.Event.Pong
        assertEquals(nonce, pong?.nonce)
    }

    @Test
    fun pingWorksFromNonMainThread() {
        val nonce = 7L
        val latch = CountDownLatch(1)
        var received: IshellCore.Event? = null
        var failure: Throwable? = null

        Thread {
            try {
                IshellCore.ping(nonce) { event -> received = event }
            } catch (t: Throwable) {
                failure = t
            } finally {
                latch.countDown()
            }
        }.start()

        assertTrue("background thread did not finish in time", latch.await(5, TimeUnit.SECONDS))
        failure?.let { throw it }

        val pong = received as? IshellCore.Event.Pong
        assertEquals(nonce, pong?.nonce)
    }

    /** `mp3-bare`, from the vectors of the core's ADR 0002. */
    @Test
    fun audioHashIsTheCoresAndLeavesTheDescriptorOpen() {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "hash-test")
        try {
            file.writeBytes(byteArrayOf(0xff.toByte(), 0xfb.toByte(), 0x90.toByte(), 0) + ByteArray(0x20) { (0x10 + it).toByte() })
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                repeat(2) {
                    assertEquals("a1:02b2c1465ac4b3b6244a974152019b2c238a0e2bf4ce560c52862a688e104fad", IshellCore.audioHash(descriptor.fd))
                }
            }
            file.writeText("isto não é áudio")
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                assertThrows(IshellCore.AudioHashError.Unsupported::class.java) { IshellCore.audioHash(descriptor.fd) }
            }
            assertThrows(IshellCore.AudioHashError.Io::class.java) { IshellCore.audioHash(-1) }
        } finally {
            file.delete()
        }
    }
}
