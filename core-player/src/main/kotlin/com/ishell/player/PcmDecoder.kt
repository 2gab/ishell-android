// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Decodes a raw PCM [ByteBuffer] (as handed to us by `TeeAudioProcessor`)
 * into mono samples in `-1f..1f`, downmixing by averaging channels.
 *
 * Only [C.ENCODING_PCM_16BIT] and [C.ENCODING_PCM_FLOAT] are handled, which
 * covers the formats `DefaultAudioSink` produces for local file playback in
 * this spike; anything else yields an empty array rather than guessing.
 */
object PcmDecoder {

    fun extractMonoSamples(buffer: ByteBuffer, encoding: Int, channelCount: Int): FloatArray {
        if (channelCount <= 0 || !buffer.hasRemaining()) return FloatArray(0)
        val source = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        return when (encoding) {
            C.ENCODING_PCM_16BIT -> decode16Bit(source, channelCount)
            C.ENCODING_PCM_FLOAT -> decodeFloat(source, channelCount)
            else -> FloatArray(0)
        }
    }

    private fun decode16Bit(source: ByteBuffer, channelCount: Int): FloatArray {
        val shorts = source.asShortBuffer()
        val frameCount = shorts.remaining() / channelCount
        val out = FloatArray(frameCount)
        for (frame in 0 until frameCount) {
            var sum = 0f
            for (channel in 0 until channelCount) {
                sum += shorts.get(frame * channelCount + channel) / 32768f
            }
            out[frame] = sum / channelCount
        }
        return out
    }

    private fun decodeFloat(source: ByteBuffer, channelCount: Int): FloatArray {
        val floats = source.asFloatBuffer()
        val frameCount = floats.remaining() / channelCount
        val out = FloatArray(frameCount)
        for (frame in 0 until frameCount) {
            var sum = 0f
            for (channel in 0 until channelCount) {
                sum += floats.get(frame * channelCount + channel)
            }
            out[frame] = sum / channelCount
        }
        return out
    }
}
