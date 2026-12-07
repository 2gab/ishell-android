// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandParserTest {

    @Test
    fun `numeric argument parses as SwitchMode regardless of leading colon`() {
        assertEquals(ParseResult.Ok(Command.SwitchMode(1)), CommandParser.parse(":1"))
        assertEquals(ParseResult.Ok(Command.SwitchMode(2)), CommandParser.parse("2"))
        assertEquals(ParseResult.Ok(Command.SwitchMode(99)), CommandParser.parse(":99"))
    }

    @Test
    fun `known literal commands parse`() {
        assertEquals(ParseResult.Ok(Command.Play), CommandParser.parse(":play"))
        assertEquals(ParseResult.Ok(Command.Pause), CommandParser.parse(":pause"))
        assertEquals(ParseResult.Ok(Command.Toggle), CommandParser.parse(":toggle"))
        assertEquals(ParseResult.Ok(Command.Next), CommandParser.parse(":next"))
        assertEquals(ParseResult.Ok(Command.Previous), CommandParser.parse(":prev"))
        assertEquals(ParseResult.Ok(Command.Quit), CommandParser.parse(":q"))
    }

    @Test
    fun `unknown text is reported with the raw input, vim E492 style`() {
        assertEquals(ParseResult.Unknown("x"), CommandParser.parse(":x"))
        assertEquals(ParseResult.Unknown("frobnicate"), CommandParser.parse("frobnicate"))
    }

    @Test
    fun `surrounding whitespace is trimmed`() {
        assertEquals(ParseResult.Ok(Command.Next), CommandParser.parse(":  next  "))
    }
}
