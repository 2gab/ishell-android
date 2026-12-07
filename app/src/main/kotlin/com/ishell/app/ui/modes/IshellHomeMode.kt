// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ishell.app.PlayerUiState
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.PixelCover
import com.ishell.app.ui.VisualizerCanvas
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme

/**
 * Mode `1` — `ishell` home (docs/design.md §6.1), state 1.0: no identity
 * header (that's the 1.5 `profile` state). Panes, top to bottom: now
 * playing, [cava | up next]. The lyrics/monitor panes from the mockup are
 * out of scope until those modes exist.
 */
@Composable
fun IshellHomeMode(
    uiState: PlayerUiState,
    onOpenPlayer: () -> Unit,
    onPickFiles: (List<android.net.Uri>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NowPlayingPane(
            uiState = uiState,
            onOpenPlayer = onOpenPlayer,
            onPickFiles = onPickFiles,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pane(
                label = "cava",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentDescription = "cava, visualizador de áudio",
            ) {
                VisualizerCanvas(modifier = Modifier.fillMaxSize())
            }

            Pane(
                label = "up next",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentDescription = "up next, próximas faixas na fila",
            ) {
                UpNextList(uiState)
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
            PixelCover(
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
    val upcoming = uiState.queueTitles.drop(uiState.currentIndex)
    val remaining = (uiState.queueSize - uiState.currentIndex - 1).coerceAtLeast(0)

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.weight(1f)) {
            upcoming.forEachIndexed { index, title ->
                val isCurrent = index == 0
                Row {
                    BasicText(
                        text = if (isCurrent) "▶ " else "  ",
                        style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                    )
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
        }
        if (uiState.queueSize > 0) {
            BasicText(
                text = "+$remaining",
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
            )
        }
    }
}
