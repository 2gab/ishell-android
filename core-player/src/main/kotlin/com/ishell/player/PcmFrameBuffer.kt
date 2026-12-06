// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

/**
 * Single-slot handoff from the audio-processing thread (cheap producer,
 * must never block or do heavy work) to the visualizer's consumer loop
 * (runs the FFT off that thread, at its own pace). Overwriting a
 * not-yet-consumed frame is fine here — the visualizer only ever cares
 * about the latest state, not every sample.
 */
class PcmFrameBuffer {
    private val lock = Any()
    private var latest: FloatArray? = null

    fun publish(samples: FloatArray) {
        synchronized(lock) { latest = samples }
    }

    fun takeLatest(): FloatArray? = synchronized(lock) {
        val value = latest
        latest = null
        value
    }
}
