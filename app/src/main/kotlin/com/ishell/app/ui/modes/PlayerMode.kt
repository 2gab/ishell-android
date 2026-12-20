// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.PlayerUiState
import com.ishell.app.command.RepeatMode
import com.ishell.app.formatCodecSummary
import com.ishell.app.ui.components.BarGlyph
import com.ishell.app.ui.components.BarGlyphIcon
import com.ishell.app.ui.components.BlockMeterBar
import com.ishell.app.ui.components.FirstThatFits
import com.ishell.app.ui.components.FitText
import com.ishell.app.ui.components.PaneActionGlyph
import com.ishell.app.ui.components.PaneActionGlyphIcon
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.components.charsWidth
import com.ishell.app.ui.components.textSizeDp
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.app.volumeIndexToPercent
import kotlin.math.abs

/** Below this drag distance, a cover gesture hasn't committed to an axis yet (docs/design.md §6.2). */
private val AXIS_LOCK_THRESHOLD = 12.dp

/** Total horizontal drag needed on the cover to count as a prev/next swipe, not a stray touch. */
private val SWIPE_THRESHOLD = 56.dp

/**
 * Vertical drag distance on the cover worth one real `STREAM_MUSIC` step
 * (docs/design.md §6.2) — a fixed distance per *step*, not per percent
 * point, since a step's percent size varies with the device's own
 * `getStreamMaxVolume` (15, 25, …).
 */
private val VOLUME_DRAG_PX_PER_INDEX = 24.dp

// The board's sizes (docs/design.md §6.2), 390dp wide.
private const val COVER_WIDTH_SHARE = 0.8f
private val FRAME_PADDING = 12.dp
private val PROGRESS_HEIGHT = 32.dp
private val BUTTON_HEIGHT = 54.dp
private val BUTTON_HEIGHT_WIDE = 48.dp
private val NEXT_LINE_HEIGHT = 36.dp
private val CONTROLS_GAP = 6.dp

/** The cover's TV lines: one dark line in every three. */
private val SCANLINE_PITCH = 3.dp
private val SCANLINE_HEIGHT = 1.dp
private const val SCANLINE_ALPHA = 0.22f

/**
 * Mode `2` — `player` (docs/design.md §6.2): the cover in its `now playing`
 * frame and the centered title float over the wallpaper; progress, buttons
 * and the `next` line stand at the bottom. In landscape the cover goes to
 * the left and everything else to its right.
 *
 * Taps and gestures all go through callbacks the caller wires to the same
 * `CommandRouter` the `:` command line uses, so every one of them echoes
 * the matching `":"`-style text and TalkBack announcement a typed command
 * would (docs/design.md §3, §8) — see the call site in `IshellApp`.
 */
@Composable
fun PlayerMode(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    /** The cover's `→` and `←` swipes: the buttons' commands, with the gesture in the echo. */
    onSwipePrevious: () -> Unit,
    onSwipeNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cover: @Composable (Modifier) -> Unit = { CoverFrame(uiState, onSwipePrevious, onSwipeNext, onVolumeChange, it) }
    val controls: @Composable (wide: Boolean) -> Unit = { wide ->
        ProgressPane(uiState.positionMs, uiState.durationMs, onSeek)
        TransportRow(uiState, onPrevious, onTogglePlayPause, onNext, if (wide) BUTTON_HEIGHT_WIDE else BUTTON_HEIGHT)
        NextLine(uiState, onToggleShuffle, onCycleRepeat)
    }
    // The frame's labels reach half a line past it.
    val labelRoom = maxOf(10.dp, frameLabelStraddle() + 2.dp)
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            val height = maxHeight
            // At most half the width, for a window that is barely wider than tall.
            val coverMost = (maxWidth - 32.dp) / 2
            Row(
                Modifier.fillMaxSize().padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                cover(Modifier.widthIn(max = coverMost).padding(vertical = labelRoom).aspectRatio(1f))
                // With a large font the technical line goes first; past that this scrolls instead of cutting anything.
                Box(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = height),
                    contentAlignment = Alignment.Center,
                ) {
                    FirstThatFits(
                        listOf(true, false).map { technical ->
                            {
                                Column(
                                    Modifier.padding(vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(CONTROLS_GAP),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    TitleBlock(uiState, technical)
                                    controls(true)
                                }
                            }
                        },
                        orientation = Orientation.Vertical,
                        keepLast = true,
                        limit = height,
                    )
                }
            }
        } else {
            val coverMost = maxWidth * COVER_WIDTH_SHARE
            Column(
                Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, top = labelRoom, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(CONTROLS_GAP),
            ) {
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(maxOf(12.dp, labelRoom), Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The largest square in what the title leaves, up to the board's share of the width.
                    cover(Modifier.weight(1f, fill = false).widthIn(max = coverMost).aspectRatio(1f))
                    TitleBlock(uiState)
                }
                controls(false)
            }
        }
    }
}

