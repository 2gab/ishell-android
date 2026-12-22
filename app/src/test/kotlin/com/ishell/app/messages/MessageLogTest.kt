// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.messages

import com.ishell.app.messages.UnreadableFile.Source
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageLogTest {

    private val log = MessageLog()
    private val state get() = log.messages.value

    @Test
    fun `each file counts once until the list is opened, and stays listed after`() {
        log.report(UnreadableFile("a.mp3", Source.Scan))
        log.report(UnreadableFile("a.mp3", Source.Scan))
        log.report(UnreadableFile("b.mp3", Source.Playback))
        assertEquals(2, state.unseen)

        log.markSeen()
        assertEquals(0, state.unseen)
        assertEquals(listOf("a.mp3", "b.mp3"), state.files.map { it.name })
    }

    @Test
    fun `choosing another picture forgets only the unreadable one`() {
        log.report(UnreadableFile("wallpaper", Source.Wallpaper))
        log.report(UnreadableFile("wallpaper-player", Source.Wallpaper))
        log.report(UnreadableFile("b.mp3", Source.Playback))
        log.scanStarted()
        assertEquals(3, state.files.size)
        log.wallpaperReplaced("wallpaper")
        assertEquals(listOf("wallpaper-player", "b.mp3"), state.files.map { it.name })
    }

    @Test
    fun `a new scan forgets the last one's failures, not the player's`() {
        log.report(UnreadableFile("a.mp3", Source.Scan))
        log.report(UnreadableFile("b.mp3", Source.Playback))
        log.scanStarted()
        assertEquals(listOf("b.mp3"), state.files.map { it.name })
        assertEquals(1, state.unseen)
    }
}
