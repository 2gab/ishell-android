// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.ishell.app.lyrics.LyricsStyle
import com.ishell.app.ui.theme.IshellTokens
import kotlinx.coroutines.delay

/** The `> ` both lyrics styles put before the current line; every other line is indented by as many spaces (06a/06b). */
const val LYRICS_CURRENT_PREFIX = "> "
const val LYRICS_LINE_INDENT = "  "

/** Terminal-ish cursor blink half-period. */
private const val BLINK_MS = 530L

/**
 * Whether the system's "remove animations" is on (animator duration scale
 * 0): the lyrics cursor then stays solid and `typewriter` fills word by
 * word with no continuous animation (docs/design.md §6.6). Read when the
 * caller enters composition, like the rest of the app's reduced-motion checks.
 */
@Composable
fun rememberAnimationsDisabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** `true`/`false` every [BLINK_MS] while [enabled]; always `true` otherwise (a fixed cursor). */
@Composable
fun rememberCursorBlink(enabled: Boolean): State<Boolean> {
    val visible = remember { mutableStateOf(true) }
    LaunchedEffect(enabled) {
        visible.value = true
        while (enabled) {
            delay(BLINK_MS)
            visible.value = !visible.value
        }
    }
    return visible
}

/**
 * The player position, advanced every frame between the 200 ms updates
 * from the player while [smooth] and [isPlaying] — so `typewriter`'s fill
 * moves continuously instead of in 200 ms jumps. With [smooth] off it's
 * [positionMs] as is (no per-frame work at all: battery, and reduced motion).
 */
@Composable
fun rememberLyricsClock(positionMs: Long, isPlaying: Boolean, smooth: Boolean): State<Long> {
    val clock = remember { mutableLongStateOf(positionMs) }
    val latestPosition by rememberUpdatedState(positionMs)
    LaunchedEffect(positionMs, isPlaying, smooth) {
        clock.longValue = positionMs
        if (!smooth || !isPlaying) return@LaunchedEffect
        val base = positionMs
        val start = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                // Never run more than a little past the next real update, nor backwards.
                clock.longValue = maxOf(latestPosition, base + (now - start).coerceAtMost(1_000))
            }
        }
    }
    return clock
}

/**
 * The current line as one [AnnotatedString] (docs/design.md §6.6):
 *
 * - [LyricsStyle.Cursor] (06a): `> ` and the text in accent bold, then a
 *   `█` that blinks ([cursorVisible]; the cell keeps its width when hidden).
 * - [LyricsStyle.Typewriter] (06b) with [filledChars]: the first
 *   [filledChars] characters in accent, the rest in faint, and the cursor
 *   at the fill's tip — drawn as an inverse block over the next character
 *   (so the line never reflows while it fills), or a `█` after the text
 *   once it's all filled.
 *
 * Typewriter without [filledChars] (a line with no word times) is drawn
 * exactly as cursor: the fallback never interpolates a fill.
 */
fun currentLyricsLine(
    text: String,
    style: LyricsStyle,
    filledChars: Int?,
    cursorVisible: Boolean,
    tokens: IshellTokens,
): AnnotatedString = buildAnnotatedString {
    val bold = SpanStyle(fontWeight = FontWeight.Bold)
    withStyle(bold.copy(color = tokens.accent)) { append(LYRICS_CURRENT_PREFIX) }
    if (style == LyricsStyle.Typewriter && filledChars != null) {
        val filled = filledChars.coerceIn(0, text.length)
        withStyle(bold.copy(color = tokens.accent)) { append(text.substring(0, filled)) }
        if (filled < text.length) {
            withStyle(bold.copy(color = tokens.panelOpaque, background = tokens.accent)) { append(text[filled]) }
            withStyle(bold.copy(color = tokens.faint)) { append(text.substring(filled + 1)) }
        } else {
            withStyle(SpanStyle(color = tokens.accent)) { append("█") }
        }
    } else {
        withStyle(bold.copy(color = tokens.accent)) { append(text) }
        withStyle(SpanStyle(color = if (cursorVisible) tokens.accent else Color.Transparent)) { append("█") }
    }
}

/** Colors of the lines around the current one (06-lyrics): sung in faint, the next [nextInFg] in fg, then dim. */
fun lyricsLineColor(index: Int, currentIndex: Int, tokens: IshellTokens, nextInFg: Int = 2): Color = when {
    index < currentIndex -> tokens.faint
    index == currentIndex -> tokens.accent
    index - currentIndex <= nextInFg -> tokens.fg
    else -> tokens.dim
}
