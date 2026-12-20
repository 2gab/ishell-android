// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lock

import androidx.lifecycle.Lifecycle
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The lock with real touches and keys, on the real screen (docs/design.md §3.2). */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class TouchLockInstrumentedTest : ScreenTest() {

    @After
    fun turnTheOptionOff() = app.configStore.update { it.copy(lockOnScreenOff = false) }.let {}

    @Test
    fun tappingThePadlockLocksAndHoldingItUnlocks() {
        val padlock = boundsOf("travar a tela")
        tap(padlock)
        await("locked") { app.touchLock.locked.value }

        // Too short: still locked.
        hold(padlock, ms = 400)
        assertTrue(app.touchLock.locked.value)

        hold(padlock, ms = 1_400)
        await("unlocked") { !app.touchLock.locked.value }
    }

    @Test
    fun theCommandsLockAndUnlockFromAPhysicalKeyboard() {
        typeCommand("lock")
        await("locked") { app.touchLock.locked.value }
        typeCommand("unlock")
        await("unlocked") { !app.touchLock.locked.value }
    }

    @Test
    fun aLockedScreenTakesNoTouchNorBack() {
        val player = boundsOf("modo 2, player")
        app.touchLock.lock()
        await("the lock overlay") { lockOverlay() != null }

        tap(player)
        hold(player, ms = 1_400)
        shell("input keyevent KEYCODE_BACK")
        instrumentation.waitForIdleSync()
        assertTrue(app.touchLock.locked.value)
        assertEquals(Lifecycle.State.RESUMED, scenario.state)

        app.touchLock.unlock()
        await("the bar again") { node("modo 1, ishell") != null }
        assertTrue(node("modo 1, ishell")!!.isSelected)
        assertNull(lockOverlay())

        // The very same touch works unlocked.
        tap(player)
        await("the player") { node("modo 2, player")?.isSelected == true }
        tap(boundsOf("modo 1, ishell"))
    }

    @Test
    fun theScreenGoingOffLocksOnlyWithTheOption() {
        shell("input keyevent KEYCODE_SLEEP")
        await("the screen off") { scenario.state == Lifecycle.State.CREATED }
        assertFalse(app.touchLock.locked.value)
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        await("the app back") { scenario.state == Lifecycle.State.RESUMED }

        app.configStore.update { it.copy(lockOnScreenOff = true) }
        shell("input keyevent KEYCODE_SLEEP")
        await("locked") { app.touchLock.locked.value }
    }

    private fun lockOverlay() = find { it.contentDescription?.startsWith("tela travada, segure") == true }
}
