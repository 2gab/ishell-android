// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerPreviewTest {

    private val themes = listOf("ishell", "tokyonight", "gruvbox", "catppuccin")

    /** What the app would draw: the preview if any, else the saved value. */
    private var shown: String? = null
    private val previews = mutableListOf<String?>()
    private val commits = mutableListOf<String>()
    private var saved = "ishell"

    private fun picker() = PickerPreview(
        current = saved,
        onPreview = { previews += it; shown = it },
        onCommit = { commits += it; saved = it },
    )

    private val visible get() = shown ?: saved

    @Test
    fun `moving the highlight previews without saving`() {
        val picker = picker()
        picker.move(themes, +1)
        assertEquals("tokyonight", picker.highlighted)
        assertEquals("tokyonight", visible)
        picker.move(themes, +1)
        assertEquals("gruvbox", visible)
        assertTrue(commits.isEmpty())
        assertEquals("ishell", saved)
    }

    @Test
    fun `esc undoes the preview and saves nothing`() {
        val picker = picker()
        picker.move(themes, +1)
        picker.move(themes, +1)
        picker.cancel()
        assertNull(shown)
        assertEquals("ishell", visible)
        assertTrue(commits.isEmpty())
        // A late key event after closing changes nothing.
        picker.move(themes, +1)
        assertEquals("ishell", visible)
    }

    @Test
    fun `confirm saves the highlighted value and keeps showing it`() {
        val picker = picker()
        picker.move(themes, -1)
        picker.confirm()
        assertEquals(listOf("catppuccin"), commits)
        assertEquals("catppuccin", visible)
        picker.cancel() // e.g. the picker's dispose after confirming
        assertEquals("catppuccin", visible)
    }

    @Test
    fun `tapping a row confirms that row directly`() {
        val picker = picker()
        picker.move(themes, +1)
        picker.confirm("gruvbox")
        assertEquals(listOf("gruvbox"), commits)
        assertEquals("gruvbox", visible)
    }

    @Test
    fun `back on the current value clears the preview`() {
        val picker = picker()
        picker.move(themes, +1)
        picker.move(themes, -1)
        assertNull(shown)
        picker.confirm()
        assertEquals(listOf("ishell"), commits)
        assertNull(shown)
    }

    @Test
    fun `filtering out the highlight moves it to the first match`() {
        val picker = picker()
        picker.onFilterChanged(themes.filter { "gr" in it })
        assertEquals("gruvbox", picker.highlighted)
        assertEquals("gruvbox", visible)
        picker.onFilterChanged(emptyList())
        assertEquals("gruvbox", picker.highlighted)
        assertEquals(listOf<String?>("gruvbox"), previews)
    }
}
