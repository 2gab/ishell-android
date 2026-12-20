// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.ishell.app.PlayerUiState
import com.ishell.app.formatCodecSummary
import com.ishell.app.volumeIndexToPercent
import com.ishell.app.ui.VisualizerCanvas
import com.ishell.player.VizStyle
import com.ishell.app.command.RepeatMode
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.PaneActionGlyph
import com.ishell.app.ui.components.PaneActionGlyphIcon
import com.ishell.app.ui.components.paneVerticalChrome
import com.ishell.app.ui.components.Stepper
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/** Below this drag distance, a cover gesture hasn't committed to an axis yet (docs/design.md §6.2). */
private val AXIS_LOCK_THRESHOLD = 12.dp

/** Total horizontal drag needed on the cover to count as a prev/next swipe, not a stray touch. */
private val SWIPE_THRESHOLD = 56.dp

/**
 * Vertical drag distance on the cover worth one real `STREAM_MUSIC` step
 * (docs/design.md §6.2 4d-fix) — a fixed distance-per-*step*, not
 * distance-per-percent-point, since a step's percent size varies with the
 * device's own `getStreamMaxVolume` (15, 25, …).
 */
private val VOLUME_DRAG_PX_PER_INDEX = 24.dp

/** One tap of the volume [Stepper] (docs/design.md §6.2 4d-fix) — one real `STREAM_MUSIC` step, clamped to the device's own range. */
internal fun steppedVolumeIndex(currentIndex: Int, maxIndex: Int, delta: Int): Int = (currentIndex + delta).coerceIn(0, maxIndex)

/**
 * Portrait: how the height left over after track/next·mode/transport is split
 * between the cover pane and `cava` (cover : cava). Both flex, so `cava` keeps
 * a real share (C2 item 4: it used to get only what a fixed-size cover left,
 * often a ~30dp strip) and the cover still dominates as in `02-player.png`.
 */
private const val COVER_SHARE = 0.615f

/** The cover's side on the board, as a share of the width: it stops growing there. */
private const val COVER_MAX_WIDTH_SHARE = 0.68f

/**
 * `cava`'s floor in landscape — lower than portrait's because the side-by-side layout gives
 * the whole right column less height to begin with (review item: `cava` was collapsing to
 * just its label there, `track`'s own content was claiming the rest of the column).
 */
private val CAVA_MIN_HEIGHT_LANDSCAPE = 96.dp

/**
 * The content height of the "next"/"mode" row (C2 item 4): one row of 48dp touch targets —
 * `⇄ off`, `↻ all` and the volume [Stepper] side by side in "mode", the next title in
 * "next". Both panes get exactly this plus their own chrome ([paneVerticalChrome]), so they
 * stay aligned and neither has empty space (the old two-row "mode" made both ~122dp tall).
 */
private val NEXT_MODE_CONTENT_HEIGHT = 48.dp

/** The transport pane's content: one row of 48dp [TransportButton]s. */
private val TRANSPORT_CONTENT_HEIGHT = 48.dp

/** [Pane]'s own start/end content padding. */
private val PANE_HORIZONTAL_PADDING = 8.dp

/**
 * Mode `2` — `player` (docs/design.md §6.2): cover (with its own skip/volume
 * gestures), metadata block, interactive progress bar, `cava` (zoomable via
 * `⤢`), next-track/repeat/shuffle/volume row, transport.
 *
 * Transport taps and gestures all go through callbacks the caller wires to
 * the same `CommandRouter` the `:` command line uses, so every one of them
 * echoes the matching `":"`-style text and TalkBack announcement a typed
 * command would (docs/design.md §3, §8) — see the call site in `IshellApp`.
 *
 * docs/design.md item 9 (landscape): a cover sized by *width* (square,
 * `aspectRatio(1f)`) would be taller than the whole screen once the screen
 * is wider than it is tall, pushing transport off-screen. So in landscape
 * this switches to a side-by-side layout (cover and transport on the left,
 * the cover sized by the height left above transport; track, `cava` and
 * next·mode on the right) rather than relying on scrolling alone — closer
 * to docs/android.md §6's landscape sketch for this same mode.
 */
