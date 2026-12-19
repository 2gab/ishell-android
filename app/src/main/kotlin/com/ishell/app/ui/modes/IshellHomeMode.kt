// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextOverflow
import com.ishell.app.PlayerUiState
import com.ishell.app.lyrics.Lyrics
import com.ishell.app.lyrics.LyricsState
import com.ishell.app.lyrics.LyricsStyle
import com.ishell.app.lyrics.LyricsTimeline
import com.ishell.app.ui.components.LYRICS_LINE_INDENT
import com.ishell.app.ui.components.currentLyricsLine
import com.ishell.app.ui.components.lyricsLineColor
import com.ishell.app.ui.components.rememberAnimationsDisabled
import com.ishell.app.ui.components.rememberCursorBlink
import com.ishell.app.ui.components.rememberLyricsClock
import com.ishell.app.formatCodecSummary
import com.ishell.app.ui.components.PlayingIndicator
import com.ishell.app.ui.components.PlayingState
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.ThemePaletteRow
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.VisualizerCanvas
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.player.VizStyle

/** `up next` never shows more than this many queued titles (docs/design.md §6.1). */
private const val MAX_UP_NEXT_LINES = 8

/** `cava`'s floor so it never collapses to an unreadable strip in landscape (same idea as `PlayerMode`'s own floor). */
private val CAVA_MIN_HEIGHT = 120.dp

/**
 * Mode `1` — `ishell` home (docs/design.md §6.1), state 1.0: no identity
 * header (that's the 1.5 `profile` state). Panes, top to bottom: now
 * playing, [cava | up next], [lyrics (`01b-status-paused.png`) | monitor].
 * [monitorPane] comes from outside because it observes its own samplers:
 * their 1 Hz updates then recompose that pane alone.
 *
 * Panes are sized to their *content*, not stretched to fill the mode area
 * (visual review item 3): `cava` gets a fixed quarter of the available
 * height (floored at [CAVA_MIN_HEIGHT] so it never collapses to a sliver in
 * landscape), `up next` wraps its (capped) line count. Whatever's left below
 * shows the wallpaper through — this composable never paints that area
 * itself, so [com.ishell.app.ui.components.MountainWallpaper], drawn as an
 * earlier sibling in `IshellApp`, shows through untouched.
 */
@Composable
fun IshellHomeMode(
    uiState: PlayerUiState,
    onOpenPlayer: () -> Unit,
    libraryHasTracks: Boolean,
    onOpenLibrary: () -> Unit,
    monitorPane: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    vizStyle: VizStyle = VizStyle.Bars,
    onZoomViz: () -> Unit = {},
    lyrics: LyricsState = LyricsState(),
    lyricsStyle: LyricsStyle = LyricsStyle.Cursor,
    onOpenLyrics: () -> Unit = {},
) {
    val density = IshellTheme.density
    BoxWithConstraints(modifier = modifier) {
        val cavaHeight = (maxHeight * 0.25f).coerceAtLeast(CAVA_MIN_HEIGHT)

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                // Extra top clearance: a pane's label straddles its own top
                // border by -9dp (see Pane's KDoc) -- without it, the first
                // pane's label would poke up into the status bar inset
                // (visual review item 4).
                .padding(top = density.space(16.dp), start = 8.dp, end = 8.dp, bottom = density.space(8.dp)),
            verticalArrangement = Arrangement.spacedBy(density.space(16.dp)),
        ) {
            NowPlayingPane(
                uiState = uiState,
                onOpenPlayer = onOpenPlayer,
                libraryHasTracks = libraryHasTracks,
                onOpenLibrary = onOpenLibrary,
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

            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pane(
                    label = "lyrics",
                    modifier = Modifier.weight(LYRICS_WEIGHT).fillMaxHeight().clickable(onClick = onOpenLyrics),
                    contentDescription = "lyrics, letra da faixa, toque para abrir o modo lyrics",
                    onOpenMode = onOpenLyrics,
                    openModeDescription = "abrir modo lyrics",
                ) {
                    LyricsPreview(uiState, lyrics, lyricsStyle)
                }
                monitorPane(Modifier.weight(1f - LYRICS_WEIGHT).fillMaxHeight())
            }
        }
    }
}

/** `lyrics` is narrower than `monitor`, as on the board (300 : 428). */
private const val LYRICS_WEIGHT = 0.41f

/** Lines shown by the home's `lyrics` pane: one sung, the current one, two next (01b). */
private const val LYRICS_PREVIEW_LINES = 4

/**
 * The home's `lyrics` pane content (docs/design.md §6.1/§6.6): the sung
 * line in faint, the current one in the chosen `lyrics_style`, the next
 * ones in fg then dim; `sem letra` in faint when there is nothing to show.
 * Plain lyrics show their first lines, dim (no time to follow).
 */
