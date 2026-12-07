// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import com.ishell.app.PlayerUiState
import com.ishell.app.ui.VisualizerCanvas
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.PixelCover
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme

/**
 * Mode `2` — `player` (docs/design.md §6.2), reusing the spike's existing
 * transport/visualizer rather than the richer 2b content: no artwork-derived
 * palette (by design, §6.2), no repeat/shuffle (no such state exists yet),
 * no `⤢` full-screen visualizer target (that's 2b's new visualizer).
 *
 * Transport taps go through [onPrevious]/[onTogglePlayPause]/[onNext]
 * instead of calling a `PlayerViewModel` directly: those callbacks are
 * expected to route through the same `CommandRouter` the `:` command line
 * uses, so a transport *tap* echoes the same `": next"`-style text a typed
 * command would (docs/design.md §3) — see the call site in `IshellApp`.
 *
 * docs/design.md item 9 (landscape): a cover sized by *width* (square,
 * `aspectRatio(1f)`) would be taller than the whole screen once the screen
 * is wider than it is tall, pushing transport off-screen. So in landscape
 * this switches to a side-by-side layout (cover on the left, sized by
 * *height* instead; details on the right, scrollable) rather than relying
 * on scrolling alone — closer to docs/android.md §6's landscape sketch for
 * this same mode.
 */
@UnstableApi
@Composable
fun PlayerMode(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth > maxHeight
        // Extra top clearance for the same reason IshellHomeMode has it: a
        // pane's label straddles its own top border by -9dp, so the first
        // pane in the mode needs more than a plain 8dp gutter above it or
        // the label pokes into the status bar inset (visual review item 4).
        val outerPadding = Modifier.padding(top = 16.dp, start = 8.dp, end = 8.dp, bottom = 8.dp)

        if (isWide) {
            Row(
                modifier = Modifier.fillMaxSize().then(outerPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pane(
                    label = "cover",
                    modifier = Modifier.fillMaxHeight(),
                    contentDescription = "capa do álbum",
                ) {
                    PixelCover(
                        seed = uiState.currentTitle?.hashCode() ?: 0,
                        modifier = Modifier.fillMaxHeight().aspectRatio(1f),
                    )
                }

                PlayerDetails(
                    uiState = uiState,
                    onPrevious = onPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().then(outerPadding).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Pane(
                    label = "cover",
                    modifier = Modifier.fillMaxWidth(),
                    contentDescription = "capa do álbum",
                ) {
                    PixelCover(
                        seed = uiState.currentTitle?.hashCode() ?: 0,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    )
                }

                PlayerDetails(
                    uiState = uiState,
                    onPrevious = onPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Track metadata + progress, `cava`, and transport — each inside its own
 * [Pane] (visual review item 2): text and controls must never sit directly
 * on the wallpaper, bare, where a bright patch of it can make them
 * unreadable. Every stacked pane here needs >=16dp of clearance above it for
 * the same label-straddles-the-border reason noted in [PlayerMode] (item 5).
 */
@Composable
private fun PlayerDetails(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Pane(
            label = "track",
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "faixa, ${uiState.currentTitle ?: "nenhuma faixa carregada"}",
        ) {
            Column {
                BasicText(
                    text = uiState.currentTitle ?: "no track loaded",
                    style = TextStyle(color = IshellTheme.tokens.accent, fontFamily = IshellFontFamily, fontSize = (IshellTheme.density.bodyTextSp + 5).sp),
                )
                MetaRow("artist", uiState.currentArtist ?: "—")
                MetaRow("queue", "${uiState.currentIndex + 1} / ${uiState.queueSize}")

                ProgressBar(
                    positionMs = uiState.positionMs,
                    durationMs = uiState.durationMs,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }

        Pane(
            label = "cava",
            modifier = Modifier.fillMaxWidth().height(96.dp),
            contentDescription = "cava, visualizador de áudio",
        ) {
            VisualizerCanvas(modifier = Modifier.fillMaxSize())
        }

        val hasQueue = uiState.queueSize > 0
        Pane(
            label = "transport",
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "controles de reprodução",
        ) {
            Column {
                if (uiState.nextTitle != null) {
                    BasicText(
                        text = "next ${uiState.nextTitle}",
                        style = TextStyle(color = IshellTheme.tokens.dim, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.bodyTextSp.sp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = if (uiState.nextTitle != null) 8.dp else 0.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    TransportButton("prev", enabled = hasQueue, onClick = onPrevious)
                    TransportButton(
                        label = if (uiState.isPlaying) "pause" else "play",
                        enabled = hasQueue,
                        onClick = onTogglePlayPause,
                    )
                    TransportButton("next", enabled = hasQueue, onClick = onNext)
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
            modifier = Modifier.padding(end = 8.dp),
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
        BasicText(
            text = value,
            style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
    }
}

/** Non-interactive (no seek yet — that's new playback logic, out of scope for this etapa). */
@Composable
private fun ProgressBar(positionMs: Long, durationMs: Long, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicText(formatMs(positionMs), style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        Canvas(
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .weight(1f)
                .height(4.dp),
        ) {
            drawRect(color = tokens.border, size = size)
            drawRect(color = tokens.accent, size = Size(size.width * fraction, size.height))
            drawRect(
                color = tokens.fg,
                topLeft = Offset((size.width * fraction - 1f).coerceAtLeast(0f), 0f),
                size = Size(2f, size.height),
            )
        }
        BasicText(formatMs(durationMs), style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
    }
}

@Composable
private fun TransportButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Box(
        modifier = Modifier
            .height(48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = if (enabled) tokens.fg else tokens.dim,
                fontFamily = IshellFontFamily,
                fontSize = (density.bodyTextSp + 1).sp,
            ),
        )
    }
}
