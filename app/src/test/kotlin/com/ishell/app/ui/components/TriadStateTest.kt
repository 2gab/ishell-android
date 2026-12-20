// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.runtime.saveable.SaverScope
import com.ishell.app.command.CommandRouter
import com.ishell.app.command.Echo
import com.ishell.app.command.PlayerActions
import com.ishell.app.command.RepeatMode
import com.ishell.app.ui.theme.IshellTokens
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeActions : PlayerActions {
    private var playing = false
    private var repeatMode = RepeatMode.Off
    override fun play() { playing = true }
    override fun pause() { playing = false }
    override fun togglePlayPause() { playing = !playing }
    override fun next() {}
    override fun previous() {}
    override fun isPlaying(): Boolean = playing
    override fun seekTo(ms: Long) {}
    override fun setVolumePercent(percent: Int): Int = percent
    override fun cycleRepeat(): RepeatMode { repeatMode = repeatMode.next(); return repeatMode }
    override fun toggleShuffle(): Boolean = false
}

class TriadStateTest {

    private val router = CommandRouter(
        actions = FakeActions(),
        switchMode = { it == 1 },
        onQuit = {},
    )

    @Test
    fun `empty colon closes the input line without an E492 error, like vim`() {
        val state = TriadState()
        val restingEcho = state.echo

        state.beginEditing()
        assertEquals(true, state.isEditing)

        state.inputText = ""
        state.submit(router)

        assertFalse(state.isEditing)
        // The resting eco is untouched -- no E492, no change at all (docs/design.md §3 review item #3).
        assertEquals(restingEcho, state.echo)
    }

    @Test
    fun `blank-only input also closes without an error`() {
        val state = TriadState()
        val restingEcho = state.echo

        state.beginEditing()
        state.inputText = "   "
        state.submit(router)

        assertFalse(state.isEditing)
        assertEquals(restingEcho, state.echo)
    }

    @Test
    fun `non-empty input dispatches through the router as usual`() {
        val state = TriadState()
        state.beginEditing()
        state.inputText = "1"
        state.submit(router)

        assertFalse(state.isEditing)
        assertEquals(": 1", state.echo.commandText)
    }

    @Test
    fun `an eco from a tap or picker closes an open line, so it is not hidden behind a bare colon`() {
        val state = TriadState()
        state.beginEditing()

        // e.g. the theme picker confirmed while the `:` line was open
        state.applyEcho(router.dispatch("1"))

        assertFalse(state.isEditing)
        assertEquals(": 1", state.echo.commandText)
    }

    @Test
    fun `a background eco keeps the line the user is typing in open`() {
        val state = TriadState()
        state.beginEditing()
        state.inputText = "set th"

        state.postEcho(router.dispatch("1"))

        assertEquals(true, state.isEditing)
        assertEquals("set th", state.inputText)
        assertEquals(": 1", state.echo.commandText)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a followed echo keeps up until another one takes its place`() = runTest(UnconfinedTestDispatcher()) {
        val state = TriadState()
        val jobs = MutableStateFlow(Echo(": jobs · 1 run · 1 done", "a"))
        val following = launch { state.followEcho(jobs) }
        assertEquals(": jobs · 1 run · 1 done", state.echo.commandText)

        jobs.value = Echo(": jobs · 0 run · 2 done", "b")
        assertEquals(": jobs · 0 run · 2 done", state.echo.commandText)

        state.postEcho(Echo(": kill 3", "c"))
        jobs.value = Echo(": jobs · 0 run · 3 done", "d")
        assertEquals(": kill 3", state.echo.commandText)
        assertTrue(following.isCompleted)
    }

    @Test
    fun `the echo on screen survives a rotation, what was being typed does not`() {
        val state = TriadState()
        state.applyEcho(router.nextBySwipe())
        state.beginEditing()
        state.inputText = "set th"

        val saved = with(TriadState.Saver) { SaverScope { true }.save(state) }
        val restored = TriadState.Saver.restore(saved!!)!!

        assertEquals(state.echo, restored.echo)
        assertFalse(restored.isEditing)
        assertEquals("", restored.inputText)
    }

    @Test
    fun `a swipe on the cover shows the gesture after the command, as on the board`() {
        val tokens = IshellTokens.Ishell
        val next = echoText(router.nextBySwipe(), tokens)
        assertEquals(": next ← swipe na capa", next.text)
        val command = next.spanStyles.single()
        assertEquals("next", next.text.substring(command.start, command.end))
        assertEquals(tokens.ok, command.item.color)
        assertEquals(": prev → swipe na capa", echoText(router.previousBySwipe(), tokens).text)
        // The buttons and the typed command show the command alone.
        assertEquals(": next", echoText(router.next(), tokens).text)
        assertEquals("próxima faixa", router.nextBySwipe().announcement)
    }

    @Test
    fun `typed keys open the line with a colon and keep what comes before the field has focus`() {
        val state = TriadState()
        state.type('x')
        assertFalse(state.isEditing)
        ":unlock".forEach(state::type)
        assertTrue(state.isEditing)
        assertEquals("unlock", state.inputText)
    }

    @Test
    fun `the line can open with the start of a command`() {
        val state = TriadState()
        state.beginEditing("branch ")
        assertTrue(state.isEditing)
        "mare".forEach(state::type)
        assertEquals("branch mare", state.inputText)
        state.beginEditing()
        assertEquals("", state.inputText)
    }
}
