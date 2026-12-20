// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.PlayerUiState
import com.ishell.app.formatCodecSummary
import com.ishell.app.lyrics.Lyrics
import com.ishell.app.lyrics.LyricsState
import com.ishell.app.lyrics.LyricsStyle
import com.ishell.app.lyrics.LyricsTimeline
import com.ishell.app.ui.VisualizerCanvas
import com.ishell.app.ui.ascii.AsciiLogoSize
import com.ishell.app.ui.ascii.AsciiLogoText
import com.ishell.app.ui.components.FitText
import com.ishell.app.ui.components.GrowingStack
import com.ishell.app.ui.components.LYRICS_LINE_INDENT
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.ThemePaletteRow
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.components.currentLyricsLine
import com.ishell.app.ui.components.lyricsLineColor
import com.ishell.app.ui.components.paneVerticalChrome
import com.ishell.app.ui.components.rememberAnimationsDisabled
import com.ishell.app.ui.components.rememberCursorBlink
import com.ishell.app.ui.components.rememberLyricsClock
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.player.VizStyle
import kotlin.math.roundToInt

/** `cava` and `queue` as tall as on the board; whatever is left below the panes is wallpaper. */
private val CAVA_HEIGHT = 228.dp

/** Their floor on a short screen, so `cava` never collapses to an unreadable strip. */
private val CAVA_MIN_HEIGHT = 110.dp

/** Under this height (a 360×640 phone has ~500dp here) the panes move closer, so the four rows still fit. */
private val SHORT_SCREEN = 560.dp

/** Same, in landscape, where they share the height with `lyrics`/`monitor`. */
private val CAVA_MIN_HEIGHT_WIDE = 88.dp

/** `lyrics` is narrower than `monitor`, as on the board (304 : 440). */
private const val LYRICS_WEIGHT = 0.41f

/** Text lines in `lyrics` and `monitor`: odd, so the current lyrics line has as many above as below. */
private const val LYRICS_LINES = 5

/** How many sizes down the current line may go to fit whole. */
private const val LYRICS_MIN_DELTA = -4

/** In landscape: as many as `monitor` has. */
private const val LYRICS_LINES_WIDE = 4

/**
 * Mode `1` — `ishell` home (docs/design.md §6.1). Panes, top to bottom: now
 * playing, [cava | queue], [lyrics | monitor], playlist · git. In landscape,
 * two columns: now playing and playlist · git, then the other four.
 * [monitorPane] and [gitPane] come from outside because they observe their
 * own clocks: those updates then recompose that pane alone.
 *
 * Panes are sized to their *content*, not stretched to fill the mode area:
 * whatever's left below shows the wallpaper through — this composable never
 * paints that area itself, so [com.ishell.app.ui.components.MountainWallpaper],
 * drawn as an earlier sibling in `IshellApp`, shows through untouched. Only
 * when they can't fit (a short screen with a large `font`) does it scroll.
 */
