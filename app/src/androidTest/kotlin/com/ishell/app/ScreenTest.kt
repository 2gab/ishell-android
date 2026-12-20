// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before

/** The app open on its home, driven from outside with real touches and keys (`input`) and read through accessibility. */
@UnstableApi
abstract class ScreenTest {

    protected val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.uiAutomation
    protected val app = instrumentation.targetContext.applicationContext as IshellApplication
    protected lateinit var scenario: ActivityScenario<MainActivity>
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
        app.touchLock.unlock()
        scenarioActivity = null
        scenario.close()
    }

    protected fun node(description: String) = find { it.contentDescription?.toString() == description }

    protected fun find(matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        fun search(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (matches(node)) return node
            return (0 until node.childCount).firstNotNullOfOrNull { search(node.getChild(it)) }
        }
        // Compose batches its accessibility events, so the connection's cached nodes may still say what was there before.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) automation.clearCache()
        return search(automation.rootInActiveWindow)
    }

    protected fun boundsOf(description: String): Rect {
        await(description) { node(description) != null }
        return Rect().also { node(description)!!.getBoundsInScreen(it) }
    }

    /** The first place [text] is written alone, a row's name for instance. */
    protected fun boundsOfText(text: String): Rect {
        await(text) { find { it.text?.toString() == text } != null }
        return Rect().also { find { node -> node.text?.toString() == text }!!.getBoundsInScreen(it) }
    }

    /** `:` on the keyboard opens the line; nobody types the rest within the same frame. */
    protected fun typeCommand(command: String) {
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

    protected fun tap(at: Rect) = shell("input tap ${at.centerX()} ${at.centerY()}")

    protected fun hold(at: Rect, ms: Int) =
        shell("input swipe ${at.centerX()} ${at.centerY()} ${at.centerX()} ${at.centerY()} $ms")

    /** Runs to the end: `input` only returns once its events were delivered. */
    protected fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    protected fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("timed out waiting for $what")
            Thread.sleep(50)
        }
    }
}
