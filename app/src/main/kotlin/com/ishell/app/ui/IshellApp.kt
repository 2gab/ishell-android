// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import com.ishell.app.BuildConfig
import com.ishell.app.IshellApplication
import com.ishell.app.PlayerViewModel
import com.ishell.app.command.CommandRouter
import com.ishell.app.backup.BackupException
import com.ishell.app.command.Echo
import com.ishell.app.command.HelpText
import com.ishell.app.command.MoveDirection
import com.ishell.app.config.ConfigCommands
import com.ishell.app.config.ConfigOption
import com.ishell.app.config.ConfigOptions
import com.ishell.app.config.ConfigStore
import com.ishell.app.config.IshellConfig
import com.ishell.app.history.RecentPlay
import com.ishell.app.history.RecentPlays
import com.ishell.app.library.LibraryCoverCache
import com.ishell.app.library.LibraryLevel
import com.ishell.app.library.LibraryViewModel
import com.ishell.app.lyrics.LyricsStyle
import com.ishell.app.lyrics.LyricsTimeline
import com.ishell.app.lyrics.LyricsViewModel
import com.ishell.app.modes.CheckoutTarget
import com.ishell.app.modes.ContextPanel
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.modes.ModeViewModel
import com.ishell.app.modes.PlaylistViewModel
import com.ishell.app.monitor.MonitorFormat
import com.ishell.app.monitor.MonitorViewModel
import com.ishell.app.queue.AddToResolution
import com.ishell.app.queue.AddToResolver
import com.ishell.app.stats.LibraryTarget
import com.ishell.app.stats.StatsClock
import com.ishell.app.stats.StatsViewModel
import com.ishell.app.ui.components.EchoLine
import com.ishell.app.ui.components.FullscreenEffect
import com.ishell.app.ui.components.ListPicker
import com.ishell.app.ui.components.LocalPictureWallpaper
import com.ishell.app.ui.components.LockHoldState
import com.ishell.app.ui.components.DEFAULT_ECHO
import com.ishell.app.ui.components.MODE_NAV_ECHO
import com.ishell.app.ui.components.ModeNavBar
import com.ishell.app.ui.components.Modeline
import com.ishell.app.ui.components.ModelineState
import com.ishell.app.ui.components.RelinkPicker
import com.ishell.app.ui.components.RofiPicker
import com.ishell.app.ui.components.RofiPickerChip
import com.ishell.app.ui.components.RofiPickerContext
import com.ishell.app.ui.components.RofiPickerEntry
import com.ishell.app.ui.components.RofiPickerEntryList
import com.ishell.app.ui.components.RofiPickerTextField
import com.ishell.app.ui.components.TabBar
import com.ishell.app.ui.components.ThemePaletteRow
import com.ishell.app.ui.components.TouchLockOverlay
import com.ishell.app.ui.components.VisualizerFullScreen
import com.ishell.app.ui.components.Wallpaper
import com.ishell.app.ui.components.WallpaperStyle
import com.ishell.app.ui.components.currentLyricsLine
import com.ishell.app.ui.components.matchesRofiFilter
import com.ishell.app.ui.components.cavaOver
import com.ishell.app.ui.components.modeSwipe
import com.ishell.app.ui.components.rememberSystemStatus
import com.ishell.app.ui.components.rememberTriadState
import com.ishell.app.ui.components.showsSystemWallpaper
import com.ishell.app.ui.components.wallpaperFor
import com.ishell.app.ui.modes.AboutInfo
import com.ishell.app.ui.modes.ConfigChoicePicker
import com.ishell.app.ui.modes.ConfigHistoryClearPicker
import com.ishell.app.ui.modes.ConfigMode
import com.ishell.app.ui.modes.ConfigResetPicker
import com.ishell.app.ui.modes.HomeGitPane
import com.ishell.app.ui.modes.HomeMonitorPane
import com.ishell.app.ui.modes.HomeQueue
import com.ishell.app.ui.modes.HomeQueuePane
import com.ishell.app.ui.modes.IshellHomeMode
import com.ishell.app.ui.modes.LibraryMode
import com.ishell.app.ui.modes.LyricsMode
import com.ishell.app.ui.modes.MonitorMode
import com.ishell.app.ui.modes.PlayerMode
import com.ishell.app.ui.modes.PlaylistMode
import com.ishell.app.ui.modes.StatsMode
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.app.ui.theme.IshellTokens
import com.ishell.app.wallpaper.UserImage
import com.ishell.player.VizStyle
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Display info for the `+ adicionar a…` [RofiPicker] (docs/design.md §5.1) — opened from mode 3's queue action row or mode 4's preview pane. */
private data class AddToContext(val title: String, val detail: String?, val coverUri: String?, val coverSeed: Int)

/**
 * App shell (docs/design.md §3): the tab bar, the current mode's panes over
 * the wallpaper, the modeline and the echo line. [ModeRegistry] is the
 * single source of truth for which modes exist.
 */
