// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ishell.app.R
import com.ishell.app.command.CommandRouter
import com.ishell.app.command.Echo
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.ui.fitPlaybackText
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.takeWhile

/** Default resting eco before anything has happened yet (docs/design.md §6.1, matches 01-ishell.png). */
val DEFAULT_ECHO = Echo(
    commandText = ": tap a pane to zoom · swipe ↑ for commands",
    announcement = "toque num painel para dar zoom, deslize para cima para abrir os comandos",
)

/** Ephemeral tríade UI state: the resting eco, and whether the command line is in edit mode. */
class TriadState(initialEcho: Echo = DEFAULT_ECHO) {
    var echo by mutableStateOf(initialEcho)
        private set
    var isEditing by mutableStateOf(false)
        private set
    var inputText by mutableStateOf("")

    /**
     * Shows [newEcho] as the answer to something the user just did (a tap, a
     * picker, a typed command). An open `:` line closes, like leaving vim's
     * command line by doing something else: otherwise the eco would sit
     * hidden behind it and the line would read just `:` (e.g. confirming the
     * theme picker while the line was open).
     */
    fun applyEcho(newEcho: Echo) {
        echo = newEcho
        isEditing = false
    }

    /**
     * Shows [newEcho] from background work (scan, playback, playlist
     * flows) without closing a `:` line the user may be typing in; it shows
     * up once the line closes.
     */
    fun postEcho(newEcho: Echo) {
        echo = newEcho
    }

    /**
     * Posts the first of [echoes] and keeps it up to date with the next ones
     * for as long as it's the one showing: once any other echo takes its
     * place, this returns and never brings it back.
     */
    suspend fun followEcho(echoes: Flow<Echo>) {
        var shown: Echo? = null
        echoes.takeWhile { next ->
            val stillShowing = shown == null || echo == shown
            if (stillShowing) {
                postEcho(next)
                shown = next
            }
            stillShowing
        }.collect()
    }

    fun beginEditing() {
        inputText = ""
        isEditing = true
    }

    fun cancelEditing() {
        isEditing = false
    }

    /** Dispatches [inputText] through [router], applies the resulting echo, and closes the input. */
    fun submit(router: CommandRouter) {
        val text = inputText
        isEditing = false
        if (text.isNotBlank()) {
            applyEcho(router.dispatch(text))
        }
    }
}

@Composable
fun rememberTriadState(): TriadState = remember { TriadState() }

/**
 * The tríade (docs/design.md §3): two fixed footer lines — status (modes +
 * playback indicator) and command/eco (resting eco, or a `:` input field).
 */
@Composable
fun Triad(
    triadState: TriadState,
    router: CommandRouter,
    currentMode: Int,
    hasTrack: Boolean,
    trackTitle: String?,
    isPlaying: Boolean,
    positionMs: Long,
    volumePercent: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    Column(modifier = modifier.background(tokens.panelOpaque)) {
        StatusLine(
            currentMode = currentMode,
            hasTrack = hasTrack,
            trackTitle = trackTitle,
            isPlaying = isPlaying,
            positionMs = positionMs,
            volumePercent = volumePercent,
            // docs/design.md §4: a tap on a number or a swipe on this line runs the very
            // same `:N` as typing it, so the eco/announcement match the command exactly.
            onSelectMode = { number -> triadState.applyEcho(router.switchToMode(number)) },
        )
        CommandEchoLine(triadState = triadState, router = router)
    }
}

