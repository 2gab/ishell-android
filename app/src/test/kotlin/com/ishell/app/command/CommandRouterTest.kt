// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

import com.ishell.app.lock.TouchLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeActions(private var playing: Boolean = false) : PlayerActions {
    var played = false
    var paused = false
    var toggled = false
    var nextCount = 0
    var previousCount = 0
    var seekedToMs: Long? = null
    var volumePercent: Int? = null
    private var repeatMode = RepeatMode.Off
    private var shuffleEnabled = false

    override fun play() { played = true; playing = true }
    override fun pause() { paused = true; playing = false }
    override fun togglePlayPause() { toggled = true; playing = !playing }
    override fun next() { nextCount++ }
    override fun previous() { previousCount++ }
    override fun isPlaying(): Boolean = playing
    override fun seekTo(ms: Long) { seekedToMs = ms }
    override fun setVolumePercent(percent: Int): Int { volumePercent = percent; return percent }
    override fun cycleRepeat(): RepeatMode { repeatMode = repeatMode.next(); return repeatMode }
    override fun toggleShuffle(): Boolean { shuffleEnabled = !shuffleEnabled; return shuffleEnabled }
}

class CommandRouterTest {

    private lateinit var actions: FakeActions
    private var currentMode = 1
    private val existingModes = setOf(1, 2)
    private lateinit var router: CommandRouter

    @Before
    fun setUp() {
        actions = FakeActions()
        currentMode = 1
        router = CommandRouter(
            actions = actions,
            switchMode = { number ->
                if (number in existingModes) { currentMode = number; true } else false
            },
            onQuit = { currentMode = 1 },
        )
    }

    @Test
    fun `switching to an existing mode updates mode and echoes it`() {
        val echo = router.dispatch(":2")
        assertEquals(2, currentMode)
        assertEquals(": 2", echo.commandText)
        assertFalse(echo.isError)
        assertTrue(echo.announcement.contains("player"))
    }

    @Test
    fun `switching to a non-existent mode echoes a vim-style E492 error`() {
        val echo = router.dispatch(":3")
        assertEquals(1, currentMode) // unchanged
        assertEquals("E492: Not an editor command: 3", echo.commandText)
        assertTrue(echo.isError)
    }

    @Test
    fun `unknown command text echoes E492 with the raw text`() {
        val echo = router.dispatch(":frobnicate")
        assertEquals("E492: Not an editor command: frobnicate", echo.commandText)
        assertTrue(echo.isError)
    }

    @Test
    fun `playback commands run the matching action and echo a human announcement`() {
        assertEquals("próxima faixa", router.dispatch(":next").announcement)
        assertEquals(1, actions.nextCount)

        assertEquals("faixa anterior", router.dispatch(":prev").announcement)
        assertEquals(1, actions.previousCount)

        assertTrue(router.dispatch(":toggle").announcement in setOf("reproduzindo", "pausado"))
        assertTrue(actions.toggled)
    }

    @Test
    fun `toggle echoes the real resulting effect, not the literal toggle text`() {
        // Starts paused (FakeActions default) -- toggling plays.
        val toPlay = router.dispatch(":toggle")
        assertEquals(": play", toPlay.commandText)
        assertEquals("reproduzindo", toPlay.announcement)
        assertTrue(actions.toggled)

        // Now playing -- toggling again pauses.
        val toPause = router.dispatch(":toggle")
        assertEquals(": pause", toPause.commandText)
        assertEquals("pausado", toPause.announcement)
    }

    @Test
    fun `gesture toggle also echoes the real resulting effect`() {
        val echo = router.togglePlayPause()
        assertEquals(": play", echo.commandText)
        assertEquals("reproduzindo", echo.announcement)
    }

    @Test
    fun `q always returns to mode 1`() {
        router.dispatch(":2")
        assertEquals(2, currentMode)
        val echo = router.dispatch(":q")
        assertEquals(1, currentMode)
        assertEquals(": q", echo.commandText)
    }

    @Test
    fun `seek dispatches the parsed ms and echoes m colon ss`() {
        val echo = router.dispatch(":seek 1:23")
        assertEquals(83_000L, actions.seekedToMs)
        assertEquals(": seek 1:23", echo.commandText)
        assertEquals("posição 1:23", echo.announcement)
    }

    @Test
    fun `vol dispatches the percent and echoes it`() {
        val echo = router.dispatch(":vol 42")
        assertEquals(42, actions.volumePercent)
        assertEquals(": vol 42", echo.commandText)
        assertEquals("volume 42 por cento", echo.announcement)
    }