@UnstableApi // PlayerViewModel/PlayerMode are @UnstableApi (see their own KDoc).
@Composable
fun IshellApp(
    playerViewModel: PlayerViewModel,
    /** What a physical keyboard types outside any field (see `MainActivity.onKeyDown`). */
    typedChars: Flow<Char> = emptyFlow(),
    modeViewModel: ModeViewModel = viewModel(),
    libraryViewModel: LibraryViewModel = viewModel(),
    playlistViewModel: PlaylistViewModel = viewModel(),
    lyricsViewModel: LyricsViewModel = viewModel(),
    statsViewModel: StatsViewModel = viewModel(),
    monitorViewModel: MonitorViewModel = viewModel(),
) {
    val context = LocalContext.current
    val configStore = remember(context) { (context.applicationContext as IshellApplication).configStore }
    val config by configStore.config.collectAsState()
    // The theme picker's live preview (c2): shown instead of config.theme until it's
    // confirmed (then config catches up and this clears) or cancelled (cleared at once).
    var themePreview by remember { mutableStateOf<IshellConfig.Theme?>(null) }
    LaunchedEffect(config.theme, themePreview) {
        if (themePreview == config.theme) themePreview = null
    }
    IshellTheme(config, themePreview) {
        SystemBarsFollowTheme(showsWallpaper = config.showsSystemWallpaper)
        FullscreenEffect(config.fullscreen)
        val mode by modeViewModel.currentMode.collectAsState()
        val saveState by configStore.saveState.collectAsState()
        val uiState by playerViewModel.uiState.collectAsState()
        val vizStyle = config.viz
        val libraryUiState by libraryViewModel.uiState.collectAsState()
        val worktree by playerViewModel.worktreeState.collectAsState()
        val ghostRemovals by playerViewModel.ghostRemovals.collectAsState()
        val readOnlyCommitLabel by playerViewModel.readOnlyCommitLabel.collectAsState()
        val playlistUiState by playlistViewModel.uiState.collectAsState()
        val lyricsState by lyricsViewModel.state.collectAsState()
        val statsState by statsViewModel.state.collectAsState()
        val detachedEdited by playerViewModel.detachedEdited.collectAsState()
        val autosaveAtMs by playerViewModel.autosaveAtMs.collectAsState()
        val app = remember(context) { context.applicationContext as IshellApplication }
        val historyChanges by app.playHistory.changes.collectAsState()
        // The past of the home's `queue`: read again after each recorded play, and when the track changes.
        val recentPlays by produceState(emptyList<RecentPlay>(), historyChanges, uiState.currentRecordingId, mode == ModeRegistry.HOME) {
            if (mode == ModeRegistry.HOME) {
                value = RecentPlays.last(app.listeningHistory(), System.currentTimeMillis(), HomeQueue.PAST, uiState.currentRecordingId)
            }
        }
        val allTimePlays by produceState<Int?>(null, historyChanges, mode == ModeRegistry.CONFIG) {
            if (mode == ModeRegistry.CONFIG) value = app.listeningStats().summary(StatsClock.ALL_TIME).playCount
        }
        val triadState = rememberTriadState()
        val locked by app.touchLock.locked.collectAsState()
        val lockHold = remember { LockHoldState() }
        LaunchedEffect(typedChars) { typedChars.collect(triadState::type) }
        // Locking from outside the `:` line (the screen went off) leaves none open.
        LaunchedEffect(locked) { if (locked) triadState.cancelEditing() }
        val scope = rememberCoroutineScope()
        val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        val requestAudioPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { libraryViewModel.refreshPermission() }

        val addFolder = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocumentTree(),
        ) { uri -> uri?.let { libraryViewModel.addFolder(it) } }

        // `:export` and `:import!` (docs/design.md §6.9).
        fun backupEcho(command: String, outcome: Result<String>) {
            val problem = outcome.exceptionOrNull()?.let { (it as? BackupException)?.message ?: "não foi possível usar o arquivo" }
            triadState.postEcho(Echo(": $command · ${problem ?: outcome.getOrNull()}", problem ?: outcome.getOrNull().orEmpty(), isError = problem != null))
        }
        val saveExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri != null) scope.launch {
                // The app's scope: leaving the screen doesn't cut the file short.
                val saved = app.applicationScope.async {
                    runCatching {
                        (app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")).use { app.backup.export(it, configStore.text()) }
                        "playlists, histórico e config salvos"
                    }
                }.await()
                backupEcho("export", saved)
            }
        }
        val openImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                val ready = app.applicationScope.async {
                    runCatching { (app.contentResolver.openInputStream(uri) ?: throw IOException("no stream")).use { app.backup.stage(it) } }
                }.await()
                if (ready.isSuccess) app.restart() else backupEcho("import!", ready.map { "" })
            }
        }
        fun pickFile(command: String, launch: () -> Unit) = try {
            launch()
        } catch (_: ActivityNotFoundException) {
            scope.launch { triadState.postEcho(Echo(": $command · nenhum seletor de arquivos", "este aparelho não tem seletor de arquivos", isError = true)) }
            Unit
        }
        LaunchedEffect(app) {
            if (app.justImported) {
                app.justImported = false
                backupEcho("import!", Result.success("playlists, histórico e config restaurados"))
            }
        }

        // `wallpaper = image` (docs/design.md §2).
        val generalImage by app.userWallpaper.image.collectAsState()
        val playerImage by app.playerWallpaper.image.collectAsState()
        val userImage = if (mode == ModeRegistry.PLAYER) playerImage else generalImage
        // The player's first: up to rc2 it had the general one's picture, and may have to copy it.
        val playerWantsImage = config.playerWallpaper == IshellConfig.Wallpaper.Image
        LaunchedEffect(playerWantsImage) { if (playerWantsImage) app.playerWallpaper.load() }
        val generalWantsImage = config.wallpaper == IshellConfig.Wallpaper.Image
        LaunchedEffect(generalWantsImage) { if (generalWantsImage) app.userWallpaper.load() }
        fun pictureOf(key: String) = if (key == ConfigOptions.playerWallpaper.key) app.playerWallpaper else app.userWallpaper
        // Which key gets the picture once one is picked.
        var pickingFor by rememberSaveable { mutableStateOf(ConfigOptions.wallpaper.key) }
        fun onImagePicked(uri: Uri?) {
            if (uri == null) return
            val key = pickingFor
            // Not the composition's scope: a rotation must not stop the copy halfway.
            app.applicationScope.launch {
                val picture = pictureOf(key)
                val copied = picture.replace { context.applicationContext.contentResolver.openInputStream(uri) }
                if (copied) {
                    app.messageLog.wallpaperReplaced(picture.name)
                    configStore.update { ConfigOptions.byKey(key)?.parse(it, IshellConfig.Wallpaper.Image.token) ?: it }
                }
                withContext(Dispatchers.Main) {
                    triadState.postEcho(
                        if (copied) {
                            Echo(": set $key=image", "imagem definida como fundo", isOk = true)
                        } else {
                            Echo(": wallpaper pick · não foi possível ler a imagem", "não foi possível ler a imagem", isError = true)
                        },
                    )
                }
            }
        }
        val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), ::onImagePicked)
        val openImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::onImagePicked)
        fun pickWallpaper(key: String) {
            pickingFor = key
            try {
                if (ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)) {
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } else {
                    openImage.launch(arrayOf("image/*"))
                }
            } catch (_: ActivityNotFoundException) {
                triadState.postEcho(Echo(": wallpaper pick · nenhum seletor de imagens", "este aparelho não tem seletor de imagens", isError = true))
            }
        }

        // A corrupt config.toml (or bad values in it) is reported once per launch, not on
        // every rotation -- defaults are already in effect either way (ConfigStore.open).
        var configWarningShown by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(configStore) {
            if (!configWarningShown) {
                configStore.loadWarnings.firstOrNull()?.let { warning ->
                    triadState.postEcho(Echo(warning, warning, isWarn = true))
                }
                configWarningShown = true
            }
        }
        LaunchedEffect(libraryViewModel) {
            libraryViewModel.scanEcho.collect { echo -> triadState.postEcho(echo) }
        }
        LaunchedEffect(libraryViewModel) {
            libraryViewModel.relink.echoes.collect { echo -> triadState.postEcho(echo) }
        }
        val libraryChanges by libraryViewModel.libraryChanges.collectAsState()
        LaunchedEffect(libraryChanges) {
            if (libraryChanges == 0) return@LaunchedEffect
            playerViewModel.libraryChanged()
            playlistViewModel.refreshAfterMutation()
            statsViewModel.playlistsChanged()
            app.playHistory.relinked()
        }
        LaunchedEffect(playerViewModel) {
            playerViewModel.playbackEcho.collect { echo ->
                triadState.postEcho(echo)
                // Every playbackEcho follows a QueueController mutation (docs/design.md §6.3) --
                // :branch/:co/:rename/:delete/:w all change playlists()/log(), which
                // PlaylistViewModel otherwise only reads once at startup.
                playlistViewModel.refreshAfterMutation()
            }
        }
        LaunchedEffect(playlistViewModel) {
            playlistViewModel.playlistEcho.collect { echo -> triadState.postEcho(echo) }
        }
        LaunchedEffect(statsViewModel) {
            statsViewModel.echoes.collect { echo -> triadState.postEcho(echo) }
        }
        // Mode 8 reads the history only while it's on screen (docs/design.md §6.8).
        LaunchedEffect(mode) {
            if (mode == ModeRegistry.STATS) statsViewModel.enter() else statsViewModel.leave()
        }
        // Mode 7 says what the app is doing when it opens, once per visit (not again on a rotation),
        // and keeps that count equal to its `jobs` pane's until another echo replaces it.
        var monitorAnnounced by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(mode) {
            val onMonitor = mode == ModeRegistry.MONITOR
            val announce = onMonitor && !monitorAnnounced
            monitorAnnounced = onMonitor
            // Still showing after a rotation, the count goes on being kept.
            val resume = onMonitor && MonitorFormat.isJobsEcho(triadState.echo)
            if (announce || resume) triadState.followEcho(monitorViewModel.jobs.map(MonitorFormat::jobsEcho))
        }
        LaunchedEffect(uiState.currentRecordingId) {
            libraryViewModel.setPlayingTrack(uiState.currentRecordingId)
        }
        LaunchedEffect(uiState.currentMediaId, uiState.currentRecordingId) {
            lyricsViewModel.onTrackChanged(uiState.currentMediaId, uiState.currentRecordingId)
        }
        // Opening mode 6 looks for the `.lrc` again, so one just put next to the audio shows up.
        LaunchedEffect(mode) {
            if (mode == ModeRegistry.LYRICS) lyricsViewModel.refresh()
        }
        LaunchedEffect(worktree) {
            playlistViewModel.onWorktreeChanged(worktree)
            statsViewModel.playlistsChanged()
        }
        LaunchedEffect(readOnlyCommitLabel) {
            playlistViewModel.onReadOnlyCommitChanged(readOnlyCommitLabel)
        }
        // Autosave trigger (docs/design.md §6.3 item 5): leaving mode 3. `remember` (not
        // rememberSaveable) is enough -- a rotation recreates this LaunchedEffect's keyed
        // state too, but the mode itself is restored first via ModeViewModel's own
        // SavedStateHandle, so `mode` is already correct by the time this reads it; firing an
        // extra harmless no-op autosave right after a rotation is an acceptable trade-off
        // against the complexity of distinguishing that case here.
        var previousMode by remember { mutableStateOf(mode) }
        LaunchedEffect(mode) {
            if (previousMode == 3 && mode != 3) playerViewModel.autosaveOnLeaveMode3()
            previousMode = mode
        }
        // Not a mode (docs/design.md §5: `⤢` zooms a pane in place, it never switches
        // mode) -- just whether the full-screen visualizer overlay is currently shown
        // on top of whichever mode opened it. rememberSaveable, not plain remember: a
        // rotation (landscape is this zoom's whole-screen case, docs/design.md item E)
        // recreates the Activity by default (no configChanges override), which would
        // otherwise silently kick the zoom closed on every rotation.
        var vizFullscreen by rememberSaveable { mutableStateOf(false) }

        // `+ adicionar a…` (docs/design.md §5.1): display-only context for whichever track the
        // picker is open for; the row taps themselves resolve the *target* (queue/playlist) from
        // whatever's selected in the current mode at tap time via `resolveAddToRecordingId`/`router.addTo`,
        // not from this context -- it exists only to render the picker's header.
        var addToContext by remember { mutableStateOf<AddToContext?>(null) }
        var newPlaylistFromAddTo by remember { mutableStateOf<AddToContext?>(null) }

        // Mode C's overlays (docs/design.md §6.9): the picker for one choice key, and the
        // restore-defaults confirmation -- hoisted here because `:set all&` opens the latter
        // from any mode, not only from mode C's own button.
        var configChoiceKey by rememberSaveable { mutableStateOf<String?>(null) }
        var configResetOpen by rememberSaveable { mutableStateOf(false) }
        var historyClearOpen by rememberSaveable { mutableStateOf(false) }
        // `:about`: mode C scrolls to its [sobre] and clears this.
        var aboutRequested by rememberSaveable { mutableStateOf(false) }
        var messagesOpen by rememberSaveable { mutableStateOf(false) }
        var helpOpen by rememberSaveable { mutableStateOf(false) }
        var rootsOpen by rememberSaveable { mutableStateOf(false) }
        val relinkState by libraryViewModel.relink.state.collectAsState()
        val messages by app.messageLog.messages.collectAsState()
        val configCommands = remember(configStore) {
            ConfigCommands(current = { configStore.current }, update = configStore::update)
        }

        fun resolveAddToRecordingId(): String? = when (mode) {
            3 -> playlistViewModel.requireSelectedQueueItemRecordingId()
            4 -> libraryUiState.previewTrack?.id
            else -> null
        }

        val router = remember(playerViewModel, modeViewModel, libraryViewModel, playlistViewModel, lyricsViewModel, statsViewModel, context) {
            CommandRouter(
                actions = playerViewModel,
                // Going to a mode shows it: the full-screen visualizer would stay on top of it.
                switchMode = { number -> modeViewModel.switchTo(number).also { if (it) vizFullscreen = false } },
                onQuit = { vizFullscreen = false; modeViewModel.goHome() },
                onScan = libraryViewModel::scan,
                onAddRoot = {
                    try {
                        addFolder.launch(null)
                    } catch (_: ActivityNotFoundException) {
                        scope.launch { triadState.postEcho(Echo(": library add · nenhum seletor de pastas", "este aparelho não tem seletor de pastas", isError = true)) }
                    }
                },
                onListRoots = { rootsOpen = true },
                onRemoveRoot = libraryViewModel::removeRoot,
                onQueueAddSelection = {
                    libraryViewModel.uiState.value.previewTrack?.also { playerViewModel.queueAddFromLibrary(it) }?.title
                },
                onWrite = { message -> playerViewModel.commitPlaylist(message) },
                onCreateBranch = { name -> scope.launch { playerViewModel.createBranch(name) } },
                onCheckout = { target, force ->
                    when (val resolved = playlistViewModel.resolveCheckoutTarget(target)) {
                        is CheckoutTarget.Playlist -> playerViewModel.checkoutPlaylist(resolved.id, resolved.name, force)
                        is CheckoutTarget.Commit -> playerViewModel.checkoutCommitRef(resolved.id, resolved.label)
                        null -> Unit
                    }
                },
                onRemoveSelected = {
                    playlistViewModel.requireSelectedQueueItemId()?.let { itemId -> playerViewModel.removeQueueItem(itemId) }
                },
                onLog = { playlistViewModel.refreshLog() },
                onDiff = { name -> playlistViewModel.diffByName(name) },
                onRenamePlaylist = { newName ->
                    playlistViewModel.requireCheckedOutPlaylist()?.let { playlist ->
                        scope.launch { playerViewModel.renamePlaylist(playlist.id, newName) }
                    }
                },
                onDeletePlaylist = { name, _ ->
                    playlistViewModel.resolveDeleteTarget(name)?.let { playlist -> playerViewModel.deletePlaylist(playlist.id, playlist.name) }
                },
                onPlaySelectedQueueItem = {
                    playlistViewModel.selectedQueueItemId()?.let { itemId ->
                        val title = worktree.items.firstOrNull { it.itemId == itemId }?.title
                        playerViewModel.playSelectedQueueItem(itemId)
                        title?.let { Echo(": play $it", "tocando $it") }
                    }
                },
                onMoveSelected = { direction ->
                    playlistViewModel.requireSelectedQueueItemId()?.let { itemId -> playerViewModel.moveSelectedQueueItem(itemId, direction) }
                },
                onAddTo = { target ->
                    val recordingId = resolveAddToRecordingId()
                    if (recordingId != null) {
                        when (val resolution = AddToResolver.resolve(target, playlistUiState.playlists, worktree.checkedOut?.id)) {
                            AddToResolution.ToQueue -> playerViewModel.queueAddRecording(recordingId)
                            is AddToResolution.ToPlaylist -> playerViewModel.appendToPlaylist(resolution.id, resolution.name, recordingId)
                            AddToResolution.Unknown -> playlistViewModel.emitUnknownAddToTarget(target)
                        }
                    }
                },
                onDuplicatePlaylist = { newName ->
                    worktree.checkedOut?.let { checkedOut ->
                        scope.launch { playerViewModel.duplicatePlaylist(checkedOut.id, checkedOut.name, newName) }
                    }
                },
                onSetOption = { key, value ->
                    val isWallpaper = key == ConfigOptions.wallpaper.key || key == ConfigOptions.playerWallpaper.key
                    val image = IshellConfig.Wallpaper.Image.token
                    val alreadyImage = isWallpaper && ConfigOptions.byKey(key)?.token(configStore.current) == image
                    if (isWallpaper && value.trim().lowercase() == image && (alreadyImage || !pictureOf(key).exists)) {
                        // `image` again is another picture. With none yet, the key only changes once there is one.
                        pickWallpaper(key)
                        Echo(": set $key=$image", "escolha uma imagem")
                    } else {
                        configCommands.set(key, value)
                    }
                },
                onQueryOption = configCommands::query,
                onRequestReset = { configResetOpen = true },
                onOpenOptionPicker = { key -> configChoiceKey = key },
                onLyricsOffset = { ms, relative ->
                    if (relative) lyricsViewModel.adjustOffset(ms) else lyricsViewModel.setOffset(ms)
                },
                onRequestClearHistory = { historyClearOpen = true },
                onStats = { period, topKind ->
                    // `:stats <arg>` keeps its own echo instead of the entry summary.
                    if (period != null || topKind != null) statsViewModel.skipEntryEcho()
                    period?.let(statsViewModel::setPeriod)
                    topKind?.let(statsViewModel::setTopKind)
                },
                onAbout = { aboutRequested = true },
                onKill = (context.applicationContext as IshellApplication).jobs::kill,
                onMessages = {
                    app.messageLog.messages.value.files.size.also { count ->
                        if (count > 0) messagesOpen = true
                        app.messageLog.markSeen()
                    }
                },
                onExport = { pickFile("export") { saveExport.launch("ishell-${LocalDate.now()}.zip") } },
                // Not every file manager knows a zip by its type; what isn't an export is refused when read.
                onImport = { pickFile("import!") { openImport.launch(arrayOf("*/*")) } },
                onRelink = libraryViewModel::openRelink,
                onPickWallpaper = { player -> pickWallpaper(if (player) ConfigOptions.playerWallpaper.key else ConfigOptions.wallpaper.key) },
                onVizFullScreen = { vizFullscreen = true },
                onHelp = { helpOpen = true },
                onLock = { lock -> if (lock) app.touchLock.lock() else app.touchLock.unlock() },
            )
        }

        // Mode 8's `top` and `mais puladas` rows (docs/design.md §6.8): open the artist/album (a track: its album,
        // the track focused) in mode 4. Plays of files no longer in the library open nothing.
        fun openStatsRow(target: LibraryTarget?) {
            val gone = Echo(": arquivo não está mais na biblioteca", "arquivo não está mais na biblioteca", isWarn = true)
            if (target == null) {
                triadState.applyEcho(gone)
                return
            }
            scope.launch {
                val opened = when (target) {
                    is LibraryTarget.Artist -> libraryViewModel.revealArtist(target.name)
                    is LibraryTarget.Album -> libraryViewModel.revealAlbum(target.artist, target.album)
                    is LibraryTarget.Track -> libraryViewModel.revealTrack(target.recordingId)
                }
                if (opened) {
                    router.switchToMode(4)
                    triadState.applyEcho(libraryViewModel.uiState.value.openedEcho)
                } else {
                    triadState.applyEcho(gone)
                }
            }
        }

        // The modeline as navigation (docs/design.md §3.1), from a tap on the mode's chip.
        var navOpen by remember { mutableStateOf(false) }
        var navBounds by remember { mutableStateOf(Rect.Zero) }
        var echoBeforeNav by remember { mutableStateOf(DEFAULT_ECHO) }
        fun openNav() {
            echoBeforeNav = triadState.echo
            triadState.applyEcho(MODE_NAV_ECHO)
            navOpen = true
        }
        fun closeNav() {
            navOpen = false
            if (triadState.echo == MODE_NAV_ECHO) triadState.postEcho(echoBeforeNav)
        }
        LaunchedEffect(locked, triadState.isEditing) { if (navOpen && (locked || triadState.isEditing)) closeNav() }

        // docs/design.md §4: back always returns to mode 1; from mode 1, back
        // exits the app (no BackHandler claims that case, so the system default
        // applies). Routed through the same CommandRouter as `:q` so back also
        // updates the eco — TalkBack announces it like any other gesture
        // (docs/design.md §8), not just typed/tapped commands.
        BackHandler(enabled = mode != ModeRegistry.HOME) { triadState.applyEcho(router.quit()) }

        // Inside an artist or an album, back goes up a level first (docs/design.md §6.4).
        BackHandler(enabled = mode == ModeRegistry.LIBRARY && libraryUiState.level != LibraryLevel.Artists) { libraryViewModel.up() }

        // Composed (and so added to the back dispatcher) after the ones above, so while the
        // zoom is open it takes priority: back closes *it*, not the whole mode (docs/design.md
        // §5 -- `↙`/back here only ever collapses the zoom, it never also navigates to mode 1).
        BackHandler(enabled = vizFullscreen) { vizFullscreen = false }
        BackHandler(enabled = navOpen) { closeNav() }

        // Solid `bg` across the *entire* screen first, including under the system
        // bars -- edge-to-edge means this app draws there too, and it must never
        // show the wallpaper (or anything else) bleeding through that area. The phone's
        // wallpaper (`wallpaper = system`) shows only through the hole Wallpaper cuts below.
        val wallpaperStyle = wallpaperFor(config, mode, userImage)
        val overPicture = wallpaperStyle == WallpaperStyle.System || wallpaperStyle == WallpaperStyle.Image
        Box(Modifier.fillMaxSize().background(IshellTheme.tokens.bg)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .modeSwipe(
                        currentMode = mode,
                        // Over the open `:` line or the full-screen visualizer, ← → have their own meaning.
                        enabled = !triadState.isEditing && !vizFullscreen,
                        excludes = { navOpen && it in navBounds },
                        onSelectMode = { number -> triadState.applyEcho(router.switchToMode(number)) },
                    )
                    // A touch outside the open navigation closes it, and goes on to whatever it was meant for.
                    .pointerInput(navOpen) {
                        if (!navOpen) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (down.position !in navBounds) closeNav()
                        }
                    }
                    // Locked, TalkBack finds only the overlay's own "destravar".
                    .then(if (locked) Modifier.clearAndSetSemantics {} else Modifier)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                TabBar(
                    currentMode = mode,
                    volumePercent = uiState.volumePercent,
                    system = if (config.fullscreen) rememberSystemStatus() else null,
                    // A tap on a number or a swipe on the bar runs the very same `:N` as typing it.
                    onSelectMode = { number -> triadState.applyEcho(router.switchToMode(number)) },
                    onOpenVolume = {
                        playerViewModel.showVolumePanel()
                        triadState.applyEcho(Echo(": vol ${uiState.volumePercent}", "volume ${uiState.volumePercent} por cento"))
                    },
                    locked = locked,
                    lockHold = lockHold,
                    onLock = { triadState.applyEcho(router.lock()) },
                )

                // Wallpaper is confined to the mode content area only -- it must
                // stay between the bars, not bleed behind them or the gesture bar.
                CompositionLocalProvider(LocalPictureWallpaper provides overPicture) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // The full-screen visualizer already is the cava: drawing it twice would only cost battery.
                    if (!vizFullscreen) {
                        // The home has its own `cava` pane, and the bars are as many as fit in it.
                        Wallpaper(
                            wallpaperStyle,
                            vizStyle,
                            Modifier.fillMaxSize(),
                            setsBarCount = mode != ModeRegistry.HOME,
                            image = (userImage as? UserImage.Ready)?.image,
                            dimPercent = config.wallpaperDimPercent,
                        )
                        if (cavaOver(config, mode, wallpaperStyle)) Wallpaper(WallpaperStyle.Cava, vizStyle, Modifier.fillMaxSize())
                    }

                    if (vizFullscreen) {
                        VisualizerFullScreen(
                            uiState = uiState,
                            vizStyle = vizStyle,
                            onSetStyle = { style -> triadState.applyEcho(router.setVizStyle(style)) },
                            onPrevious = { triadState.applyEcho(router.previous()) },
                            onNext = { triadState.applyEcho(router.next()) },
                            onDismiss = { vizFullscreen = false },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        when (mode) {
                            2 -> PlayerMode(
                                uiState = uiState,
                                onPrevious = { triadState.applyEcho(router.previous()) },
                                onTogglePlayPause = { triadState.applyEcho(router.togglePlayPause()) },
                                onNext = { triadState.applyEcho(router.next()) },
                                onSwipePrevious = { triadState.applyEcho(router.previousBySwipe()) },
                                onSwipeNext = { triadState.applyEcho(router.nextBySwipe()) },
                                onSeek = { ms -> triadState.applyEcho(router.seek(ms)) },
                                onVolumeChange = { percent -> triadState.applyEcho(router.setVolume(percent)) },
                                onCycleRepeat = { triadState.applyEcho(router.cycleRepeat()) },
                                onToggleShuffle = { triadState.applyEcho(router.toggleShuffle()) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            3 -> PlaylistMode(
                                uiState = playlistUiState,
                                worktree = worktree,
                                ghostRemovals = ghostRemovals,
                                currentItemId = uiState.currentMediaId,
                                isPlaying = uiState.isPlaying,
                                onSelectTrack = playlistViewModel::selectTrack,
                                onSelectPlaylist = playlistViewModel::selectPlaylist,
                                onSelectCommit = playlistViewModel::selectCommit,
                                onMoveItem = { itemId, afterItemId -> playerViewModel.moveQueueItem(itemId, afterItemId) },
                                onRemoveItem = { itemId -> playerViewModel.removeQueueItem(itemId) },
                                onCheckoutPlaylist = { id, name -> playerViewModel.checkoutPlaylist(id, name, force = false) },
                                onPlaySelected = { triadState.applyEcho(router.playSelected()) },
                                onMoveSelected = { direction -> triadState.applyEcho(router.moveSelected(direction)) },
                                onRemoveSelected = { triadState.applyEcho(router.removeSelected()) },
                                onOpenAddTo = {
                                    val preview = playlistUiState.contextPanel as? ContextPanel.Preview
                                    if (preview != null) {
                                        val item = preview.item
                                        val detail = buildString {
                                            item.artist?.let { append(it) }
                                            item.album?.let { if (isNotEmpty()) append(" · "); append(it) }
                                            item.durationMs?.let { if (isNotEmpty()) append(" · "); append(formatMs(it)) }
                                        }
                                        addToContext = AddToContext(item.title, detail.ifBlank { null }, preview.coverUri, item.itemId.hashCode())
                                    }
                                },
                                onCreateBranch = { name -> playerViewModel.createBranch(name) },
                                onCreateEmptyPlaylist = { name -> playerViewModel.createEmptyPlaylist(name) },
                                onRenamePlaylist = { id, newName -> playerViewModel.renamePlaylist(id, newName) },
                                onDuplicatePlaylist = { sourceId, sourceName, newName -> playerViewModel.duplicatePlaylist(sourceId, sourceName, newName) },
                                onDeletePlaylist = { id, name -> playerViewModel.deletePlaylist(id, name) },
                                loadCover = { uri -> LibraryCoverCache.load(context, uri) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            4 -> LibraryMode(
                                uiState = libraryUiState,
                                isPlaying = uiState.isPlaying,
                                onOpenArtist = libraryViewModel::openArtist,
                                onOpenAlbum = libraryViewModel::openAlbum,
                                onPlayTrack = { index ->
                                    val tracks = libraryViewModel.uiState.value.tracks
                                    libraryViewModel.selectTrack(index)
                                    playerViewModel.playFromLibrary(tracks, index)
                                },
                                onQueueAddTrack = { index ->
                                    libraryViewModel.selectTrack(index)
                                    triadState.applyEcho(router.queueAddSelection())
                                },
                                onOpenAddTo = {
                                    val track = libraryUiState.previewTrack
                                    if (track != null) {
                                        val detail = buildString {
                                            track.artist?.let { append(it) }
                                            track.album?.let { if (isNotEmpty()) append(" · "); append(it) }
                                            track.durationMs?.let { if (isNotEmpty()) append(" · "); append(formatMs(it)) }
                                        }
                                        addToContext = AddToContext(track.title, detail.ifBlank { null }, track.uri, track.id.hashCode())
                                    }
                                },
                                onUp = libraryViewModel::up,
                                onRequestPermission = { requestAudioPermission.launch(audioPermission) },
                                loadCover = { uri -> LibraryCoverCache.load(context, uri) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            ModeRegistry.LYRICS -> LyricsMode(
                                uiState = uiState,
                                lyrics = lyricsState,
                                style = config.lyricsStyle,
                                onOpenPlayer = { triadState.applyEcho(router.switchToMode(2)) },
                                onSeekToLine = { line ->
                                    val target = LyricsTimeline.seekTargetMs(line, lyricsState.totalOffsetMs)
                                    triadState.applyEcho(router.seekExact(target, shownMs = line.timeMs))
                                },
                                onOffsetStep = { delta -> triadState.applyEcho(router.lyricsOffset(delta)) },
                                onOffsetReset = { triadState.applyEcho(router.resetLyricsOffset()) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            ModeRegistry.MONITOR -> MonitorMode(
                                title = uiState.currentTitle,
                                mediaId = uiState.currentMediaId,
                                durationMs = uiState.durationMs,
                                viewModel = monitorViewModel,
                                // Holding a row is typing `:kill <n>`.
                                onKill = { job -> triadState.applyEcho(router.kill(job)) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            ModeRegistry.STATS -> StatsMode(
                                state = statsState,
                                onSelectPeriod = { period -> triadState.applyEcho(router.statsPeriod(period)) },
                                onCycleTop = { triadState.applyEcho(router.statsTop(statsState.topKind.next())) },
                                onOpen = ::openStatsRow,
                                onEcho = triadState::applyEcho,
                                modifier = Modifier.fillMaxSize(),
                            )
                            ModeRegistry.CONFIG -> ConfigMode(
                                config = config,
                                saveState = saveState,
                                filePath = "${context.filesDir.name}/${ConfigStore.FILE_NAME}",
                                about = AboutInfo(
                                    version = BuildConfig.VERSION_NAME,
                                    core = BuildConfig.CORE_COMMIT,
                                    androidRelease = Build.VERSION.RELEASE,
                                    theme = config.theme.token,
                                    tracks = libraryUiState.artists.sumOf { it.trackCount },
                                    plays = allTimePlays,
                                ),
                                aboutRequested = aboutRequested,
                                onAboutShown = { aboutRequested = false },
                                onOpenChoice = { option ->
                                    // theme/viz have their own `:theme`/`:viz`, echoed like typing them (c2/c3).
                                    if (option.key == ConfigOptions.theme.key || option.key == ConfigOptions.viz.key) {
                                        triadState.applyEcho(router.dispatch(option.key))
                                    } else {
                                        configChoiceKey = option.key
                                    }
                                },
                                // Every tap goes through `:set`, so the echo is the equivalent command.
                                onStep = { option, up ->
                                    val next = if (up) option.increment(configStore.current) else option.decrement(configStore.current)
                                    triadState.applyEcho(router.setOption(option.key, option.token(next)))
                                },
                                onToggle = { option, on -> triadState.applyEcho(router.setOption(option.key, if (on) "on" else "off")) },
                                // Same as typing `:set all&`: echoes it and opens the confirmation.
                                onRequestReset = { triadState.applyEcho(router.resetConfig()) },
                                // Same as typing `:history clear`: echoes it and opens the confirmation.
                                onRequestClearHistory = { triadState.applyEcho(router.clearHistory()) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> IshellHomeMode(
                                uiState = uiState,
                                onOpenPlayer = { triadState.applyEcho(router.switchToMode(2)) },
                                libraryHasTracks = libraryUiState.artists.isNotEmpty(),
                                onOpenLibrary = { triadState.applyEcho(router.switchToMode(4)) },
                                onOpenAbout = { triadState.applyEcho(router.about()) },
                                queuePane = { paneModifier ->
                                    HomeQueuePane(
                                        uiState = uiState,
                                        recentPlays = recentPlays,
                                        // The echo, `: play <title>`, comes from the queue once it's playing.
                                        onPlayAgain = { play -> playerViewModel.playAgain(play.recordingId) },
                                        onPlayQueued = playerViewModel::playSelectedQueueItem,
                                        modifier = paneModifier,
                                    )
                                },
                                gitPane = { paneModifier ->
                                    HomeGitPane(
                                        worktree = worktree,
                                        playlists = playlistUiState,
                                        detachedEdited = detachedEdited,
                                        autosave = config.autosave,
                                        autosaveAtMs = autosaveAtMs,
                                        onOpen = { triadState.applyEcho(router.switchToMode(3)) },
                                        modifier = paneModifier,
                                    )
                                },
                                monitorPane = { paneModifier ->
                                    HomeMonitorPane(
                                        viewModel = monitorViewModel,
                                        onOpen = { triadState.applyEcho(router.switchToMode(ModeRegistry.MONITOR)) },
                                        modifier = paneModifier,
                                    )
                                },
                                vizStyle = vizStyle,
                                onZoomViz = { triadState.applyEcho(router.vizFullScreen()) },
                                lyrics = lyricsState,
                                lyricsStyle = config.lyricsStyle,
                                onOpenLyrics = { triadState.applyEcho(router.switchToMode(ModeRegistry.LYRICS)) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    // `+ adicionar a…` (docs/design.md §5.1) -- hoisted here (not inside mode 3/4's
                    // own composables) since both reach it the same way, same as `vizFullscreen` above.
                    val pendingAddTo = addToContext
                    if (pendingAddTo != null) {
                        val tokens = IshellTheme.tokens
                        val coverBytes by produceState<ByteArray?>(initialValue = null, pendingAddTo.coverUri) {
                            value = pendingAddTo.coverUri?.let { LibraryCoverCache.load(context, it) }
                        }
                        val activePlaylistName = worktree.checkedOut?.name
                        var filterQuery by remember(pendingAddTo) { mutableStateOf("") }
                        val allEntries = buildList {
                            add(
                                RofiPickerEntry(
                                    filterText = "fila tocar depois queue",
                                    commandHint = "add-to queue",
                                    onActivate = { triadState.applyEcho(router.addTo("queue")); addToContext = null },
                                ) { selected ->
                                    BasicText(
                                        text = "fila (tocar depois)",
                                        modifier = Modifier.weight(1f),
                                        style = TextStyle(color = if (selected) tokens.selectionText else tokens.fg, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp()),
                                    )
                                },
                            )
                            playlistUiState.playlists.forEach { playlist ->
                                val isActive = playlist.name == activePlaylistName
                                add(
                                    RofiPickerEntry(
                                        filterText = playlist.name,
                                        commandHint = "add-to ${playlist.name}",
                                        onActivate = { triadState.applyEcho(router.addTo(playlist.name)); addToContext = null },
                                    ) { selected ->
                                        val labelColor = when {
                                            selected -> tokens.selectionText
                                            isActive -> tokens.ok
                                            else -> tokens.fg
                                        }
                                        BasicText(
                                            text = if (isActive) "* ${playlist.name}" else playlist.name,
                                            modifier = Modifier.weight(1f),
                                            style = TextStyle(color = labelColor, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp()),
                                        )
                                        BasicText(
                                            text = "${playlist.trackCount}",
                                            style = TextStyle(color = if (selected) tokens.selectionText else tokens.dim, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp()),
                                        )
                                    },
                                )
                            }
                            add(
                                RofiPickerEntry(filterText = "nova playlist", onActivate = { newPlaylistFromAddTo = pendingAddTo; addToContext = null }) { selected ->
                                    BasicText(
                                        text = "+ nova playlist…",
                                        modifier = Modifier.weight(1f),
                                        style = TextStyle(color = if (selected) tokens.selectionText else tokens.accent, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp()),
                                    )
                                },
                            )
                        }
                        val filtered = allEntries.filter { matchesRofiFilter(filterQuery, it.filterText) }
                        RofiPicker(
                            title = "adicionar a…",
                            onDismiss = { addToContext = null },
                            context = RofiPickerContext(
                                title = pendingAddTo.title,
                                detail = pendingAddTo.detail,
                                coverArt = coverBytes,
                                coverSeed = pendingAddTo.coverSeed,
                            ),
                            equivalentCommand = filtered.firstOrNull()?.commandHint?.let { ":$it" },
                            chips = listOf(
                                RofiPickerChip("↵", "escolher", primary = true) { filtered.firstOrNull()?.onActivate?.invoke() },
                                RofiPickerChip("esc", "fechar") { addToContext = null },
                            ),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            RofiPickerTextField(value = filterQuery, onValueChange = { filterQuery = it }, contentDescription = "filtro de destino")
                            RofiPickerEntryList(entries = filtered, modifier = Modifier.padding(top = 4.dp))
                        }
                    }

                    val choiceOption = configChoiceKey?.let { ConfigOptions.byKey(it) } as? ConfigOption.Choice<*>
                    if (choiceOption != null) {
                        ConfigChoicePicker(
                            option = choiceOption,
                            config = config,
                            onPick = { token ->
                                triadState.applyEcho(router.setOption(choiceOption.key, token))
                                configChoiceKey = null
                            },
                            onDismiss = { configChoiceKey = null },
                            title = if (choiceOption.key == ConfigOptions.viz.key) "viz · visualizador" else choiceOption.key,
                            subtitle = when {
                                choiceOption.key == ConfigOptions.theme.key -> "prévia ao selecionar · ● = atual"
                                choiceOption.token(config) == IshellConfig.Wallpaper.Image.token -> "● = atual · image de novo troca a imagem"
                                else -> null
                            },
                            onPreview = if (choiceOption.key == ConfigOptions.theme.key) {
                                { token -> themePreview = token?.let(IshellConfig.Theme::fromToken) }
                            } else {
                                null
                            },
                            trailing = when (choiceOption.key) {
                                ConfigOptions.theme.key -> { token ->
                                    IshellConfig.Theme.fromToken(token)?.let { theme ->
                                        ThemePaletteRow(tokens = IshellTokens.forTheme(theme), modifier = Modifier.width(96.dp), barHeight = 16.dp)
                                    }
                                }
                                ConfigOptions.lyricsStyle.key -> { token ->
                                    LyricsStyle.fromToken(token)?.let { style ->
                                        val tokens = IshellTheme.tokens
                                        // A static sample of the style: half-filled for typewriter.
                                        BasicText(
                                            text = currentLyricsLine("linha", style, filledChars = if (style == LyricsStyle.Typewriter) 2 else null, cursorVisible = true, tokens = tokens),
                                            style = TextStyle(fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp()),
                                        )
                                    }
                                }
                                ConfigOptions.viz.key -> { token ->
                                    VizStyle.fromToken(token)?.takeIf { it != VizStyle.Off }?.let { style ->
                                        StaticVisualizer(style = style, modifier = Modifier.size(width = 48.dp, height = 18.dp), barCount = 8)
                                    }
                                }
                                else -> null
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (configResetOpen) {
                        ConfigResetPicker(
                            onConfirm = {
                                // Only config.toml's known keys: playlists, history and the
                                // library live in the core's database and are never touched.
                                configStore.reset()
                                configResetOpen = false
                                triadState.applyEcho(Echo(": set all&", "padrões restaurados", isOk = true))
                            },
                            onDismiss = { configResetOpen = false },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (historyClearOpen) {
                        ConfigHistoryClearPicker(
                            onConfirm = {
                                historyClearOpen = false
                                scope.launch {
                                    // Only the listening history: playlists, library and config.toml stay.
                                    val deleted = (context.applicationContext as IshellApplication).playHistory.clearAll()
                                    triadState.applyEcho(
                                        if (deleted != null) {
                                            Echo(": history clear", "histórico apagado, $deleted plays", isOk = true)
                                        } else {
                                            Echo(": history clear · falhou", "não foi possível apagar o histórico", isError = true)
                                        },
                                    )
                                }
                            },
                            onDismiss = { historyClearOpen = false },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (messagesOpen) {
                        ListPicker(
                            title = "messages · não lidos",
                            rows = messages.files.map { it.name to it.source.label },
                            command = ":messages",
                            onDismiss = { messagesOpen = false },
                        )
                    }
                    if (rootsOpen) {
                        ListPicker(
                            title = "library · raízes",
                            rows = libraryViewModel.rootRows(),
                            command = ":library add · :library rm",
                            onDismiss = { rootsOpen = false },
                        )
                    }
                    relinkState?.let { state ->
                        RelinkPicker(
                            state = state,
                            onChoose = libraryViewModel::chooseMissing,
                            onRelink = libraryViewModel::relinkTo,
                            onBack = libraryViewModel.relink::back,
                        )
                    }
                    if (helpOpen) {
                        ListPicker(
                            title = "help · comandos",
                            rows = HelpText.lines.map { it.command to it.description },
                            command = ":help",
                            onDismiss = { helpOpen = false },
                        )
                    }

                    val pendingNewPlaylist = newPlaylistFromAddTo
                    if (pendingNewPlaylist != null) {
                        var newPlaylistName by remember(pendingNewPlaylist) { mutableStateOf("") }
                        val submitNewPlaylist = {
                            val recordingId = resolveAddToRecordingId()
                            if (recordingId != null) playerViewModel.queueAddRecording(recordingId)
                            triadState.applyEcho(router.createBranch(newPlaylistName))
                            newPlaylistFromAddTo = null
                        }
                        RofiPicker(
                            title = "nova playlist · ${pendingNewPlaylist.title}",
                            onDismiss = { newPlaylistFromAddTo = null },
                            equivalentCommand = ":branch $newPlaylistName",
                            chips = listOf(
                                RofiPickerChip("↵", "criar", primary = true, onClick = submitNewPlaylist),
                                RofiPickerChip("esc", "fechar") { newPlaylistFromAddTo = null },
                            ),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            RofiPickerTextField(
                                value = newPlaylistName,
                                onValueChange = { newPlaylistName = it },
                                placeholder = "nome-da-playlist",
                                contentDescription = "nome da nova playlist",
                                onSubmit = submitNewPlaylist,
                            )
                        }
                    }
                }
                }

                val scanState = libraryUiState.scanState
                if (navOpen) ModeNavBar(
                    currentMode = mode,
                    onSelect = { number -> closeNav(); triadState.applyEcho(router.switchToMode(number)) },
                    onClose = ::closeNav,
                    modifier = Modifier.onGloballyPositioned { navBounds = it.boundsInRoot() },
                ) else Modeline(
                    onOpenNav = ::openNav,
                    state = ModelineState(
                        user = config.nick.ifEmpty { null },
                        chip = ModelineState.chip(mode, editing = triadState.isEditing, locked = locked),
                        playlist = ModelineState.playlist(worktree, detachedEdited),
                        transients = ModelineState.transients(mode, scanState, messages.unseen, uiState.currentTitle != null, uiState.isPlaying),
                        context = ModelineState.context(
                            mode, libraryUiState, playlistUiState, worktree.checkedOut?.id,
                            statsState.period, statsState.snapshot?.clock?.today?.year ?: LocalDate.now().year,
                        ),
                    ),
                    // Until the profile mode exists, `[sobre]` stands in for it.
                    onOpenUser = { triadState.applyEcho(router.about()) },
                    onSaveDetached = { triadState.beginEditing("branch ") },
                    onOpenMessages = { triadState.applyEcho(router.messages()) },
                )
                EchoLine(triadState = triadState, router = router, locked = locked)
            }
            if (locked) TouchLockOverlay(lockHold, onUnlock = { triadState.applyEcho(router.unlock()) })
        }
    }
}

/**
 * Status and navigation bars in the theme's `bg` (follows a theme change or
 * preview live): the app already draws edge to edge with `bg` under both
 * bars; this also paints the bars themselves where the system still shows
 * a color (3-button navigation, older APIs). Every theme is dark, so the
 * bar icons stay light. With [showsWallpaper] the window itself is
 * see-through and the system draws the phone's wallpaper behind it: no
 * permission, the app never reads the picture, and a new wallpaper shows at once.
 */
@Composable
private fun SystemBarsFollowTheme(showsWallpaper: Boolean) {
    val context = LocalContext.current
    val bg = IshellTheme.tokens.bg.toArgb()
    LaunchedEffect(bg, showsWallpaper) {
        val activity = context as? ComponentActivity ?: return@LaunchedEffect
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(bg),
            navigationBarStyle = SystemBarStyle.dark(bg),
        )
        val window = activity.window
        if (showsWallpaper) {
            window.setFormat(PixelFormat.TRANSLUCENT)
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setFormat(PixelFormat.OPAQUE)
        }
        window.setBackgroundDrawable(ColorDrawable(if (showsWallpaper) Color.TRANSPARENT else bg))
    }
}