/**
 * The cover in its 2dp `accent` frame, `● now playing` and the place in the
 * queue breaking the border, with dark lines over it like an old TV's. It's
 * also the gesture surface (docs/design.md §6.2): a horizontal swipe skips
 * prev/next, a vertical drag adjusts the device's volume — both echoed as
 * the same commands a typed `:next`/`:vol` would be (§3). The axis is locked
 * on whichever direction the drag committed to first, so a diagonal touch
 * doesn't fire both at once.
 */
@Composable
private fun CoverFrame(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val localDensity = LocalDensity.current
    val latestVolumeIndex = rememberUpdatedState(uiState.volumeIndex)
    val latestVolumeMaxIndex = rememberUpdatedState(uiState.volumeMaxIndex)
    val latestVolumeFixed = rememberUpdatedState(uiState.volumeFixed)
    val latestOnVolumeChange = rememberUpdatedState(onVolumeChange)
    val latestOnPrevious = rememberUpdatedState(onPrevious)
    val latestOnNext = rememberUpdatedState(onNext)
    val swipeThresholdPx = with(localDensity) { SWIPE_THRESHOLD.toPx() }
    val axisLockThresholdPx = with(localDensity) { AXIS_LOCK_THRESHOLD.toPx() }
    val volumeDragPxPerIndex = with(localDensity) { VOLUME_DRAG_PX_PER_INDEX.toPx() }
    val straddle = frameLabelStraddle()
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .background(tokens.panel)
                .border(2.dp, tokens.accent)
                .padding(FRAME_PADDING)
                .drawWithContent {
                    drawContent()
                    val pitch = SCANLINE_PITCH.toPx()
                    val line = Size(size.width, SCANLINE_HEIGHT.toPx())
                    var y = pitch - line.height
                    while (y < size.height) {
                        drawRect(Color.Black.copy(alpha = SCANLINE_ALPHA), Offset(0f, y), line)
                        y += pitch
                    }
                }
                .semantics { contentDescription = "capa do álbum, arraste para os lados para trocar de faixa, para cima ou para baixo para o volume" }
                .pointerInputAxisDrag(
                    axisLockThresholdPx = axisLockThresholdPx,
                    onHorizontalDragEnd = { totalDx ->
                        when {
                            totalDx <= -swipeThresholdPx -> latestOnNext.value()
                            totalDx >= swipeThresholdPx -> latestOnPrevious.value()
                        }
                    },
                    onVerticalDrag = { totalDy, baseIndex, lastApplied ->
                        val maxIndex = latestVolumeMaxIndex.value
                        if (latestVolumeFixed.value) {
                            lastApplied
                        } else {
                            val index = (baseIndex - (totalDy / volumeDragPxPerIndex).toInt()).coerceIn(0, maxIndex)
                            if (index != lastApplied) latestOnVolumeChange.value(volumeIndexToPercent(index, maxIndex))
                            index
                        }
                    },
                    currentVolume = { latestVolumeIndex.value },
                ),
        ) {
            TrackCover(coverArt = uiState.coverArt, seed = uiState.currentTitle?.hashCode() ?: 0, modifier = Modifier.fillMaxSize())
        }
        if (uiState.currentTitle != null) {
            FrameLabel("● now playing", Modifier.align(Alignment.TopStart).offset(x = 12.dp, y = -straddle))
            if (uiState.queueSize > 0) {
                FrameLabel("${uiState.currentIndex + 1} / ${uiState.queueSize}", Modifier.align(Alignment.BottomEnd).offset(x = -12.dp, y = straddle))
            }
        }
    }
}

/** Half a label's line, so each one sits astride the border. */
@Composable
private fun frameLabelStraddle(): Dp = textSizeDp(-3) * 0.66f

@Composable
private fun FrameLabel(text: String, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    BasicText(
        text,
        modifier.background(tokens.panelOpaque).padding(horizontal = 4.dp),
        maxLines = 1,
        softWrap = false,
        style = text(tokens.faint, sizeDelta = -3),
    )
}