@UnstableApi
@Composable
fun PlayerMode(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onZoomViz: () -> Unit,
    vizStyle: VizStyle = VizStyle.Bars,
    modifier: Modifier = Modifier,
) {
    val density = IshellTheme.density
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth > maxHeight
        // Extra top clearance for the same reason IshellHomeMode has it: a
        // pane's label straddles its own top border by -9dp, so the first
        // pane in the mode needs more than a plain 8dp gutter above it or
        // the label pokes into the status bar inset (visual review item 4).
        val outerPadding = Modifier.padding(top = density.space(16.dp), start = 8.dp, end = 8.dp, bottom = density.space(8.dp))

        if (isWide) {
            // C2 item 4 (landscape): transport moves under the cover, so the right column
            // (track / cava / next·mode) leaves `cava` a visible share instead of a ~20dp strip.
            // The left column is exactly as wide as the square cover that fits above transport.
            val transportHeight = TRANSPORT_CONTENT_HEIGHT + paneVerticalChrome()
            val columnHeight = maxHeight - density.space(16.dp) - density.space(8.dp)
            val coverSide = (columnHeight - transportHeight - density.space(8.dp) - paneVerticalChrome()).coerceAtLeast(0.dp)
            Row(
                modifier = Modifier.fillMaxSize().then(outerPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxHeight().width(coverSide + PANE_HORIZONTAL_PADDING * 2),
                    verticalArrangement = Arrangement.spacedBy(density.space(8.dp)),
                ) {
                    CoverPane(
                        uiState = uiState,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onVolumeChange = onVolumeChange,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        coverModifier = Modifier.size(coverSide),
                        centerCover = true,
                    )
                    TransportPane(uiState, onPrevious, onTogglePlayPause, onNext, Modifier.fillMaxWidth())
                }

                PlayerDetails(
                    uiState = uiState,
                    onPrevious = onPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    onSeek = onSeek,
                    onVolumeChange = onVolumeChange,
                    onCycleRepeat = onCycleRepeat,
                    onToggleShuffle = onToggleShuffle,
                    onZoomViz = onZoomViz,
                    vizStyle = vizStyle,
                    isWide = true,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
            // One column, cover included (C2 item 4): the cover pane and `cava` split whatever
            // the fixed-height panes leave ([PortraitStack]), and
            // the cover is the largest square that fits its share.
            PlayerDetails(
                cover = {
                    CoverPane(
                        uiState = uiState,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onVolumeChange = onVolumeChange,
                        modifier = Modifier
                            .fillMaxSize()
                            // The 16dp gap the cover always had below it (the other panes are 8dp apart).
                            .padding(bottom = density.space(8.dp)),
                        coverModifier = Modifier.aspectRatio(1f),
                        centerCover = true,
                    )
                },
                uiState = uiState,
                onPrevious = onPrevious,
                onTogglePlayPause = onTogglePlayPause,
                onNext = onNext,
                onSeek = onSeek,
                onVolumeChange = onVolumeChange,
                onCycleRepeat = onCycleRepeat,
                onToggleShuffle = onToggleShuffle,
                onZoomViz = onZoomViz,
                vizStyle = vizStyle,
                isWide = false,
                modifier = Modifier.fillMaxSize().then(outerPadding),
            )
        }
    }
}

/**
 * The cover pane with its own gesture surface (docs/design.md §6.2): a
 * horizontal swipe skips prev/next, a vertical drag adjusts device volume —
 * both echoed through the same commands a typed `:next`/`:vol` would be
 * (§3). The axis is locked on whichever direction the drag committed to
 * first so a diagonal touch doesn't fire both at once.
 */
@Composable
private fun CoverPane(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    // Portrait only (review item): the cover there is the largest square fitting the pane's
    // weighted share of the column, narrower than this fillMaxWidth() Pane, so it needs an
    // extra fillMaxSize()+center wrapper to have room to center in. Landscape's cover is already
    // exactly as wide as this pane (fillMaxHeight().aspectRatio(1f), pane itself only
    // fillMaxHeight()), so this stays false there -- wrapping it in a fillMaxWidth() box too
    // would make *this* Pane claim the Row's entire remaining width instead of just the
    // cover's own, squeezing PlayerDetails out of the layout entirely.
    centerCover: Boolean = false,
) {
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { SWIPE_THRESHOLD.toPx() }
    val axisLockThresholdPx = with(density) { AXIS_LOCK_THRESHOLD.toPx() }
    val volumeDragPxPerIndex = with(density) { VOLUME_DRAG_PX_PER_INDEX.toPx() }
    val latestVolumeIndex = rememberUpdatedState(uiState.volumeIndex)
    val latestVolumeMaxIndex = rememberUpdatedState(uiState.volumeMaxIndex)
    val latestVolumeFixed = rememberUpdatedState(uiState.volumeFixed)
    val latestOnVolumeChange = rememberUpdatedState(onVolumeChange)
    val latestOnPrevious = rememberUpdatedState(onPrevious)
    val latestOnNext = rememberUpdatedState(onNext)

    Pane(
        label = "cover",
        modifier = modifier,
        contentDescription = "capa do álbum, $DRAG_HINT",
    ) {
        // See centerCover's own KDoc: only portrait opts into this extra fillMaxWidth()+
        // center wrapper, since only there is the cover narrower than the pane around it.
        // Portrait's pane has a weighted height, so the square cover centers in both axes.
        val coverBoxModifier = if (centerCover) Modifier.fillMaxSize() else Modifier
        Box(modifier = coverBoxModifier, contentAlignment = if (centerCover) Alignment.Center else Alignment.TopCenter) {
            Box(
                modifier = coverModifier.pointerInputAxisDrag(
                    axisLockThresholdPx = axisLockThresholdPx,
                    onHorizontalDragEnd = { totalDx ->
                        when {
                            totalDx <= -swipeThresholdPx -> latestOnNext.value()
                            totalDx >= swipeThresholdPx -> latestOnPrevious.value()
                        }
                    },
                    onVerticalDrag = { totalDy, baseIndex, lastApplied ->
                        val maxIndex = latestVolumeMaxIndex.value
                        val volumeFixed = latestVolumeFixed.value
                        val candidate = if (volumeFixed) lastApplied else (baseIndex - (totalDy / volumeDragPxPerIndex).toInt()).coerceIn(0, maxIndex)
                        if (!volumeFixed && candidate != lastApplied) latestOnVolumeChange.value(volumeIndexToPercent(candidate, maxIndex))
                        candidate
                    },
                    currentVolume = { latestVolumeIndex.value },
                ),
            ) {
                TrackCover(
                    coverArt = uiState.coverArt,
                    seed = uiState.currentTitle?.hashCode() ?: 0,
                    modifier = Modifier.fillMaxSize(),
                )
                // Review item #6: a bright patch of the cover underneath could make this
                // unreadable with nothing behind it -- same `panelOpaque` patch Pane's own
                // corner label/actions already use over arbitrary pane content.
                BasicText(
                    text = DRAG_HINT,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(IshellTheme.tokens.panelOpaque)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    style = TextStyle(
                        color = IshellTheme.tokens.faint,
                        fontFamily = IshellFontFamily,
                        fontSize = IshellTheme.density.textSp(-2),
                    ),
                )
            }
        }
    }
}

private const val DRAG_HINT = "↕ vol · ← → skip"

/**
 * One [Modifier.pointerInput] gesture detector shared by [CoverPane]: tracks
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

/**
 * Track metadata + interactive progress, `cava`, next-track/repeat/shuffle/
 * volume, and transport — each inside its own [Pane] (visual review item 2):
 * text and controls must never sit directly on the wallpaper, bare, where a
 * bright patch of it can make them unreadable. Every stacked pane here needs
 * >=16dp of clearance above it for the same label-straddles-the-border
 * reason noted in [PlayerMode] (item 5).
 */
@Composable
private fun PlayerDetails(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onZoomViz: () -> Unit,
    vizStyle: VizStyle,
    isWide: Boolean,
    modifier: Modifier = Modifier,
    /** Portrait puts the cover pane at the top of this same column ([PortraitStack]). */
    cover: (@Composable () -> Unit)? = null,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    // Nothing here scrolls, in either orientation (review items #3, #4): `cava` takes
    // whatever vertical space is left over (weight(1f) below, same idea landscape already
    // needed), so track/next-row/transport staying fixed-height is what guarantees the
    // whole column always exactly fits this Column's own bounded height, instead of a
    // pane's content silently scrolling past its own bounds or getting clipped.
    // Same 8dp in both orientations (4d-fix item 4): portrait's old 16dp was slack `cava`
    // could no longer afford once the volume `Stepper` made "mode" a real two-row pane.
    val panes: @Composable (cavaModifier: Modifier) -> Unit = { cavaModifier ->
        Pane(
            label = "track",
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "faixa, ${uiState.currentTitle ?: "nenhuma faixa carregada"}",
        ) {
            Column {
                BasicText(
                    text = uiState.currentTitle ?: "no track loaded",
                    style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp(5)),
                )
                MetaRow("artist", uiState.currentArtist ?: "—")
                // `track 1 / 14 · plays 14` (02b-player-volume.png): counted plays from the
                // listening history (docs/design.md §6.8).
                MetaRow("track", trackRow(uiState.trackNumber, uiState.totalTrackCount, uiState.currentPlays))
                // album+codec share a line (review item: in landscape, the narrower right
                // column wraps this block onto enough extra lines to starve `cava`'s own
                // weight(1f) down to its label) -- this is the one row sacrificed to buy that
                // space back instead.
                DualMetaRow(
                    "album", albumRow(uiState.currentAlbum, uiState.year),
                    "codec", formatCodecSummary(uiState.codec, uiState.bitrateKbps, uiState.sampleRateHz),
                )

                InteractiveProgressBar(
                    positionMs = uiState.positionMs,
                    durationMs = uiState.durationMs,
                    onSeek = onSeek,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }

        Pane(
            label = "cava",
            // Whatever the fixed-height panes (and, in portrait, the cover) leave: see the
            // callers below. "mode" staying one compact row is what keeps that a usable height.
            modifier = cavaModifier,
            contentDescription = "cava, visualizador de áudio",
            onZoom = onZoomViz,
        ) {
            VisualizerCanvas(style = vizStyle, modifier = Modifier.fillMaxSize())
        }

        // C2 item 4: "next" and "mode" are exactly one row of content tall, side by side and
        // aligned ("mode" as wide as its controls, "next" takes the rest and ellipsizes). A
        // fixed height rather than height(IntrinsicSize.Min): Pane's Box-based layout
        // doesn't implement intrinsic measurements (that measured a bogus height before).
        Row(
            modifier = Modifier.fillMaxWidth().height(NEXT_MODE_CONTENT_HEIGHT + paneVerticalChrome()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pane(
                label = "next",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentDescription = "próxima faixa, ${uiState.nextTitle ?: "nenhuma"}",
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    BasicText(
                        text = uiState.nextTitle ?: "—",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    )
                }
            }
            Pane(
                label = "mode",
                modifier = Modifier.fillMaxHeight(),
                contentDescription = "modo de reprodução",
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModeToggle(
                        glyph = PaneActionGlyph.Shuffle,
                        value = if (uiState.shuffleEnabled) "on" else "off",
                        active = uiState.shuffleEnabled,
                        onClick = onToggleShuffle,
                        contentDescription = "embaralhar, ${if (uiState.shuffleEnabled) "ativado" else "desativado"}",
                    )
                    ModeToggle(
                        glyph = PaneActionGlyph.Repeat,
                        value = uiState.repeatMode.token,
                        active = uiState.repeatMode != RepeatMode.Off,
                        onClick = onCycleRepeat,
                        contentDescription = uiState.repeatMode.announcement,
                    )
                    Stepper(
                        value = "${uiState.volumePercent}%",
                        canDecrement = !uiState.volumeFixed && uiState.volumeIndex > 0,
                        canIncrement = !uiState.volumeFixed && uiState.volumeIndex < uiState.volumeMaxIndex,
                        onDecrement = {
                            val index = steppedVolumeIndex(uiState.volumeIndex, uiState.volumeMaxIndex, -1)
                            onVolumeChange(volumeIndexToPercent(index, uiState.volumeMaxIndex))
                        },
                        onIncrement = {
                            val index = steppedVolumeIndex(uiState.volumeIndex, uiState.volumeMaxIndex, 1)
                            onVolumeChange(volumeIndexToPercent(index, uiState.volumeMaxIndex))
                        },
                        decrementContentDescription = "diminuir volume",
                        incrementContentDescription = "aumentar volume",
                    )
                }
            }
        }

        if (!isWide) {
            TransportPane(uiState, onPrevious, onTogglePlayPause, onNext, Modifier.fillMaxWidth())
        }
    }
    val gap = density.space(8.dp)
    if (cover == null) {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
            panes(Modifier.fillMaxWidth().weight(1f).heightIn(min = CAVA_MIN_HEIGHT_LANDSCAPE))
        }
    } else {
        PortraitStack(gap, modifier) {
            cover()
            panes(Modifier.fillMaxSize())
        }
    }
}