@Composable
private fun StatusLine(
    currentMode: Int,
    hasTrack: Boolean,
    trackTitle: String?,
    isPlaying: Boolean,
    positionMs: Long,
    volumePercent: Int,
    onSelectMode: (Int) -> Unit,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    // Navigation (docs/design.md §4) is input-only: no modifier below draws anything, so
    // the line stays pixel-identical. Pill extents are recorded in root px as they're placed
    // (plain map, not state -- reading them never needs a recomposition).
    val pillExtents = remember { mutableMapOf<Int, Pair<Float, Float>>() }
    var lineLeftInRoot by remember { mutableFloatStateOf(0f) }
    val latestMode by rememberUpdatedState(currentMode)
    val latestOnSelect by rememberUpdatedState(onSelectMode)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = IshellDensity.MIN_TOUCH_DP.dp)
            .onGloballyPositioned { lineLeftInRoot = it.positionInRoot().x }
            // Tap: the touched number's target is widened to >=44dp (the line itself is the
            // 44dp height in `comfortable`); overlaps resolve to the nearest number.
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val targets = pillExtents.map { (mode, extent) -> StatusLineNav.Target(mode, extent.first, extent.second) }
                    StatusLineNav.modeAt(offset.x + lineLeftInRoot, targets, StatusLineNav.MIN_TARGET_DP.dp.toPx())
                        ?.let { latestOnSelect(it) }
                }
            }
            // Swipe ← / → anywhere on this line only; mode-internal gestures live in the
            // panes above and the system back gesture is never intercepted (docs/design.md §4).
            .pointerInput(Unit) {
                val velocity = VelocityTracker()
                var totalDx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { velocity.resetTracking(); totalDx = 0f },
                    onDragEnd = {
                        StatusLineNav.swipeTarget(latestMode, totalDx, velocity.calculateVelocity().x, density = this.density)
                            ?.let { latestOnSelect(it) }
                    },
                ) { change, dragAmount ->
                    velocity.addPosition(change.uptimeMillis, change.position)
                    totalDx += dragAmount
                    change.consume()
                }
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Implemented modes, then scratchpads (`c`, docs/design.md §6.9) in the same style
            // and spacing; StatusLineNav's swipe still cycles through the implemented ones only.
            ModeRegistry.statusLine.forEachIndexed { index, mode ->
                if (index > 0) Spacer(Modifier.width(6.dp))
                ModePill(
                    number = mode.number,
                    token = mode.token,
                    label = mode.label,
                    isCurrent = mode.number == currentMode,
                    onSelect = { onSelectMode(mode.number) },
                    modifier = Modifier.onGloballyPositioned { coordinates ->
                        val left = coordinates.positionInRoot().x
                        pillExtents[mode.number] = left to left + coordinates.size.width
                    },
                )
            }
        }

        val playbackAnnouncement = when {
            !hasTrack -> "parado, nenhuma faixa carregada"
            isPlaying -> "reproduzindo, ${formatMs(positionMs)}, volume $volumePercent por cento"
            else -> "pausado, ${formatMs(positionMs)}, volume $volumePercent por cento"
        }
        // docs/design.md §5.1: the mini-equalizer PlayingIndicator replaces the old static `▶`/`■`
        // glyph here too, and the indicator simply isn't shown at all when nothing's loaded
        // (hasTrack == false) -- unlike the old PlaybackGlyph.Stopped square, there's no "stopped"
        // state of the shared component, only Playing/Paused. What doesn't fit next to the mode
        // numbers is dropped by [fitPlaybackText]; the text never wraps.
        BoxWithConstraints(
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = playbackAnnouncement },
        ) {
            val charWidth = with(LocalDensity.current) { density.textSp().toDp() } * 0.6f
            val room = maxWidth - if (hasTrack) 10.dp else 0.dp
            val pause = if (hasTrack && !isPlaying) " ‖" else ""
            val text = fitPlaybackText(
                title = trackTitle.takeIf { hasTrack },
                time = formatMs(positionMs),
                volume = "$volumePercent%",
                maxChars = (room / charWidth).toInt() - pause.length,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp())
                if (hasTrack) {
                    PlayingIndicator(
                        state = if (isPlaying) PlayingState.Playing else PlayingState.Paused,
                        modifier = Modifier.size(width = 10.dp, height = (density.bodyTextSp - 2).dp),
                    )
                }
                if (pause.isNotEmpty()) BasicText(pause, maxLines = 1, softWrap = false, style = style.copy(color = tokens.faint))
                BasicText(text, maxLines = 1, softWrap = false, style = style.copy(color = if (hasTrack && !isPlaying) tokens.faint else tokens.fg))
            }
        }
    }
}

@Composable
private fun ModePill(number: Int, token: String, label: String, isCurrent: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val text = if (isCurrent) "${token.uppercase()} ${label.uppercase()}" else token
    val background = if (isCurrent) tokens.accent else Color.Transparent
    val foreground = if (isCurrent) tokens.panelOpaque else tokens.dim

    Row(
        modifier = modifier
            // Taps are hit-tested by the whole status line (wider target than the pill);
            // this is only the accessibility node, e.g. "modo 2, player".
            .clearAndSetSemantics {
                contentDescription = "modo $token, $label"
                role = Role.Button
                selected = isCurrent
                onClick { onSelect(); true }
            }
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // docs/design.md §9: the brand mark glyph only ever appears inside the
        // highlighted pill of mode 1, and only while it's the current mode.
        if (isCurrent && number == 1) {
            // Tinted to the pill's own text color (foreground, §9) via SrcIn —
            // the source PNG has real gradient colors, but SrcIn replaces every
            // opaque pixel with the tint regardless, using only its alpha shape.
            Image(
                painter = painterResource(R.drawable.ic_ishell_mark),
                contentDescription = null,
                colorFilter = ColorFilter.tint(foreground),
                modifier = Modifier.padding(end = 4.dp).heightIn(max = (density.bodyTextSp + 2).dp),
            )
        }
        BasicText(
            text = text,
            style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
    }
}

@Composable
private fun CommandEchoLine(triadState: TriadState, router: CommandRouter) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = IshellDensity.MIN_TOUCH_DP.dp)
            .pointerInput(triadState) {
                detectVerticalDragGestures { change, dragAmount ->
                    if (dragAmount < -8f && !triadState.isEditing) {
                        triadState.beginEditing()
                        change.consume()
                    }
                }
            }
            .clickable(enabled = !triadState.isEditing) { triadState.beginEditing() }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (triadState.isEditing) {
            // Take focus as soon as the line opens: without it, keys typed after the
            // tap went to whatever row still had focus (a space "clicked" it).
            val inputFocus = remember { FocusRequester() }
            LaunchedEffect(inputFocus) { inputFocus.requestFocus() }
            BasicText(":", style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()))
            BasicTextField(
                value = triadState.inputText,
                onValueChange = { triadState.inputText = it },
                modifier = Modifier
                    .padding(start = 4.dp)
                    .focusRequester(inputFocus)
                    .semantics { contentDescription = "entrada de comando" },
                textStyle = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                singleLine = true,
                cursorBrush = SolidColor(tokens.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { triadState.submit(router) }),
            )
        } else {
            val echo = triadState.echo
            BasicText(
                text = echo.commandText,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .clearAndSetSemantics { contentDescription = echo.announcement },
                style = TextStyle(
                    color = when {
                        echo.isError -> tokens.err
                        echo.isWarn -> tokens.warn
                        echo.isOk -> tokens.ok
                        else -> tokens.dim
                    },
                    fontFamily = IshellFontFamily,
                    fontSize = density.textSp(),
                ),
            )
        }
    }
}