@Composable
fun IshellHomeMode(
    uiState: PlayerUiState,
    onOpenPlayer: () -> Unit,
    libraryHasTracks: Boolean,
    onOpenLibrary: () -> Unit,
    onOpenAbout: () -> Unit,
    queuePane: @Composable (Modifier) -> Unit,
    monitorPane: @Composable (Modifier) -> Unit,
    gitPane: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    vizStyle: VizStyle = VizStyle.Bars,
    onZoomViz: () -> Unit = {},
    lyrics: LyricsState = LyricsState(),
    lyricsStyle: LyricsStyle = LyricsStyle.Cursor,
    onOpenLyrics: () -> Unit = {},
) {
    val density = IshellTheme.density

    val nowPlaying: @Composable (isWide: Boolean) -> Unit = { isWide ->
        NowPlayingPane(uiState, onOpenPlayer, libraryHasTracks, onOpenLibrary, onOpenAbout, Modifier.fillMaxWidth(), tight = isWide)
    }
    val cavaAndQueue: @Composable () -> Unit = {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pane(
                label = "cava",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentDescription = "cava, visualizador de áudio",
                onZoom = onZoomViz,
            ) {
                VisualizerCanvas(style = vizStyle, modifier = Modifier.fillMaxSize())
            }
            queuePane(Modifier.weight(1f).fillMaxHeight())
        }
    }
    val lyricsAndMonitor: @Composable (lines: Int) -> Unit = { lines ->
        Row(
            modifier = Modifier.fillMaxWidth().height(textLineHeight() * lines + paneVerticalChrome()),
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

    BoxWithConstraints(modifier = modifier) {
        val isWide = maxWidth > maxHeight
        val top = density.space(if (isWide) 8.dp else 16.dp)
        val gap = density.space(if (isWide || maxHeight < SHORT_SCREEN) 8.dp else 16.dp)
        val bottom = density.space(8.dp)
        val viewport = maxHeight - top - bottom
        Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top, start = 8.dp, end = 8.dp, bottom = bottom)) {
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(0.48f), verticalArrangement = Arrangement.spacedBy(gap)) {
                        nowPlaying(true)
                        gitPane(Modifier.fillMaxWidth())
                    }
                    GrowingStack(viewport, growing = 0, minGrowing = maxOf(CAVA_MIN_HEIGHT_WIDE, homeQueueMinHeight()), gap = gap, modifier = Modifier.weight(0.52f), maxGrowing = CAVA_HEIGHT) {
                        cavaAndQueue()
                        lyricsAndMonitor(LYRICS_LINES_WIDE)
                    }
                }
            } else {
                GrowingStack(viewport, growing = 1, minGrowing = maxOf(CAVA_MIN_HEIGHT, homeQueueMinHeight()), gap = gap, maxGrowing = CAVA_HEIGHT) {
                    nowPlaying(false)
                    cavaAndQueue()
                    lyricsAndMonitor(LYRICS_LINES)
                    gitPane(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun textLineHeight(): Dp {
    val style = TextStyle(fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp())
    val measurer = rememberTextMeasurer()
    val height = remember(measurer, style) { measurer.measure("Ag", style).size.height }
    return with(LocalDensity.current) { height.toDp() }
}

/**
 * The home's `lyrics` pane content (docs/design.md §6.1/§6.6): the current
 * line in the chosen `lyrics_style`, whole (it wraps) and vertically
 * centered, with as many sung lines above (faint) and next ones below (fg
 * then dim) as fit entirely; `sem letra` in faint when there is nothing to
 * show. Plain lyrics show their first lines, dim (no time to follow).
 */
@Composable
private fun LyricsPreview(uiState: PlayerUiState, state: LyricsState, requestedStyle: LyricsStyle) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val textStyle = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp())
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val lines = (maxHeight / textLineHeight()).roundToInt().coerceAtLeast(1)
        val measurer = rememberTextMeasurer()
        val box = constraints
        when (val lyrics = state.loaded?.lyrics) {
            is Lyrics.Synced -> {
                val animationsOff = rememberAnimationsDisabled()
                val style = LyricsTimeline.effectiveStyle(requestedStyle, lyrics)
                val clock by rememberLyricsClock(uiState.positionMs, uiState.isPlaying, smooth = style == LyricsStyle.Typewriter && !animationsOff)
                val blink by rememberCursorBlink(enabled = !animationsOff && style == LyricsStyle.Cursor)
                val current = LyricsTimeline.currentLineIndex(lyrics.lines, clock, state.totalOffsetMs)
                // Before the first line is sung, it's the one centered, still as a next one.
                val center = current.coerceIn(0, lyrics.lines.lastIndex.coerceAtLeast(0))
                val sideLine: @Composable (Int) -> Unit = { index ->
                    BasicText(
                        text = LYRICS_LINE_INDENT + lyrics.lines[index].text.ifBlank { "·" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = textStyle.copy(color = lyricsLineColor(index, current, tokens, nextInFg = 1)),
                    )
                }
                val above = (center - 1 downTo 0).take(lines / 2)
                val below = (center + 1..lyrics.lines.lastIndex).take(lines / 2)
                CenteredLines(above = above.size, modifier = Modifier.fillMaxSize()) {
                    if (center == current) {
                        val line = lyrics.lines[center]
                        val filled = if (style == LyricsStyle.Typewriter) {
                            LyricsTimeline.filledChars(line, lyrics.lines.getOrNull(center + 1)?.timeMs, clock, state.totalOffsetMs, stepped = animationsOff)
                        } else {
                            null
                        }
                        // A line too long even for the whole pane gets smaller instead of cut.
                        val fitting = remember(line.text, style, box, textStyle) {
                            val widest = currentLyricsLine(line.text, style, line.text.length, true, tokens)
                            (0 downTo LYRICS_MIN_DELTA).map { textStyle.copy(fontSize = density.textSp(it)) }.let { sizes ->
                                sizes.firstOrNull { measurer.measure(widest, it, constraints = Constraints(maxWidth = box.maxWidth)).size.height <= box.maxHeight }
                                    ?: sizes.last()
                            }
                        }
                        BasicText(
                            text = currentLyricsLine(line.text, style, filled, blink, tokens),
                            overflow = TextOverflow.Ellipsis,
                            style = fitting,
                        )
                    } else {
                        sideLine(center)
                    }
                    above.forEach { sideLine(it) }
                    below.forEach { sideLine(it) }
                }
            }
            is Lyrics.Plain -> Column {
                lyrics.lines.filter { it.isNotBlank() }.take(lines).forEach { line ->
                    BasicText(line, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle.copy(color = tokens.dim))
                }
            }
            null -> BasicText(if (state.loading) "" else "sem letra", style = textStyle.copy(color = tokens.faint))
        }
    }
}

/**
 * The first child centered in the height; the next [above] ones stacked up
 * from it, nearest first, and the rest down. A line that wouldn't fit whole
 * isn't drawn, nor is anything past it.
 */
@Composable
private fun CenteredLines(above: Int, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val lines = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val center = lines.firstOrNull() ?: return@layout
            val centerTop = ((constraints.maxHeight - center.height) / 2).coerceAtLeast(0)
            center.place(0, centerTop)
            var top = centerTop
            for (line in lines.drop(1).take(above)) {
                top -= line.height
                if (top < 0) break
                line.place(0, top)
            }
            var bottom = centerTop + center.height
            for (line in lines.drop(1 + above)) {
                if (bottom + line.height > constraints.maxHeight) break
                line.place(0, bottom)
                bottom += line.height
            }
        }
    }
}

