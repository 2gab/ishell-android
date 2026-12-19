// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.app.jobs.KillResult
import com.ishell.app.modes.ModeRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitorCommandTest {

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
    private val killed = mutableListOf<Int>()
    private val router = CommandRouter(
        actions = QuietActions(),
        switchMode = { number -> ModeRegistry.exists(number).also { if (it) mode = number } },
        onQuit = { mode = 1 },
        onKill = { job ->
            when (job) {
                3 -> KillResult.Killed.also { killed += job }
                4 -> KillResult.NotKillable
                else -> KillResult.Unknown
            }
        },
    )

    private fun parse(text: String): Command = (CommandParser.parse(text) as ParseResult.Ok).command

    @Test
    fun `monitor and kill parse, bad arguments are vim errors`() {
        assertEquals(Command.Monitor, parse(":monitor"))
        assertEquals(Command.SwitchMode(7), parse(":7"))
        assertEquals(Command.Kill(12), parse(":kill 12"))
        assertEquals(Command.Kill(12), parse("kill   12 "))
        assertEquals(Command.BadArgument("E471: Argument required", "kill"), parse(":kill"))
        assertEquals(Command.BadArgument("E474: Invalid argument", "kill scan"), parse(":kill scan"))
        assertEquals(Command.BadArgument("E474: Invalid argument", "kill -1"), parse(":kill -1"))
        assertEquals(Command.BadArgument("E474: Invalid argument", "kill 1 2"), parse(":kill 1 2"))
        assertEquals(Command.BadArgument("E474: Invalid argument", "monitor jobs"), parse(":monitor jobs"))
    }

    @Test
    fun `monitor opens mode 7`() {
        val echo = router.dispatch(":monitor")
        assertEquals(7, mode)
        assertEquals(": monitor", echo.commandText)
        assertEquals("modo monitor", echo.announcement)
    }

    @Test
    fun `kill stops what can be stopped, from any mode`() {
        val echo = router.dispatch(":kill 3")
        assertEquals(listOf(3), killed)
        assertEquals(": kill 3", echo.commandText)
        assertFalse(echo.isError || echo.isWarn)
        assertEquals(1, mode)
        // Holding a row is the same command.
        assertEquals(echo, router.kill(3))
    }

    @Test
    fun `kill says so when the job can't be stopped or doesn't exist`() {
        val denied = router.dispatch(":kill 4")
        assertEquals(": job 4 não pode ser parado", denied.commandText)
        assertTrue(denied.isWarn)
        val unknown = router.dispatch(":kill 99")
        assertEquals("E474: Invalid argument: kill 99", unknown.commandText)
        assertTrue(unknown.isError)
        assertTrue(killed.isEmpty())
    }
}
