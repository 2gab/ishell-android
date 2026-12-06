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
 *
 * [subscriberCount]/[hasObservers] let [VisualizerPipeline] skip all FFT
 * work (and even PCM decoding) while nobody is actually looking at [bars] —
 * e.g. screen off — as long as the UI collects it lifecycle-aware (see
 * `collectAsStateWithLifecycle` in `VisualizerCanvas`; plain `collectAsState`
 * would keep a subscriber active even with the screen off, defeating this).
 */
object VisualizerDisplay {
    const val BAR_COUNT = VisualizerEngine.DEFAULT_BAR_COUNT

    private val _bars = MutableStateFlow(FloatArray(BAR_COUNT))
    val bars: StateFlow<FloatArray> = _bars.asStateFlow()

    val subscriberCount: StateFlow<Int> = _bars.subscriptionCount
    val hasObservers: Boolean get() = subscriberCount.value > 0

    fun publish(values: FloatArray) {
        _bars.value = values
    }

    fun clear() {
        _bars.value = FloatArray(BAR_COUNT)
    }
}
