// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** What the echo line says across a rotation, which recreates the screen (docs/design.md §3). */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class EchoInstrumentedTest : ScreenTest() {

    @Test
    fun playWithNothingSelectedIsNoErrorNotEvenAfterARotation() {
        typeCommand("play")
        await("the play echo") { node("reproduzindo") != null }
        recreate()
        assertNotNull(node("reproduzindo"))
        assertNull(node(NOTHING_SELECTED))
    }

    @Test
    fun anOldErrorDoesNotComeBackOverANewerEcho() {
        typeCommand("rm")
        await("the error") { node(NOTHING_SELECTED) != null }
        typeCommand("pause")
        await("the pause echo") { node("pausado") != null }
        recreate()
        assertNotNull(node("pausado"))
        assertNull(node(NOTHING_SELECTED))
    }

    /** What a rotation does, without depending on the device's own orientation. */
    private fun recreate() {
        scenario.recreate()
        await("the home again") { node("modo 1, ishell")?.isSelected == true }
        // Whatever a flow replays to the new screen has been drawn by now.
        instrumentation.waitForIdleSync()
        Thread.sleep(500)
    }

    private companion object {
        const val NOTHING_SELECTED = "nenhum item selecionado na fila"
    }
}
