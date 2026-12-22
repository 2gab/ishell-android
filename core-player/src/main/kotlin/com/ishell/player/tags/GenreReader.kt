// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.tags

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.id3.Id3Util
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.IOException
import java.nio.channels.Channels
import java.nio.channels.FileChannel

/**
 * Every genre in a file's tags. Android's own readers (MediaStore,
 * `MediaMetadataRetriever`) give one at most, so this reads the tags with the
 * extractors that already play the file.
 */
@OptIn(UnstableApi::class)
object GenreReader {
    /** The tags come before the audio, or are one seek away; past this much reading there are none. */
    private const val MAX_READ_BYTES = 32L * 1024 * 1024

    private const val BUFFER_BYTES = 64 * 1024

    private val V1_REFERENCE = Regex("""^\((\d+)\)""")

    /**
     * The genres of an open file, in the order of its tags; empty if it has
     * none, `null` if it can't be read. [file] stays open, but its position moves.
     */
    fun read(file: FileDescriptor): List<String>? = try {
        // Not closed: that would close the caller's descriptor.
        audioFormats(FileInputStream(file).channel)?.flatMap { genresOf(it.metadata) }?.distinct()
    } catch (_: IOException) { // ParserException included.
        null
    } catch (_: RuntimeException) { // What a corrupted file can make an extractor throw.
        null
    }

    private fun audioFormats(channel: FileChannel): List<Format>? {
        val extractors = DefaultExtractorsFactory().setDisableArtworkMetadata(true).createExtractors(Uri.EMPTY, emptyMap())
        // One input for all: it keeps what the ones before peeked at.
        var input = channel.inputAt(0)
        val extractor = extractors.firstOrNull { candidate ->
            try {
                candidate.sniff(input)
            } catch (_: EOFException) {
                false // Shorter than what this format needs.
            } finally {
                input.resetPeekPosition()
            }
        } ?: return null
        val output = Formats()
        val seek = PositionHolder()
        var readBytes = 0L
        extractor.init(output)
        try {
            while (!output.complete && readBytes < MAX_READ_BYTES) {
                val from = input.position
                val result = extractor.read(input, seek)
                readBytes += input.position - from
                when (result) {
                    Extractor.RESULT_END_OF_INPUT -> break
                    Extractor.RESULT_SEEK -> input = channel.inputAt(seek.position)
                }
            }
        } finally {
            extractor.release()
        }
        return output.audio()
    }

    private fun FileChannel.inputAt(position: Long): DefaultExtractorInput {
        position(position)
        // The extractors read a few bytes at a time, and each read of shared storage is slow.
        val stream = BufferedInputStream(Channels.newInputStream(this), BUFFER_BYTES)
        val reader = DataReader { buffer, offset, length ->
            if (length == 0) 0 else stream.read(buffer, offset, length).let { if (it < 0) C.RESULT_END_OF_INPUT else it }
        }
        return DefaultExtractorInput(reader, position, size())
    }

    /** Keeps each track's format and none of its samples. */
    private class Formats : ExtractorOutput {
        private class Track : TrackOutput by DiscardingTrackOutput() {
            var format: Format? = null

            override fun format(format: Format) {
                this.format = format
            }
        }

        private val tracks = LinkedHashMap<Int, Track>()
        private var allTracks = false

        val complete: Boolean get() = allTracks && tracks.values.all { it.format != null }

        fun audio(): List<Format> = tracks.values.mapNotNull { it.format }.filter { it.sampleMimeType?.startsWith("audio/") == true }

        override fun track(id: Int, type: Int): TrackOutput = tracks.getOrPut(id) { Track() }
        override fun endTracks() { allTracks = true }
        override fun seekMap(seekMap: SeekMap) = Unit
    }

    /** ID3 `TCON` (which MP4's `©gen` and `gnre` become too) and Vorbis `GENRE`. */
    internal fun genresOf(metadata: Metadata?): List<String> = buildList {
        if (metadata == null) return@buildList
        for (i in 0 until metadata.length()) {
            when (val entry = metadata.get(i)) {
                is TextInformationFrame -> if (entry.id == "TCON") entry.values.forEach { addAll(split(it)) }
                is VorbisComment -> if (entry.key.equals("GENRE", ignoreCase = true)) addAll(split(entry.value))
            }
        }
    }.distinct()

    /** One tag's genres: `Samba; Choro`, and ID3's numbers, `17` or `(17)(8)Name`. Not split at `/`, which is part of names. */
    private fun split(value: String): List<String> = value.split(';', '\u0000').flatMap { part ->
        buildList {
            var rest = part.trim()
            while (true) {
                val reference = V1_REFERENCE.find(rest) ?: break
                add(Id3Util.resolveV1Genre(reference.groupValues[1].toIntOrNull() ?: -1) ?: reference.value)
                rest = rest.substring(reference.value.length).trim()
            }
            if (rest.startsWith("((")) rest = rest.substring(1)
            if (rest.isNotEmpty()) add(rest.toIntOrNull()?.let(Id3Util::resolveV1Genre) ?: rest)
        }
    }
}
