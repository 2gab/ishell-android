// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme

/**
 * How the tab bar fits a narrow screen (docs/design.md §4), pure so it's
 * unit-testable: the text goes down a size at a time, and if the smallest
 * still doesn't fit, the battery goes away, then the volume's number (its
 * icon stays, it's a button), then the clock. Nothing is ever cut.
 */
internal object TabBarFit {
    data class Fit(val textDelta: Int, val showBattery: Boolean, val showVolumeText: Boolean = true, val showClock: Boolean = true)

    const val LARGEST = -1
    const val SMALLEST = -4

    /** JetBrains Mono's advance width. */
    const val CHAR_EM = 0.6f
    const val TAB_PADDING_DP = 6f

    /** An icon and the space after it, in characters. */
    const val ICON_CHARS = 2f

    /** ` · ` between two indicators. */
    const val SEPARATOR_CHARS = 2f

    /** [textDpAt] is the text size in dp at a given delta. */
    fun fit(widthDp: Float, tabs: Int, volumeChars: Int, batteryChars: Int?, clockChars: Int?, textDpAt: (Int) -> Float): Fit {
        fun fits(fit: Fit): Boolean {
            val right = ICON_CHARS + SEPARATOR_CHARS + ICON_CHARS + (if (fit.showVolumeText) volumeChars else 0) +
                (if (fit.showBattery && batteryChars != null) SEPARATOR_CHARS + ICON_CHARS + batteryChars else 0f) +
                (if (fit.showClock && clockChars != null) SEPARATOR_CHARS + clockChars else 0f)
            return textDpAt(fit.textDelta) * CHAR_EM * (tabs + right) + tabs * TAB_PADDING_DP * 2 <= widthDp
        }
        val smallest = Fit(SMALLEST, showBattery = false)
        val last = smallest.copy(showVolumeText = false, showClock = false)
        val inOrder = (LARGEST downTo SMALLEST).map { Fit(it, showBattery = true) } + smallest + smallest.copy(showVolumeText = false)
        return inOrder.firstOrNull(::fits) ?: last
    }
}

/**
 * The top bar, in every mode (docs/design.md §4): the modes' numbers, then
 * the padlock, the volume — and, when `fullscreen` hides the system's own, the battery
 * and the clock ([system]). A tap on a number or a swipe along the bar runs
 * the very same `:N` as typing it.
 */
@Composable
fun TabBar(
    currentMode: Int,
    volumePercent: Int,
    system: SystemStatus?,
    onSelectMode: (Int) -> Unit,
    onOpenVolume: () -> Unit,
    locked: Boolean,
    lockHold: LockHoldState,
    onLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val fontScale = LocalDensity.current
    val volume = "$volumePercent%"
    val battery = system?.batteryPercent?.let { "$it%" }
    // Tab extents in root px, recorded as they're placed (a plain map: reading it never recomposes).
    val tabExtents = remember { mutableMapOf<Int, Pair<Float, Float>>() }
    var barLeftInRoot by remember { mutableFloatStateOf(0f) }
    val latestMode by rememberUpdatedState(currentMode)
    val latestOnSelect by rememberUpdatedState(onSelectMode)
    Column(modifier.background(tokens.bar)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = BAR_MIN_HEIGHT)
                .onGloballyPositioned { barLeftInRoot = it.positionInRoot().x }
                // Tap: the number's target is wider than it looks; overlaps go to the nearest one.
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val targets = tabExtents.map { (mode, extent) -> StatusLineNav.Target(mode, extent.first, extent.second) }
                        StatusLineNav.modeAt(offset.x + barLeftInRoot, targets, StatusLineNav.MIN_TARGET_DP.dp.toPx())
                            ?.let { latestOnSelect(it) }
                    }
                }
                // Swipe ← / → on this bar only; mode-internal gestures live in the panes below.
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
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            val fit = TabBarFit.fit(maxWidth.value, ModeRegistry.statusLine.size, volume.length, battery?.length, system?.clock?.length) { delta ->
                with(fontScale) { density.textSp(delta).toDp().value }
            }
            val textSize = density.textSp(fit.textDelta)
            val icon = with(fontScale) { textSize.toDp() } * 1.1f
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Compose would widen each tab's accessibility bounds to 48dp, over its neighbors':
                // TalkBack would then read "3" under a finger on the 2. Only the height grows.
                val base = LocalViewConfiguration.current
                val tabTargets = remember(base) {
                    object : ViewConfiguration by base {
                        override val minimumTouchTargetSize = DpSize(0.dp, base.minimumTouchTargetSize.height)
                    }
                }
                CompositionLocalProvider(LocalViewConfiguration provides tabTargets) {
                    Row {
                        ModeRegistry.statusLine.forEach { mode ->
                            ModeTab(mode, mode.number == currentMode, textSize, { onSelectMode(mode.number) }) { left, right ->
                                tabExtents[mode.number] = left to right
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Padlock(icon, locked, lockHold, onLock)
                    Separator(textSize)
                    Indicator(
                        BarGlyph.Speaker, icon, volume.takeIf { fit.showVolumeText }, textSize,
                        Modifier
                            .clickable(onClick = onOpenVolume)
                            .clearAndSetSemantics {
                                contentDescription = "volume $volumePercent por cento, toque para ajustar"
                                role = Role.Button
                                onClick { onOpenVolume(); true }
                            },
                    )
                    if (battery != null && fit.showBattery) {
                        Separator(textSize)
                        Indicator(BarGlyph.Battery, icon, battery, textSize, Modifier.clearAndSetSemantics { contentDescription = "bateria $battery" })
                    }
                    if (system != null && fit.showClock) {
                        Separator(textSize)
                        BasicText(system.clock, maxLines = 1, softWrap = false, style = barText(tokens.fg, textSize))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.border))
    }
}

/** The bars' height on the board; a larger `font` makes them taller. */
internal val BAR_MIN_HEIGHT = 26.dp

internal fun barText(color: Color, size: TextUnit) = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = size)

