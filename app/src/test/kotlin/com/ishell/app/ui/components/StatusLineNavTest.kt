// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import com.ishell.app.command.CommandRouter
import com.ishell.app.command.PlayerActions
import com.ishell.app.command.RepeatMode
import com.ishell.app.modes.ModeRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

private class NoopActions : PlayerActions {
    override fun play() {}
    override fun pause() {}
    override fun togglePlayPause() {}
    override fun next() {}
    override fun previous() {}
    override fun isPlaying(): Boolean = false
    override fun seekTo(ms: Long) {}
    override fun setVolumePercent(percent: Int): Int = percent
    override fun cycleRepeat(): RepeatMode = RepeatMode.Off
    override fun toggleShuffle(): Boolean = false
}

class StatusLineNavTest {

    private val modes = listOf(1, 2, 3, 4)

    @Test
    fun `next walks the implemented modes in order and wraps from last to first`() {
        assertEquals(2, StatusLineNav.nextMode(1, modes))
        assertEquals(3, StatusLineNav.nextMode(2, modes))
        assertEquals(4, StatusLineNav.nextMode(3, modes))
        assertEquals(1, StatusLineNav.nextMode(4, modes))
    }

    @Test
    fun `previous walks backwards and wraps from first to last`() {
        assertEquals(4, StatusLineNav.previousMode(1, modes))
        assertEquals(1, StatusLineNav.previousMode(2, modes))
        assertEquals(3, StatusLineNav.previousMode(4, modes))
    }

    @Test
    fun `defaults cycle only through the modes the registry implements`() {
        val implemented = ModeRegistry.implemented.map { it.number }
        var mode = implemented.first()
        val visited = mutableListOf<Int>()
        repeat(implemented.size) {
            mode = StatusLineNav.nextMode(mode)
            visited += mode
        }
        assertEquals(implemented.drop(1) + implemented.first(), visited)
        assertEquals(implemented.last(), StatusLineNav.previousMode(implemented.first()))
    }

    @Test
    fun `a gap in the numbering is skipped, never navigated into`() {
        val sparse = listOf(1, 2, 4)
        assertEquals(4, StatusLineNav.nextMode(2, sparse))
        assertEquals(2, StatusLineNav.previousMode(4, sparse))
    }

    @Test
    fun `swipe left goes to next, swipe right to previous`() {
        assertEquals(3, StatusLineNav.swipeTarget(current = 2, dx = -200f, velocityX = 0f, density = 1f, modes = modes))
        assertEquals(1, StatusLineNav.swipeTarget(current = 2, dx = 200f, velocityX = 0f, density = 1f, modes = modes))
        assertEquals(1, StatusLineNav.swipeTarget(current = 4, dx = -200f, velocityX = 0f, density = 1f, modes = modes))
        assertEquals(4, StatusLineNav.swipeTarget(current = 1, dx = 200f, velocityX = 0f, density = 1f, modes = modes))
    }

    @Test
    fun `short slow drags are taps, not swipes`() {
        assertNull(StatusLineNav.swipeTarget(current = 2, dx = -20f, velocityX = -100f, density = 1f, modes = modes))
        // Past the fling distance but too slow, and below the plain swipe distance.
        assertNull(StatusLineNav.swipeTarget(current = 2, dx = -40f, velocityX = -300f, density = 1f, modes = modes))
        // Even a very fast twitch under the fling distance doesn't count.
        assertNull(StatusLineNav.swipeTarget(current = 2, dx = -10f, velocityX = -5000f, density = 1f, modes = modes))
    }

    @Test
    fun `a quick flick past the fling distance counts`() {
        assertEquals(3, StatusLineNav.swipeTarget(current = 2, dx = -30f, velocityX = -1200f, density = 1f, modes = modes))
    }

    @Test
    fun `thresholds scale with screen density`() {
        // 56dp at density 2.75 is 154px: 100px is not enough there, though it would be at 1x.
        assertNull(StatusLineNav.swipeTarget(current = 2, dx = -100f, velocityX = 0f, density = 2.75f, modes = modes))
        assertEquals(3, StatusLineNav.swipeTarget(current = 2, dx = -160f, velocityX = 0f, density = 2.75f, modes = modes))
    }

    // Layout at 1x, like the real line: "1 ISHELL" pill 0..80, then 20-wide numbers 6 apart.
    private val targets = listOf(
        StatusLineNav.Target(1, 0f, 80f),
        StatusLineNav.Target(2, 86f, 106f),
        StatusLineNav.Target(3, 112f, 132f),
        StatusLineNav.Target(4, 138f, 158f),
    )

