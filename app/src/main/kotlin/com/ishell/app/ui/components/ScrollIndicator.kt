// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.ishell.app.ui.theme.IshellTheme

/**
 * A thin 3dp scrollbar (docs/design.md §5.1) for the right edge of a scrollable
 * list: `surface` track, `accent` thumb. Only renders once the list's content
 * actually overflows its viewport — a list that fits on screen shows nothing
 * at all, same as a terminal pager with nothing to page through.
 *
 * Thumb size/position are approximated from item *counts* (visible vs. total),
 * not pixel offsets — close enough for these mostly-uniform-height rows, and
 * far simpler than reading [LazyListState]'s per-item pixel extents.
 */
@Composable
fun ScrollIndicator(listState: LazyListState, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val layoutInfo = listState.layoutInfo
    val totalItems = layoutInfo.totalItemsCount
    val visibleItems = layoutInfo.visibleItemsInfo
    if (totalItems == 0 || visibleItems.isEmpty()) return

    val firstVisibleIndex = visibleItems.first().index
    val lastVisibleIndex = visibleItems.last().index
    val overflows = firstVisibleIndex > 0 || lastVisibleIndex < totalItems - 1
    if (!overflows) return

    val visibleCount = (lastVisibleIndex - firstVisibleIndex + 1).coerceAtMost(totalItems)
    val thumbFraction = (visibleCount.toFloat() / totalItems).coerceIn(0.08f, 1f)
    val scrollRange = (totalItems - visibleCount).coerceAtLeast(1)
    val progressFraction = (firstVisibleIndex.toFloat() / scrollRange).coerceIn(0f, 1f)

    Canvas(modifier = modifier.fillMaxHeight().width(3.dp)) {
        drawRect(color = tokens.surface, size = size)
        val thumbHeight = size.height * thumbFraction
        val thumbY = (size.height - thumbHeight) * progressFraction
        drawRect(color = tokens.accent, topLeft = Offset(0f, thumbY), size = Size(size.width, thumbHeight))
    }
}