@Composable
private fun Separator(textSize: TextUnit) =
    BasicText("·", Modifier.padding(horizontal = 3.dp), style = barText(IshellTheme.tokens.faint, textSize))

/** A tap locks; unlocking (holding it, with the line under it filling up) is [TouchLockOverlay]'s. */
@Composable
private fun Padlock(iconSize: Dp, locked: Boolean, hold: LockHoldState, onLock: () -> Unit) {
    val tokens = IshellTheme.tokens
    Box(
        Modifier
            .onGloballyPositioned { hold.bounds = it.boundsInRoot() }
            .clickable(onClick = onLock)
            .clearAndSetSemantics {
                contentDescription = "travar a tela"
                role = Role.Button
                onClick { onLock(); true }
            }
            .drawBehind {
                val line = 2.dp.toPx()
                drawRect(tokens.warn, Offset(0f, size.height - line), Size(size.width * hold.progress, line))
            }
            .padding(horizontal = 3.dp, vertical = 4.dp),
    ) {
        BarGlyphIcon(BarGlyph.Lock, if (locked) tokens.warn else tokens.dim, Modifier.size(iconSize))
    }
}

@Composable
private fun Indicator(glyph: BarGlyph, iconSize: Dp, text: String?, textSize: TextUnit, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    Row(modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BarGlyphIcon(glyph, tokens.dim, Modifier.size(iconSize))
        if (text != null) BasicText(text, Modifier.padding(start = 3.dp), maxLines = 1, softWrap = false, style = barText(tokens.dim, textSize))
    }
}

@Composable
private fun ModeTab(
    mode: ModeRegistry.ModeInfo,
    isCurrent: Boolean,
    textSize: TextUnit,
    onSelect: () -> Unit,
    onPlaced: (left: Float, right: Float) -> Unit,
) {
    val tokens = IshellTheme.tokens
    BasicText(
        text = mode.token,
        modifier = Modifier
            .onGloballyPositioned { coordinates ->
                val left = coordinates.positionInRoot().x
                onPlaced(left, left + coordinates.size.width)
            }
            // Taps are hit-tested by the whole bar; this is only the accessibility node.
            .clearAndSetSemantics {
                contentDescription = "modo ${mode.token}, ${mode.label}"
                role = Role.Tab
                selected = isCurrent
                onClick { onSelect(); true }
            }
            .background(if (isCurrent) tokens.accent else Color.Transparent)
            .padding(horizontal = TabBarFit.TAB_PADDING_DP.dp, vertical = 1.dp),
        maxLines = 1,
        softWrap = false,
        style = barText(if (isCurrent) tokens.bg else tokens.dim, textSize).copy(fontWeight = if (isCurrent) FontWeight.Bold else null),
    )
}