/** Title, `artist · album · year`, `codec · plays`, centered on a `panel` patch as wide as they are. */
@Composable
private fun TitleBlock(uiState: PlayerUiState, technical: Boolean = true) {
    val tokens = IshellTheme.tokens
    val center = TextStyle(textAlign = TextAlign.Center)
    Column(
        Modifier.background(tokens.panel).padding(horizontal = 14.dp, vertical = 6.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            uiState.currentTitle ?: "no track loaded",
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = text(tokens.accent, sizeDelta = 5).copy(fontWeight = FontWeight.Bold).merge(center),
        )
        if (uiState.currentTitle == null) {
            BasicText("nada tocando · :4 abre a library", style = text(tokens.dim).merge(center))
            return@Column
        }
        val credits = listOfNotNull(uiState.currentArtist, uiState.currentAlbum)
        if (credits.isNotEmpty()) {
            BasicText(
                buildAnnotatedString {
                    credits.forEachIndexed { index, credit ->
                        if (index > 0) withStyle(SpanStyle(tokens.faint)) { append(" · ") }
                        append(credit)
                    }
                    uiState.year?.let { withStyle(SpanStyle(tokens.faint)) { append(" · $it") } }
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = text(tokens.fg).merge(center),
            )
        }
        if (technical) {
            // Without the plays when both don't fit on the line.
            val lines = listOf(uiState.currentPlays, null).mapNotNull { technicalLine(uiState.codec, uiState.bitrateKbps, uiState.sampleRateHz, it) }
            if (lines.isNotEmpty()) FitText(lines.map(::AnnotatedString), text(tokens.faint, sizeDelta = -1))
        }
    }
}

/** `mp3 320k 44.1k · plays 9`, without what isn't known. */
internal fun technicalLine(codec: String?, bitrateKbps: Int?, sampleRateHz: Int?, plays: Int?): String? =
    listOfNotNull(
        formatCodecSummary(codec, bitrateKbps, sampleRateHz).takeIf { it != "—" },
        plays?.let { "plays $it" },
    ).joinToString(" · ").ifEmpty { null }

/**
 * One [Modifier.pointerInput] gesture detector shared by [CoverFrame]: tracks
 * cumulative drag distance from the gesture's start, locks onto whichever
 * axis exceeds [axisLockThresholdPx] first, then either reports the total
 * horizontal distance once the gesture ends ([onHorizontalDragEnd]) or
 * recomputes the target volume continuously as the vertical drag continues
 * ([onVerticalDrag], called again only when the rounded percent actually
 * changes).
 */
private fun Modifier.pointerInputAxisDrag(
    axisLockThresholdPx: Float,
    onHorizontalDragEnd: (totalDx: Float) -> Unit,
    onVerticalDrag: (totalDy: Float, baseVolume: Int, lastApplied: Int) -> Int,
    currentVolume: () -> Int,
): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        var axis: DragAxis? = null
        var totalDx = 0f
        var totalDy = 0f
        var baseVolume = 0
        var lastApplied = 0
        detectDragGestures(
            onDragStart = {
                axis = null
                totalDx = 0f
                totalDy = 0f
                baseVolume = currentVolume()
                lastApplied = baseVolume
            },
            onDragEnd = { if (axis == DragAxis.Horizontal) onHorizontalDragEnd(totalDx) },
        ) { change, dragAmount ->
            change.consume()
            totalDx += dragAmount.x
            totalDy += dragAmount.y
            if (axis == null && (abs(totalDx) > axisLockThresholdPx || abs(totalDy) > axisLockThresholdPx)) {
                axis = if (abs(totalDx) > abs(totalDy)) DragAxis.Horizontal else DragAxis.Vertical
            }
            if (axis == DragAxis.Vertical) {
                lastApplied = onVerticalDrag(totalDy, baseVolume, lastApplied)
            }
        }
    },
)

private enum class DragAxis { Horizontal, Vertical }

/** Elapsed, `■■■`, total. A tap or a drag anywhere on the blocks seeks. */
@Composable
private fun ProgressPane(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    val tokens = IshellTheme.tokens
    var widthPx by remember { mutableFloatStateOf(0f) }
    val latestDuration by rememberUpdatedState(durationMs)
    val latestOnSeek by rememberUpdatedState(onSeek)

    fun seekTo(fraction: Float) {
        if (latestDuration > 0) latestOnSeek((fraction.coerceIn(0f, 1f) * latestDuration).toLong())
    }

    fun seekAtX(x: Float) {
        if (widthPx > 0f) seekTo(x / widthPx)
    }

    Row(
        Modifier.fillMaxWidth().heightIn(min = PROGRESS_HEIGHT).playerPane().padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(formatMs(positionMs), style = text(tokens.fg, sizeDelta = -1))
        Box(
            Modifier
                .padding(horizontal = 8.dp)
                .weight(1f)
                .height(PROGRESS_HEIGHT)
                .onSizeChanged { widthPx = it.width.toFloat() }
                .pointerInput(Unit) { detectTapGestures(onPress = { seekAtX(it.x) }) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { seekAtX(it.x) },
                        onHorizontalDrag = { change, _ -> seekAtX(change.position.x) },
                    )
                }
                .semantics {
                    contentDescription = "posição na faixa, arraste para avançar"
                    progressBarRangeInfo = ProgressBarRangeInfo(if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f, 0f..1f)
                    setProgress { seekTo(it); true }
                },
            contentAlignment = Alignment.Center,
        ) {
            BlockMeterBar(positionMs.toInt(), durationMs.toInt(), tokens.accent, Modifier.fillMaxWidth())
        }
        BasicText(formatMs(durationMs), style = text(tokens.dim, sizeDelta = -1))
    }
}

