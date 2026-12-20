// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.graphics.Rect
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import com.ishell.app.config.IshellConfig
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The pickers' lists (docs/design.md §5.1): they scroll, open on the current item and filter. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class PickerInstrumentedTest : ScreenTest() {

    private val last = IshellConfig.Theme.entries.last()
    private lateinit var before: IshellConfig

    @Before
    fun startOnTheFirstTheme() {
        before = app.configStore.current
        app.configStore.update { it.copy(theme = IshellConfig.Theme.entries.first()) }
    }

    @After
    fun restore() {
        app.configStore.update { before }
    }

    @Test
    fun theLastThemeCanBeScrolledToAndChosen() {
        typeCommand("theme")
        val first = boundsOfText("● ${IshellConfig.Theme.entries.first().token}")
        repeat(6) {
            if (row("  ${last.token}") == null) shell("input swipe ${first.centerX()} ${first.bottom + first.height()} ${first.centerX()} ${first.top - first.height()} 300")
        }
        tap(boundsOfText("  ${last.token}"))
        await("the last theme") { app.configStore.current.theme == last }
    }

    @Test
    fun itOpensOnTheCurrentThemeAndFilters() {
        app.configStore.update { it.copy(theme = last) }
        typeCommand("theme")
        await("the current theme in view") { row("● ${last.token}") != null }

        tap(boundsOf("filtro de theme"))
        shell("input text nord")
        await("only nord") { row("  nord") != null && row("● ${last.token}") == null }
    }

    @Test
    fun helpFilters() {
        typeCommand("help")
        assertNull(row(":about"))
        tap(boundsOf("filtro da lista"))
        shell("input text licen")
        await(":about") { row(":about") != null }
    }

    /** Where a row is, if any of it is on the screen. */
    private fun row(text: String): Rect? = find { it.text?.toString() == text && it.isVisibleToUser }?.let { node -> Rect().also(node::getBoundsInScreen) }
}
