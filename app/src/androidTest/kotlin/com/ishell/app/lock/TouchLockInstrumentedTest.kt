// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lock

import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.Lifecycle
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ishell.app.IshellApplication
import com.ishell.app.MainActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The lock with real touches and keys, on the real screen (docs/design.md §3.2). */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class TouchLockInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.uiAutomation
    private val app = instrumentation.targetContext.applicationContext as IshellApplication
    private lateinit var scenario: ActivityScenario<MainActivity>
    private var scenarioActivity: MainActivity? = null

    @Before
    fun open() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        app.touchLock.unlock()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { scenarioActivity = it }
        await("the home") { node("modo 1, ishell")?.isSelected == true }
    }

    @After
    fun close() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        app.configStore.update { it.copy(lockOnScreenOff = false) }
        app.touchLock.unlock()
        scenarioActivity = null
        scenario.close()
    }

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

    private fun node(description: String) = find { it.contentDescription?.toString() == description }

    private fun find(matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        fun search(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (matches(node)) return node
            return (0 until node.childCount).firstNotNullOfOrNull { search(node.getChild(it)) }
        }
        // Compose batches its accessibility events, so the connection's cached nodes may still say what was there before.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) automation.clearCache()
        return search(automation.rootInActiveWindow)
    }

    private fun boundsOf(description: String): Rect {
        await(description) { node(description) != null }
        return Rect().also { node(description)!!.getBoundsInScreen(it) }
    }

    /** `:` on the keyboard opens the line; nobody types the rest within the same frame. */
    private fun typeCommand(command: String) {
        shell("input text :")
        await("the command line") { focusedField() }
        shell("input text $command")
        shell("input keyevent KEYCODE_ENTER")
    }

    private fun focusedField(): Boolean {
        var active = false
        instrumentation.runOnMainSync {
            val view = scenarioActivity?.window?.decorView
            active = view?.findFocus()?.onCheckIsTextEditor() == true
        }
        return active
    }

    private fun tap(at: Rect) = shell("input tap ${at.centerX()} ${at.centerY()}")

    private fun hold(at: Rect, ms: Int) =
        shell("input swipe ${at.centerX()} ${at.centerY()} ${at.centerX()} ${at.centerY()} $ms")

    /** Runs to the end: `input` only returns once its events were delivered. */
    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("timed out waiting for $what")
            Thread.sleep(50)
        }
    }
}