/**
 * Portrait's column: cover, track, `cava`, next·mode, transport. The first
 * and the third split what the others leave, [COVER_SHARE] for the cover —
 * but never more than its board size, so on a tall screen all of the rest is
 * `cava`'s instead of an empty band around the cover.
 */
@Composable
private fun PortraitStack(gap: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    val coverChrome = paneVerticalChrome() + IshellTheme.density.space(8.dp)
    Layout(content, modifier) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val fixed = measurables.mapIndexed { index, child -> if (index == 0 || index == 2) null else child.measure(loose) }
        val left = (constraints.maxHeight - gap.roundToPx() * (measurables.size - 1) - fixed.sumOf { it?.height ?: 0 }).coerceAtLeast(0)
        val coverMost = (constraints.maxWidth * COVER_MAX_WIDTH_SHARE).roundToInt() + coverChrome.roundToPx()
        val coverHeight = (left * COVER_SHARE).roundToInt().coerceAtMost(coverMost)
        val placeables = fixed.mapIndexed { index, child ->
            child ?: measurables[index].measure(Constraints.fixed(constraints.maxWidth, if (index == 0) coverHeight else left - coverHeight))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = 0
            placeables.forEach {
                it.place(0, y)
                y += it.height + gap.roundToPx()
            }
        }
    }
}

