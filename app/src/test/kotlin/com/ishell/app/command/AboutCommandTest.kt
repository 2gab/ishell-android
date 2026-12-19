// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.app.modes.ModeRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutCommandTest {

    private class QuietActions : PlayerActions {
        override fun play() {}
        override fun pause() {}
        override fun togglePlayPause() {}
        override fun next() {}
        override fun previous() {}
        override fun seekTo(ms: Long) {}
        override fun setVolumePercent(percent: Int): Int = percent
        override fun isPlaying(): Boolean = false
        override fun cycleRepeat(): RepeatMode = RepeatMode.Off
        override fun toggleShuffle(): Boolean = false
    }

    private var mode = 1
    private var aboutOpenedIn: Int? = null
    private val written = mutableListOf<String?>()
    private val router = CommandRouter(
        actions = QuietActions(),
        switchMode = { number -> ModeRegistry.exists(number).also { if (it) mode = number } },
        onQuit = { mode = 1 },
        onWrite = { written += it },
        onAbout = { aboutOpenedIn = mode },
    )

    private fun parse(text: String): Command = (CommandParser.parse(text) as ParseResult.Ok).command

    @Test
    fun `about parses alone, an argument is a vim error`() {
        assertEquals(Command.About, parse(":about"))
        assertEquals(Command.About, parse("about  "))
        assertEquals(Command.BadArgument("E474: Invalid argument", "about me"), parse(":about me"))
    }

    @Test
    fun `about opens mode C, then asks for the section`() {
        val echo = router.dispatch(":about")
        assertEquals(ModeRegistry.CONFIG, mode)
        assertEquals(ModeRegistry.CONFIG, aboutOpenedIn)
        assertEquals(": about", echo.commandText)
        assertEquals("modo config, sobre o ishell", echo.announcement)
    }

    @Test
    fun `tapping the logo is the same command`() {
        assertEquals(router.dispatch("about"), router.about())
    }

    @Test
    fun `c alone and a bad about do not ask for the section`() {
        router.dispatch(":c")
        assertEquals(null, aboutOpenedIn)
        mode = 1
        assertTrue(router.dispatch(":about me").isError)
        assertEquals(1, mode)
        assertEquals(null, aboutOpenedIn)
    }

    @Test
    fun `commit, as the home spells it, is w`() {
        assertEquals(Command.Write(null), parse(":commit"))
        assertEquals(Command.Write("noite calma"), parse(":commit noite calma"))
        assertEquals(": w noite calma", router.dispatch(":commit noite calma").commandText)
        assertEquals(listOf<String?>("noite calma"), written)
    }
}
