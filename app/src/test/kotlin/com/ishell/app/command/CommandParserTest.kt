// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.app.modes.ModeRegistry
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
    fun `set viz and set theme are SetOption like every other key`() {
        VizStyle.entries.forEach { style ->
            assertEquals(ParseResult.Ok(Command.SetOption("viz", style.token)), CommandParser.parse(":set viz=${style.token}"))
        }
        assertEquals(ParseResult.Ok(Command.SetOption("theme", "gruvbox")), CommandParser.parse(":set theme=gruvbox"))
        assertEquals(ParseResult.Ok(Command.QueryOption("theme")), CommandParser.parse(":set theme?"))
        assertEquals(ParseResult.Ok(Command.QueryOption("viz")), CommandParser.parse(":set viz?"))
    }

    @Test
    fun `theme and viz shortcuts set the key, or open its picker when bare`() {
        assertEquals(ParseResult.Ok(Command.SetOption("theme", "tokyonight")), CommandParser.parse(":theme tokyonight"))
        assertEquals(ParseResult.Ok(Command.SetOption("theme", "dracula")), CommandParser.parse(":theme dracula"))
        assertEquals(ParseResult.Ok(Command.SetOption("viz", "off")), CommandParser.parse(":viz off"))
        assertEquals(ParseResult.Ok(Command.OpenOptionPicker("theme")), CommandParser.parse(":theme"))
        assertEquals(ParseResult.Ok(Command.OpenOptionPicker("viz")), CommandParser.parse(":viz  "))
    }

    @Test
    fun `viz full is the full screen, not a style`() {
        assertEquals(ParseResult.Ok(Command.VizFullScreen), CommandParser.parse(":viz full"))
        assertEquals(ParseResult.Ok(Command.SetOption("theme", "full")), CommandParser.parse(":theme full"))
        assertEquals(ParseResult.Ok(Command.SetOption("viz", "full")), CommandParser.parse(":set viz=full"))
    }

    @Test
    fun `set with any other key or an invalid value is a generic SetOption, validated later by ConfigCommands`() {
        assertEquals(ParseResult.Ok(Command.SetOption("viz", "sparkles")), CommandParser.parse(":set viz=sparkles"))
        assertEquals(ParseResult.Ok(Command.SetOption("theme", "dark")), CommandParser.parse(":set theme=dark"))
        assertEquals(ParseResult.Ok(Command.SetOption("font", "14")), CommandParser.parse(":set font=14"))
        assertEquals(ParseResult.Ok(Command.SetOption("density", "compact")), CommandParser.parse(":set density = compact"))
    }

    @Test
    fun `set key question mark and bare set key are queries`() {
        assertEquals(ParseResult.Ok(Command.QueryOption("font")), CommandParser.parse(":set font?"))
        assertEquals(ParseResult.Ok(Command.QueryOption("font")), CommandParser.parse(":set font"))
        assertEquals(ParseResult.Ok(Command.QueryOption("viz")), CommandParser.parse(":set viz?"))
    }

    @Test
    fun `set all ampersand is the reset command`() {
        assertEquals(ParseResult.Ok(Command.ResetConfig), CommandParser.parse(":set all&"))
    }

    @Test
    fun `history clear is its own command, anything else after history is unknown`() {
        assertEquals(ParseResult.Ok(Command.ClearHistory), CommandParser.parse(":history clear"))
        assertTrue(CommandParser.parse(":history") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":history clear all") is ParseResult.Unknown)
    }

    @Test
    fun `malformed set is unknown`() {
        assertTrue(CommandParser.parse(":set") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":set =14") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":set ?") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":set two words?") is ParseResult.Unknown)
    }

    @Test
    fun `c and config open mode C, its internal number does not`() {
        assertEquals(ParseResult.Ok(Command.SwitchMode(ModeRegistry.CONFIG)), CommandParser.parse(":c"))
        assertEquals(ParseResult.Ok(Command.SwitchMode(ModeRegistry.CONFIG)), CommandParser.parse(":config"))
        assertTrue(CommandParser.parse(":${ModeRegistry.CONFIG}") is ParseResult.Unknown)
    }

    @Test
    fun `library commands parse with no arguments`() {
        assertEquals(ParseResult.Ok(Command.Scan), CommandParser.parse(":scan"))
        assertEquals(ParseResult.Ok(Command.Scan), CommandParser.parse(":rescan"))
        assertEquals(ParseResult.Ok(Command.AddRoot), CommandParser.parse(":add-folder"))
        assertEquals(ParseResult.Ok(Command.ListRoots), CommandParser.parse(":sources"))
    }

    @Test
    fun `queue add parses, but queue alone or with another word does not`() {
        assertEquals(ParseResult.Ok(Command.QueueAddSelection), CommandParser.parse(":queue add"))
        assertTrue(CommandParser.parse(":queue") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":queue remove") is ParseResult.Unknown)
    }

    @Test
    fun `w parses with or without a message`() {
        assertEquals(ParseResult.Ok(Command.Write(null)), CommandParser.parse(":w"))
        assertEquals(ParseResult.Ok(Command.Write("add Crescendolls")), CommandParser.parse(":w add Crescendolls"))
    }

    @Test
    fun `branch requires a name`() {
        assertEquals(ParseResult.Ok(Command.CreateBranch("road-trip")), CommandParser.parse(":branch road-trip"))
        assertTrue(CommandParser.parse(":branch") is ParseResult.Unknown)
    }

    @Test
    fun `co and co force parse the force flag from the trailing bang`() {
        assertEquals(ParseResult.Ok(Command.Checkout("road-trip", force = false)), CommandParser.parse(":co road-trip"))
        assertEquals(ParseResult.Ok(Command.Checkout("road-trip", force = true)), CommandParser.parse(":co! road-trip"))
        assertEquals(ParseResult.Ok(Command.Checkout("a1f3c", force = false)), CommandParser.parse(":co a1f3c"))
        assertTrue(CommandParser.parse(":co") is ParseResult.Unknown)
    }

    @Test
    fun `checkout is the same command as co`() {
        for (argument in listOf(" mare-cheia", "! mare-cheia", " a1f3c")) {
            assertEquals(CommandParser.parse(":co$argument"), CommandParser.parse(":checkout$argument"))
        }
        assertEquals(ParseResult.Ok(Command.Checkout("mare-cheia", force = true)), CommandParser.parse(":checkout! mare-cheia"))
        assertTrue(CommandParser.parse(":checkout") is ParseResult.Unknown)
    }

    @Test
    fun `rm and log parse with no arguments`() {
        assertEquals(ParseResult.Ok(Command.RemoveSelected), CommandParser.parse(":rm"))
        assertEquals(ParseResult.Ok(Command.Log), CommandParser.parse(":log"))
    }

    @Test
    fun `diff requires a name`() {
        assertEquals(ParseResult.Ok(Command.Diff("focus")), CommandParser.parse(":diff focus"))
        assertTrue(CommandParser.parse(":diff") is ParseResult.Unknown)
    }

    @Test
    fun `rename requires a new name`() {
        assertEquals(ParseResult.Ok(Command.RenamePlaylist("summer-mix")), CommandParser.parse(":rename summer-mix"))
        assertTrue(CommandParser.parse(":rename") is ParseResult.Unknown)
    }

    @Test
    fun `delete requires a name and parses the force flag from the trailing bang`() {
        assertEquals(ParseResult.Ok(Command.DeletePlaylist("focus", force = false)), CommandParser.parse(":delete focus"))
        assertEquals(ParseResult.Ok(Command.DeletePlaylist("focus", force = true)), CommandParser.parse(":delete! focus"))
        assertTrue(CommandParser.parse(":delete") is ParseResult.Unknown)
    }

    @Test
    fun `mv requires up or down`() {
        assertEquals(ParseResult.Ok(Command.MoveSelected(MoveDirection.Up)), CommandParser.parse(":mv up"))
        assertEquals(ParseResult.Ok(Command.MoveSelected(MoveDirection.Down)), CommandParser.parse(":mv down"))
        assertTrue(CommandParser.parse(":mv") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":mv sideways") is ParseResult.Unknown)
    }

    @Test
    fun `add-to requires a target`() {
        assertEquals(ParseResult.Ok(Command.AddTo("road-trip")), CommandParser.parse(":add-to road-trip"))
        assertEquals(ParseResult.Ok(Command.AddTo("queue")), CommandParser.parse(":add-to queue"))
        assertTrue(CommandParser.parse(":add-to") is ParseResult.Unknown)
    }

    @Test
    fun `dup requires a new name`() {
        assertEquals(ParseResult.Ok(Command.DuplicatePlaylist("road-trip-copy")), CommandParser.parse(":dup road-trip-copy"))
        assertTrue(CommandParser.parse(":dup") is ParseResult.Unknown)
    }

    @Test
    fun `lyrics opens mode 6 like the number does`() {
        assertEquals(ParseResult.Ok(Command.SwitchMode(6)), CommandParser.parse(":lyrics"))
        assertEquals(ParseResult.Ok(Command.SwitchMode(6)), CommandParser.parse(":6"))
    }

    @Test
    fun `lyrics offset parses signed values as relative and bare ones as absolute`() {
        assertEquals(ParseResult.Ok(Command.LyricsOffset(100, relative = true)), CommandParser.parse(":lyrics offset +100"))
        assertEquals(ParseResult.Ok(Command.LyricsOffset(-250, relative = true)), CommandParser.parse(":lyrics offset -250"))
        assertEquals(ParseResult.Ok(Command.LyricsOffset(0, relative = false)), CommandParser.parse(":lyrics offset 0"))
        assertEquals(ParseResult.Ok(Command.LyricsOffset(300, relative = false)), CommandParser.parse(":lyrics offset 300ms"))
    }

    @Test
    fun `malformed lyrics commands are unknown`() {
        assertTrue(CommandParser.parse(":lyrics offset") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":lyrics offset +abc") is ParseResult.Unknown)
        assertTrue(CommandParser.parse(":lyrics karaoke") is ParseResult.Unknown)
    }

    @Test
    fun `every mode opens by its name and its short name`() {
        val names = mapOf(
            1 to listOf("home"),
            2 to listOf("player"),
            3 to listOf("playlist", "list"),
            4 to listOf("library", "lib"),
            6 to listOf("lyrics", "lyr"),
            ModeRegistry.CONFIG to listOf("config", "cfg"),
        )
        names.forEach { (mode, words) -> words.forEach { assertEquals(it, ParseResult.Ok(Command.SwitchMode(mode)), CommandParser.parse(":$it")) } }
        listOf("monitor", "mon").forEach { assertEquals(ParseResult.Ok(Command.Monitor), CommandParser.parse(it)) }
        listOf("stats", "stat").forEach { assertEquals(ParseResult.Ok(Command.Stats()), CommandParser.parse(it)) }
    }

    @Test
    fun `the short names take the same arguments, and play still plays`() {
        assertEquals(ParseResult.Ok(Command.AddRoot), CommandParser.parse(":lib add"))
        assertEquals(CommandParser.parse(":stats month"), CommandParser.parse(":stat month"))
        assertEquals(CommandParser.parse(":lyrics offset +100"), CommandParser.parse(":lyr offset +100"))
        assertEquals(ParseResult.Ok(Command.Play), CommandParser.parse(":play"))
        assertEquals(ParseResult.Ok(Command.BadArgument("E474: Invalid argument", "home x")), CommandParser.parse(":home x"))
    }
}
