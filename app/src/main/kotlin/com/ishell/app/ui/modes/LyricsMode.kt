// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.ishell.app.PlayerUiState
import com.ishell.app.command.formatSignedMs
import com.ishell.app.lyrics.LyricLine
import com.ishell.app.lyrics.Lyrics
import com.ishell.app.lyrics.LyricsState
import com.ishell.app.lyrics.LyricsStyle
import com.ishell.app.lyrics.LyricsTimeline
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.ui.components.LYRICS_LINE_INDENT
import com.ishell.app.ui.components.FitText
import com.ishell.app.ui.components.PaneActionGlyph
import com.ishell.app.ui.components.PaneActionGlyphIcon
import com.ishell.app.ui.components.ScrollIndicator
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.components.currentLyricsLine
import com.ishell.app.ui.components.lyricsLineColor
import com.ishell.app.ui.components.rememberAnimationsDisabled
import com.ishell.app.ui.components.rememberCursorBlink
import com.ishell.app.ui.components.rememberLyricsClock
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.delay

/** After the user scrolls the lyrics by hand, auto-scroll waits this long before easing back (docs/design.md §6.6). */
private const val MANUAL_SCROLL_PAUSE_MS = 5_000L

/** One tap on `−100 ms`/`+100 ms`. */
const val LYRICS_OFFSET_STEP_MS = 100L

/**
 * Mode `6` — `lyrics` (docs/design.md §6.6, mockups `06-lyrics.png`,
 * `06a-lyrics-cursor.png`, `06b-lyrics-typewriter.png`). Top to bottom: a
 * mini now playing (tap → mode 2), the lyrics pane, the offset buttons. In
 * landscape the now playing and the buttons stack on the left and the
 * lyrics take the rest.
 *
 * Stateless apart from scroll: every action is a callback the app routes
 * through the command router, so taps echo like the typed command
 * (`:2`, `:seek 1:12`, `:lyrics offset +100`, `:lyrics offset 0`).
 */
@Composable
fun LyricsMode(
    uiState: PlayerUiState,
    lyrics: LyricsState,
    style: LyricsStyle,
    onOpenPlayer: () -> Unit,
    onSeekToLine: (line: LyricLine) -> Unit,
    onOffsetStep: (deltaMs: Long) -> Unit,
    onOffsetReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = IshellTheme.density
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth > maxHeight
        val leftColumnWidth = maxWidth * 0.38f
        val outer = Modifier.fillMaxSize().padding(top = density.space(16.dp), start = 8.dp, end = 8.dp, bottom = density.space(8.dp))
        val offsetEnabled = lyrics.synced != null
        if (isWide) {
            Row(modifier = outer, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier.width(leftColumnWidth).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(density.space(12.dp)),
                ) {
                    MiniNowPlaying(uiState, onOpenPlayer, Modifier.fillMaxWidth())
                    Spacer(Modifier.weight(1f))
                    OffsetButtons(lyrics.userOffsetMs, offsetEnabled, onOffsetStep, onOffsetReset, Modifier.fillMaxWidth())
                }
                LyricsPane(uiState, lyrics, style, onSeekToLine, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(modifier = outer, verticalArrangement = Arrangement.spacedBy(density.space(12.dp))) {
                MiniNowPlaying(uiState, onOpenPlayer, Modifier.fillMaxWidth())
                LyricsPane(uiState, lyrics, style, onSeekToLine, Modifier.weight(1f).fillMaxWidth())
                OffsetButtons(lyrics.userOffsetMs, offsetEnabled, onOffsetStep, onOffsetReset, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Cover, title, `artist · 1:12 / 5:20`, and `2 ↗` — the whole box opens mode 2. */
@Composable
private fun MiniNowPlaying(uiState: PlayerUiState, onOpenPlayer: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val hasTrack = uiState.currentTitle != null
    val detail = buildString {
        uiState.currentArtist?.let { append(it).append(" · ") }
        append("${formatMs(uiState.positionMs)} / ${formatMs(uiState.durationMs)}")
    }
    Row(
        modifier = modifier
            .background(tokens.panel)
            .border(1.dp, tokens.border)
            .clickable(enabled = hasTrack, onClick = onOpenPlayer)
            .clearAndSetSemantics {
                contentDescription = if (hasTrack) "${uiState.currentTitle}, $detail, abrir modo player" else "nada tocando"
                role = Role.Button
                if (hasTrack) onClick { onOpenPlayer(); true }
            }
            .padding(density.space(12.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackCover(coverArt = uiState.coverArt, seed = uiState.currentTitle?.hashCode() ?: 0, modifier = Modifier.size(48.dp))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            BasicText(
                text = uiState.currentTitle ?: "nada tocando",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontWeight = FontWeight.Bold, fontSize = density.textSp(1)),
            )
            if (hasTrack) {
                BasicText(
                    text = detail,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                )
            }
        }
        if (hasTrack) {
            BasicText("${ModeRegistry.tokenOf(2)} ", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()))
            PaneActionGlyphIcon(glyph = PaneActionGlyph.OpenMode, color = tokens.dim, modifier = Modifier.size(12.dp))
        }
    }
}

/** The bordered lyrics pane: `lyrics · synced`/`lyrics · sem sincronia` on the left of its top line, the source/grain on the right. */
@Composable
private fun LyricsPane(
    uiState: PlayerUiState,
    lyrics: LyricsState,
    style: LyricsStyle,
    onSeekToLine: (LyricLine) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val loaded = lyrics.loaded
    val label = buildAnnotatedString {
        append("lyrics")
        when (loaded?.lyrics) {
            is Lyrics.Synced -> append(" · synced")
            // Why the text stands still: there's no time in it to follow.
            is Lyrics.Plain -> withStyle(SpanStyle(tokens.faint)) { append(" · sem sincronia") }
            null -> {}
        }
    }
    Column(
        modifier = modifier
            .background(tokens.panel)
            .border(2.dp, tokens.accent)
            .padding(start = 8.dp, top = 6.dp, end = 8.dp, bottom = 6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = density.space(6.dp))) {
            BasicText(
                text = label,
                modifier = Modifier.weight(1f),
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-2)),
            )
            loaded?.let {
                BasicText(it.cornerLabel, style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-2)))
            }
        }
        val body = Modifier.weight(1f).fillMaxWidth()
        when (val content = loaded?.lyrics) {
            is Lyrics.Synced -> SyncedLyrics(uiState, content, lyrics.totalOffsetMs, style, onSeekToLine, body)
            is Lyrics.Plain -> PlainLyrics(content, body)
            null -> EmptyLyrics(lyrics, uiState.currentTitle != null, body)
        }
    }
}

