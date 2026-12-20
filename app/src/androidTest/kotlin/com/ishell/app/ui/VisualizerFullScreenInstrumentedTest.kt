// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import org.junit.Test
import org.junit.runner.RunWith

/** `:viz full` (docs/design.md §5): opens over any mode, and closes back to it. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class VisualizerFullScreenInstrumentedTest : ScreenTest() {

    @Test
    fun opensFromEveryModeAndBackReturnsToIt() {
        listOf("1" to "modo 1, ishell", "2" to "modo 2, player", "4" to "modo 4, library", "8" to "modo 8, stats").forEach { (number, tab) ->
            typeCommand(number)
            await(tab) { node(tab)?.isSelected == true }
            openFullScreen()
            shell("input keyevent KEYCODE_BACK")
            await("$tab without the visualizer") { node(CLOSE) == null && node(tab)?.isSelected == true }
        }
    }

    @Test
    fun goingToAModeClosesIt() {
        typeCommand("2")
        await("the player") { node("modo 2, player")?.isSelected == true }
        openFullScreen()
        typeCommand("4")
        await("the library alone") { node(CLOSE) == null && node("modo 4, library")?.isSelected == true }
    }

    /** `input text` takes a space as `%s`. */
    private fun openFullScreen() {
        typeCommand("viz%sfull")
        await("the full-screen visualizer") { node(CLOSE) != null }
    }

    private companion object {
        const val CLOSE = "fechar visualizador em tela cheia"
    }
}
