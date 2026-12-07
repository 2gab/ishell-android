// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeActions : PlayerActions {
    var played = false
    var paused = false
    var toggled = false
    var nextCount = 0
    var previousCount = 0

    override fun play() { played = true }
    override fun pause() { paused = true }
    override fun togglePlayPause() { toggled = true }
    override fun next() { nextCount++ }
    override fun previous() { previousCount++ }
}

class CommandRouterTest {

    private lateinit var actions: FakeActions
    private var currentMode = 1
    private val existingModes = setOf(1, 2)
    private lateinit var router: CommandRouter

    @Before
    fun setUp() {
        actions = FakeActions()
        currentMode = 1
        router = CommandRouter(
            actions = actions,
            switchMode = { number ->
                if (number in existingModes) { currentMode = number; true } else false
            },
            onQuit = { currentMode = 1 },
        )
    }

    @Test
    fun `switching to an existing mode updates mode and echoes it`() {
        val echo = router.dispatch(":2")
        assertEquals(2, currentMode)
        assertEquals(": 2", echo.commandText)
        assertFalse(echo.isError)
        assertTrue(echo.announcement.contains("player"))
    }

    @Test
    fun `switching to a non-existent mode echoes a vim-style E492 error`() {
        val echo = router.dispatch(":3")
        assertEquals(1, currentMode) // unchanged
        assertEquals("E492: Not an editor command: 3", echo.commandText)
        assertTrue(echo.isError)
    }

    @Test
    fun `unknown command text echoes E492 with the raw text`() {
        val echo = router.dispatch(":frobnicate")
        assertEquals("E492: Not an editor command: frobnicate", echo.commandText)
        assertTrue(echo.isError)
    }

    @Test
    fun `playback commands run the matching action and echo a human announcement`() {
        assertEquals("próxima faixa", router.dispatch(":next").announcement)
        assertEquals(1, actions.nextCount)

        assertEquals("faixa anterior", router.dispatch(":prev").announcement)
        assertEquals(1, actions.previousCount)

        assertEquals("alternar reprodução", router.dispatch(":toggle").announcement)
        assertTrue(actions.toggled)
    }

    @Test
    fun `q always returns to mode 1`() {
        router.dispatch(":2")
        assertEquals(2, currentMode)
        val echo = router.dispatch(":q")
        assertEquals(1, currentMode)
        assertEquals(": q", echo.commandText)
    }

    @Test
    fun `gesture convenience methods echo the same command a typed input would`() {
        val typed = router.dispatch(":next")
        val gesture = router.next()
        assertEquals(typed.commandText, gesture.commandText)
        assertEquals(typed.announcement, gesture.announcement)
        assertEquals(2, actions.nextCount)
    }
}
