// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

/** What [VisualizerGate] turns on and off: the PCM capture plus the FFT loop of a [VisualizerPipeline]. */
interface VisualizerCapture {
    fun start()

    /** Stops the loop and drops whatever it buffered (PCM window, pending frames). */
    fun stop()
}

/**
 * Decides when the visualizer may run (docs/design.md §7, ADR 0005): only
 * while something is playing, something on screen is observing the bars,
 * **and** mode `C`'s `viz` isn't `off`. Calls [VisualizerCapture.start]/
 * [VisualizerCapture.stop] only on a real transition, never twice in a row.
 *
 * Plain and synchronous (no coroutines, no Android types) so the
 * `viz = off` → capture released path is unit-tested with a fake capture.
 */
class VisualizerGate(private val capture: VisualizerCapture) {
    private var playing = false
    private var subscribers = 0
    private var enabled = true

    var isRunning: Boolean = false
        private set

    @Synchronized
    fun update(playing: Boolean = this.playing, subscribers: Int = this.subscribers, enabled: Boolean = this.enabled) {
        this.playing = playing
        this.subscribers = subscribers
        this.enabled = enabled
        val shouldRun = enabled && playing && subscribers > 0
        if (shouldRun == isRunning) return
        isRunning = shouldRun
        if (shouldRun) capture.start() else capture.stop()
    }
}
