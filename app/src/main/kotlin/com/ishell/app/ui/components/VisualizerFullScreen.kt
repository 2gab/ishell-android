// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.ishell.app.PlayerUiState
import com.ishell.app.ui.VisualizerCanvas
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.player.VizStyle
import kotlin.math.abs

/** Total horizontal drag needed to count as a prev/next swipe (same threshold the cover gesture uses). */
private val SWIPE_THRESHOLD = 56.dp

/**
 * The `⤢` zoom destination for any `cava` pane, and `:viz full` in any mode (docs/design.md §5, §6.2 —
 * 02b-viz.png): header with title/artist/position, the visualizer itself
 * with its state/frequency-range labels, a style selector, and a footer
 * hint. `↙` (or back) closes the zoom back to whichever mode opened it —
 * never mode `1` specifically, unlike `:q` (docs/design.md §5's "só dá zoom
 * no próprio painel, sem trocar de modo").
 *
 * In landscape this occupies the entire screen (docs/design.md item E);
 * `isWide` here only changes padding, since the layout itself already reads
 * fine edge-to-edge in both orientations.
 *
 * The footer hint's "↕ sensitivity" is unimplemented: docs/design.md §7
 * only specifies *automatic* gain, not a manual override, so there is no
 * sensitivity control to wire up here yet — the text is kept because it's
 * what the approved mockup shows, same principle as docs/design.md §11's
 * other "mockup is the source of truth" calls.
 */
@Composable
fun VisualizerFullScreen(
    uiState: PlayerUiState,
    vizStyle: VizStyle,
    onSetStyle: (VizStyle) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth > maxHeight
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = if (isWide) 8.dp else 16.dp, start = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VizHeader(uiState = uiState, onDismiss = onDismiss)

            Pane(
                label = "viz",
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentDescription = "visualizador em tela cheia, estilo ${vizStyle.token}, ganho automático, " +
                    "30 hertz a 16 quilohertz, escala logarítmica",
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        BasicText(
                            text = "viz · ${vizStyle.token} · auto gain",
                            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                        )
                        BasicText(
                            text = "30 Hz – 16 kHz · log",
                            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                        )
                    }
                    VisualizerCanvas(
                        style = vizStyle,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .skipGestures(onPrevious = onPrevious, onNext = onNext),
                    )
                }
            }

            StyleSelectorRow(current = vizStyle, onSelect = onSetStyle)

            BasicText(
                text = "rotate for landscape · ← → skip · ↕ sensitivity",
                modifier = Modifier.fillMaxWidth().background(tokens.bar).padding(horizontal = 4.dp, vertical = 2.dp),
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
            )
        }
    }
}

@Composable
private fun VizHeader(uiState: PlayerUiState, onDismiss: () -> Unit) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            BasicText(
                text = uiState.currentTitle ?: "no track loaded",
                style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp(3)),
            )
            BasicText(
                text = "${uiState.currentArtist ?: "—"} · ${formatMs(uiState.positionMs)} / ${formatMs(uiState.durationMs)}",
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(onClick = onDismiss)
                .semantics { contentDescription = "fechar visualizador em tela cheia" },
            contentAlignment = Alignment.Center,
        ) {
            PaneActionGlyphIcon(glyph = PaneActionGlyph.Collapse, color = tokens.dim, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun StyleSelectorRow(current: VizStyle, onSelect: (VizStyle) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VizStyle.entries.forEach { style ->
            StyleButton(
                label = if (style == VizStyle.Blocks) "▁▃▅▇" else style.token,
                selected = style == current,
                onClick = { onSelect(style) },
                contentDescription = "visualizador estilo ${style.token}",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StyleButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val borderModifier = if (selected) Modifier.border(1.dp, tokens.accent) else Modifier
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(borderModifier)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = if (selected) tokens.accent else tokens.fg,
                fontFamily = IshellFontFamily,
                fontSize = density.textSp(),
            ),
        )
    }
}

/** Horizontal swipe = prev/next, same threshold/semantics as the cover gesture (docs/design.md §6.2, §3). */
private fun Modifier.skipGestures(onPrevious: () -> Unit, onNext: () -> Unit): Modifier = this.pointerInput(Unit) {
    var totalDx = 0f
    val thresholdPx = SWIPE_THRESHOLD.toPx()
    detectHorizontalDragGestures(
        onDragStart = { totalDx = 0f },
        onDragEnd = {
            if (totalDx <= -thresholdPx) onNext() else if (totalDx >= thresholdPx) onPrevious()
        },
    ) { change, dragAmount ->
        change.consume()
        totalDx += dragAmount
        if (abs(totalDx) > thresholdPx * 3) totalDx = totalDx.coerceIn(-thresholdPx * 3, thresholdPx * 3)
    }
}
