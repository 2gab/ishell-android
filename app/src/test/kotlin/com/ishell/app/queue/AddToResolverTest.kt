// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import com.ishell.coreffi.IshellCore
import org.junit.Assert.assertEquals
import org.junit.Test

class AddToResolverTest {

    private val playlists = listOf(
        IshellCore.PlaylistRow(id = "p1", name = "road-trip", trackCount = 3, headShort = "abc123", updatedAtUnixMs = 0),
        IshellCore.PlaylistRow(id = "p2", name = "focus", trackCount = 10, headShort = "def456", updatedAtUnixMs = 0),
    )

    @Test
    fun `queue literal resolves to ToQueue regardless of what is checked out`() {
        assertEquals(AddToResolution.ToQueue, AddToResolver.resolve("queue", playlists, checkedOutId = "p1"))
        assertEquals(AddToResolution.ToQueue, AddToResolver.resolve("queue", playlists, checkedOutId = null))
    }

    @Test
    fun `the checked-out playlist's own name also resolves to ToQueue`() {
        assertEquals(AddToResolution.ToQueue, AddToResolver.resolve("road-trip", playlists, checkedOutId = "p1"))
    }

    @Test
    fun `a known playlist that isn't checked out resolves to ToPlaylist with its id and name`() {
        assertEquals(
            AddToResolution.ToPlaylist("p2", "focus"),
            AddToResolver.resolve("focus", playlists, checkedOutId = "p1"),
        )
    }

    @Test
    fun `an unrecognized target resolves to Unknown`() {
        assertEquals(AddToResolution.Unknown, AddToResolver.resolve("nonexistent", playlists, checkedOutId = "p1"))
    }
}
