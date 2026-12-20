// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import org.junit.Assert.assertEquals
import org.junit.Test

class AboutInfoTest {
    private val info = AboutInfo(version = "1.2.3", core = "abc1234", androidRelease = "16", theme = "ishell", tracks = 82, plays = 40)

    @Test
    fun `rows come in the board's order`() {
        assertEquals(
            listOf("version", "core", "os", "theme", "font", "library", "plays", "license"),
            info.rows.map { it.first },
        )
        assertEquals(
            listOf("1.2.3", "abc1234", "Android 16", "ishell", "JetBrains Mono", "82 tracks", "40", "GPL-3.0+"),
            info.rows.map { it.second },
        )
    }

    @Test
    fun `counts not known yet are a dash, and one track is singular`() {
        val rows = info.copy(tracks = 1, plays = null).rows.toMap()
        assertEquals("1 track", rows["library"])
        assertEquals("—", rows["plays"])
    }
}
