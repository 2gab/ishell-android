// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TomlTest {

    @Test
    fun `parses sections, the three value types and comments`() {
        val doc = TomlParser.parse(
            """
            # top comment
            schema_version = 1

            [look]
            density = "compact"   # trailing comment
            font = 14
            title = "a # not a comment"

            [playlist]
            autosave = false
            """.trimIndent(),
        )
        assertEquals(TomlValue.Integer(1), doc[TomlDocument.ROOT, "schema_version"])
        assertEquals(TomlValue.Str("compact"), doc["look", "density"])
        assertEquals(TomlValue.Integer(14), doc["look", "font"])
        assertEquals(TomlValue.Str("a # not a comment"), doc["look", "title"])
        assertEquals(TomlValue.Bool(false), doc["playlist", "autosave"])
    }

    @Test
    fun `write then parse is the identity, escapes included`() {
        val doc = TomlDocument()
        doc[TomlDocument.ROOT, "schema_version"] = TomlValue.Integer(1)
        doc["look", "density"] = TomlValue.Str("compact")
        doc["look", "odd"] = TomlValue.Str("quote \" backslash \\ newline \n tab \t")
        doc["look", "negative"] = TomlValue.Integer(-5)
        doc["playlist", "autosave"] = TomlValue.Bool(true)
        doc.addTable("empty")

        val text = TomlWriter.write(doc)
        assertEquals(doc, TomlParser.parse(text))
        // And writing the re-parsed document gives byte-identical text.
        assertEquals(text, TomlWriter.write(TomlParser.parse(text)))
    }

    @Test
    fun `writer puts root keys first and keeps section and key order`() {
        val doc = TomlDocument()
        doc["b", "z"] = TomlValue.Integer(1)
        doc["b", "a"] = TomlValue.Integer(2)
        doc[TomlDocument.ROOT, "schema_version"] = TomlValue.Integer(1)
        doc["a", "k"] = TomlValue.Bool(true)
        assertEquals("schema_version = 1\n\n[b]\nz = 1\na = 2\n\n[a]\nk = true\n", TomlWriter.write(doc))
    }

    @Test
    fun `accepts a BOM, CRLF line endings, underscores in integers and an explicit plus sign`() {
        val doc = TomlParser.parse("\uFEFF[look]\r\nfont = +1_3\r\n")
        assertEquals(TomlValue.Integer(13), doc["look", "font"])
    }

    @Test
    fun `rejects everything outside the subset, naming the line`() {
        val broken = listOf(
            "[look" to 1,
            "[[array.of.tables]]" to 1,
            "[look]\ndensity" to 2,
            "[look]\ndensity = compact" to 2,
            "[look]\ndensity = \"compact" to 2,
            "[look]\ndensity = \"compact\" extra" to 2,
            "[look]\nfont = 1.5" to 2,
            "[look]\nfont = 012" to 2,
            "[look]\nlist = [1, 2]" to 2,
            "[look]\nfont = 1\nfont = 2" to 3,
            "[look]\n[look]" to 2,
            "bad key = 1" to 1,
            "[look]\nfont = 99999999999999999999" to 2,
            "[look]\nescape = \"\\q\"" to 2,
        )
        broken.forEach { (text, line) ->
            val error = assertThrows(text, TomlParseException::class.java) { TomlParser.parse(text) }
            assertEquals(text, line, error.line)
        }
    }

    @Test
    fun `an empty file is an empty document`() {
        assertTrue(TomlParser.parse("").tableNames.isEmpty())
        assertTrue(TomlParser.parse("\n# only a comment\n").tableNames.isEmpty())
    }
}