@Composable
private fun LyricsPreview(uiState: PlayerUiState, state: LyricsState, requestedStyle: LyricsStyle) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val textStyle = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp())
    Column(modifier = Modifier.fillMaxWidth()) {
        when (val lyrics = state.loaded?.lyrics) {
            is Lyrics.Synced -> {
                val animationsOff = rememberAnimationsDisabled()
                val style = LyricsTimeline.effectiveStyle(requestedStyle, lyrics)
                val clock by rememberLyricsClock(uiState.positionMs, uiState.isPlaying, smooth = style == LyricsStyle.Typewriter && !animationsOff)
                val blink by rememberCursorBlink(enabled = !animationsOff && style == LyricsStyle.Cursor)
                val current = LyricsTimeline.currentLineIndex(lyrics.lines, clock, state.totalOffsetMs)
                val first = (current - 1).coerceAtLeast(0).coerceAtMost((lyrics.lines.size - LYRICS_PREVIEW_LINES).coerceAtLeast(0))
                for (index in first until minOf(first + LYRICS_PREVIEW_LINES, lyrics.lines.size)) {
                    val line = lyrics.lines[index]
                    if (index == current) {
                        val filled = if (style == LyricsStyle.Typewriter) {
                            LyricsTimeline.filledChars(line, lyrics.lines.getOrNull(index + 1)?.timeMs, clock, state.totalOffsetMs, stepped = animationsOff)
                        } else {
                            null
                        }
                        BasicText(
                            text = currentLyricsLine(line.text, style, filled, blink, tokens),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = textStyle,
                        )
                    } else {
                        BasicText(
                            text = LYRICS_LINE_INDENT + line.text.ifBlank { "·" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = textStyle.copy(color = lyricsLineColor(index, current, tokens, nextInFg = 1)),
                        )
                    }
                }
            }
            is Lyrics.Plain -> lyrics.lines.filter { it.isNotBlank() }.take(LYRICS_PREVIEW_LINES).forEach { line ->
                BasicText(line, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle.copy(color = tokens.dim))
            }
            null -> BasicText(if (state.loading) "" else "sem letra", style = textStyle.copy(color = tokens.faint))
        }
    }
}

@Composable
private fun NowPlayingPane(
    uiState: PlayerUiState,
    onOpenPlayer: () -> Unit,
    libraryHasTracks: Boolean,
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val hasTrack = uiState.currentTitle != null

    Pane(
        label = "now playing",
        modifier = modifier,
        contentDescription = if (hasTrack) {
            "now playing, ${uiState.currentTitle}, ${uiState.currentArtist ?: ""}, " +
                "${formatMs(uiState.positionMs)} de ${formatMs(uiState.durationMs)}"
        } else if (libraryHasTracks) {
            "now playing, nada tocando, toque para abrir a biblioteca"
        } else {
            "now playing, biblioteca vazia, toque para abrir o modo library"
        },
        onOpenMode = if (hasTrack) onOpenPlayer else null,
        openModeDescription = "abrir modo player",
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                        style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp(3)),
                    )
                    if (hasTrack) {
                        MetaRow("artist", uiState.currentArtist ?: "—")
                        MetaRow("album", uiState.currentAlbum ?: "—")
                        MetaRow("time", "${formatMs(uiState.positionMs)} / ${formatMs(uiState.durationMs)}")
                        MetaRow("codec", formatCodecSummary(uiState.codec, uiState.bitrateKbps, uiState.sampleRateHz))
                        MetaRow("queue", "${uiState.currentIndex + 1} / ${uiState.queueSize}")
                    } else {
                        BasicText(
                            text = if (libraryHasTracks) "nada tocando · :4 abre a library" else "library vazia · :4 para adicionar música",
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .clickable { onOpenLibrary() },
                            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                        )
                    }
                }
            }

            ThemePaletteRow(tokens = tokens, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
        }
    }
}

/** "artist " — the longest label plus one space. */
private const val META_LABEL_COLUMNS = 7

@Composable
private fun MetaRow(label: String, value: String) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(modifier = Modifier.padding(top = 2.dp)) {
        // Padded in columns (the font is monospaced), not a fixed dp width, so the
        // value column follows mode C's `font` instead of wrapping "artist" at 17sp.
        BasicText(
            text = label.padEnd(META_LABEL_COLUMNS),
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
        BasicText(
            text = value,
            style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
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
                    val playbackState = if (uiState.isPlaying) PlayingState.Playing else PlayingState.Paused
                    PlayingIndicator(state = playbackState, modifier = Modifier.size(width = 8.dp, height = (density.bodyTextSp - 3).dp))
                    BasicText(" ", style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp()))
                } else {
                    BasicText("  ", style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp()))
                }
                BasicText(
                    text = title,
                    style = TextStyle(
                        color = if (isCurrent) tokens.accent else tokens.fg,
                        fontFamily = IshellFontFamily,
                        fontSize = density.textSp(),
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
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
            )
        }
    }
}
