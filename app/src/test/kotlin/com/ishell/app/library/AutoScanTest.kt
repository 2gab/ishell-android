// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoScanTest {

    @Test
    fun `opening the app scans at once`() = runTest {
        var scans = 0
        AutoScan(backgroundScope) { scans++ }.appOpened()
        runCurrent()
        assertEquals(1, scans)
    }

    @Test
    fun `a burst of changes is one scan, once it settles`() = runTest {
        var scans = 0
        val auto = AutoScan(backgroundScope, settle = 2.seconds) { scans++ }
        repeat(30) {
            auto.mediaChanged()
            advanceTimeBy(50)
        }
        assertEquals(0, scans)
        advanceTimeBy(10_000)
        assertEquals(1, scans)
    }

    @Test
    fun `what arrives during a scan gets another one, never at the same time`() = runTest {
        var running = 0
        var most = 0
        var scans = 0
        val auto = AutoScan(backgroundScope, settle = 2.seconds) {
            most = maxOf(most, ++running)
            delay(5_000)
            running--
            scans++
        }
        auto.appOpened()
        runCurrent()
        repeat(3) { auto.mediaChanged() }
        advanceTimeBy(60_000)
        assertEquals(2, scans)
        assertEquals(1, most)
    }

    @Test
    fun `the signature ignores the order and notices any change`() {
        val a = ListedFile("content://t/1", 10, 100)
        val b = ListedFile("content://t/2", 20, null)
        assertEquals(signatureOf(listOf(a, b)), signatureOf(listOf(b, a)))
        val others = listOf(listOf(a), listOf(a, b.copy(size = 21)), listOf(a, b.copy(mtime = 1)), listOf(a, b.copy(uri = "content://t/3")), emptyList())
        others.forEach { assertNotEquals(signatureOf(listOf(a, b)), signatureOf(it)) }
    }

    @Test
    fun `a document is named by the end of its id`() {
        assertEquals("vinis", nameInDocumentId("1A2B-3C4D:Music/vinis"))
        assertEquals("Music", nameInDocumentId("primary:Music"))
        assertEquals("1A2B-3C4D:", nameInDocumentId("1A2B-3C4D:"))
        assertEquals("cais.flac", nameInDocumentId("primary:Music/vinis/cais.flac"))
    }
}
