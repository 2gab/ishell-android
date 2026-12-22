// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.app.config.ConfigCommands
import com.ishell.app.jobs.KillResult
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.stats.StatsPeriod
import com.ishell.app.stats.StatsTopKind
import com.ishell.player.VizStyle

/**
 * The result of running one command, in the two forms the echo line needs
 * (docs/design.md §3, §8): [commandText] is what the resting eco line shows
 * (`": next"`, vim-style `"E492: ..."` on error); [announcement] is what
 * TalkBack reads instead — a human sentence ("próxima faixa"), never the
 * raw command text.
 */
data class Echo(
    val commandText: String,
    val announcement: String,
    val isError: Boolean = false,
    /** Pending/in-progress state (docs/design.md §2 `warn`) — e.g. live scan progress. Never set together with [isError]. */
    val isWarn: Boolean = false,
    /** A positive confirmation worth calling out in `ok` green, beyond the default dim resting color (docs/design.md §5.1 review) — e.g. "+1 em <playlist>". Never set together with [isError]/[isWarn]. */
    val isOk: Boolean = false,
    /** How it was done, when by a gesture worth teaching (`← swipe na capa`): shown after the command, never announced. */
    val gesture: String? = null,
)

/** What `:library rm <n>` did. */
sealed interface RemoveRootResult {
    data class Removed(val name: String) : RemoveRootResult

    /** The device's own music, always there. */
    data object Default : RemoveRootResult
    data object Unknown : RemoveRootResult
}

/** Playback side effects a [Command] can trigger, decoupled from the real `MediaController`-backed VM for testing. */
interface PlayerActions {
    fun play()
    fun pause()
    fun togglePlayPause()
    fun next()
    fun previous()
    fun seekTo(ms: Long)

