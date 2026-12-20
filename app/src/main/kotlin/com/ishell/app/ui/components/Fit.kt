// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.ui.theme.IshellTheme

/**
 * Draws the first of [options] that fits whole, from the fullest to the
 * shortest: with a large system font (docs/design.md §8) the least important
 * part goes away instead of being cut. When not even the last one fits, it is
 * drawn anyway, in the room there is, if [keepLast]; otherwise nothing is.
 *
 * Along [orientation] only; [limit] replaces the room the parent gives, for a
 * vertical choice inside a scroll. Each option is a single element.
 *
 * Every child is measured exactly once, whether it's drawn or not: asking one
 * for its intrinsic size and then never measuring it keeps Compose measuring
 * for ever as soon as its content changes.
 */
@Composable
internal fun FirstThatFits(
    options: List<@Composable () -> Unit>,
    modifier: Modifier = Modifier,
    orientation: Orientation = Orientation.Horizontal,
    keepLast: Boolean = false,
    limit: Dp = Dp.Unspecified,
) = Layout(if (keepLast) options + options.last() else options, modifier) { measurables, constraints ->
    val horizontal = orientation == Orientation.Horizontal
    val room = when {
        limit != Dp.Unspecified -> limit.roundToPx()
        horizontal -> constraints.maxWidth
        else -> constraints.maxHeight
    }
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val whole = if (horizontal) loose.copy(maxWidth = Constraints.Infinity) else loose.copy(maxHeight = Constraints.Infinity)
    val placeables = measurables.mapIndexedNotNull { index, option -> option.firstOrNull()?.measure(if (index < options.size) whole else loose) }
    val chosen = placeables.take(options.size).firstOrNull { (if (horizontal) it.width else it.height) <= room }
        ?: placeables.lastOrNull().takeIf { keepLast }
    layout(
        (chosen?.width ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth),
        (chosen?.height ?: 0).coerceIn(constraints.minHeight, constraints.maxHeight),
    ) { chosen?.place(0, 0) }
}

/** One line of text: the first of [options] that fits, the last one ending in `…` if none does (or, without [keepLast], nothing). */
@Composable
internal fun FitText(options: List<AnnotatedString>, style: TextStyle, modifier: Modifier = Modifier, keepLast: Boolean = true) = FirstThatFits(
    options.map { text -> { BasicText(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style) } },
    modifier,
    keepLast = keepLast,
)

/** Width of [count] characters of the (monospaced) font at the body size plus [sizeDelta]. */
@Composable
internal fun charsWidth(count: Int, sizeDelta: Int = 0): Dp = textSizeDp(sizeDelta) * TabBarFit.CHAR_EM * count

/** A line of text's height: JetBrains Mono's is 1.32em. */
@Composable
internal fun lineHeightDp(sizeDelta: Int = 0): Dp = textSizeDp(sizeDelta) * 1.32f

/** The text size as a length, system font scale included: for the glyphs drawn beside text. */
@Composable
internal fun textSizeDp(sizeDelta: Int = 0): Dp = with(LocalDensity.current) { IshellTheme.density.textSp(sizeDelta).toDp() }

/** The label on the left, with what the corner leaves; a corner that [yields] gets what the whole label leaves instead. */
@Composable
internal fun PaneTopLine(yields: Boolean, modifier: Modifier, inset: Dp, gap: Dp, label: @Composable () -> Unit, corner: @Composable () -> Unit) =
    Layout(listOf(label, corner), modifier) { (labels, corners), constraints ->
        val start = inset.roundToPx()
        fun room(taken: Int) = Constraints(
            maxWidth = if (constraints.hasBoundedWidth) (constraints.maxWidth - taken).coerceAtLeast(0) else Constraints.Infinity,
        )
        val placed: List<Placeable>
        val end: List<Placeable>
        if (yields) {
            placed = labels.map { it.measure(room(start)) }
            end = corners.map { it.measure(room(start + placed.sumOf { label -> label.width } + gap.roundToPx())) }
        } else {
            end = corners.map { it.measure(room(0)) }
            placed = labels.map { it.measure(room(start + end.sumOf { corner -> corner.width })) }
        }
        val top = 1.dp.roundToPx()
        // Unbounded when a row asks for its intrinsic height.
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else start + (placed + end).sumOf { it.width }
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else top + (placed + end).maxOf { it.height }
        layout(width, height) {
            placed.forEach { it.place(start, top) }
            end.forEach { it.place(width - it.width, top) }
        }
    }
