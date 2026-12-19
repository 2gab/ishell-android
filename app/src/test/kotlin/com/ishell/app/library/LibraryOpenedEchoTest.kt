// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryOpenedEchoTest {
    private fun echoAt(level: LibraryLevel) = LibraryUiState(level = level).openedEcho.commandText

    @Test
    fun `opening from stats echoes the path the library shows`() {
        assertEquals(": ~/music/Vela Norte", echoAt(LibraryLevel.Albums("Vela Norte")))
        assertEquals(": ~/music/Vela Norte/Maré Baixa", echoAt(LibraryLevel.Tracks("Vela Norte", "Maré Baixa")))
        assertEquals(": ~/music/Vela Norte/unknown album", echoAt(LibraryLevel.Tracks("Vela Norte", null)))
    }
}