    /**
     * Requests [percent] but returns whatever was *actually* applied
     * (docs/design.md §6.2 4d-fix): the real `STREAM_MUSIC` has a small
     * number of discrete steps (`AudioManager.getStreamMaxVolume`, often
     * 15-30), so the requested percent is rounded to the nearest step —
     * the caller echoes this return value, never the raw request, so
     * `:vol 100` always echoes the percent of the step it actually landed
     * on (typically 100 exactly, since 100% maps to the max step).
     */
    fun setVolumePercent(percent: Int): Int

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
 * @param onScan scans every library source (docs/design.md §6.4).
 * @param onAddRoot opens the folder picker for one more root of the library;
 *   the actual scan only starts once that picker returns a `Uri`, outside
 *   this synchronous router.
 * @param onListRoots shows the library's roots.
 * @param onRemoveRoot takes the root with that number out of the library, if it can.
 * @param onQueueAddSelection adds whatever's currently selected in library
 *   mode to the queue, returning its title (for the echo) or `null` if
 *   nothing is selected.
 *
 * Playlist mode (`3`, docs/design.md §6.3) commands are all fire-and-launch,
 * like [onScan]/[onAddRoot]: the callback kicks off a suspend
 * operation (through `QueueController`/`PlaylistViewModel`) and this method
 * returns an immediate, optimistic [Echo]; the real result (success or an
 * `E37`/`E32`-style error) arrives moments later via `playbackEcho`/
 * `playlistEcho`, same pattern as `LibraryViewModel.scanEcho`.
 */
class CommandRouter(
    private val actions: PlayerActions,
    private val switchMode: (Int) -> Boolean,
    private val onQuit: () -> Unit,
    private val onScan: () -> Unit = {},
    private val onAddRoot: () -> Unit = {},
    private val onListRoots: () -> Unit = {},
    private val onRemoveRoot: (number: Int) -> RemoveRootResult = { RemoveRootResult.Unknown },
    private val onQueueAddSelection: () -> String? = { null },
    private val onWrite: (String?) -> Unit = {},
    private val onCreateBranch: (String) -> Unit = {},
    private val onCheckout: (target: String, force: Boolean) -> Unit = { _, _ -> },
    private val onRemoveSelected: () -> Unit = {},
    private val onLog: () -> Unit = {},
    private val onDiff: (String) -> Unit = {},
    private val onRenamePlaylist: (String) -> Unit = {},
    private val onDeletePlaylist: (name: String, force: Boolean) -> Unit = { _, _ -> },
    /** The action row's `▶ tocar` (docs/design.md §5.1): if a queue row is selected, returns the [Echo] for jumping playback to it; `null` falls back to the generic resume below. */
    private val onPlaySelectedQueueItem: () -> Echo? = { null },
    /** The action row's `↑`/`↓ mover` (docs/design.md §5.1), fire-and-launch like the other playlist-mode commands. */
    private val onMoveSelected: (MoveDirection) -> Unit = {},
    /** The action row's `+ adicionar a…` (docs/design.md §5.1): [target] is `"queue"` or a playlist name, resolved asynchronously — same optimistic-echo pattern as [onCheckout]/[onDiff]. */
    private val onAddTo: (target: String) -> Unit = {},
    /** The playlist `⋯` menu's `duplicar` (docs/design.md §6.3) on the *checked-out* playlist; the menu itself (any playlist row) calls `QueueController.duplicatePlaylist` directly instead, since it already has that row's id. */
    private val onDuplicatePlaylist: (newName: String) -> Unit = {},
    /** `:set key=valor` for a config key (docs/design.md §6.9) — `ConfigCommands.set` in the app. */
    private val onSetOption: (key: String, value: String) -> Echo = { key, _ -> ConfigCommands.unknownOption(key) },
    /** `:set key?` — `ConfigCommands.query` in the app. */
    private val onQueryOption: (key: String) -> Echo = { key -> ConfigCommands.unknownOption(key) },
    /** `:set all&` — opens the restore-defaults confirmation; nothing is reset until it's confirmed. */
    private val onRequestReset: () -> Unit = {},
    /** `:theme`/`:viz` with no argument — opens mode `C`'s picker for that key. */
    private val onOpenOptionPicker: (key: String) -> Unit = {},
    /**
     * `:lyrics offset` (docs/design.md §6.6): [ms] is a delta when [relative],
     * else the new value. Returns the resulting user offset, or `null` when
     * the current track has no synced lyrics to shift.
     */
    private val onLyricsOffset: (ms: Long, relative: Boolean) -> Long? = { _, _ -> null },
    /** `:history clear` — opens the delete-history confirmation; nothing is deleted until it's confirmed. */
    private val onRequestClearHistory: () -> Unit = {},
    /**
     * `:stats [period | top kind]` (docs/design.md §6.8): applies whichever
     * argument was given, before the router switches to mode `8`.
     */
    private val onStats: (period: StatsPeriod?, topKind: StatsTopKind?) -> Unit = { _, _ -> },
    /** `:about` (docs/design.md §6.9): mode `C` should open at `[sobre]`; called once the router has switched to it. */
    private val onAbout: () -> Unit = {},
    /** `:kill <n>` (docs/design.md §6.7) — `JobRegistry.kill` in the app. */
    private val onKill: (job: Int) -> KillResult = { KillResult.Unknown },
    /** `:messages`: shows the list, if there is anything in it, and returns how many files it has. */
    private val onMessages: () -> Int = { 0 },
    /** `:export` and `:import!`: each opens the system's file picker. */
    private val onExport: () -> Unit = {},
    private val onImport: () -> Unit = {},
    /** `:relink`: lists the missing tracks. How many there are, or that there are none, arrives as its own echo. */
    private val onRelink: () -> Unit = {},
    /** `:wallpaper pick [player]`: opens the photo picker. */
    private val onPickWallpaper: (player: Boolean) -> Unit = {},
    /** `:viz full`, and the home's `⤢`: shows the visualizer in full screen, without leaving the mode. */
    private val onVizFullScreen: () -> Unit = {},
    /** `:help`: shows [HelpText]. */
    private val onHelp: () -> Unit = {},
    /** `:lock`/`:unlock` (docs/design.md §3.2). */
    private val onLock: (locked: Boolean) -> Unit = {},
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

    /** A swipe on the player's cover (docs/design.md §6.2): the echo also says what was done. */
    fun nextBySwipe(): Echo = next().copy(gesture = "← swipe na capa")
    fun previousBySwipe(): Echo = previous().copy(gesture = "→ swipe na capa")

    fun togglePlayPause(): Echo = dispatch("toggle")
    fun switchToMode(number: Int): Echo = dispatch(ModeRegistry.tokenOf(number))
    fun quit(): Echo = dispatch("q")
    fun seek(ms: Long): Echo = dispatch("seek ${formatSeekArg(ms)}")

    /**
     * Seeks to exactly [ms] (tapping a lyrics line, docs/design.md §6.6),
     * echoing the same `: seek m:ss` as [seek] — which goes through the
     * typed `m:ss` text and so lands on a whole second, before a line that
     * starts at e.g. 1:12.80.
     */
    fun seekExact(ms: Long, shownMs: Long = ms): Echo {
        actions.seekTo(ms)
        // [shownMs]: the line's own time as the pane prints it, so the echo matches what was tapped
        // even when an offset moves the real target a few ms earlier.
        val label = formatSeekArg(shownMs)
        return Echo(": seek $label", "posição $label")
    }
    fun lyricsOffset(deltaMs: Long): Echo = dispatch("lyrics offset ${formatSignedMs(deltaMs)}")
    fun resetLyricsOffset(): Echo = dispatch("lyrics offset 0")
    fun setVolume(percent: Int): Echo = dispatch("vol $percent")
    fun cycleRepeat(): Echo = dispatch("repeat")
    fun toggleShuffle(): Echo = dispatch("shuffle")
    fun setVizStyle(style: VizStyle): Echo = setOption("viz", style.token)
    fun vizFullScreen(): Echo = dispatch("viz full")
    fun scan(): Echo = dispatch("scan")
    fun queueAddSelection(): Echo = dispatch("queue add")
    fun write(message: String? = null): Echo = dispatch("w ${message.orEmpty()}".trimEnd())
    fun createBranch(name: String): Echo = dispatch("branch $name")
    fun checkout(target: String, force: Boolean = false): Echo = dispatch("co${if (force) "!" else ""} $target")
    fun removeSelected(): Echo = dispatch("rm")
    fun log(): Echo = dispatch("log")
    fun diff(name: String): Echo = dispatch("diff $name")
    fun renamePlaylist(newName: String): Echo = dispatch("rename $newName")
    fun deletePlaylist(name: String, force: Boolean = false): Echo = dispatch("delete${if (force) "!" else ""} $name")
    fun playSelected(): Echo = dispatch("play")
    fun moveSelected(direction: MoveDirection): Echo = dispatch("mv ${direction.token()}")
    fun addTo(target: String): Echo = dispatch("add-to $target")
    fun duplicatePlaylist(newName: String): Echo = dispatch("dup $newName")
    fun setOption(key: String, value: String): Echo = dispatch("set $key=$value")
    fun queryOption(key: String): Echo = dispatch("set $key?")
    fun resetConfig(): Echo = dispatch("set all&")
    fun clearHistory(): Echo = dispatch("history clear")
    fun statsPeriod(period: StatsPeriod): Echo = dispatch("stats ${period.token}")
    fun statsTop(kind: StatsTopKind): Echo = dispatch("stats top ${kind.token}")

    fun about(): Echo = dispatch("about")

    fun lock(): Echo = dispatch("lock")
    fun unlock(): Echo = dispatch("unlock")
    fun messages(): Echo = dispatch("messages")

    fun kill(job: Int): Echo = dispatch("kill $job")

    private fun run(command: Command, trimmedInput: String): Echo = when (command) {
        is Command.SwitchMode -> {
            if (switchMode(command.number)) {
                val label = ModeRegistry.labelOf(command.number) ?: command.number.toString()
                Echo(commandText = ": ${ModeRegistry.tokenOf(command.number)}", announcement = "modo $label")
            } else {
                unknownCommandEcho(trimmedInput)
            }
        }
        Command.Play -> onPlaySelectedQueueItem() ?: run { actions.play(); Echo(": play", "reproduzindo") }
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
            // Echoes what actually got applied, never the raw request (docs/design.md
            // §6.2 4d-fix) -- the real stream only has a handful of discrete steps, so
            // the requested percent can land on a different one.
            val applied = actions.setVolumePercent(command.percent)
            Echo(": vol $applied", "volume $applied por cento")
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
        Command.Quit -> { onQuit(); Echo(": q", "modo ishell") }
        Command.Scan -> { onScan(); Echo(": scan", "escaneando biblioteca") }
        Command.AddRoot -> { onAddRoot(); Echo(": library add", "escolher pasta") }
        Command.ListRoots -> { onListRoots(); Echo(": library ls", "pastas da biblioteca") }
        is Command.RemoveRoot -> when (val result = onRemoveRoot(command.number)) {
            is RemoveRootResult.Removed -> Echo(": library rm ${command.number} · ${result.name}", "${result.name} saiu da biblioteca; os arquivos continuam lá")
            RemoveRootResult.Default -> {
                val text = "a raiz 1 é a padrão e não sai"
                Echo(": $text", text, isWarn = true)
            }
            RemoveRootResult.Unknown ->
                Echo("E474: Invalid argument: library rm ${command.number}", "não existe a raiz ${command.number}", isError = true)
        }
        Command.QueueAddSelection -> {
            val title = onQueueAddSelection()
            if (title != null) {
                Echo(": queue add $title", "$title adicionado à fila")
            } else {
                Echo(": queue add", "nada selecionado para adicionar à fila")
            }
        }
        is Command.Write -> {
            onWrite(command.message)
            Echo(": w ${command.message.orEmpty()}".trimEnd(), "commitando")
        }
        is Command.CreateBranch -> {
            onCreateBranch(command.name)
            Echo(": branch ${command.name}", "criando playlist ${command.name}")
        }
        is Command.Checkout -> {
            onCheckout(command.target, command.force)
            val prefix = if (command.force) ": co!" else ": co"
            Echo("$prefix ${command.target}", "mudando para ${command.target}")
        }
        Command.RemoveSelected -> {
            onRemoveSelected()
            Echo(": rm", "removendo item da fila")
        }
        Command.Log -> {
            onLog()
            Echo(": log", "histórico da playlist")
        }
        is Command.Diff -> {
            onDiff(command.name)
            Echo(": diff ${command.name}", "comparando com ${command.name}")
        }
        is Command.RenamePlaylist -> {
            onRenamePlaylist(command.newName)
            Echo(": rename ${command.newName}", "renomeando para ${command.newName}")
        }
        is Command.DeletePlaylist -> {
            if (command.force) {
                onDeletePlaylist(command.name, true)
                Echo(": delete! ${command.name}", "apagando ${command.name}")
            } else {
                Echo(
                    commandText = "use :delete! ${command.name} para confirmar",
                    announcement = "confirme com delete forçado para apagar ${command.name}",
                    isWarn = true,
                )
            }
        }
        is Command.MoveSelected -> {
            onMoveSelected(command.direction)
            val token = command.direction.token()
            val announcement = if (command.direction == MoveDirection.Up) "item movido para cima" else "item movido para baixo"
            Echo(": mv $token", announcement)
        }
        is Command.AddTo -> {
            onAddTo(command.target)
            Echo(": add-to ${command.target}", "adicionando a ${command.target}")
        }
        is Command.SetOption -> onSetOption(command.key, command.value)
        is Command.QueryOption -> onQueryOption(command.key)
        is Command.OpenOptionPicker -> {
            onOpenOptionPicker(command.key)
            Echo(": ${command.key}", "escolher ${command.key}")
        }
        Command.ResetConfig -> {
            onRequestReset()
            Echo(": set all&", "confirme para restaurar os padrões")
        }
        is Command.LyricsOffset -> {
            val typed = if (command.relative) formatSignedMs(command.ms) else command.ms.toString()
            val result = onLyricsOffset(command.ms, command.relative)
            when {
                result == null -> Echo(
                    commandText = ": lyrics offset $typed · sem letra sincronizada",
                    announcement = "sem letra sincronizada para ajustar",
                    isWarn = true,
                )
                command.relative -> Echo(
                    commandText = ": lyrics offset $typed → ${formatSignedMs(result)} ms",
                    announcement = "offset da letra ${formatSignedMs(result)} milissegundos",
                )
                else -> Echo(
                    commandText = ": lyrics offset $typed",
                    announcement = if (result == 0L) "offset da letra zerado" else "offset da letra ${formatSignedMs(result)} milissegundos",
                )
            }
        }
        Command.ClearHistory -> {
            onRequestClearHistory()
            Echo(": history clear", "confirme para apagar o histórico")
        }
        is Command.DuplicatePlaylist -> {
            onDuplicatePlaylist(command.newName)
            Echo(": dup ${command.newName}", "duplicando para ${command.newName}")
        }
        is Command.Stats -> {
            onStats(command.period, command.topKind)
            if (!switchMode(ModeRegistry.STATS)) {
                unknownCommandEcho(trimmedInput)
            } else {
                when {
                    command.period != null -> Echo(": stats ${command.period.token}", "stats, período ${command.period.token}")
                    command.topKind != null -> Echo(": stats top ${command.topKind.token}", "stats, top ${command.topKind.token}")
                    else -> Echo(": stats", "modo stats")
                }
            }
        }
        Command.Monitor -> {
            if (switchMode(ModeRegistry.MONITOR)) Echo(": monitor", "modo monitor") else unknownCommandEcho(trimmedInput)
        }
        Command.About -> {
            if (switchMode(ModeRegistry.CONFIG)) {
                onAbout()
                Echo(": about", "modo config, sobre o ishell")
            } else {
                unknownCommandEcho(trimmedInput)
            }
        }
        Command.Messages -> when (val count = onMessages()) {
            0 -> Echo(": messages · nenhuma", "nenhum arquivo com erro")
            1 -> Echo(": messages", "1 arquivo não lido")
            else -> Echo(": messages", "$count arquivos não lidos")
        }
        Command.Export -> { onExport(); Echo(": export", "escolha onde salvar") }
        is Command.Import ->
            if (command.force) {
                onImport()
                Echo(": import!", "escolha o arquivo exportado")
            } else {
                Echo(
                    commandText = "use :import! para confirmar · troca tudo pelo arquivo",
                    announcement = "importar troca playlists, histórico e config pelos do arquivo; confirme com import forçado",
                    isWarn = true,
                )
            }
        Command.Relink -> { onRelink(); Echo(": relink", "procurando faixas sumidas") }
        is Command.PickWallpaper -> {
            onPickWallpaper(command.player)
            if (command.player) Echo(": wallpaper pick player", "escolha uma imagem para o player") else Echo(": wallpaper pick", "escolha uma imagem")
        }
        Command.VizFullScreen -> { onVizFullScreen(); Echo(": viz full", "visualizador em tela cheia") }
        Command.Lock -> { onLock(true); Echo(": lock", "tela travada") }
        Command.Unlock -> { onLock(false); Echo(": unlock", "tela destravada") }
        Command.Help -> { onHelp(); Echo(": help", "lista de comandos") }
        is Command.Kill -> when (onKill(command.job)) {
            KillResult.Killed -> Echo(": kill ${command.job}", "job ${command.job} parado")
            KillResult.NotKillable -> {
                val text = "job ${command.job} não pode ser parado"
                Echo(": $text", text, isWarn = true)
            }
            KillResult.Unknown -> Echo("E474: Invalid argument: kill ${command.job}", "não existe o job ${command.job}", isError = true)
        }
        is Command.BadArgument -> Echo(
            commandText = "${command.error}: ${command.argument}",
            announcement = "argumento inválido: ${command.argument}",
            isError = true,
        )
    }

    private fun unknownCommandEcho(raw: String): Echo = Echo(
        commandText = "E492: Not an editor command: $raw",
        announcement = "comando inválido: $raw",
        isError = true,
    )
}

private fun MoveDirection.token(): String = when (this) {
    MoveDirection.Up -> "up"
    MoveDirection.Down -> "down"
}

/** `+120`, `-80`, `0` — how the lyrics offset is typed and shown (docs/design.md §6.6). */
fun formatSignedMs(ms: Long): String = if (ms > 0) "+$ms" else ms.toString()

/** `"m:ss"`, matching `:seek`'s own argument syntax (docs/design.md §6.2). */
private fun formatSeekArg(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "$minutes:%02d".format(seconds)
}
