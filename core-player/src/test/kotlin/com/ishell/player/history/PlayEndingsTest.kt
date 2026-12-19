// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayEndingsTest {

    private val endings = PlayEndings()

    private fun item(key: String, recording: String = "rec-$key", pick: Long? = null) = TrackedItem(key, recording, pickId = pick)

    @Test
    fun `next, previous and a tap on the queue are skips`() {
        endings.onTransition(item("a"), ItemTransition.QueueChanged)
        assertEquals(PlayEndReason.Skipped, endings.onTransition(item("b"), ItemTransition.Seek))
        assertEquals(PlayEndReason.Skipped, endings.onTransition(item("a"), ItemTransition.Seek))
    }

    @Test
    fun `choosing another track in the library is a skip`() {
        endings.onTransition(item("a", pick = 1), ItemTransition.QueueChanged)
        assertEquals(PlayEndReason.Skipped, endings.onTransition(item("b", pick = 2), ItemTransition.QueueChanged))
    }

    @Test
    fun `going back to a track picked before is a new pick, though its queue entry is the same`() {
        endings.onTransition(item("a", pick = 1), ItemTransition.QueueChanged)
        endings.onTransition(item("b"), ItemTransition.Auto)
        assertEquals(PlayEndReason.Skipped, endings.onTransition(item("a", pick = 2), ItemTransition.QueueChanged))
    }

    @Test
    fun `choosing the track that is already playing is not`() {
        endings.onTransition(item("a", recording = "rec"), ItemTransition.QueueChanged)
        assertEquals(PlayEndReason.Stopped, endings.onTransition(item("a2", recording = "rec", pick = 1), ItemTransition.QueueChanged))
    }

    @Test
    fun `the track removed, another playlist or an emptied queue stop it`() {
        endings.onTransition(item("a", pick = 1), ItemTransition.QueueChanged)
        assertEquals(PlayEndReason.Stopped, endings.onTransition(item("b"), ItemTransition.QueueChanged))
        assertEquals(PlayEndReason.Stopped, endings.onTransition(null, ItemTransition.QueueChanged))
    }

    @Test
    fun `falling back on an entry picked earlier is not a new pick`() {
        endings.onTransition(item("a", pick = 1), ItemTransition.QueueChanged)
        endings.onTransition(item("b"), ItemTransition.Auto)
        // "b" is removed and the player lands on "a" again.
        assertEquals(PlayEndReason.Stopped, endings.onTransition(item("a", pick = 1), ItemTransition.QueueChanged))
    }

    @Test
    fun `a track that ends on its own is completed, each loop too`() {
        endings.onTransition(item("a"), ItemTransition.QueueChanged)
        assertEquals(PlayEndReason.Completed, endings.onTransition(item("a"), ItemTransition.Repeat))
        assertEquals(PlayEndReason.Completed, endings.onTransition(item("b"), ItemTransition.Auto))
    }

    @Test
    fun `a queue rebuilt around the same entry ends nothing`() {
        endings.onTransition(item("a"), ItemTransition.QueueChanged)
        assertNull(endings.onTransition(item("a"), ItemTransition.QueueChanged))
    }

    @Test
    fun `the last track played to its end is completed, stopping it is stopped, a failure is an error`() {
        assertEquals(PlayEndReason.Completed, endings.onQueueEnded())
        assertEquals(PlayEndReason.Stopped, endings.onPlayerStopped(failed = false))
        assertEquals(PlayEndReason.Error, endings.onPlayerStopped(failed = true))
    }
}
