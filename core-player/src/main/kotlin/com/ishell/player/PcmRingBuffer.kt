// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

/**
 * A circular buffer of mono PCM samples. The producer (the audio-processing
 * thread, via [write]) only ever appends — cheap, never does more than copy
 * a handful of floats into the backing array under a short lock. The
 * consumer (the visualizer's poll loop, via [readLatest]) copies out the
 * most recent, chronologically contiguous window of samples, which is what
 * lets a windowed FFT span two separate audio buffers without stitching
 * together non-contiguous data (the single-slot handoff this replaces
 * couldn't guarantee that).
 */
class PcmRingBuffer(private val capacity: Int) {
    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    private val buffer = FloatArray(capacity)
    private var writeIndex = 0
    private var totalWritten = 0L
    private val lock = Any()

    /** Appends [samples] to the buffer, overwriting the oldest data once full. */
    fun write(samples: FloatArray) {
        if (samples.isEmpty()) return
        synchronized(lock) {
            for (sample in samples) {
                buffer[writeIndex] = sample
                writeIndex = (writeIndex + 1) % capacity
            }
            totalWritten += samples.size
        }
    }

    /** Forgets everything written so far ([readLatest] returns `null` until refilled). */
    fun clear() {
        synchronized(lock) {
            buffer.fill(0f)
            writeIndex = 0
            totalWritten = 0L
        }
    }

    /**
     * Returns the most recent [count] samples, oldest first, or `null` if
     * fewer than [count] samples have ever been written.
     */
    fun readLatest(count: Int): FloatArray? {
        require(count in 1..capacity) { "count must be in 1..$capacity, was $count" }
        synchronized(lock) {
            if (totalWritten < count) return null
            val start = ((writeIndex - count) % capacity + capacity) % capacity
            val out = FloatArray(count)
            val firstPartSize = minOf(count, capacity - start)
            System.arraycopy(buffer, start, out, 0, firstPartSize)
            val remaining = count - firstPartSize
            if (remaining > 0) {
                System.arraycopy(buffer, 0, out, firstPartSize, remaining)
            }
            return out
        }
    }
}
