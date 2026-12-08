// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.player.VizStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun `seek parses m colon ss into milliseconds`() {
        assertEquals(ParseResult.Ok(Command.Seek(83_000)), CommandParser.parse(":seek 1:23"))
        assertEquals(ParseResult.Ok(Command.Seek(0)), CommandParser.parse(":seek 0:00"))
    }

    @Test
    fun `seek with a malformed argument is unknown`() {
        assertTrue(CommandParser.parse(":seek later") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":seek") is ParseResult.Unknown)
    }

    @Test
    fun `vol parses an in-range percent`() {
        assertEquals(ParseResult.Ok(Command.SetVolume(0)), CommandParser.parse(":vol 0"))
        assertEquals(ParseResult.Ok(Command.SetVolume(100)), CommandParser.parse(":vol 100"))
        assertEquals(ParseResult.Ok(Command.SetVolume(42)), CommandParser.parse(":vol 42"))
    }

    @Test
    fun `vol outside 0 to 100 is unknown`() {
        assertTrue(CommandParser.parse(":vol -1") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":vol 101") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":vol loud") is ParseResult.Unknown)
    }

    @Test
    fun `repeat and shuffle parse with no arguments`() {
        assertEquals(ParseResult.Ok(Command.CycleRepeat), CommandParser.parse(":repeat"))
        assertEquals(ParseResult.Ok(Command.ToggleShuffle), CommandParser.parse(":shuffle"))
    }

    @Test
    fun `set viz parses each known style`() {
        assertEquals(ParseResult.Ok(Command.SetViz(VizStyle.Bars)), CommandParser.parse(":set viz=bars"))
        assertEquals(ParseResult.Ok(Command.SetViz(VizStyle.Blocks)), CommandParser.parse(":set viz=blocks"))
        assertEquals(ParseResult.Ok(Command.SetViz(VizStyle.Mirror)), CommandParser.parse(":set viz=mirror"))
        assertEquals(ParseResult.Ok(Command.SetViz(VizStyle.Wave)), CommandParser.parse(":set viz=wave"))
    }

    @Test
    fun `set viz with an unknown style or key is unknown`() {
        assertTrue(CommandParser.parse(":set viz=sparkles") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":set theme=dark") is ParseResult.Unknown)
    }

    @Test
    fun `library commands parse with no arguments`() {
        assertEquals(ParseResult.Ok(Command.Rescan), CommandParser.parse(":rescan"))
        assertEquals(ParseResult.Ok(Command.AddFolder), CommandParser.parse(":add-folder"))
        assertEquals(ParseResult.Ok(Command.Sources), CommandParser.parse(":sources"))
    }

    @Test
    fun `queue add parses, but queue alone or with another word does not`() {
        assertEquals(ParseResult.Ok(Command.QueueAddSelection), CommandParser.parse(":queue add"))
        assertTrue(CommandParser.parse(":queue") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":queue remove") is ParseResult.Unknown)
    }
}
