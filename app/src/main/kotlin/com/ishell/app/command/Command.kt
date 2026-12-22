// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.app.modes.ModeRegistry
import com.ishell.app.stats.StatsPeriod
import com.ishell.app.stats.StatsTopKind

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

    /** `:q` — docs/design.md §4: always returns to mode `1`. */
    data object Quit : Command

    /** `:scan`, or `:rescan` — docs/design.md §6.4: scans every library source now, changed or not. */
    data object Scan : Command

    /** `:library add`, or `:add-folder` — opens Android's folder picker for one more root (docs/design.md §6.4). */
    data object AddRoot : Command

    /** `:library ls`, or `:sources` — lists the library's roots. */
    data object ListRoots : Command

    /** `:library rm <n>` — takes root [number] of that list out of the library; its files stay. */
    data class RemoveRoot(val number: Int) : Command

    /** `:queue add` — adds whatever's currently selected in library mode to the end of the queue. */
    data object QueueAddSelection : Command

    /** `:w [mensagem]`, or `:commit [mensagem]` — commits the worktree onto the checked-out playlist (docs/design.md §6.3). */
    data class Write(val message: String?) : Command

    /** `:branch <nome>` — snapshots the worktree into a new playlist and checks it out. */
    data class CreateBranch(val name: String) : Command

    /** `:co[!] <nome|hash>`, or `:checkout[!] <nome|hash>` — checkout a playlist (`!` discards a dirty worktree) or a bare commit (always read-only/detached). */
    data class Checkout(val target: String, val force: Boolean) : Command

    /** `:rm` — removes the selected item from the queue (mode 3). */
    data object RemoveSelected : Command

    /** `:log` — shows the checked-out playlist's commit history. */
    data object Log : Command

    /** `:diff <nome>` — diffs the worktree (or checked-out playlist) against another playlist by name. */
    data class Diff(val name: String) : Command

    /** `:rename <novo>` — renames the checked-out playlist. */
    data class RenamePlaylist(val newName: String) : Command

    /** `:delete[!] <nome>` — deletes a playlist; `!` is the required confirmation. */
    /** `:export` — playlists, history and config to a file (docs/design.md §6.9). */
    data object Export : Command

    /** `:import` — the other way; [force] (`:import!`) is the confirmation. */
    data class Import(val force: Boolean) : Command
    data class DeletePlaylist(val name: String, val force: Boolean) : Command

    /** `:mv up`/`:mv down` — moves the selected queue item one slot (touch equivalent: the `↑`/`↓` actions, docs/design.md §5.1/§6.3). */
    data class MoveSelected(val direction: MoveDirection) : Command

    /** `:add-to <target>` — adds the item in context (selected queue row, or library preview) to `queue` or a playlist by name (docs/design.md §5.1/§6.3/§6.4). */
    data class AddTo(val target: String) : Command

    /** `:set key=valor` for a `config.toml` key (docs/design.md §6.9); validated by `ConfigCommands`, not here. */
    data class SetOption(val key: String, val value: String) : Command

    /** `:set key?` (or bare `:set key`) — shows the value in the echo area. */
    data class QueryOption(val key: String) : Command

    /** `:theme`/`:viz` with no argument — opens that key's picker (mode `C`, docs/design.md §6.9). */
    data class OpenOptionPicker(val key: String) : Command

    /** `:set all&` — restore every config key to its default, after the same confirmation as mode `C`'s button. */
    data object ResetConfig : Command

    /**
     * `:lyrics offset ±N` (relative, in ms) or `:lyrics offset N` (absolute;
     * `0` resets) — the user's per-recording lyrics offset (docs/design.md §6.6).
     */
    data class LyricsOffset(val ms: Long, val relative: Boolean) : Command

    /** `:history clear` — erase the listening history, after the same two-tap confirmation as mode `C`'s `✕ apagar histórico`. */
    data object ClearHistory : Command

    /** `:dup <nome-novo>` — duplicates the checked-out (or named) playlist at its current head, without switching to the copy (docs/design.md §6.3). */
    data class DuplicatePlaylist(val newName: String) : Command

    /**
     * `:stats` opens mode `8` (docs/design.md §6.8); `:stats week|month|year|all`
     * also picks the period, `:stats top artists|albums|tracks` what `top` ranks.
     */
    data class Stats(val period: StatsPeriod? = null, val topKind: StatsTopKind? = null) : Command

    /** `:monitor` — opens mode `7` (docs/design.md §6.7). */
    data object Monitor : Command

    /** `:about` — opens mode `C` at its `[sobre]` section (docs/design.md §6.9). */
    data object About : Command

    /** `:messages` — lists the files that couldn't be read (docs/design.md §3.1). */
    data object Messages : Command

    /** `:relink` — the missing tracks, each with the files it may be (docs/design.md §6.4). */
    data object Relink : Command

    /** `:wallpaper pick [player]` — chooses the picture behind `wallpaper = image`, or [player]'s own (docs/design.md §2). */
    data class PickWallpaper(val player: Boolean) : Command

    /** `:viz full` — the full-screen visualizer, over whichever mode is open (docs/design.md §5). */
    data object VizFullScreen : Command

    /** `:lock` — the app stops answering to touch (docs/design.md §3.2). */
    data object Lock : Command

    /** `:unlock` — only a physical keyboard can type it while locked. */
    data object Unlock : Command

    /** `:help` — lists the commands. */
    data object Help : Command

    /** `:kill <n>` — stops the job with that number in mode 7's list, if it can be stopped. */
    data class Kill(val job: Int) : Command

    /**
     * A known command with a bad argument, echoed vim-style as `"$error: $argument"`
     * (`E474: Invalid argument: stats fortnight`, `E471: Argument required: stats top`).
     */
    data class BadArgument(val error: String, val argument: String) : Command
}

