// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import com.ishell.app.PlayerUiState
import com.ishell.app.PlayerViewModel

@UnstableApi // PlayerViewModel is @UnstableApi (see its own KDoc).
@Composable
fun PlayerScreen(viewModel: PlayerViewModel) {
    val uiState by viewModel.uiState.collectAsState()

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.setPlaylist(uris)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        TerminalButton(
            label = "choose files",
            onClick = { pickFiles.launch(arrayOf("audio/*")) },
            modifier = Modifier.fillMaxWidth(),
        )

        TrackInfo(uiState = uiState, modifier = Modifier.padding(vertical = 16.dp))

        VisualizerCanvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f),
        )

        TransportControls(
            isPlaying = uiState.isPlaying,
            onPrevious = viewModel::skipToPrevious,
            onPlayPause = viewModel::togglePlayPause,
            onNext = viewModel::skipToNext,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )
    }
}

@Composable
private fun TrackInfo(uiState: PlayerUiState, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        BasicText(
            text = uiState.currentTitle ?: "no track loaded",
            style = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 16.sp),
        )
        BasicText(
            text = "${formatMs(uiState.positionMs)} / ${formatMs(uiState.durationMs)}" +
                "  ·  queue: ${uiState.queueSize}",
            style = TextStyle(color = Color.Gray, fontFamily = FontFamily.Monospace, fontSize = 13.sp),
        )
    }
}

@Composable
private fun TransportControls(
    isPlaying: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        TerminalButton(label = "prev", onClick = onPrevious)
        TerminalButton(label = if (isPlaying) "pause" else "play", onClick = onPlayPause)
        TerminalButton(label = "next", onClick = onNext)
    }
}

/** A deliberately non-Material "button": a bordered box with monospaced text. */
@Composable
private fun TerminalButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick)
            .background(Color.DarkGray)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
        )
    }
}

private fun formatMs(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