@Composable
private fun SyncedLyrics(
    uiState: PlayerUiState,
    lyrics: Lyrics.Synced,
    offsetMs: Long,
    requestedStyle: LyricsStyle,
    onSeekToLine: (LyricLine) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val animationsOff = rememberAnimationsDisabled()
    val style = LyricsTimeline.effectiveStyle(requestedStyle, lyrics)
    val clock by rememberLyricsClock(uiState.positionMs, uiState.isPlaying, smooth = style == LyricsStyle.Typewriter && !animationsOff)
    val blink by rememberCursorBlink(enabled = !animationsOff && style == LyricsStyle.Cursor)
    val current = LyricsTimeline.currentLineIndex(lyrics.lines, clock, offsetMs)
    val listState = rememberLazyListState()

    FollowCurrentLine(listState, current, animate = !animationsOff)

    Row(modifier = modifier) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxHeight()) {
            items(lyrics.lines.size) { index ->
                val line = lyrics.lines[index]
                val isCurrent = index == current
                val time = formatMs(line.timeMs)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = IshellDensity.MIN_TOUCH_DP.dp)
                        .clickable { onSeekToLine(line) }
                        .semantics(mergeDescendants = true) {
                            contentDescription = "$time, ${line.text.ifBlank { "pausa" }}${if (isCurrent) ", linha atual" else ""}, toque para ir"
                        }
                        .padding(vertical = density.space(4.dp)),
                    verticalAlignment = if (isCurrent) Alignment.Top else Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = time.padEnd(6),
                        modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = if (isCurrent) 6.dp else 0.dp),
                        style = TextStyle(
                            color = if (isCurrent) tokens.accent else tokens.faint,
                            fontFamily = IshellFontFamily,
                            fontSize = density.textSp(-1),
                        ),
                    )
                    if (isCurrent) {
                        val filled = if (style == LyricsStyle.Typewriter) {
                            LyricsTimeline.filledChars(line, lyrics.lines.getOrNull(index + 1)?.timeMs, clock, offsetMs, stepped = animationsOff)
                        } else {
                            null
                        }
                        BasicText(
                            text = currentLyricsLine(line.text, style, filled, blink, tokens),
                            modifier = Modifier.weight(1f),
                            style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp(4)),
                        )
                    } else {
                        BasicText(
                            text = LYRICS_LINE_INDENT + line.text.ifBlank { "·" },
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                color = lyricsLineColor(index, current, tokens),
                                fontFamily = IshellFontFamily,
                                fontSize = density.textSp(2),
                            ),
                        )
                    }
                }
            }
        }
        ScrollIndicator(listState = listState)
    }
}