/** prev / play·pause / next. Portrait: the last pane of the column; landscape: under the cover (C2 item 4). */
@Composable
private fun TransportPane(
    uiState: PlayerUiState,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasQueue = uiState.queueSize > 0
    Pane(
        label = "transport",
        modifier = modifier,
        contentDescription = "controles de reprodução",
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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

private fun albumRow(album: String?, year: Int?): String = when {
    album == null -> "—"
    year == null -> album
    else -> "$album · $year"
}

internal fun trackRow(trackNumber: Int?, totalTrackCount: Int?, plays: Int? = null): String {
    val position = when {
        trackNumber == null -> null
        totalTrackCount == null -> "$trackNumber"
        else -> "$trackNumber / $totalTrackCount"
    }
    return when {
        plays == null -> position ?: "—"
        position == null -> "plays $plays"
        else -> "$position · plays $plays"
    }
}

/**
 * `⇄ off` / `↻ all` in the "mode" pane, as in `02-player.png`: the glyph is
 * drawn ([PaneActionGlyphIcon], neither codepoint is in JetBrains Mono), the
 * value in `accent` when on and `dim` when off; 48dp touch target.
 */
@Composable
private fun ModeToggle(glyph: PaneActionGlyph, value: String, active: Boolean, onClick: () -> Unit, contentDescription: String) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val color = if (active) tokens.accent else tokens.dim
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                this.contentDescription = contentDescription
                role = Role.Button
            }
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaneActionGlyphIcon(glyph = glyph, color = tokens.dim, modifier = Modifier.size((density.bodyTextSp + 1).dp))
        BasicText(
            text = " ${value.padEnd(3)}",
            style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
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
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
        BasicText(
            text = value,
            style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
    }
}

/** Two label/value pairs on one line, e.g. "album X · codec Y" — see the call site's KDoc. */
@Composable
private fun DualMetaRow(labelA: String, valueA: String, labelB: String, valueB: String) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val labelStyle = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp())
    val valueStyle = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp())
    Row(modifier = Modifier.padding(top = 2.dp)) {
        BasicText(text = labelA, modifier = Modifier.padding(end = 8.dp), style = labelStyle)
        BasicText(text = valueA, modifier = Modifier.padding(end = 16.dp), style = valueStyle)
        BasicText(text = labelB, modifier = Modifier.padding(end = 8.dp), style = labelStyle)
        BasicText(text = valueB, style = valueStyle)
    }
}

