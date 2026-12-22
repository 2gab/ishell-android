// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import com.ishell.app.command.Echo
import com.ishell.app.formatCodecSummary
import com.ishell.app.ui.formatMs
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/** A file that may be the missing track. [place] is where it is, always known: it's what tells copies with the same tags apart. */
data class RelinkOption(val track: IshellCore.TrackRow, val reason: IshellCore.RelinkReason, val place: String)

/** What `:relink` shows: the [missing] tracks or, once one is [chosen], its [options]. */
data class RelinkState(
    val missing: List<IshellCore.MissingTrack>,
    val chosen: IshellCore.MissingTrack? = null,
    val options: List<RelinkOption> = emptyList(),
)

/**
 * `:relink` (docs/design.md §6.4): the missing tracks, the files each may be,
 * and the user's choice. Only [relink] changes anything, one track per call.
 * One operation at a time, so a second tap on a row that just left does nothing.
 */
class RelinkController(
    private val library: suspend () -> IshellCore.RelinkApi,
    /** Where the file of each of these recordings is. */
    private val places: suspend (recordingIds: Set<String>) -> Map<String, String>,
    private val onRelinked: () -> Unit,
) {
    private val mutex = Mutex()

    private val _state = MutableStateFlow<RelinkState?>(null)

    /** `null` while closed. */
    val state: StateFlow<RelinkState?> = _state.asStateFlow()

    private val _echoes = MutableSharedFlow<Echo>(extraBufferCapacity = 8)
    val echoes: SharedFlow<Echo> = _echoes

    suspend fun open() = guarded {
        val missing = library().missingTracks()
        _state.value = RelinkState(missing).takeIf { missing.isNotEmpty() }
        _echoes.emit(
            when (missing.size) {
                0 -> Echo(": relink · nenhuma faixa sumida", "nenhuma faixa sumida")
                1 -> Echo(": relink", "1 faixa sumida")
                else -> Echo(": relink", "${missing.size} faixas sumidas")
            },
        )
    }

    suspend fun choose(identityId: String) = guarded {
        val current = _state.value ?: return@guarded
        val chosen = current.missing.firstOrNull { it.identityId == identityId } ?: return@guarded
        val candidates = library().relinkCandidates(identityId)
        val places = places(candidates.mapTo(HashSet()) { it.track.id })
        _state.value = current.copy(chosen = chosen, options = candidates.map { RelinkOption(it.track, it.reason, places[it.track.id] ?: it.track.uri) })
    }

    /** From the candidates back to the missing tracks; from these, closes. */
    fun back() {
        val current = _state.value ?: return
        _state.value = if (current.chosen != null) RelinkState(current.missing) else null
    }

    /** The chosen missing track is [recordingId] from now on; the list goes on with what is still missing. */
    suspend fun relink(recordingId: String) = guarded {
        val current = _state.value ?: return@guarded
        val chosen = current.chosen ?: return@guarded
        val option = current.options.firstOrNull { it.track.id == recordingId } ?: return@guarded
        library().relink(chosen.identityId, recordingId)
        onRelinked()
        _echoes.emit(Echo(": relink ${option.track.title}", "${chosen.title} religada a ${option.track.title}", isOk = true))
        val left = library().missingTracks()
        _state.value = RelinkState(left).takeIf { left.isNotEmpty() }
    }

    private suspend fun guarded(operation: suspend () -> Unit) = mutex.withLock {
        try {
            operation()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The library changed meanwhile (a scan took the file away) or can't be read: the list is out of date.
            _state.value = null
            _echoes.emit(Echo(": relink · não foi possível religar", "não foi possível religar, tente de novo", isError = true))
        }
    }
}

/** `Vela Norte · Costa Clara · 3:20`, with whatever is known. */
fun trackDetail(artist: String?, album: String?, durationMs: Long?): String =
    listOfNotNull(artist?.ifBlank { null }, album?.ifBlank { null }, durationMs?.let(::formatMs)).joinToString(" · ")

/** What needs the missing track: `na fila · 2 playlists · 14 plays`. */
fun missingUse(track: IshellCore.MissingTrack): String = listOfNotNull(
    "na fila".takeIf { track.inQueue },
    count(track.playlists, "playlist"),
    count(track.plays, "play"),
).joinToString(" · ")

/** `2 candidatos`, `1 candidato`, `sem candidatos`. */
fun candidateCount(n: Int): String = count(n, "candidato") ?: "sem candidatos"

/**
 * What tells a candidate's file apart from the [missing] track, whose own details are on the screen already:
 * its format and rate, then only the duration, title, artist and album that aren't the same.
 */
fun candidateDetail(missing: IshellCore.MissingTrack, track: IshellCore.TrackRow): String {
    fun differing(value: String?, before: String?) = value?.trim()?.takeIf { it.isNotEmpty() && it != before?.trim() }
    return listOfNotNull(
        formatCodecSummary(track.codec, track.bitrate?.let { (it / 1000.0).roundToInt() }, sampleRateHz = null).takeIf { it != "—" },
        differing(track.durationMs?.let(::formatMs), missing.durationMs?.let(::formatMs)),
        differing(track.title, missing.title),
        differing(track.artist, missing.artist),
        differing(track.album, missing.album),
    ).joinToString(" · ")
}

private fun count(n: Int, noun: String): String? = if (n > 0) "$n $noun${if (n == 1) "" else "s"}" else null

/** Why a file may be the missing track, in the user's words. */
val IshellCore.RelinkReason.label: String
    get() = when (this) {
        IshellCore.RelinkReason.Mbid -> "mesmo mbid"
        IshellCore.RelinkReason.AudioHash -> "mesmo áudio"
        IshellCore.RelinkReason.Tags -> "mesmas tags"
        IshellCore.RelinkReason.Place -> "mesmo lugar"
        IshellCore.RelinkReason.Title -> "mesmo título"
        IshellCore.RelinkReason.FileName -> "mesmo arquivo"
    }

/** A scan's result. What went back by itself, or needs the user, comes after the counts. */
fun scanDoneEcho(summary: IshellCore.ScanSummary): Echo {
    val doubt = summary.doubtful > 0
    val relinked = summary.relinked > 0
    return Echo(
        commandText = ": scan +${summary.added} ~${summary.updated} -${summary.removed}" + when {
            doubt -> " · ${summary.doubtful} em dúvida, :relink"
            relinked -> " · ${summary.relinked} religada${if (summary.relinked == 1) "" else "s"}"
            else -> ""
        },
        announcement = "scan concluído: ${summary.added} novas, ${summary.updated} atualizadas, ${summary.removed} removidas" +
            (if (relinked) ", ${summary.relinked} religadas" else "") +
            (if (doubt) ", ${summary.doubtful} em dúvida, use relink" else ""),
    )
}
