// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ishell.app.PlayerUiState
import com.ishell.app.ui.components.CurrentTrackMarker
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.VisualizerCanvas
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.player.VizStyle

/** `up next` never shows more than this many queued titles (docs/design.md §6.1 visual review item 3). */
private const val MAX_UP_NEXT_LINES = 6

/**
 * Mode `1` — `ishell` home (docs/design.md §6.1), state 1.0: no identity
 * header (that's the 1.5 `profile` state). Panes, top to bottom: now
 * playing, [cava | up next]. The lyrics/monitor panes from the mockup are
 * out of scope until those modes exist.
 *
 * Panes are sized to their *content*, not stretched to fill the mode area
 * (visual review item 3): `cava` gets a fixed quarter of the available
 * height, `up next` wraps its (capped) line count. Whatever's left below
 * shows the wallpaper through — this composable never paints that area
 * itself, so [com.ishell.app.ui.components.MountainWallpaper], drawn as an
 * earlier sibling in `IshellApp`, shows through untouched.
 */
@Composable
fun IshellHomeMode(
    uiState: PlayerUiState,
    onOpenPlayer: () -> Unit,
    onPickFiles: (List<android.net.Uri>) -> Unit,
    vizStyle: VizStyle = VizStyle.Bars,
    onZoomViz: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val cavaHeight = maxHeight * 0.25f

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                // Extra top clearance: a pane's label straddles its own top
                // border by -9dp (see Pane's KDoc) -- without it, the first
                // pane's label would poke up into the status bar inset
                // (visual review item 4).
                .padding(top = 16.dp, start = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            NowPlayingPane(
                uiState = uiState,
                onOpenPlayer = onOpenPlayer,
                onPickFiles = onPickFiles,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pane(
                    label = "cava",
                    modifier = Modifier.weight(1f).height(cavaHeight),
                    contentDescription = "cava, visualizador de áudio",
                    onZoom = onZoomViz,
                ) {
                    VisualizerCanvas(style = vizStyle, modifier = Modifier.fillMaxSize())
                }

                Pane(
                    label = "up next",
                    modifier = Modifier.weight(1f),
                    contentDescription = "up next, próximas faixas na fila",
                ) {
                    UpNextList(uiState)
                }
            }
        }
    }
}

@Composable
private fun NowPlayingPane(
    uiState: PlayerUiState,
    onOpenPlayer: () -> Unit,
    onPickFiles: (List<android.net.Uri>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val hasTrack = uiState.currentTitle != null

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> if (uris.isNotEmpty()) onPickFiles(uris) }

    Pane(
        label = "now playing",
        modifier = modifier,
        contentDescription = if (hasTrack) {
            "now playing, ${uiState.currentTitle}, ${uiState.currentArtist ?: ""}, " +
                "${formatMs(uiState.positionMs)} de ${formatMs(uiState.durationMs)}"
        } else {
            "now playing, nenhuma faixa carregada, toque para escolher arquivos"
        },
        onOpenMode = if (hasTrack) onOpenPlayer else null,
        openModeDescription = "abrir modo player",
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            TrackCover(
                coverArt = uiState.coverArt,
                seed = uiState.currentTitle?.hashCode() ?: 0,
                modifier = Modifier
                    .size(96.dp)
                    .clickable(enabled = hasTrack) { onOpenPlayer() },
            )

            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                BasicText(
                    text = uiState.currentTitle ?: "no track loaded",
                    style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp + 3).sp),
                )
                if (hasTrack) {
                    MetaRow("artist", uiState.currentArtist ?: "—")
                    MetaRow("time", "${formatMs(uiState.positionMs)} / ${formatMs(uiState.durationMs)}")
                    MetaRow("queue", "${uiState.currentIndex + 1} / ${uiState.queueSize}")
                } else {
                    BasicText(
                        text = "[ choose files ]",
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clickable { pickFiles.launch(arrayOf("audio/*")) },
                        style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(modifier = Modifier.padding(top = 2.dp)) {
        BasicText(
            text = label,
            modifier = Modifier.width(56.dp),
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
        BasicText(
            text = value,
            style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
    }
}

@Composable
private fun UpNextList(uiState: PlayerUiState) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val upcoming = uiState.queueTitles.drop(uiState.currentIndex).take(MAX_UP_NEXT_LINES)
    val remaining = (uiState.queueSize - uiState.currentIndex - 1).coerceAtLeast(0)

    Column(modifier = Modifier.fillMaxWidth()) {
        upcoming.forEachIndexed { index, title ->
            val isCurrent = index == 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) {
                    CurrentTrackMarker(color = tokens.accent, modifier = Modifier.size((density.bodyTextSp - 3).dp))
                    BasicText(" ", style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
                } else {
                    BasicText("  ", style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
                }
                BasicText(
                    text = title,
                    style = TextStyle(
                        color = if (isCurrent) tokens.accent else tokens.fg,
                        fontFamily = IshellFontFamily,
                        fontSize = density.bodyTextSp.sp,
                    ),
                )
            }
        }
        if (uiState.queueSize > 0) {
            val footer = if (remaining == 0) {
                "fim da fila"
            } else {
                "+$remaining · ${formatMs(uiState.queueRemainingMs)}"
            }
            BasicText(
                text = footer,
                modifier = Modifier.padding(top = 4.dp),
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
            )
        }
    }
}
