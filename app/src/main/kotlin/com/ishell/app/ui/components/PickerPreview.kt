// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The highlight of a choice picker that previews as it moves (mode `C`'s
 * `theme`, `c2-config-theme.png`): moving the highlight shows that value
 * live through [onPreview] without saving anything; confirming hands it to
 * [onCommit]; cancelling (esc, back, a tap outside) undoes the preview.
 *
 * [onPreview] receives `null` whenever the highlight is back on [current],
 * i.e. "no preview, show the saved value". On confirm the preview is left
 * on the confirmed value (so nothing flickers back to the old one for the
 * frame it takes the saved config to arrive); the host drops it once the
 * config matches. Kept free of Compose UI so it's unit-testable.
 */
class PickerPreview<T>(
    val current: T,
    private val onPreview: (T?) -> Unit,
    private val onCommit: (T) -> Unit,
) {
    var highlighted: T by mutableStateOf(current)
        private set

    private var finished = false

    fun highlight(value: T) {
        if (finished || value == highlighted) return
        highlighted = value
        onPreview(value.takeIf { it != current })
    }

    /** One step up/down within the values the filter currently shows, wrapping around like rofi. */
    fun move(visible: List<T>, delta: Int) {
        if (visible.isEmpty()) return
        val index = visible.indexOf(highlighted)
        val next = if (index < 0) 0 else (index + delta).mod(visible.size)
        highlight(visible[next])
    }

    /** The filter changed: if it hid the highlighted value, the first match takes over. */
    fun onFilterChanged(visible: List<T>) {
        if (visible.isNotEmpty() && highlighted !in visible) highlight(visible.first())
    }

    fun confirm(value: T = highlighted) {
        if (finished) return
        finished = true
        onPreview(value.takeIf { it != current })
        onCommit(value)
    }

    fun cancel() {
        if (finished) return
        finished = true
        onPreview(null)
    }
}
