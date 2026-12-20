// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.PlayerUiState
import com.ishell.app.history.RecentPlay
import com.ishell.app.ui.components.DenseRows
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.PlayingIndicator
import com.ishell.app.ui.components.PlayingState
import com.ishell.app.ui.components.lineHeightDp
import com.ishell.app.ui.components.paneVerticalChrome
import com.ishell.app.ui.components.textSizeDp
import com.ishell.app.ui.formatPlayedAgo
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.delay

/** Between each dashed line and the current track. */
private val CURRENT_GAP = 4.dp

/** The least the pane can be and still show what's playing. */
@Composable
internal fun homeQueueMinHeight(): Dp = paneVerticalChrome() + lineHeightDp() + CURRENT_GAP * 4 + 2.dp

private const val PLAYED_AGO_TICK_MS = 20_000L

/**
 * The home's `queue` (docs/design.md §6.1): the last two tracks played, in
 * `faint` with how long ago, the current one between two dashed lines, the
 * next ones and, on the pane's last line, what didn't fit. A tap on a track
 * plays it: again, if it was already played.
 */
@Composable
fun HomeQueuePane(
    uiState: PlayerUiState,
    recentPlays: List<RecentPlay>,
    onPlayAgain: (RecentPlay) -> Unit,
    onPlayQueued: (itemId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp())
    val measurer = rememberTextMeasurer()
    val lineHeight = remember(measurer, style) { measurer.measure("Ag", style).size.height }
    val now by produceState(System.currentTimeMillis(), recentPlays) {
        while (true) {
            value = System.currentTimeMillis()
            delay(PLAYED_AGO_TICK_MS)
        }
    }

    Pane(label = "queue", modifier = modifier, contentDescription = "queue, últimas tocadas e próximas faixas") {
        DenseRows {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val currentExtra = with(LocalDensity.current) { (CURRENT_GAP * 4).roundToPx() }
                val lines = (constraints.maxHeight - currentExtra) / lineHeight
                val queue = HomeQueue.of(recentPlays, uiState.queueDurationsMs, uiState.currentIndex, lines)
                Column(modifier = Modifier.fillMaxSize()) {
                    queue.past.forEach { play ->
                        val ago = formatPlayedAgo(now, play.playedAtUnixMs)
                        QueueRow("${play.title}, tocada há $ago, toque para tocar de novo", onClick = { onPlayAgain(play) }) {
                            BasicText(
                                "  ${play.title}",
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = style.copy(color = tokens.faint),
                            )
                            BasicText(" $ago", maxLines = 1, style = style.copy(color = tokens.faint))
                        }
                    }
                    queue.current?.let { index ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = CURRENT_GAP)
                                .drawBehind {
                                    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                                    listOf(0f, size.height).forEach { y ->
                                        drawLine(tokens.border, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                                    }
                                }
                                .padding(vertical = CURRENT_GAP),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayingIndicator(
                                state = if (uiState.isPlaying) PlayingState.Playing else PlayingState.Paused,
                                modifier = Modifier.size(width = 8.dp, height = textSizeDp(-3)),
                            )
                            BasicText(
                                " ${uiState.queueTitles.getOrElse(index) { "" }}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = style.copy(color = tokens.accent),
                            )
                        }
                    }
                    for (index in queue.next) {
                        val title = uiState.queueTitles.getOrNull(index) ?: continue
                        val itemId = uiState.queueItemIds.getOrNull(index) ?: continue
                        QueueRow("$title, toque para tocar", onClick = { onPlayQueued(itemId) }) {
                            BasicText("  $title", maxLines = 1, overflow = TextOverflow.Ellipsis, style = style.copy(color = tokens.fg))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    queue.footer?.let { BasicText(it, maxLines = 1, style = style.copy(color = tokens.faint)) }
                }
            }
        }
    }
}

/** One tappable line, as tall as its text: the pane's lines touch each other, as on the board. */
@Composable
private fun QueueRow(description: String, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick(); true }
            },
        content = content,
    )
}
