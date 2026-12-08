// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.player.VizStyle

/** One `:` command (docs/design.md §3), already parsed. */
sealed interface Command {
    data class SwitchMode(val number: Int) : Command
    data object Play : Command
    data object Pause : Command
    data object Toggle : Command
    data object Next : Command
    data object Previous : Command
    data class Seek(val ms: Long) : Command
    data class SetVolume(val percent: Int) : Command
    data object CycleRepeat : Command
    data object ToggleShuffle : Command
    data class SetViz(val style: VizStyle) : Command

    /** `:q` — docs/design.md §4: always returns to mode `1`. */
    data object Quit : Command

    /** `:rescan` — docs/design.md §6.4: re-scan every known library source. */
    data object Rescan : Command

    /** `:add-folder` — opens the SAF tree picker for a new source. */
    data object AddFolder : Command

    /** `:sources` — lists registered library sources in the echo. */
    data object Sources : Command

    /** `:queue add` — adds whatever's currently selected in library mode to the end of the queue. */
    data object QueueAddSelection : Command
}

/** `off → all → one` (docs/design.md §6.2); [CommandRouter] cycles through this on every `:repeat`. */
enum class RepeatMode(val token: String, val announcement: String) {
    Off("off", "repetição desligada"),
    All("all", "repetir tudo"),
    One("one", "repetir uma faixa"),
    ;

    fun next(): RepeatMode = when (this) {
        Off -> All
        All -> One
        One -> Off
    }
}

/** Result of [CommandParser.parse]: either a [Command], or the raw text that didn't match one. */
sealed interface ParseResult {
    data class Ok(val command: Command) : ParseResult
    data class Unknown(val raw: String) : ParseResult
}

/**
 * Parses the text typed into the `:` command line (docs/design.md §3), pure
 * Kotlin with no Android dependency so it's unit-testable on the JVM.
 *
 * A leading `:` is optional here — callers pass either the full typed text
 * (`":2"`) or just the argument (`"2"`), both parse the same way.
 */
object CommandParser {

    private val SEEK_PATTERN = Regex("""(\d+):([0-5]?\d)""")

    fun parse(input: String): ParseResult {
        val trimmed = input.removePrefix(":").trim()

        trimmed.toIntOrNull()?.let { return ParseResult.Ok(Command.SwitchMode(it)) }

        val spaceIndex = trimmed.indexOf(' ')
        val word = if (spaceIndex == -1) trimmed else trimmed.substring(0, spaceIndex)
        val rest = if (spaceIndex == -1) "" else trimmed.substring(spaceIndex + 1).trim()

        val command = when (word) {
            "play" -> Command.Play
            "pause" -> Command.Pause
            "toggle" -> Command.Toggle
            "next" -> Command.Next
            "prev" -> Command.Previous
            "q" -> Command.Quit
            "repeat" -> Command.CycleRepeat
            "shuffle" -> Command.ToggleShuffle
            "seek" -> parseSeek(rest)
            "vol" -> parseVolume(rest)
            "set" -> parseSet(rest)
            "rescan" -> Command.Rescan
            "add-folder" -> Command.AddFolder
            "sources" -> Command.Sources
            "queue" -> parseQueue(rest)
            else -> null
        }
        return if (command != null) ParseResult.Ok(command) else ParseResult.Unknown(trimmed)
    }

    private fun parseSeek(rest: String): Command? {
        val match = SEEK_PATTERN.matchEntire(rest) ?: return null
        val (minutes, seconds) = match.destructured
        return Command.Seek((minutes.toLong() * 60 + seconds.toLong()) * 1000)
    }

    private fun parseVolume(rest: String): Command? =
        rest.toIntOrNull()?.takeIf { it in 0..100 }?.let { Command.SetVolume(it) }

    private fun parseQueue(rest: String): Command? = if (rest == "add") Command.QueueAddSelection else null

    private fun parseSet(rest: String): Command? {
        val (key, value) = rest.split("=", limit = 2).let {
            if (it.size == 2) it[0] to it[1] else return null
        }
        if (key != "viz") return null
        return VizStyle.fromToken(value)?.let { Command.SetViz(it) }
    }
}
