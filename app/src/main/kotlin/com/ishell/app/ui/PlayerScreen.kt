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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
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

    // targetSdk 37 forces edge-to-edge (MainActivity.enableEdgeToEdge()), so the root
    // has to claim its own safe-drawing insets or content starts under the status bar
    // (review bug #1).
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
    ) {
        TerminalButton(
            label = "choose files",
            onClick = { pickFiles.launch(arrayOf("audio/*")) },
            modifier = Modifier.fillMaxWidth(),
        )

        TrackInfo(uiState = uiState, modifier = Modifier.padding(vertical = 16.dp))

        // weight(1f) instead of a fixed aspectRatio: in landscape a 2:1 aspect ratio
        // against the full width is taller than the screen, pushing the transport
        // controls off-screen (review bug #2). This way the visualizer always takes
        // exactly whatever vertical space is left over, in both orientations.
        VisualizerCanvas(modifier = Modifier.fillMaxWidth().weight(1f))

        val hasQueue = uiState.queueSize > 0
        TransportControls(
            isPlaying = uiState.isPlaying,
            enabled = hasQueue,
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
    enabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // TODO(docs/android.md, etapa 2): with an empty queue, MediaController.play()
    // trips MediaSessionImpl's onPlaybackResumption warning (there's nothing persisted
    // to resume). Real queue persistence/resumption is a later-stage concern; for this
    // spike it's enough to just not let the user hit play/prev/next with nothing
    // loaded (review bug #3).
    Row(modifier = modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        TerminalButton(label = "prev", enabled = enabled, onClick = onPrevious)
        TerminalButton(label = if (isPlaying) "pause" else "play", enabled = enabled, onClick = onPlayPause)
        TerminalButton(label = "next", enabled = enabled, onClick = onNext)
    }
}

/** A deliberately non-Material "button": a bordered box with monospaced text. */
@Composable
private fun TerminalButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .background(if (enabled) Color.DarkGray else Color(0xFF1A1A1A))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = if (enabled) Color.White else Color.Gray,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
            ),
        )
    }
}

private fun formatMs(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