    @Test
    fun `tap inside a pill selects it`() {
        assertEquals(1, StatusLineNav.modeAt(40f, targets, 44f))
        assertEquals(3, StatusLineNav.modeAt(122f, targets, 44f))
    }

    @Test
    fun `a narrow pill's target is widened to the minimum width`() {
        // 4's visible pill ends at 158; its 44-wide target (centered at 148) reaches 170.
        assertEquals(4, StatusLineNav.modeAt(169f, targets, 44f))
        assertNull(StatusLineNav.modeAt(171f, targets, 44f))
    }

    @Test
    fun `overlapping widened targets resolve to the nearest number`() {
        // In the 6px gap between 2 (center 96) and 3 (center 122), each half goes to its neighbour.
        assertEquals(2, StatusLineNav.modeAt(108f, targets, 44f))
        assertEquals(3, StatusLineNav.modeAt(110f, targets, 44f))
    }

    @Test
    fun `tapping far from every number selects nothing`() {
        assertNull(StatusLineNav.modeAt(300f, targets, 44f))
    }

    @Test
    fun `navigation echoes the same colon command as typing it`() {
        var switched: Int? = null
        val router = CommandRouter(
            actions = NoopActions(),
            switchMode = { number -> ModeRegistry.exists(number).also { if (it) switched = number } },
            onQuit = {},
        )
        val target = StatusLineNav.swipeTarget(current = 1, dx = -200f, velocityX = 0f, density = 1f)!!
        val echo = router.switchToMode(target)
        assertEquals(2, switched)
        assertEquals(": 2", echo.commandText)
        assertEquals("modo player", echo.announcement)
        assertFalse(echo.isError)
        assertEquals(router.dispatch(":2"), echo)
    }

    @Test
    fun `mode C is on the status line after the last mode but outside the swipe cycle`() {
        assertEquals(listOf("1", "2", "3", "4", "6", "7", "8", "c"), ModeRegistry.statusLine.map { it.token })
        assertEquals(4, StatusLineNav.nextMode(3))
        assertEquals("swipe from 8 wraps to 1, never into C", 1, StatusLineNav.nextMode(8))
        assertEquals(8, StatusLineNav.previousMode(1))
    }

    @Test
    fun `swiping from mode C goes back into the implemented cycle at its ends`() {
        assertEquals(1, StatusLineNav.swipeTarget(ModeRegistry.CONFIG, dx = -200f, velocityX = 0f, density = 1f))
        assertEquals(8, StatusLineNav.swipeTarget(ModeRegistry.CONFIG, dx = 200f, velocityX = 0f, density = 1f))
    }

    @Test
    fun `tapping the c echoes the colon c command`() {
        var switched: Int? = null
        val router = CommandRouter(
            actions = NoopActions(),
            switchMode = { number -> ModeRegistry.exists(number).also { if (it) switched = number } },
            onQuit = {},
        )
        val targets = listOf(StatusLineNav.Target(4, 90f, 100f), StatusLineNav.Target(ModeRegistry.CONFIG, 110f, 120f))
        val tapped = StatusLineNav.modeAt(116f, targets, 44f)!!
        val echo = router.switchToMode(tapped)
        assertEquals(ModeRegistry.CONFIG, switched)
        assertEquals(": c", echo.commandText)
        assertEquals(router.dispatch(":c"), echo)
    }

    @Test
    fun `lyrics (6) is in the swipe cycle, between library and monitor`() {
        val implemented = ModeRegistry.implemented.map { it.number }
        assertEquals(listOf(1, 2, 3, 4, 6, 7, 8), implemented)
        assertEquals(6, StatusLineNav.nextMode(4))
        assertEquals(7, StatusLineNav.nextMode(6))
        assertEquals(6, StatusLineNav.previousMode(7))
    }

    @Test
    fun `monitor (7) is in the swipe cycle, between lyrics and stats`() {
        assertEquals(7, StatusLineNav.swipeTarget(6, dx = -200f, velocityX = 0f, density = 1f))
        assertEquals(8, StatusLineNav.swipeTarget(7, dx = -200f, velocityX = 0f, density = 1f))
        assertEquals(7, StatusLineNav.swipeTarget(8, dx = 200f, velocityX = 0f, density = 1f))
        assertEquals("modo monitor", CommandRouter(NoopActions(), ModeRegistry::exists, {}).switchToMode(7).announcement)
    }

    @Test
    fun `stats (8) sits between 7 and c, and swiping from it wraps to home`() {
        assertEquals(listOf("1", "2", "3", "4", "6", "7", "8", "c"), ModeRegistry.statusLine.map { it.token })
        assertEquals(1, StatusLineNav.nextMode(8))
        assertEquals("modo stats", CommandRouter(NoopActions(), ModeRegistry::exists, {}).switchToMode(8).announcement)
    }
}
