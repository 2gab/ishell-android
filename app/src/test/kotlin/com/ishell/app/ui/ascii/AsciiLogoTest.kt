// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.ascii

import com.ishell.app.config.IshellConfig
import com.ishell.app.ui.theme.IshellTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AsciiLogoTest {

    private fun asset(name: String) = AsciiLogo.parse(File("src/main/assets/ascii/$name").readText())

    private fun AsciiLogo.plain() = lines.map { line -> line.joinToString("") { it.text } }

    @Test
    fun `a marker sets the tone of what follows it and takes no column`() {
        val logo = AsciiLogo.parse("  {1}ll {2}c\n{4}'\n")
        assertEquals(
            listOf(
                listOf(AsciiRun("  ", null), AsciiRun("ll ", AsciiTone.Spiral), AsciiRun("c", AsciiTone.Wave1)),
                listOf(AsciiRun("'", AsciiTone.Wave3)),
            ),
            logo.lines,
        )
        assertEquals(6, logo.columns)
    }

    @Test
    fun `the tone does not carry over to the next line`() {
        assertEquals(listOf(AsciiRun("x", null)), AsciiLogo.parse("{3}a\nx").lines[1])
    }

    @Test
    fun `what is not a marker is art`() {
        assertEquals(listOf("{5}{ {a}"), AsciiLogo.parse("{5}{ {a}").plain())
    }

    @Test
    fun `back-to-back and trailing markers leave no empty run`() {
        assertEquals(listOf(AsciiRun("l", AsciiTone.Wave2)), AsciiLogo.parse("{1}{3}l{4}").lines.single())
    }

    @Test
    fun `blank lines stay, windows line ends go, an empty file is no logo`() {
        assertEquals(listOf("a", "", "b"), AsciiLogo.parse("a\r\n\r\nb\r\n").plain())
        assertEquals(AsciiLogo(emptyList()), AsciiLogo.parse(""))
        assertEquals(0, AsciiLogo.parse("").columns)
    }

    @Test
    fun `the shipped drawings parse whole, in the widths the layouts count on`() {
        val sizes = mapOf("ishell-small.txt" to (32 to 15), "ishell-large.txt" to (40 to 19))
        sizes.forEach { (name, size) ->
            val logo = asset(name)
            assertTrue("$name is ${logo.columns} columns", logo.columns <= size.first)
            assertEquals(name, size.second, logo.lines.size)
            assertFalse(name, logo.plain().any { '{' in it || '}' in it })
            assertEquals(name, AsciiTone.entries.toSet(), logo.lines.flatten().mapNotNull { it.tone }.toSet())
            assertTrue(name, logo.lines.flatten().none { it.tone == null && it.text.isNotBlank() })
        }
    }

    @Test
    fun `every theme tints it with its own accents`() {
        IshellConfig.Theme.entries.map(IshellTokens::forTheme).forEach { tokens ->
            assertEquals(tokens.accent, tokens.asciiColor(AsciiTone.Spiral))
            assertEquals(tokens.accent2, tokens.asciiColor(AsciiTone.Wave1))
            assertEquals(tokens.accent2.copy(alpha = 0.8f), tokens.asciiColor(AsciiTone.Wave2))
            assertEquals(tokens.accent2.copy(alpha = 0.6f), tokens.asciiColor(AsciiTone.Wave3))
        }
        val spans = AsciiLogo.parse("{1}l{2}l").colored(IshellTokens.Gruvbox).spanStyles.map { it.item.color }
        assertEquals(listOf(IshellTokens.Gruvbox.accent, IshellTokens.Gruvbox.accent2), spans)
    }
}
