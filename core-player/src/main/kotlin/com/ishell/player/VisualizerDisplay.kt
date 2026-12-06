// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide latest spectrum, published by whatever [VisualizerPipeline]
 * is currently attached to the playing [PlaybackService] and observed by
 * the UI. A plain singleton is enough for this spike, where the service and
 * the activity always run in the same process; revisit if that changes.
 */
object VisualizerDisplay {
    const val BAR_COUNT = VisualizerEngine.DEFAULT_BAR_COUNT

    private val _bars = MutableStateFlow(FloatArray(BAR_COUNT))
    val bars: StateFlow<FloatArray> = _bars.asStateFlow()

    fun publish(values: FloatArray) {
        _bars.value = values
    }

    fun clear() {
        _bars.value = FloatArray(BAR_COUNT)
    }
}
