// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import com.ishell.app.PlayerViewModel
import com.ishell.app.command.CommandRouter
import com.ishell.app.library.LibraryCoverCache
import com.ishell.app.library.LibraryViewModel
import com.ishell.app.modes.CheckoutTarget
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.modes.ModeViewModel
import com.ishell.app.modes.PlaylistViewModel
import com.ishell.app.modes.VisualizerViewModel
import com.ishell.app.ui.components.Triad
import com.ishell.app.ui.components.VisualizerFullScreen
import com.ishell.app.ui.components.Wallpaper
import com.ishell.app.ui.components.WallpaperStyle
import com.ishell.app.ui.components.rememberTriadState
import com.ishell.app.ui.modes.IshellHomeMode
import com.ishell.app.ui.modes.LibraryMode
import com.ishell.app.ui.modes.PlayerMode
import com.ishell.app.ui.modes.PlaylistMode
import com.ishell.app.ui.theme.IshellTheme

/**
 * App shell: wallpaper + current mode's panes + the tríade footer
 * (docs/design.md §3). Only modes `1` and `2` are navigable in this etapa —
 * [ModeRegistry] is the single source of truth for which ones exist.
 */
@UnstableApi // PlayerViewModel/PlayerMode are @UnstableApi (see their own KDoc).
@Composable
fun IshellApp(
    playerViewModel: PlayerViewModel,
    modeViewModel: ModeViewModel = viewModel(),
    visualizerViewModel: VisualizerViewModel = viewModel(),
    libraryViewModel: LibraryViewModel = viewModel(),
    playlistViewModel: PlaylistViewModel = viewModel(),
) {
    IshellTheme {
        val mode by modeViewModel.currentMode.collectAsState()
        val uiState by playerViewModel.uiState.collectAsState()
        val vizStyle by visualizerViewModel.style.collectAsState()
        val libraryUiState by libraryViewModel.uiState.collectAsState()
        val worktree by playerViewModel.worktreeState.collectAsState()
        val ghostRemovals by playerViewModel.ghostRemovals.collectAsState()
        val readOnlyCommitLabel by playerViewModel.readOnlyCommitLabel.collectAsState()
        val playlistUiState by playlistViewModel.uiState.collectAsState()
        val triadState = rememberTriadState()
        val context = LocalContext.current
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

        LaunchedEffect(libraryViewModel) {
            libraryViewModel.scanEcho.collect { echo -> triadState.applyEcho(echo) }
        }
        LaunchedEffect(playerViewModel) {
            playerViewModel.playbackEcho.collect { echo ->
                triadState.applyEcho(echo)
                // Every playbackEcho follows a QueueController mutation (docs/design.md §6.3) --
                // :branch/:co/:rename/:delete/:w all change playlists()/log(), which
                // PlaylistViewModel otherwise only reads once at startup.
                playlistViewModel.refreshAfterMutation()
            }
        }
        LaunchedEffect(playlistViewModel) {
            playlistViewModel.playlistEcho.collect { echo -> triadState.applyEcho(echo) }
        }
        LaunchedEffect(uiState.currentRecordingId) {
            libraryViewModel.setPlayingTrack(uiState.currentRecordingId)
        }
        LaunchedEffect(worktree) {
            playlistViewModel.onWorktreeChanged(worktree)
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

        val router = remember(playerViewModel, modeViewModel, visualizerViewModel, libraryViewModel, playlistViewModel) {
            CommandRouter(
                actions = playerViewModel,
                switchMode = modeViewModel::switchTo,
                onQuit = modeViewModel::goHome,
                onSetVizStyle = visualizerViewModel::setStyle,
                onRescan = libraryViewModel::rescanAll,
                onAddFolderRequested = { addFolder.launch(null) },
                onSources = { libraryViewModel.uiState.value.sourcesSummary },
                onQueueAddSelection = {
                    libraryViewModel.uiState.value.previewTrack?.also { playerViewModel.queueAddFromLibrary(it) }?.title
                },
                onWrite = { message -> playerViewModel.commitPlaylist(message) },
                onCreateBranch = { name -> playerViewModel.createBranch(name) },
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
                    playlistViewModel.requireCheckedOutPlaylist()?.let { playlist -> playerViewModel.renamePlaylist(playlist.id, newName) }
                },
                onDeletePlaylist = { name, _ ->
                    playlistViewModel.resolveDeleteTarget(name)?.let { playlist -> playerViewModel.deletePlaylist(playlist.id, playlist.name) }
                },
            )
        }

        // docs/design.md §4: back always returns to mode 1; from mode 1, back
        // exits the app (no BackHandler claims that case, so the system default
        // applies). Routed through the same CommandRouter as `:q` so back also
        // updates the tríade eco — TalkBack announces it like any other gesture
        // (docs/design.md §8), not just typed/tapped commands.
        BackHandler(enabled = mode != ModeRegistry.HOME) { triadState.applyEcho(router.quit()) }

        // Composed (and so added to the back dispatcher) after the one above, so while the
        // zoom is open it takes priority: back closes *it*, not the whole mode (docs/design.md
        // §5 -- `↙`/back here only ever collapses the zoom, it never also navigates to mode 1).
        BackHandler(enabled = vizFullscreen) { vizFullscreen = false }

        // Solid `bg` across the *entire* screen first, including under the system
        // bars -- edge-to-edge means this app draws there too, and it must never
        // show the wallpaper (or anything else) bleeding through that area.
        Box(Modifier.fillMaxSize().background(IshellTheme.tokens.bg)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                // Wallpaper is confined to the mode content area only -- it must
                // end above the tríade, not bleed behind it or the gesture bar.
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // docs/design.md §11, ADR 0005: `none` is the default wallpaper, not `mountains`.
                    Wallpaper(WallpaperStyle.None, Modifier.fillMaxSize())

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
                                onSeek = { ms -> triadState.applyEcho(router.seek(ms)) },
                                onVolumeChange = { percent -> triadState.applyEcho(router.setVolume(percent)) },
                                onCycleRepeat = { triadState.applyEcho(router.cycleRepeat()) },
                                onToggleShuffle = { triadState.applyEcho(router.toggleShuffle()) },
                                onZoomViz = { vizFullscreen = true },
                                vizStyle = vizStyle,
                                modifier = Modifier.fillMaxSize(),
                            )
                            3 -> PlaylistMode(
                                uiState = playlistUiState,
                                worktree = worktree,
                                ghostRemovals = ghostRemovals,
                                currentItemId = uiState.currentMediaId,
                                onSelectTrack = playlistViewModel::selectTrack,
                                onSelectPlaylist = playlistViewModel::selectPlaylist,
                                onSelectCommit = playlistViewModel::selectCommit,
                                onMoveItem = { itemId, afterItemId -> playerViewModel.moveQueueItem(itemId, afterItemId) },
                                onRemoveItem = { itemId -> playerViewModel.removeQueueItem(itemId) },
                                onCheckoutPlaylist = { id, name -> playerViewModel.checkoutPlaylist(id, name, force = false) },
                                loadCover = { uri -> LibraryCoverCache.load(context, uri) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            4 -> LibraryMode(
                                uiState = libraryUiState,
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
                                onUp = libraryViewModel::up,
                                onRequestPermission = { requestAudioPermission.launch(audioPermission) },
                                loadCover = { uri -> LibraryCoverCache.load(context, uri) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> IshellHomeMode(
                                uiState = uiState,
                                onOpenPlayer = { triadState.applyEcho(router.switchToMode(2)) },
                                libraryHasTracks = libraryUiState.artists.isNotEmpty(),
                                onOpenLibrary = { triadState.applyEcho(router.switchToMode(4)) },
                                vizStyle = vizStyle,
                                onZoomViz = { vizFullscreen = true },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }

                Triad(
                    triadState = triadState,
                    router = router,
                    currentMode = mode,
                    hasTrack = uiState.currentTitle != null,
                    isPlaying = uiState.isPlaying,
                    positionMs = uiState.positionMs,
                    volumePercent = uiState.volumePercent,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
