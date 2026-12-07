// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

/** One `:` command (docs/design.md §3), already parsed. */
sealed interface Command {
    data class SwitchMode(val number: Int) : Command
    data object Play : Command
    data object Pause : Command
    data object Toggle : Command
    data object Next : Command
    data object Previous : Command

    /** `:q` — docs/design.md §4: always returns to mode `1`. */
    data object Quit : Command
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
    fun parse(input: String): ParseResult {
        val trimmed = input.removePrefix(":").trim()

        trimmed.toIntOrNull()?.let { return ParseResult.Ok(Command.SwitchMode(it)) }

        return when (trimmed) {
            "play" -> ParseResult.Ok(Command.Play)
            "pause" -> ParseResult.Ok(Command.Pause)
            "toggle" -> ParseResult.Ok(Command.Toggle)
            "next" -> ParseResult.Ok(Command.Next)
            "prev" -> ParseResult.Ok(Command.Previous)
            "q" -> ParseResult.Ok(Command.Quit)
            else -> ParseResult.Unknown(trimmed)
        }
    }
}