    @Test
    fun `vol out of range is an unknown command`() {
        val echo = router.dispatch(":vol 101")
        assertTrue(echo.isError)
        assertEquals(null, actions.volumePercent)
    }

    @Test
    fun `repeat cycles off to all to one`() {
        assertEquals(": repeat all", router.dispatch(":repeat").commandText)
        assertEquals(": repeat one", router.dispatch(":repeat").commandText)
        assertEquals(": repeat off", router.dispatch(":repeat").commandText)
    }

    @Test
    fun `shuffle toggles and echoes the new state`() {
        val on = router.dispatch(":shuffle")
        assertEquals(": shuffle on", on.commandText)
        val off = router.dispatch(":shuffle")
        assertEquals(": shuffle off", off.commandText)
    }

    @Test
    fun `theme shortcut goes through the same set handler, bare theme opens the picker`() {
        val calls = mutableListOf<String>()
        val themeRouter = CommandRouter(
            actions = actions,
            switchMode = { true },
            onQuit = {},
            onSetOption = { key, value -> calls += "set $key=$value"; Echo(": set $key=$value", "ok") },
            onOpenOptionPicker = { key -> calls += "open $key" },
        )
        assertEquals(": set theme=gruvbox", themeRouter.dispatch(":theme gruvbox").commandText)
        assertEquals(": theme", themeRouter.dispatch(":theme").commandText)
        assertEquals(": viz", themeRouter.dispatch(":viz").commandText)
        assertEquals(listOf("set theme=gruvbox", "open theme", "open viz"), calls)
    }

    @Test
    fun `set and set-question go to the config handlers with key and value`() {
        val calls = mutableListOf<String>()
        val configRouter = CommandRouter(
            actions = actions,
            switchMode = { true },
            onQuit = {},
            onSetOption = { key, value -> calls += "set $key=$value"; Echo(": set $key=$value", "ok") },
            onQueryOption = { key -> calls += "query $key"; Echo(": $key=13", "ok") },
        )
        assertEquals(": set font=14", configRouter.dispatch(":set font=14").commandText)
        assertEquals(": font=13", configRouter.dispatch(":set font?").commandText)
        assertEquals(configRouter.dispatch(":set autosave=off"), configRouter.setOption("autosave", "off"))
        assertEquals(listOf("set font=14", "query font", "set autosave=off", "set autosave=off"), calls)
    }

    @Test
    fun `without config handlers every option is unknown`() {
        val echo = router.dispatch(":set font=14")
        assertTrue(echo.isError)
        assertEquals("E518: Unknown option: font", echo.commandText)
    }

