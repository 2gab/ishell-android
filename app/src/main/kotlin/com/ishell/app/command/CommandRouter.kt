// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.app.modes.ModeRegistry
import com.ishell.player.VizStyle

/**
 * The result of running one command, in the two forms the tríade needs
 * (docs/design.md §3, §8): [commandText] is what the resting eco line shows
 * (`": next"`, vim-style `"E492: ..."` on error); [announcement] is what
 * TalkBack reads instead — a human sentence ("próxima faixa"), never the
 * raw command text.
 */
data class Echo(
    val commandText: String,
    val announcement: String,
    val isError: Boolean = false,
)

/** Playback side effects a [Command] can trigger, decoupled from the real `MediaController`-backed VM for testing. */
interface PlayerActions {
    fun play()
    fun pause()
    fun togglePlayPause()
    fun next()
    fun previous()
    fun seekTo(ms: Long)
    fun setVolumePercent(percent: Int)

    /** Current playback state, queried *before* [togglePlayPause] so its echo can name the real resulting effect. */
    fun isPlaying(): Boolean

    /** Advances to and returns the next repeat mode in the off → all → one cycle (docs/design.md §6.2). */
    fun cycleRepeat(): RepeatMode

    /** Flips shuffle and returns the new enabled state. */
    fun toggleShuffle(): Boolean
}

/**
 * Parses and executes `:` commands (and the gesture/tap equivalents that
 * echo the same command text — docs/design.md §3), pure Kotlin so routing
 * logic is unit-testable without Compose or a real `MediaController`.
 *
 * @param switchMode attempts to switch to the given mode number; returns
 *   `false` if that mode doesn't exist (triggers the vim-style `E492` echo).
 * @param onQuit `:q` handler — always returns to mode `1` (docs/design.md §4).
 * @param onSetVizStyle applies a new visualizer render style (docs/design.md
 *   §7); kept separate from [PlayerActions] since it's visualizer UI state,
 *   not a playback action.
 */
class CommandRouter(
    private val actions: PlayerActions,
    private val switchMode: (Int) -> Boolean,
    private val onQuit: () -> Unit,
    private val onSetVizStyle: (VizStyle) -> Unit = {},
) {
    /** Parses and runs [raw] (the full typed text, with or without a leading `:`). */
    fun dispatch(raw: String): Echo {
        val trimmed = raw.removePrefix(":").trim()
        return when (val result = CommandParser.parse(trimmed)) {
            is ParseResult.Unknown -> unknownCommandEcho(result.raw)
            is ParseResult.Ok -> run(result.command, trimmed)
        }
    }

    /** Convenience for gesture/tap-triggered actions, which echo the same text a typed command would (§3). */
    fun next(): Echo = dispatch("next")
    fun previous(): Echo = dispatch("prev")
    fun togglePlayPause(): Echo = dispatch("toggle")
    fun switchToMode(number: Int): Echo = dispatch(number.toString())
    fun quit(): Echo = dispatch("q")
    fun seek(ms: Long): Echo = dispatch("seek ${formatSeekArg(ms)}")
    fun setVolume(percent: Int): Echo = dispatch("vol $percent")
    fun cycleRepeat(): Echo = dispatch("repeat")
    fun toggleShuffle(): Echo = dispatch("shuffle")
    fun setVizStyle(style: VizStyle): Echo = dispatch("set viz=${style.token}")

    private fun run(command: Command, trimmedInput: String): Echo = when (command) {
        is Command.SwitchMode -> {
            if (switchMode(command.number)) {
                val label = ModeRegistry.labelOf(command.number) ?: command.number.toString()
                Echo(commandText = ": ${command.number}", announcement = "modo $label")
            } else {
                unknownCommandEcho(trimmedInput)
            }
        }
        Command.Play -> { actions.play(); Echo(": play", "reproduzindo") }
        Command.Pause -> { actions.pause(); Echo(": pause", "pausado") }
        // Echoes the real resulting effect, not the literal "toggle" text typed/tapped
        // (docs/design.md §3 review item #2): read the state before flipping it, since
        // the effect is its negation.
        Command.Toggle -> {
            val willPlay = !actions.isPlaying()
            actions.togglePlayPause()
            if (willPlay) Echo(": play", "reproduzindo") else Echo(": pause", "pausado")
        }
        Command.Next -> { actions.next(); Echo(": next", "próxima faixa") }
        Command.Previous -> { actions.previous(); Echo(": prev", "faixa anterior") }
        is Command.Seek -> {
            actions.seekTo(command.ms)
            Echo(": seek ${formatSeekArg(command.ms)}", "posição ${formatSeekArg(command.ms)}")
        }
        is Command.SetVolume -> {
            actions.setVolumePercent(command.percent)
            Echo(": vol ${command.percent}", "volume ${command.percent} por cento")
        }
        Command.CycleRepeat -> {
            val mode = actions.cycleRepeat()
            Echo(": repeat ${mode.token}", mode.announcement)
        }
        Command.ToggleShuffle -> {
            val enabled = actions.toggleShuffle()
            val token = if (enabled) "on" else "off"
            val announcement = if (enabled) "embaralhar ativado" else "embaralhar desativado"
            Echo(": shuffle $token", announcement)
        }
        is Command.SetViz -> {
            onSetVizStyle(command.style)
            Echo(": set viz=${command.style.token}", "visualizador ${command.style.token}")
        }
        Command.Quit -> { onQuit(); Echo(": q", "modo ishell") }
    }

    private fun unknownCommandEcho(raw: String): Echo = Echo(
        commandText = "E492: Not an editor command: $raw",
        announcement = "comando inválido: $raw",
        isError = true,
    )
}

/** `"m:ss"`, matching `:seek`'s own argument syntax (docs/design.md §6.2). */
private fun formatSeekArg(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "$minutes:%02d".format(seconds)
}
