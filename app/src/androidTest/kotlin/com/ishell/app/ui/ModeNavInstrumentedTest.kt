// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The modeline as navigation (docs/design.md §3.1): every way in and out of it. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class ModeNavInstrumentedTest : ScreenTest() {

    private val isOpen get() = node(CLOSE) != null

    private fun openNav(chip: String = "modo home") {
        tap(boundsOf(chip))
        await("the navigation") { isOpen }
    }

    private fun awaitClosed() = await("the navigation to close") { !isOpen }

    private fun awaitMode(description: String) = await(description) { node(description)?.isSelected == true }

    @Test
    fun aTapOnAModeGoesThereAndTheModelineIsBack() {
        openNav()
        tap(boundsOf("ir para stats"))
        awaitMode("modo 8, stats")
        awaitClosed()
        openNav("modo stats")
        tap(boundsOf("ir para config"))
        awaitMode("modo c, config")
        awaitClosed()
    }

    @Test
    fun theCrossTheCurrentModeAndBackCloseIt() {
        openNav()
        tap(boundsOf(CLOSE))
        awaitClosed()
        openNav()
        tap(boundsOf("ir para ishell"))
        awaitClosed()
        openNav()
        shell("input keyevent KEYCODE_BACK")
        awaitClosed()
        assertTrue(node("modo 1, ishell")!!.isSelected)
    }

    @Test
    fun oneTapOutsideClosesItAndDoesWhatItWasFor() {
        openNav()
        tap(boundsOf("modo 4, library"))
        awaitMode("modo 4, library")
        awaitClosed()
    }

    @Test
    fun itClosesByItself() {
        openNav()
        awaitClosed()
    }

    private companion object {
        const val CLOSE = "fechar a navegação"
    }
}
