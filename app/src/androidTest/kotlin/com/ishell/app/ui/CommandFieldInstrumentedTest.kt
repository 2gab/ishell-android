// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The `:` field as the on-screen keyboard sees it: what is typed is what arrives (docs/design.md §3). */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class CommandFieldInstrumentedTest : ScreenTest() {

    @Test
    fun theKeyboardIsToldNotToCapitalizeCorrectNorSuggest() {
        openLine()
        lateinit var info: EditorInfo
        connect { it, _ -> info = it }
        val type = info.inputType
        assertEquals(InputType.TYPE_CLASS_TEXT, type and InputType.TYPE_MASK_CLASS)
        // Not a password nor ASCII-only: both make it hard to write `maré-baixa`.
        assertEquals(InputType.TYPE_TEXT_VARIATION_NORMAL, type and InputType.TYPE_MASK_VARIATION)
        assertEquals(0, info.imeOptions and EditorInfo.IME_FLAG_FORCE_ASCII)

        assertEquals(0, type and CAPITALIZE)
        assertEquals(0, info.initialCapsMode)
        assertEquals(0, type and (InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE))
        assertNotEquals(0, type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
    }

    @Test
    fun coArrivesAsCoAndAccentsSurvive() {
        openLine()
        type("co")
        await("co") { typed() == "co" }
        type(" maré-baixa")
        await("the accent") { typed() == "co maré-baixa" }
    }

    private fun openLine() {
        shell("input text :")
        await("the command line") { typed() != null }
    }

    /** One letter at a time, uppercased whenever the field asks for it, as a keyboard does. */
    private fun type(text: String) = text.forEach { letter ->
        // A connection only lasts until the next one, and the device's own keyboard opens
        // one when it pleases: connect and type without leaving the main thread.
        connect { info, connection ->
            val caps = connection.getCursorCapsMode(info.inputType and CAPITALIZE) != 0
            connection.commitText(if (caps) letter.uppercase() else letter.toString(), 1)
        }
        instrumentation.waitForIdleSync()
    }

    private fun connect(use: (EditorInfo, InputConnection) -> Unit) = await("an input connection") {
        var connected = false
        scenario.onActivity { activity ->
            val info = EditorInfo()
            activity.window.decorView.findFocus()?.onCreateInputConnection(info)?.let {
                use(info, it)
                connected = true
            }
        }
        connected
    }

    private fun typed(): String? = find { it.isEditable }?.let { it.text?.toString().orEmpty() }

    private companion object {
        const val CAPITALIZE = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
    }
}