/**
 * Tap or drag anywhere on the bar to seek (docs/design.md §6.2) — the hit
 * target stays >=48dp tall (§8) even though the visible track is a thin
 * 4dp line centered inside it.
 */
@Composable
private fun InteractiveProgressBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    val latestDuration = rememberUpdatedState(durationMs)
    val latestOnSeek = rememberUpdatedState(onSeek)

    fun seekAtX(x: Float) {
        val duration = latestDuration.value
        if (duration <= 0 || trackWidthPx <= 0f) return
        val targetFraction = (x / trackWidthPx).coerceIn(0f, 1f)
        latestOnSeek.value((targetFraction * duration).toLong())
    }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicText(formatMs(positionMs), style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()))
        Box(
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .weight(1f)
                .heightIn(min = 48.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat() }
                .pointerInput(Unit) { detectTapGestures(onPress = { seekAtX(it.x) }) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { seekAtX(it.x) },
                        onHorizontalDrag = { change, _ -> seekAtX(change.position.x) },
                    )
                }
                .semantics { contentDescription = "arrastar para avançar na faixa" },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(4.dp)) {
                drawRect(color = tokens.border, size = size)
                drawRect(color = tokens.accent, size = Size(size.width * fraction, size.height))
                drawRect(
                    color = tokens.fg,
                    topLeft = Offset((size.width * fraction - 1f).coerceAtLeast(0f), 0f),
                    size = Size(2f, size.height),
                )
            }
        }
        BasicText(formatMs(durationMs), style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()))
    }
}

@Composable
private fun TransportButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Box(
        modifier = Modifier
            .height(TRANSPORT_CONTENT_HEIGHT)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = if (enabled) tokens.fg else tokens.dim,
                fontFamily = IshellFontFamily,
                fontSize = density.textSp(1),
            ),
        )
    }
}