    @Test
    fun `set all ampersand only asks for confirmation`() {
        var requested = 0
        val resetRouter = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onRequestReset = { requested++ })
        val echo = resetRouter.dispatch(":set all&")
        assertEquals(1, requested)
        assertEquals(": set all&", echo.commandText)
        assertFalse(echo.isError)
        assertEquals(echo, resetRouter.resetConfig())
    }

    @Test
    fun `history clear only asks for confirmation`() {
        var requested = 0
        val historyRouter = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onRequestClearHistory = { requested++ })
        val echo = historyRouter.dispatch(":history clear")
        assertEquals(1, requested)
        assertEquals(": history clear", echo.commandText)
        assertFalse(echo.isError)
        assertTrue(historyRouter.dispatch(":history").isError)
        assertTrue(historyRouter.dispatch(":history wipe").isError)
        assertEquals(1, requested)
        assertEquals(echo, historyRouter.clearHistory())
        assertEquals(2, requested)
    }

    @Test
    fun `c switches to mode C and echoes its letter`() {
        var switched: Int? = null
        val modeRouter = CommandRouter(actions = actions, switchMode = { switched = it; true }, onQuit = {})
        val echo = modeRouter.dispatch(":c")
        assertEquals(com.ishell.app.modes.ModeRegistry.CONFIG, switched)
        assertEquals(": c", echo.commandText)
        assertEquals("modo config", echo.announcement)
        assertEquals(echo, modeRouter.switchToMode(com.ishell.app.modes.ModeRegistry.CONFIG))
        assertEquals(echo, modeRouter.dispatch(":config"))
    }

    @Test
    fun `gesture convenience methods echo the same command a typed input would`() {
        val typed = router.dispatch(":next")
        val gesture = router.next()
        assertEquals(typed.commandText, gesture.commandText)
        assertEquals(typed.announcement, gesture.announcement)
        assertEquals(2, actions.nextCount)
    }

    @Test
    fun `seek and setVolume gesture methods echo the same text dispatch would`() {
        assertEquals(router.dispatch(":seek 2:05").commandText, router.seek(125_000).commandText)
        assertEquals(router.dispatch(":vol 10").commandText, router.setVolume(10).commandText)
    }

    @Test
    fun `scan and add-folder run their callback and echo a fixed message`() {
        var scanned = false
        var folderRequested = false
        val libRouter = CommandRouter(
            actions = actions,
            switchMode = { it in existingModes },
            onQuit = {},
            onScan = { scanned = true },
            onAddRoot = { folderRequested = true },
        )

        val scanEcho = libRouter.dispatch(":scan")
        assertTrue(scanned)
        assertEquals(": scan", scanEcho.commandText)

        val addFolderEcho = libRouter.dispatch(":add-folder")
        assertTrue(folderRequested)
        assertEquals(": library add", addFolderEcho.commandText)
    }

    @Test
    fun `library handles its roots, and bare goes to the mode`() {
        val modes = mutableListOf<Int>()
        var listed = 0
        val libRouter = CommandRouter(
            actions = actions,
            switchMode = { modes += it; true },
            onQuit = {},
            onListRoots = { listed++ },
            onRemoveRoot = { number ->
                when (number) {
                    1 -> RemoveRootResult.Default
                    2 -> RemoveRootResult.Removed("Music/vinis")
                    else -> RemoveRootResult.Unknown
                }
            },
        )
        libRouter.dispatch(":library")
        assertEquals(listOf(4), modes)
        assertEquals(": library ls", libRouter.dispatch(":library ls").commandText)
        assertEquals(1, listed)
        assertEquals(": library rm 2 · Music/vinis", libRouter.dispatch(":library rm 2").commandText)
        assertTrue(libRouter.dispatch(":library rm 1").isWarn)
        assertEquals("E474: Invalid argument: library rm 9", libRouter.dispatch(":library rm 9").commandText)
        assertEquals("E474: Invalid argument: library rm x", libRouter.dispatch(":library rm x").commandText)
        assertEquals("E471: Argument required: library rm", libRouter.dispatch(":library rm").commandText)
    }

    @Test
    fun `queue add selection echoes the title, or a fallback when nothing is selected`() {
        val withSelection = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onQueueAddSelection = { "Digital Love" })
        val added = withSelection.dispatch(":queue add")
        assertEquals(": queue add Digital Love", added.commandText)
        assertEquals("Digital Love adicionado à fila", added.announcement)

        val withoutSelection = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onQueueAddSelection = { null })
        val notAdded = withoutSelection.dispatch(":queue add")
        assertEquals(": queue add", notAdded.commandText)
        assertFalse(notAdded.isError)
    }

    @Test
    fun `w runs onWrite and echoes an optimistic ack, with or without a message`() {
        var written: String? = "unset"
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onWrite = { written = it })

        assertEquals(": w", router.dispatch(":w").commandText)
        assertEquals(null, written)

        assertEquals(": w add Crescendolls", router.dispatch(":w add Crescendolls").commandText)
        assertEquals("add Crescendolls", written)
    }

    @Test
    fun `branch runs onCreateBranch and echoes it`() {
        var created: String? = null
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onCreateBranch = { created = it })
        val echo = router.dispatch(":branch road-trip")
        assertEquals("road-trip", created)
        assertEquals(": branch road-trip", echo.commandText)
    }

    @Test
    fun `checkout runs onCheckout with the parsed force flag and echoes it`() {
        var target: String? = null
        var forced: Boolean? = null
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onCheckout = { t, f -> target = t; forced = f })

        val plain = router.dispatch(":co road-trip")
        assertEquals("road-trip", target)
        assertEquals(false, forced)
        assertEquals(": co road-trip", plain.commandText)

        val forcedEcho = router.dispatch(":co! road-trip")
        assertEquals(true, forced)
        assertEquals(": co! road-trip", forcedEcho.commandText)
    }

    @Test
    fun `rm and log run their callbacks and echo a fixed message`() {
        var removed = false
        var logged = false
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onRemoveSelected = { removed = true }, onLog = { logged = true })

        assertEquals(": rm", router.dispatch(":rm").commandText)
        assertTrue(removed)
        assertEquals(": log", router.dispatch(":log").commandText)
        assertTrue(logged)
    }

    @Test
    fun `diff and rename run their callbacks and echo the argument`() {
        var diffed: String? = null
        var renamed: String? = null
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onDiff = { diffed = it }, onRenamePlaylist = { renamed = it })

        assertEquals(": diff focus", router.dispatch(":diff focus").commandText)
        assertEquals("focus", diffed)
        assertEquals(": rename summer-mix", router.dispatch(":rename summer-mix").commandText)
        assertEquals("summer-mix", renamed)
    }

    @Test
    fun `delete without force asks for confirmation and does not call onDeletePlaylist`() {
        var deleted: Pair<String, Boolean>? = null
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onDeletePlaylist = { name, force -> deleted = name to force })

        val echo = router.dispatch(":delete focus")
        assertEquals(null, deleted)
        assertTrue(echo.commandText.contains("delete! focus"))
        assertFalse(echo.isError)

        val forced = router.dispatch(":delete! focus")
        assertEquals("focus" to true, deleted)
        assertEquals(": delete! focus", forced.commandText)
    }

    @Test
    fun `play without a selected queue item falls back to the generic resume`() {
        val echo = router.dispatch(":play")
        assertEquals(": play", echo.commandText)
        assertEquals("reproduzindo", echo.announcement)
        assertTrue(actions.played)
    }

    @Test
    fun `play with a selected queue item uses onPlaySelectedQueueItem instead of the generic resume`() {
        val router = CommandRouter(
            actions = actions,
            switchMode = { true },
            onQuit = {},
            onPlaySelectedQueueItem = { Echo(": play Digital Love", "tocando Digital Love") },
        )
        val echo = router.dispatch(":play")
        assertEquals(": play Digital Love", echo.commandText)
        assertFalse(actions.played)
    }

    @Test
    fun `mv runs onMoveSelected with the parsed direction and echoes it`() {
        var moved: MoveDirection? = null
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onMoveSelected = { moved = it })

        assertEquals(": mv up", router.dispatch(":mv up").commandText)
        assertEquals(MoveDirection.Up, moved)
        assertEquals(": mv down", router.dispatch(":mv down").commandText)
        assertEquals(MoveDirection.Down, moved)
    }

    @Test
    fun `add-to runs onAddTo with the target and echoes it`() {
        var target: String? = null
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onAddTo = { target = it })
        val echo = router.dispatch(":add-to road-trip")
        assertEquals("road-trip", target)
        assertEquals(": add-to road-trip", echo.commandText)
    }

    @Test
    fun `dup runs onDuplicatePlaylist with the new name and echoes it`() {
        var newName: String? = null
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onDuplicatePlaylist = { newName = it })
        val echo = router.dispatch(":dup road-trip-copy")
        assertEquals("road-trip-copy", newName)
        assertEquals(": dup road-trip-copy", echo.commandText)
    }

    @Test
    fun `gesture convenience methods for play, mv, add-to and dup echo the same text dispatch would`() {
        var moved: MoveDirection? = null
        var target: String? = null
        var newName: String? = null
        val router = CommandRouter(
            actions = actions,
            switchMode = { true },
            onQuit = {},
            onMoveSelected = { moved = it },
            onAddTo = { target = it },
            onDuplicatePlaylist = { newName = it },
        )

        assertEquals(router.dispatch(":mv up").commandText, router.moveSelected(MoveDirection.Up).commandText)
        assertEquals(MoveDirection.Up, moved)
        assertEquals(router.dispatch(":add-to queue").commandText, router.addTo("queue").commandText)
        assertEquals("queue", target)
        assertEquals(router.dispatch(":dup road-trip-copy").commandText, router.duplicatePlaylist("road-trip-copy").commandText)
        assertEquals("road-trip-copy", newName)
    }

    private fun lyricsRouter(result: (Long, Boolean) -> Long?): CommandRouter = CommandRouter(
        actions = actions,
        switchMode = { number -> currentMode = number; true },
        onQuit = {},
        onLyricsOffset = result,
    )

    @Test
    fun `lyrics and 6 open the lyrics mode with the same echo`() {
        val router = lyricsRouter { _, _ -> null }
        assertEquals(": 6", router.dispatch(":lyrics").commandText)
        assertEquals(6, currentMode)
        assertEquals(": 6", router.dispatch(":6").commandText)
        assertTrue(router.dispatch(":lyrics").announcement.contains("lyrics"))
    }

    @Test
    fun `lyrics offset echoes the step and the resulting value`() {
        var offset = 20L
        val router = lyricsRouter { ms, relative -> (if (relative) offset + ms else ms).also { offset = it } }
        val echo = router.dispatch(":lyrics offset +100")
        assertEquals(": lyrics offset +100 → +120 ms", echo.commandText)
        assertFalse(echo.isError)
        assertEquals(": lyrics offset -100 → +20 ms", router.lyricsOffset(-100).commandText)
        assertEquals(": lyrics offset 0", router.resetLyricsOffset().commandText)
        assertEquals(0L, offset)
    }

    @Test
    fun `lyrics offset without synced lyrics warns instead of pretending`() {
        val echo = lyricsRouter { _, _ -> null }.dispatch(":lyrics offset +100")
        assertTrue(echo.isWarn)
        assertTrue(echo.commandText.contains("sem letra sincronizada"))
    }

    @Test
    fun `seekExact seeks to the exact ms and echoes the line's time`() {
        val echo = router.seekExact(71_880, shownMs = 72_000)
        assertEquals(71_880L, actions.seekedToMs)
        assertEquals(": seek 1:12", echo.commandText)
        assertEquals(router.dispatch(":seek 1:12").commandText, echo.commandText)
    }

    @Test
    fun `messages and help open their lists`() {
        var unreadable = 0
        var helpShown = false
        val router = CommandRouter(actions, switchMode = { true }, onQuit = {}, onMessages = { unreadable }, onHelp = { helpShown = true })
        assertEquals(": messages · nenhuma", router.dispatch(":messages").commandText)
        unreadable = 2
        assertEquals("2 arquivos não lidos", router.dispatch(":messages").announcement)
        assertEquals(": help", router.dispatch(":help").commandText)
        assertTrue(helpShown)
        assertEquals("E474: Invalid argument: help me", router.dispatch(":help me").commandText)
    }

    @Test
    fun `relink opens its list, and takes no argument`() {
        var opened = 0
        val router = CommandRouter(actions, switchMode = { true }, onQuit = {}, onRelink = { opened++ })
        assertEquals(": relink", router.dispatch(":relink").commandText)
        assertEquals("E474: Invalid argument: relink all", router.dispatch(":relink all").commandText)
        assertEquals(1, opened)
    }

    @Test
    fun `wallpaper pick opens the picker, anything else doesn't`() {
        val picked = ArrayList<Boolean>()
        val router = CommandRouter(actions, switchMode = { true }, onQuit = {}, onPickWallpaper = { player -> picked += player })
        assertEquals(": wallpaper pick", router.dispatch(":wallpaper pick").commandText)
        assertEquals(": wallpaper pick player", router.dispatch(":wallpaper pick player").commandText)
        assertEquals("for the general one, then for the player's", listOf(false, true), picked)
        assertEquals("E471: Argument required: wallpaper", router.dispatch(":wallpaper").commandText)
        assertEquals("E474: Invalid argument: wallpaper mine", router.dispatch(":wallpaper mine").commandText)
        assertEquals("E474: Invalid argument: wallpaper pick home", router.dispatch(":wallpaper pick home").commandText)
        assertEquals(2, picked.size)
    }

    @Test
    fun `viz full opens the visualizer without changing mode`() {
        var opened = 0
        var switched = 0
        val router = CommandRouter(actions, switchMode = { switched++; true }, onQuit = {}, onVizFullScreen = { opened++ })
        assertEquals(": viz full", router.dispatch(":viz full").commandText)
        assertEquals(": viz full", router.vizFullScreen().commandText)
        assertEquals(2, opened)
        assertEquals(0, switched)
    }

    @Test
    fun `lock and unlock drive the touch lock`() {
        val lock = TouchLock()
        val router = CommandRouter(actions, switchMode = { true }, onQuit = {}, onLock = { if (it) lock.lock() else lock.unlock() })
        assertEquals(": lock", router.dispatch(":lock").commandText)
        assertTrue(lock.locked.value)
        assertEquals(": unlock", router.dispatch(":unlock").commandText)
        assertFalse(lock.locked.value)
    }

    @Test
    fun `help documents the lock's commands and says where unlock works`() {
        val help = HelpText.lines.associate { it.command to it.description }
        assertTrue(listOf(":lock", ":unlock", ":messages", ":set nick=2gab").all { it in help })
        assertTrue(help.getValue(":unlock").contains("teclado físico"))
    }

    @Test
    fun `the screen going off locks only when the option is on`() {
        val lock = TouchLock()
        lock.onScreenOff(enabled = false)
        assertFalse(lock.locked.value)
        lock.onScreenOff(enabled = true)
        assertTrue(lock.locked.value)
    }

    @Test
    fun `import only opens the picker once confirmed`() {
        val opened = ArrayList<String>()
        val router = CommandRouter(actions = actions, switchMode = { true }, onQuit = {}, onExport = { opened += "export" }, onImport = { opened += "import" })
        assertTrue(router.dispatch(":import").isWarn)
        assertEquals(emptyList<String>(), opened)
        assertEquals(": import!", router.dispatch(":import!").commandText)
        assertEquals(": export", router.dispatch(":export").commandText)
        assertTrue(router.dispatch(":import x").isError)
        assertEquals(listOf("import", "export"), opened)
    }
}
