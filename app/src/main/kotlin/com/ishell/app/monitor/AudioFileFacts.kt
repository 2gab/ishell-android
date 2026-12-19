// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import android.content.Context
import android.net.Uri
import com.ishell.app.codecLabel
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

enum class BitrateMode(val token: String) { Constant("cbr"), Variable("vbr") }

/** What mode 7 needs from the file itself: its size, and for MP3 whether the encoder declared CBR or VBR. */
data class AudioFileFacts(val sizeBytes: Long? = null, val bitrateMode: BitrateMode? = null) {
    companion object {
        /** Blocking (I/O thread only). A file that can't be opened just has no facts. */
        fun read(context: Context, uri: String, sampleMimeType: String?): AudioFileFacts = try {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { descriptor ->
                val size = descriptor.length.takeIf { it > 0 }
                val mode = if (codecLabel(sampleMimeType) == "mp3") {
                    FileInputStream(descriptor.fileDescriptor).use(Mp3BitrateMode::read)
                } else {
                    null
                }
                AudioFileFacts(size, mode)
            } ?: AudioFileFacts()
        } catch (_: IOException) {
            AudioFileFacts()
        } catch (_: SecurityException) {
            AudioFileFacts()
        } catch (_: IllegalArgumentException) {
            AudioFileFacts()
        }
    }
}

/**
 * CBR or VBR from the header encoders write into an MP3's first frame:
 * `Info` (LAME/FFmpeg's constant-bitrate twin of `Xing`) means CBR, `Xing`
 * and `VBRI` mean VBR. No such header — plenty of CBR files have none —
 * means not known, so nothing is claimed.
 */
object Mp3BitrateMode {
    private const val ID3_HEADER = 10
    private const val FRAME_BYTES = 64

    fun read(input: InputStream): BitrateMode? {
        var head = input.readUpTo(ID3_HEADER)
        // ID3v2 tags (the cover included) come before the audio; their length is 4 × 7 bits.
        while (head.size == ID3_HEADER && head.startsWith("ID3")) {
            val length = (6..9).fold(0L) { total, i -> (total shl 7) or (head[i].toLong() and 0x7F) }
            val footer = if (head[5].toInt() and 0x10 != 0) ID3_HEADER else 0
            if (!input.skipFully(length + footer)) return null
            head = input.readUpTo(ID3_HEADER)
        }
        return ofFrame(head + input.readUpTo(FRAME_BYTES - head.size))
    }

    private fun ofFrame(frame: ByteArray): BitrateMode? {
        if (frame.size < FRAME_BYTES) return null
        val b1 = frame[1].toInt() and 0xFF
        if (frame[0] != 0xFF.toByte() || b1 and 0xE0 != 0xE0) return null
        if ((b1 shr 1) and 3 != 1) return null // Layer III
        val mpeg1 = (b1 shr 3) and 3 == 3
        val mono = (frame[3].toInt() and 0xFF) shr 6 == 3
        val sideInfo = if (mpeg1) (if (mono) 17 else 32) else (if (mono) 9 else 17)
        return when {
            frame.startsWith("Info", 4 + sideInfo) -> BitrateMode.Constant
            frame.startsWith("Xing", 4 + sideInfo) -> BitrateMode.Variable
            frame.startsWith("VBRI", 4 + 32) -> BitrateMode.Variable
            else -> null
        }
    }

    private fun ByteArray.startsWith(text: String, at: Int = 0): Boolean =
        at + text.length <= size && text.indices.all { this[at + it] == text[it].code.toByte() }

    private fun InputStream.readUpTo(count: Int): ByteArray {
        val buffer = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = read(buffer, read, count - read)
            if (n < 0) break
            read += n
        }
        return buffer.copyOf(read)
    }

    private fun InputStream.skipFully(count: Long): Boolean {
        var left = count
        while (left > 0) {
            val skipped = skip(left)
            if (skipped <= 0) return false
            left -= skipped
        }
        return true
    }
}