@Composable
private fun NowPlayingPane(
    uiState: PlayerUiState,
    onOpenPlayer: () -> Unit,
    libraryHasTracks: Boolean,
    onOpenLibrary: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
    /** Landscape: no gaps nor palette strip, so `playlist · git` fits whole under it on a 360dp-high phone. */
    tight: Boolean = false,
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
        Row(modifier = Modifier.fillMaxWidth()) {
            TrackCover(
                coverArt = uiState.coverArt,
                seed = uiState.currentTitle?.hashCode() ?: 0,
                modifier = Modifier
                    .size(COVER_SIZE)
                    .clickable(enabled = hasTrack) { onOpenPlayer() },
            )

            Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                val titleStyle = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp(3))
                val bodyStyle = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp())
                val title = uiState.currentTitle ?: "no track loaded"
                val rows = if (hasTrack) {
                    listOf(
                        "artist" to (uiState.currentArtist ?: "—"),
                        "album" to (uiState.currentAlbum ?: "—"),
                        "time" to "${formatMs(uiState.positionMs)} / ${formatMs(uiState.durationMs)}",
                        "codec" to formatCodecSummary(uiState.codec, uiState.bitrateKbps, uiState.sampleRateHz),
                        "queue" to "${uiState.currentIndex + 1} / ${uiState.queueSize}",
                    )
                } else {
                    emptyList()
                }
                val hint = if (libraryHasTracks) "nada tocando · :4 abre a library" else "library vazia · :4 para adicionar música"
                val measurer = rememberTextMeasurer()
                BoxWithConstraints {
                    // The logo only takes room no text wants: the widest line, unwrapped, decides.
                    val textWidth = with(LocalDensity.current) {
                        val widest = maxOf(
                            measurer.measure(title, titleStyle, softWrap = false).size.width,
                            (if (hasTrack) rows.map { (label, value) -> label.padEnd(META_LABEL_COLUMNS) + value } else listOf(hint))
                                .maxOf { measurer.measure(it, bodyStyle, softWrap = false).size.width },
                        )
                        widest.toDp()
                    }
                    val logoWidth = (maxWidth - textWidth - LOGO_GAP).coerceAtMost(LOGO_WIDTH)
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(text = title, style = titleStyle)
                            rows.forEach { (label, value) -> MetaRow(label, value, gap = if (tight) 0.dp else 2.dp) }
                            if (!hasTrack) {
                                BasicText(text = hint, modifier = Modifier.padding(top = 8.dp).clickable { onOpenLibrary() }, style = bodyStyle)
                            }
                        }
                        if (logoWidth >= LOGO_MIN_WIDTH) {
                            Box(
                                modifier = Modifier
                                    .clickable(onClick = onOpenAbout)
                                    .semantics {
                                        contentDescription = "logo do ishell, toque para abrir o sobre"
                                        role = Role.Button
                                    },
                            ) {
                                AsciiLogoText(AsciiLogoSize.Small, width = logoWidth)
                            }
                        }
                    }
                }
                if (!tight) ThemePaletteRow(tokens = tokens, modifier = Modifier.fillMaxWidth().padding(top = density.space(8.dp)), barHeight = 7.dp)
            }
        }
    }
}

/** As on the board. */
private val COVER_SIZE = 80.dp

/** The logo's width on the board; with less room it shrinks, down to [LOGO_MIN_WIDTH], where it stops being legible and goes away. */
private val LOGO_WIDTH = 108.dp
private val LOGO_MIN_WIDTH = 84.dp
private val LOGO_GAP = 8.dp

/** "artist " — the longest label plus one space. */
private const val META_LABEL_COLUMNS = 7

@Composable
private fun MetaRow(label: String, value: String, gap: Dp) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(modifier = Modifier.padding(top = gap)) {
        // Padded in columns (the font is monospaced), not a fixed dp width, so the
        // value column follows mode C's `font` instead of wrapping "artist" at 17sp.
        BasicText(
            text = label.padEnd(META_LABEL_COLUMNS),
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
        val style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp())
        // `mp3 320k 44.1k`, `1:01 / 2:42`: without the last parts when there's no room.
        val separator = mapOf("codec" to " ", "time" to " / ")[label]
        if (separator != null) {
            val parts = value.split(separator)
            FitText(parts.indices.reversed().map { AnnotatedString(parts.take(it + 1).joinToString(separator)) }, style)
        } else {
            BasicText(text = value, style = style)
        }
    }
}