/** prev / play·pause / next, the middle one wider and in `accent`. */
@Composable
private fun TransportRow(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    height: Dp,
) {
    val enabled = uiState.queueSize > 0
    Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(CONTROLS_GAP)) {
        TransportButton(BarGlyph.Previous, "faixa anterior", enabled, onPrevious, Modifier.weight(1f))
        TransportButton(
            if (uiState.isPlaying) BarGlyph.Pause else BarGlyph.Play,
            if (uiState.isPlaying) "pausar" else "tocar",
            enabled, onTogglePlayPause, Modifier.weight(1.4f), primary = true,
        )
        TransportButton(BarGlyph.Next, "próxima faixa", enabled, onNext, Modifier.weight(1f))
    }
}

@Composable
private fun TransportButton(
    glyph: BarGlyph,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    primary: Boolean = false,
) {
    val tokens = IshellTheme.tokens
    Box(
        modifier
            .fillMaxHeight()
            .background(tokens.panel)
            .then(if (primary) Modifier.background(tokens.accent.copy(alpha = 0.2f)).border(2.dp, tokens.accent) else Modifier.border(1.dp, tokens.border))
            .clickable(enabled = enabled, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                if (enabled) onClick { onClick(); true } else disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        val color = if (!enabled) tokens.faint else if (primary) tokens.accent else tokens.fg
        BarGlyphIcon(glyph, color, Modifier.size(20.dp))
    }
}

private const val NEXT_KEY = "next "
private const val NEXT_TITLE_MIN_CHARS = 8

/** `next <title> · ⇄ off · ↻ all`. */
@Composable
private fun NextLine(uiState: PlayerUiState, onToggleShuffle: () -> Unit, onCycleRepeat: () -> Unit) {
    val tokens = IshellTheme.tokens
    Row(
        Modifier.fillMaxWidth().heightIn(min = NEXT_LINE_HEIGHT).playerPane().padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val next = uiState.nextTitle
        BoxWithConstraints(Modifier.weight(1f).clearAndSetSemantics { contentDescription = "próxima faixa, ${next ?: "nenhuma"}" }) {
            // Too narrow for both: the title matters more than its key.
            val showKey = maxWidth >= charsWidth(NEXT_KEY.length + NEXT_TITLE_MIN_CHARS)
            Row {
                if (showKey) BasicText(NEXT_KEY, style = text(tokens.faint))
                BasicText(next ?: "—", maxLines = 1, overflow = TextOverflow.Ellipsis, style = text(if (next != null) tokens.fg else tokens.faint))
            }
        }
        Separator()
        ModeToggle(
            glyph = PaneActionGlyph.Shuffle,
            value = if (uiState.shuffleEnabled) "on" else "off",
            active = uiState.shuffleEnabled,
            onClick = onToggleShuffle,
            description = "embaralhar, ${if (uiState.shuffleEnabled) "ativado" else "desativado"}",
        )
        Separator()
        ModeToggle(
            glyph = PaneActionGlyph.Repeat,
            value = uiState.repeatMode.token,
            active = uiState.repeatMode != RepeatMode.Off,
            onClick = onCycleRepeat,
            description = uiState.repeatMode.announcement,
        )
    }
}

@Composable
private fun Separator() = BasicText("·", style = text(IshellTheme.tokens.faint))

/** The glyph is drawn ([PaneActionGlyphIcon], neither codepoint is in JetBrains Mono); the value is `ok` when on, `faint` when off. */
@Composable
private fun ModeToggle(glyph: PaneActionGlyph, value: String, active: Boolean, onClick: () -> Unit, description: String) {
    val tokens = IshellTheme.tokens
    Row(
        Modifier
            .heightIn(min = NEXT_LINE_HEIGHT)
            .widthIn(min = 48.dp)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick(); true }
            }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        PaneActionGlyphIcon(glyph = glyph, color = tokens.dim, modifier = Modifier.size(textSizeDp(1)))
        BasicText(" $value", maxLines = 1, softWrap = false, style = text(if (active) tokens.ok else tokens.faint))
    }
}

@Composable
private fun Modifier.playerPane(): Modifier = background(IshellTheme.tokens.panel).border(1.dp, IshellTheme.tokens.border)

@Composable
private fun text(color: Color, sizeDelta: Int = 0) =
    TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp(sizeDelta))
