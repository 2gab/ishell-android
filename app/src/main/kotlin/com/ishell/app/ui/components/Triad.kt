// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ishell.app.R
import com.ishell.app.command.CommandRouter
import com.ishell.app.command.Echo
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.truncateTitle
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme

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

    fun applyEcho(newEcho: Echo) {
        echo = newEcho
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
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ModeRegistry.implemented.forEachIndexed { index, mode ->
                if (index > 0) Spacer(Modifier.width(6.dp))
                ModePill(number = mode.number, label = mode.label, isCurrent = mode.number == currentMode)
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
        // state of the shared component, only Playing/Paused. The title is truncated to a fixed
        // character count rather than measured against available width -- the status line's other
        // slots (mode pills, time, volume) are all short and roughly constant-width, so a flat cap
        // is enough without a layout pass, and ~12 chars is the §5.1 spec for portrait.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clearAndSetSemantics { contentDescription = playbackAnnouncement },
        ) {
            val textColor = if (hasTrack && !isPlaying) tokens.faint else tokens.fg
            if (hasTrack) {
                PlayingIndicator(
                    state = if (isPlaying) PlayingState.Playing else PlayingState.Paused,
                    modifier = Modifier.size(width = 10.dp, height = (density.bodyTextSp - 2).dp),
                )
                if (!isPlaying) {
                    BasicText(
                        text = " ‖",
                        style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                    )
                }
                trackTitle?.let {
                    BasicText(
                        text = " ${truncateTitle(it, 12)}",
                        style = TextStyle(color = textColor, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                    )
                }
            }
            BasicText(
                text = " ${formatMs(positionMs)} $volumePercent%",
                style = TextStyle(color = textColor, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
        }
    }
}

@Composable
private fun ModePill(number: Int, label: String, isCurrent: Boolean) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val text = if (isCurrent) "$number ${label.uppercase()}" else "$number"
    val background = if (isCurrent) tokens.accent else Color.Transparent
    val foreground = if (isCurrent) tokens.panelOpaque else tokens.dim

    Row(
        modifier = Modifier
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
            style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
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
            .heightIn(min = density.minLineHeightDp.dp)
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
            BasicText(":", style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
            BasicTextField(
                value = triadState.inputText,
                onValueChange = { triadState.inputText = it },
                modifier = Modifier
                    .padding(start = 4.dp)
                    .semantics { contentDescription = "entrada de comando" },
                textStyle = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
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
                    fontSize = density.bodyTextSp.sp,
                ),
            )
        }
    }
}
