// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import com.ishell.app.PlayerViewModel
import com.ishell.app.command.CommandRouter
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.modes.ModeViewModel
import com.ishell.app.modes.VisualizerViewModel
import com.ishell.app.ui.components.Triad
import com.ishell.app.ui.components.VisualizerFullScreen
import com.ishell.app.ui.components.Wallpaper
import com.ishell.app.ui.components.WallpaperStyle
import com.ishell.app.ui.components.rememberTriadState
import com.ishell.app.ui.modes.IshellHomeMode
import com.ishell.app.ui.modes.PlayerMode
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
) {
    IshellTheme {
        val mode by modeViewModel.currentMode.collectAsState()
        val uiState by playerViewModel.uiState.collectAsState()
        val vizStyle by visualizerViewModel.style.collectAsState()
        val triadState = rememberTriadState()
        // Not a mode (docs/design.md §5: `⤢` zooms a pane in place, it never switches
        // mode) -- just whether the full-screen visualizer overlay is currently shown
        // on top of whichever mode opened it. rememberSaveable, not plain remember: a
        // rotation (landscape is this zoom's whole-screen case, docs/design.md item E)
        // recreates the Activity by default (no configChanges override), which would
        // otherwise silently kick the zoom closed on every rotation.
        var vizFullscreen by rememberSaveable { mutableStateOf(false) }

        val router = remember(playerViewModel, modeViewModel, visualizerViewModel) {
            CommandRouter(
                actions = playerViewModel,
                switchMode = modeViewModel::switchTo,
                onQuit = modeViewModel::goHome,
                onSetVizStyle = visualizerViewModel::setStyle,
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
                            else -> IshellHomeMode(
                                uiState = uiState,
                                onOpenPlayer = { triadState.applyEcho(router.switchToMode(2)) },
                                onPickFiles = { uris: List<Uri> -> playerViewModel.setPlaylist(uris) },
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