/** `up`/`down` — the only two directions `:mv` understands (docs/design.md §5.1). */
enum class MoveDirection { Up, Down }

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
    private val LYRICS_OFFSET_PATTERN = Regex("""offset\s+([+-]?)(\d{1,6})\s*(?:ms)?""")

    fun parse(input: String): ParseResult {
        val trimmed = input.removePrefix(":").trim()

        // Mode C's internal id is only reachable by its letter, never as `:100`.
        trimmed.toIntOrNull()?.takeIf { it != ModeRegistry.CONFIG }?.let { return ParseResult.Ok(Command.SwitchMode(it)) }

        val spaceIndex = trimmed.indexOf(' ')
        val rawWord = if (spaceIndex == -1) trimmed else trimmed.substring(0, spaceIndex)
        val rest = if (spaceIndex == -1) "" else trimmed.substring(spaceIndex + 1).trim()
        // Vim-style trailing `!` on the command word is a force/confirm flag (`:co!`, `:delete!`),
        // generic rather than per-command so any future `word!` gets the same treatment for free.
        val force = rawWord.endsWith("!")
        val word = rawWord.removeSuffix("!")

        val command = when (word) {
            "play" -> Command.Play
            "pause" -> Command.Pause
            "toggle" -> Command.Toggle
            "next" -> Command.Next
            "prev" -> Command.Previous
            "q" -> Command.Quit
            "c" -> Command.SwitchMode(ModeRegistry.CONFIG)
            // Each mode by its name and by its name in the modeline's navigation (docs/design.md §4).
            // `:play` isn't one of them: it was already what plays.
            "home" -> parseMode(ModeRegistry.HOME, word, rest)
            "player" -> parseMode(ModeRegistry.PLAYER, word, rest)
            "playlist", "list" -> parseMode(ModeRegistry.PLAYLIST, word, rest)
            "config", "cfg" -> parseMode(ModeRegistry.CONFIG, word, rest)
            "lyrics", "lyr" -> parseLyrics(rest)
            "repeat" -> Command.CycleRepeat
            "shuffle" -> Command.ToggleShuffle
            "seek" -> parseSeek(rest)
            "vol" -> parseVolume(rest)
            "set" -> parseSet(rest)
            "scan", "rescan" -> Command.Scan
            "library", "lib" -> parseLibrary(rest)
            "add-folder" -> Command.AddRoot
            "sources" -> Command.ListRoots
            "queue" -> parseQueue(rest)
            "w", "commit" -> Command.Write(rest.ifBlank { null })
            "branch" -> rest.ifBlank { null }?.let { Command.CreateBranch(it) }
            "co", "checkout" -> rest.ifBlank { null }?.let { Command.Checkout(it, force) }
            "rm" -> Command.RemoveSelected
            "log" -> Command.Log
            "diff" -> rest.ifBlank { null }?.let { Command.Diff(it) }
            "rename" -> rest.ifBlank { null }?.let { Command.RenamePlaylist(it) }
            "delete" -> rest.ifBlank { null }?.let { Command.DeletePlaylist(it, force) }
            "mv" -> parseMoveDirection(rest)
            "add-to" -> rest.ifBlank { null }?.let { Command.AddTo(it) }
            "dup" -> rest.ifBlank { null }?.let { Command.DuplicatePlaylist(it) }
            "history" -> if (rest == "clear") Command.ClearHistory else null
            "stats", "stat" -> parseStats(rest)
            "monitor", "mon" -> if (rest.isEmpty()) Command.Monitor else Command.BadArgument(INVALID_ARGUMENT, "monitor $rest")
            "about" -> if (rest.isEmpty()) Command.About else Command.BadArgument(INVALID_ARGUMENT, "about $rest")
            "messages" -> if (rest.isEmpty()) Command.Messages else Command.BadArgument(INVALID_ARGUMENT, "messages $rest")
            "export" -> if (rest.isEmpty()) Command.Export else Command.BadArgument(INVALID_ARGUMENT, "export $rest")
            "import" -> if (rest.isEmpty()) Command.Import(force) else Command.BadArgument(INVALID_ARGUMENT, "import $rest")
            "relink" -> if (rest.isEmpty()) Command.Relink else Command.BadArgument(INVALID_ARGUMENT, "relink $rest")
            "wallpaper" -> when (rest) {
                "pick" -> Command.PickWallpaper(player = false)
                "pick player" -> Command.PickWallpaper(player = true)
                "" -> Command.BadArgument(ARGUMENT_REQUIRED, "wallpaper")
                else -> Command.BadArgument(INVALID_ARGUMENT, "wallpaper $rest")
            }
            "help" -> if (rest.isEmpty()) Command.Help else Command.BadArgument(INVALID_ARGUMENT, "help $rest")
            "lock" -> if (rest.isEmpty()) Command.Lock else Command.BadArgument(INVALID_ARGUMENT, "lock $rest")
            "unlock" -> if (rest.isEmpty()) Command.Unlock else Command.BadArgument(INVALID_ARGUMENT, "unlock $rest")
            "kill" -> parseKill(rest)
            // `:theme <nome>`/`:viz <estilo>`: shortcuts for `:set theme=<nome>`; bare, they open the picker.
            // `:viz full` is no style: it opens the full-screen visualizer.
            "theme", "viz" -> when {
                rest.isBlank() -> Command.OpenOptionPicker(word)
                word == "viz" && rest == "full" -> Command.VizFullScreen
                else -> Command.SetOption(word, rest)
            }
            else -> null
        }
        return if (command != null) ParseResult.Ok(command) else ParseResult.Unknown(trimmed)
    }

    private fun parseMode(mode: Int, word: String, rest: String): Command =
        if (rest.isEmpty()) Command.SwitchMode(mode) else Command.BadArgument(INVALID_ARGUMENT, "$word $rest")

    private fun parseSeek(rest: String): Command? {
        val match = SEEK_PATTERN.matchEntire(rest) ?: return null
        val (minutes, seconds) = match.destructured
        return Command.Seek((minutes.toLong() * 60 + seconds.toLong()) * 1000)
    }

    /** `:library` opens mode 4; `add`, `ls` and `rm <n>` handle its roots (docs/design.md §6.4). */
    private fun parseLibrary(rest: String): Command {
        val words = rest.split(' ', '\t').filter { it.isNotEmpty() }
        val number = words.getOrNull(1)?.takeIf { text -> text.all { it in '0'..'9' } }?.toIntOrNull()
        return when {
            words.isEmpty() -> Command.SwitchMode(ModeRegistry.LIBRARY)
            words == listOf("add") -> Command.AddRoot
            words == listOf("ls") -> Command.ListRoots
            words == listOf("rm") -> Command.BadArgument(ARGUMENT_REQUIRED, "library rm")
            words.size == 2 && words.first() == "rm" && number != null -> Command.RemoveRoot(number)
            else -> Command.BadArgument(INVALID_ARGUMENT, "library ${words.joinToString(" ")}")
        }
    }

    /** `:lyrics` opens mode 6 (like `:6`); `:lyrics offset ±N`/`N` sets the offset (docs/design.md §6.6). */
    private fun parseLyrics(rest: String): Command? {
        if (rest.isEmpty()) return Command.SwitchMode(ModeRegistry.LYRICS)
        val match = LYRICS_OFFSET_PATTERN.matchEntire(rest) ?: return null
        val (sign, digits) = match.destructured
        val value = digits.toLong()
        return Command.LyricsOffset(ms = if (sign == "-") -value else value, relative = sign.isNotEmpty())
    }

    /** `:stats`, `:stats <period>`, `:stats top <kind>` (docs/design.md §6.8); anything else is `E474`/`E471`. */
    private fun parseStats(rest: String): Command {
        val words = rest.split(' ', '\t').filter { it.isNotEmpty() }
        if (words.isEmpty()) return Command.Stats()
        val invalid = Command.BadArgument(INVALID_ARGUMENT, "stats ${words.joinToString(" ")}")
        if (words.first() == "top") {
            return when (words.size) {
                1 -> Command.BadArgument(ARGUMENT_REQUIRED, "stats top")
                2 -> StatsTopKind.fromToken(words[1])?.let { Command.Stats(topKind = it) } ?: invalid
                else -> invalid
            }
        }
        val period = StatsPeriod.fromToken(words.first())
        return if (period != null && words.size == 1) Command.Stats(period = period) else invalid
    }

    /** `:kill <n>` (docs/design.md §6.7); whether job `n` exists is the job list's business, not the parser's. */
    private fun parseKill(rest: String): Command {
        if (rest.isEmpty()) return Command.BadArgument(ARGUMENT_REQUIRED, "kill")
        val job = rest.takeIf { text -> text.all { it in '0'..'9' } }?.toIntOrNull()
        return if (job != null) Command.Kill(job) else Command.BadArgument(INVALID_ARGUMENT, "kill $rest")
    }

    private const val INVALID_ARGUMENT = "E474: Invalid argument"
    private const val ARGUMENT_REQUIRED = "E471: Argument required"

    private fun parseVolume(rest: String): Command? =
        rest.toIntOrNull()?.takeIf { it in 0..100 }?.let { Command.SetVolume(it) }

    private fun parseQueue(rest: String): Command? = if (rest == "add") Command.QueueAddSelection else null

    private fun parseMoveDirection(rest: String): Command? = when (rest) {
        "up" -> Command.MoveSelected(MoveDirection.Up)
        "down" -> Command.MoveSelected(MoveDirection.Down)
        else -> null
    }

    /**
     * `:set` in its vim forms (docs/design.md §6.9): `key=valor`, `key?` (or
     * a bare `key`) to show it, and `all&` to restore defaults. Keys and
     * values are validated later by `ConfigCommands`, which owns the key list.
     */
    private fun parseSet(rest: String): Command? {
        val argument = rest.trim()
        if (argument.isEmpty()) return null
        if (argument == "all&") return Command.ResetConfig
        val equals = argument.indexOf('=')
        if (equals < 0) {
            val key = argument.removeSuffix("?").trim()
            return if (key.isEmpty() || key.any { it.isWhitespace() }) null else Command.QueryOption(key)
        }
        val key = argument.substring(0, equals).trim()
        val value = argument.substring(equals + 1).trim()
        if (key.isEmpty() || key.any { it.isWhitespace() }) return null
        return Command.SetOption(key, value)
    }
}
