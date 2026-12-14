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
 *
 * [enabled] is mode `C`'s `viz = off`: it stops the pipeline even if some
 * pane still subscribes (see [VisualizerGate]).
 *
 * [requestedBarCount] is the other direction: the UI reports how many bars
 * its pane's current width can actually show (docs/design.md §7 — band count
 * follows the pane, not a fixed constant), and [VisualizerPipeline] reads it
 * each frame to decide how many log bands to aggregate into.
 */
object VisualizerDisplay {
    const val DEFAULT_BAR_COUNT = VisualizerEngine.DEFAULT_BAR_COUNT

    private val _bars = MutableStateFlow(FloatArray(DEFAULT_BAR_COUNT))
    val bars: StateFlow<FloatArray> = _bars.asStateFlow()

    private val _requestedBarCount = MutableStateFlow(DEFAULT_BAR_COUNT)
    val requestedBarCount: StateFlow<Int> = _requestedBarCount.asStateFlow()

    val subscriberCount: StateFlow<Int> = _bars.subscriptionCount
    val hasObservers: Boolean get() = subscriberCount.value > 0

    private val _enabled = MutableStateFlow(true)

    /** `false` while mode `C`'s `viz` is `off`: no capture, no FFT, whatever the UI observes. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** Whether PCM is worth decoding right now: enabled and someone is looking. */
    val isCapturing: Boolean get() = _enabled.value && hasObservers

    fun setEnabled(enabled: Boolean) {
        _enabled.value = enabled
    }

    fun publish(values: FloatArray) {
        _bars.value = values
    }

    fun setRequestedBarCount(count: Int) {
        if (count > 0) _requestedBarCount.value = count
    }

    fun clear() {
        _bars.value = FloatArray(_requestedBarCount.value)
    }
}
