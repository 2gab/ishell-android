// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ishell.app.command.Echo
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.delay

/** What the echo says while [ModeNavBar] is open. */
val MODE_NAV_ECHO = Echo(commandText = ": toque num modo · ✕ fecha", announcement = "toque num modo para ir até ele")

/** Pure so it's unit-testable. */
internal object ModeNavFit {
    private val words = ModeRegistry.statusLine.map { it.short }
    private const val MIN_PADDING_DP = 3f

    /** Each side of a word: what's left of [widthDp] once the words, the `✕` ([iconDp]) and the arrows are in, up to the modeline's own. */
    fun paddingDp(widthDp: Float, charDp: Float, iconDp: Float): Float {
        val segments = words.size + 1
        val free = widthDp - words.sumOf { it.length } * charDp - iconDp - segments * ModelineState.ARROW_DP
        return (free / segments / 2f).coerceIn(MIN_PADDING_DP, ModelineState.SEGMENT_PADDING_DP)
    }
}

/**
 * The modeline turned into navigation (docs/design.md §3.1):
 * `✕ ▶ home ▶ play ▶ … ▶ cfg`, the current mode in the accent chip. It scrolls
 * if the font is too large for the width. [onClose] runs for `✕`, for a tap
 * on the current mode, and after [IDLE_MS] without a touch; a touch outside
 * is the caller's to notice, since it must also do what it was meant to.
 */
@Composable
fun ModeNavBar(currentMode: Int, onSelect: (Int) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val textSize = IshellTheme.density.textSp(-1)
    val icon = textSizeDp(-1) * 0.7f
    val char = charsWidth(1, sizeDelta = -1)
    val latestOnClose by rememberUpdatedState(onClose)
    var touches by remember { mutableIntStateOf(0) }
    // Whoever needs more time to act, says Android's accessibility settings, gets it.
    val idleMs = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(IDLE_MS, containsText = true, containsControls = true) ?: IDLE_MS
    LaunchedEffect(touches, idleMs) {
        delay(idleMs)
        latestOnClose()
    }
    Column(
        modifier.background(tokens.bar).pointerInput(Unit) {
            awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); touches++ } }
        },
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.border))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val padding = ModeNavFit.paddingDp(maxWidth.value, char.value, icon.value).dp
            val modes = ModeRegistry.statusLine
            val colors = modes.mapIndexed { index, mode ->
                if (mode.number == currentMode) tokens.accent else tokens.navSegments[index % tokens.navSegments.size]
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min).heightIn(min = BAR_MIN_HEIGHT),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Segment(
                    tokens.userSegment,
                    Modifier.clickable(onClick = onClose).clearAndSetSemantics {
                        contentDescription = "fechar a navegação"
                        role = Role.Button
                        onClick { onClose(); true }
                    },
                    sidePadding = padding,
                ) {
                    PaneActionGlyphIcon(PaneActionGlyph.Close, tokens.fg, Modifier.size(icon))
                }
                Arrow(tokens.userSegment, over = colors.first())
                modes.forEachIndexed { index, mode ->
                    val isCurrent = mode.number == currentMode
                    val choose = { if (isCurrent) onClose() else onSelect(mode.number) }
                    Segment(
                        colors[index],
                        Modifier.clickable(onClick = choose).clearAndSetSemantics {
                            contentDescription = "ir para ${mode.label}"
                            role = Role.Tab
                            selected = isCurrent
                            onClick { choose(); true }
                        },
                        sidePadding = padding,
                    ) {
                        BasicText(
                            mode.short,
                            maxLines = 1,
                            softWrap = false,
                            style = barText(if (isCurrent) tokens.bg else tokens.fg, textSize).copy(fontWeight = if (isCurrent) FontWeight.Bold else null),
                        )
                    }
                    Arrow(colors[index], over = colors.getOrElse(index + 1) { tokens.bar })
                }
            }
        }
    }
}

private const val IDLE_MS = 5_000L
