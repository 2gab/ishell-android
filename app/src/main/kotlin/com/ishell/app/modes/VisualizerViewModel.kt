// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.modes

import androidx.lifecycle.ViewModel
import com.ishell.player.VizStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Holds the current `cava` render style (docs/design.md §7): shared by every
 * visualizer pane and the full-screen zoom, since the style has no
 * per-mode state of its own. Not persisted yet — config (§6.9) is a later
 * etapa.
 */
class VisualizerViewModel : ViewModel() {
    private val _style = MutableStateFlow(VizStyle.Bars)
    val style: StateFlow<VizStyle> = _style

    fun setStyle(style: VizStyle) {
        _style.value = style
    }
}
