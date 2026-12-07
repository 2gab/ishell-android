// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.coreffi

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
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
}
