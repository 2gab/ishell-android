// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.app.modes.ModeRegistry
import com.ishell.app.stats.StatsPeriod
import com.ishell.app.stats.StatsTopKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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

class StatsCommandTest {

    private fun parse(text: String): Command = (CommandParser.parse(text) as ParseResult.Ok).command

    @Test
    fun `bare stats and its arguments parse`() {
        assertEquals(Command.Stats(), parse(":stats"))
        assertEquals(Command.Stats(period = StatsPeriod.Week), parse(":stats week"))
        assertEquals(Command.Stats(period = StatsPeriod.Month), parse("stats month"))
        assertEquals(Command.Stats(period = StatsPeriod.Year), parse(":stats year"))
        assertEquals(Command.Stats(period = StatsPeriod.All), parse(":stats   all "))
        assertEquals(Command.Stats(topKind = StatsTopKind.Artists), parse(":stats top artists"))
        assertEquals(Command.Stats(topKind = StatsTopKind.Albums), parse(":stats top albums"))
        assertEquals(Command.Stats(topKind = StatsTopKind.Tracks), parse(":stats top  tracks"))
        assertEquals(Command.SwitchMode(8), parse(":8"))
    }

    @Test
    fun `bad arguments are vim errors, not unknown commands`() {
        assertEquals(Command.BadArgument("E474: Invalid argument", "stats fortnight"), parse(":stats fortnight"))
        assertEquals(Command.BadArgument("E474: Invalid argument", "stats 2026"), parse(":stats 2026"))
        assertEquals(Command.BadArgument("E474: Invalid argument", "stats week month"), parse(":stats week month"))
        assertEquals(Command.BadArgument("E474: Invalid argument", "stats top genres"), parse(":stats top genres"))
        assertEquals(Command.BadArgument("E474: Invalid argument", "stats top albums now"), parse(":stats top albums now"))
        assertEquals(Command.BadArgument("E471: Argument required", "stats top"), parse(":stats top"))
        assertEquals(ParseResult.Unknown("statz"), CommandParser.parse(":statz"))
    }

    private class Harness {
        var mode = 1
        var applied: Pair<StatsPeriod?, StatsTopKind?>? = null
        val router = CommandRouter(
            actions = QuietActions(),
            switchMode = { number -> ModeRegistry.exists(number).also { if (it) mode = number } },
            onQuit = { mode = 1 },
            onStats = { period, kind -> applied = period to kind },
        )
    }

    @Test
    fun `stats opens mode 8 and echoes the command`() {
        val harness = Harness()
        val echo = harness.router.dispatch(":stats")
        assertEquals(8, harness.mode)
        assertEquals(": stats", echo.commandText)
        assertEquals("modo stats", echo.announcement)
        assertEquals(null to null, harness.applied)
        assertFalse(echo.isError)
    }

    @Test
    fun `a period or top argument is applied before the switch`() {
        val harness = Harness()
        assertEquals(": stats month", harness.router.dispatch(":stats month").commandText)
        assertEquals(StatsPeriod.Month to null, harness.applied)
        assertEquals(8, harness.mode)

        assertEquals(": stats top albums", harness.router.statsTop(StatsTopKind.Albums).commandText)
        assertEquals(null to StatsTopKind.Albums, harness.applied)

        // The buttons' taps echo exactly what typing the command would.
        assertEquals(harness.router.dispatch(":stats year"), harness.router.statsPeriod(StatsPeriod.Year))
    }

    @Test
    fun `a bad argument errors without switching or applying anything`() {
        val harness = Harness()
        val echo = harness.router.dispatch(":stats fortnight")
        assertTrue(echo.isError)
        assertEquals("E474: Invalid argument: stats fortnight", echo.commandText)
        assertEquals(1, harness.mode)
        assertNull(harness.applied)
        assertEquals("E471: Argument required: stats top", harness.router.dispatch(":stats top").commandText)
    }

    @Test
    fun `the router still reports E492 when mode 8 is missing`() {
        val router = CommandRouter(QuietActions(), switchMode = { false }, onQuit = {})
        val echo = router.dispatch(":stats")
        assertTrue(echo.isError)
        assertEquals("E492: Not an editor command: stats", echo.commandText)
    }
}
