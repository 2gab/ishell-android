// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.DpSize

/**
 * Tappable rows one text line tall, stacked with no gap (the home's `queue`,
 * mode 8 in landscape). Compose grows every clickable's area to 48dp; with
 * neighbors this close the grown areas overlap, and TalkBack would read the
 * row next to the one under the finger. Here each row is just its own size.
 */
@Composable
fun DenseRows(content: @Composable () -> Unit) {
    val current = LocalViewConfiguration.current
    val dense = remember(current) {
        object : ViewConfiguration by current {
            override val minimumTouchTargetSize: DpSize get() = DpSize.Zero
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides dense, content = content)
}
