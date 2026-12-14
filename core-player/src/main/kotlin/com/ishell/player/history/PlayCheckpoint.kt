// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.history

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Text form of an in-progress [TrackedPlay], one `key=value` per line: small,
 * dependency-free and readable with `cat` when debugging. [decode] returns
 * `null` for anything incomplete or malformed — a half-written checkpoint
 * is dropped, never recorded.
 */
object PlayCheckpointCodec {
    private const val VERSION = "1"

    fun encode(play: TrackedPlay): String = buildString {
        appendLine("version=$VERSION")
        appendLine("recording_id=${play.recordingId}")
        appendLine("started_at=${play.startedAtMs}")
        appendLine("ended_at=${play.endedAtMs}")
        appendLine("played_ms=${play.playedMs}")
        appendLine("track_ms=${play.trackMs}")
        play.contextPlaylistId?.let { appendLine("context_playlist_id=$it") }
    }

    /** The checkpoint as the play it stands for: ended where the checkpoint was taken, [PlayEndReason.Stopped]. */
    fun decode(text: String): TrackedPlay? {
        val fields = text.lineSequence()
            .mapNotNull { line -> line.indexOf('=').takeIf { it > 0 }?.let { line.substring(0, it) to line.substring(it + 1) } }
            .toMap()
        if (fields["version"] != VERSION) return null
        val recordingId = fields["recording_id"]?.takeIf { it.isNotBlank() } ?: return null
        val startedAt = fields["started_at"]?.toLongOrNull() ?: return null
        val endedAt = fields["ended_at"]?.toLongOrNull() ?: return null
        val playedMs = fields["played_ms"]?.toLongOrNull() ?: return null
        val trackMs = fields["track_ms"]?.toLongOrNull() ?: return null
        if (startedAt < 0 || endedAt < startedAt || playedMs < 0 || trackMs < 0 || playedMs > endedAt - startedAt) return null
        return TrackedPlay(
            recordingId = recordingId,
            startedAtMs = startedAt,
            endedAtMs = endedAt,
            playedMs = playedMs,
            trackMs = trackMs,
            endReason = PlayEndReason.Stopped,
            contextPlaylistId = fields["context_playlist_id"]?.takeIf { it.isNotBlank() },
        )
    }
}

/** Where the one pending checkpoint lives. Blocking I/O: call off the main thread. */
interface PlayCheckpointStore {
    fun write(play: TrackedPlay)
    fun read(): TrackedPlay?
    fun clear()
}

/**
 * [PlayCheckpointStore] in a single small file (in the app's `filesDir`).
 * Writes are atomic — temp file in the same directory, `fsync`, rename — so
 * a kill mid-write leaves the previous checkpoint or none, never half of one.
 */
class PlayCheckpointFile(private val file: File) : PlayCheckpointStore {
    override fun write(play: TrackedPlay) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(PlayCheckpointCodec.encode(play).toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw IOException("could not move ${tmp.name} over ${file.name}")
        }
    }

    override fun read(): TrackedPlay? =
        if (file.exists()) PlayCheckpointCodec.decode(file.readText(Charsets.UTF_8)) else null

    override fun clear() {
        file.delete()
    }

    companion object {
        const val FILE_NAME = "play-checkpoint.txt"
    }
}
