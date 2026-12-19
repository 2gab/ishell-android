// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.monitor

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/** Levels of one ~100 ms slice of audio, linear (`0..1`): mean square per channel plus the slice's peak. */
data class LevelBlock(val leftMeanSquare: Double, val rightMeanSquare: Double, val peak: Float)

/**
 * Turns the PCM the player's tee hands over into [LevelBlock]s of
 * [BLOCKS_PER_SECOND] per second, whatever size the buffers arrive in. Reads
 * the same encodings as `PcmDecoder` (16-bit and float); anything else
 * yields nothing. A mono stream feeds both sides; channels past the second
 * are ignored. Not thread-safe: one caller, the playback thread.
 */
class LevelBlocks(private val emit: (LevelBlock) -> Unit) {
    private var frames = 0
    private var leftSum = 0.0
    private var rightSum = 0.0
    private var peak = 0f

    fun add(buffer: ByteBuffer, encoding: Int, channelCount: Int, sampleRateHz: Int) {
        if (channelCount <= 0 || sampleRateHz < BLOCKS_PER_SECOND) return
        val blockFrames = sampleRateHz / BLOCKS_PER_SECOND
        val source = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val shorts = source.asShortBuffer()
                for (frame in 0 until shorts.remaining() / channelCount) {
                    val left = shorts.get(frame * channelCount) / 32768f
                    val right = if (channelCount > 1) shorts.get(frame * channelCount + 1) / 32768f else left
                    addFrame(left, right, blockFrames)
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val floats = source.asFloatBuffer()
                for (frame in 0 until floats.remaining() / channelCount) {
                    val left = floats.get(frame * channelCount)
                    val right = if (channelCount > 1) floats.get(frame * channelCount + 1) else left
                    addFrame(left, right, blockFrames)
                }
            }
        }
    }

    /** Drops the unfinished block (seek, new stream). */
    fun reset() {
        frames = 0
        leftSum = 0.0
        rightSum = 0.0
        peak = 0f
    }

    private fun addFrame(left: Float, right: Float, blockFrames: Int) {
        leftSum += left.toDouble() * left
        rightSum += right.toDouble() * right
        peak = max(peak, max(abs(left), abs(right)))
        if (++frames < blockFrames) return
        emit(LevelBlock(leftSum / frames, rightSum / frames, peak.coerceAtMost(1f)))
        reset()
    }

    companion object {
        const val BLOCKS_PER_SECOND = 10
    }
}

/** RMS levels in dB full scale. */
data class StereoLevels(val leftDb: Float, val rightDb: Float, val rmsDb: Float) {
    companion object {
        /** Silence, and the empty end of the bars. */
        const val FLOOR_DB = -60f

        /** Levels over [blocks] (all the same length): each side, and both together for `rms`. */
        fun of(blocks: Collection<LevelBlock>): StereoLevels? {
            if (blocks.isEmpty()) return null
            val left = blocks.sumOf { it.leftMeanSquare } / blocks.size
            val right = blocks.sumOf { it.rightMeanSquare } / blocks.size
            return StereoLevels(toDb(left), toDb(right), toDb((left + right) / 2))
        }

        /** Mean square → dBFS, clamped to [FLOOR_DB]`..0` (a full-scale square wave is 0 dB, a sine −3). */
        fun toDb(meanSquare: Double): Float =
            if (meanSquare <= 0.0) FLOOR_DB else (10 * log10(meanSquare)).toFloat().coerceIn(FLOOR_DB, 0f)

        /** How much of a bar [db] fills. */
        fun fraction(db: Float): Float = (1f - db / FLOOR_DB).coerceIn(0f, 1f)
    }
}

/**
 * The last [seconds] of audio as one peak per second, the current second
 * last and still growing. Only audio that played counts: paused time adds
 * nothing.
 */
class WaveformWindow(private val seconds: Int = SECONDS) {
    private val peaks = ArrayDeque<Float>()
    private var blocksInLast = LevelBlocks.BLOCKS_PER_SECOND

    fun add(peak: Float) {
        if (blocksInLast >= LevelBlocks.BLOCKS_PER_SECOND) {
            if (peaks.size == seconds) peaks.removeFirst()
            peaks.addLast(peak)
            blocksInLast = 1
        } else {
            peaks[peaks.lastIndex] = max(peaks.last(), peak)
            blocksInLast++
        }
    }

    /** Oldest first; shorter than the window until it fills. */
    fun snapshot(): List<Float> = peaks.toList()

    fun clear() {
        peaks.clear()
        blocksInLast = LevelBlocks.BLOCKS_PER_SECOND
    }

    companion object {
        const val SECONDS = 30
    }
}