/**
 * Keeps the current line near the middle (docs/design.md §6.6). A drag by
 * the user pauses this; [MANUAL_SCROLL_PAUSE_MS] after the drag ends it
 * eases back. Programmatic scrolls aren't drags, so they never pause it.
 */
@Composable
private fun FollowCurrentLine(listState: LazyListState, current: Int, animate: Boolean) {
    var pausedUntil by remember { mutableLongStateOf(0L) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            pausedUntil = when (interaction) {
                is DragInteraction.Start -> Long.MAX_VALUE
                is DragInteraction.Stop, is DragInteraction.Cancel -> System.currentTimeMillis() + MANUAL_SCROLL_PAUSE_MS
                else -> pausedUntil
            }
        }
    }
    LaunchedEffect(current, pausedUntil, animate) {
        val wait = pausedUntil - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        val target = current.coerceAtLeast(0)
        val info = listState.layoutInfo
        val itemHeight = info.visibleItemsInfo.firstOrNull { it.index == target }?.size
            ?: info.visibleItemsInfo.firstOrNull()?.size ?: 0
        val centerOffset = -((info.viewportSize.height - itemHeight) / 2)
        if (animate) listState.animateScrollToItem(target, centerOffset) else listState.scrollToItem(target, centerOffset)
    }
}

@Composable
private fun PlainLyrics(lyrics: Lyrics.Plain, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val listState = rememberLazyListState()
    Row(modifier = modifier) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxHeight()) {
            items(lyrics.lines.size) { index ->
                BasicText(
                    text = lyrics.lines[index],
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = density.space(3.dp)),
                    style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp(2)),
                )
            }
        }
        ScrollIndicator(listState = listState)
    }
}

@Composable
private fun EmptyLyrics(lyrics: LyricsState, hasTrack: Boolean, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val text = when {
        !hasTrack -> "sem letra · nada tocando"
        lyrics.loading -> ""
        else -> "sem letra · coloque ${lyrics.expectedLrcName ?: "<nome-do-arquivo>.lrc"} ao lado do áudio"
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        BasicText(
            text = text,
            modifier = Modifier.padding(horizontal = 16.dp),
            style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
    }
}

/** `−100 ms` · `offset +N` · `+100 ms` (06-lyrics); the middle one resets to 0. Disabled (faint, inert) without synced lyrics. */
@Composable
private fun OffsetButtons(
    userOffsetMs: Long,
    enabled: Boolean,
    onStep: (Long) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OffsetButton("−100 ms", "atrasar letra 100 milissegundos", enabled, primary = false, onClick = { onStep(-LYRICS_OFFSET_STEP_MS) }, modifier = Modifier.weight(1f))
        OffsetButton(
            "offset ${formatSignedMs(userOffsetMs)}",
            "offset da letra ${formatSignedMs(userOffsetMs)} milissegundos, toque para zerar",
            enabled,
            primary = true,
            onClick = onReset,
            modifier = Modifier.weight(1.3f),
        )
        OffsetButton("+100 ms", "adiantar letra 100 milissegundos", enabled, primary = false, onClick = { onStep(LYRICS_OFFSET_STEP_MS) }, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun OffsetButton(
    text: String,
    description: String,
    enabled: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val color = when {
        !enabled -> tokens.faint
        primary -> tokens.accent
        else -> tokens.fg
    }
    Box(
        modifier = modifier
            .heightIn(min = 56.dp)
            .background(if (primary && enabled) tokens.surface else tokens.panel)
            .border(if (primary && enabled) 2.dp else 1.dp, if (primary && enabled) tokens.accent else tokens.border)
            .clickable(enabled = enabled, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = if (enabled) description else "$description, indisponível sem letra sincronizada"
                role = Role.Button
                if (enabled) onClick { onClick(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Just the number when `−100 ms` or `offset 0` doesn't fit.
        val number = text.removeSuffix(" ms").removePrefix("offset ")
        FitText(listOf(AnnotatedString(text), AnnotatedString(number)), TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.textSp(1)))
    }
}
