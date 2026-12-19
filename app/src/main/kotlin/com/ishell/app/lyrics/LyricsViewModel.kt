// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ishell.app.IshellApplication
import com.ishell.player.NowPlayingLyricsTags
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.io.File

/**
 * Android glue for [LyricsController] (docs/design.md §6.6): wires the
 * `.lrc` lookup to the library's locations for a recording, the per-
 * recording offsets to `files/lyrics_offsets.tsv`, and the embedded tags
 * the playback service publishes. All logic lives in the controller.
 */
class LyricsViewModel(application: Application) : AndroidViewModel(application) {

    private val locator = LrcLocator(application)

    private val controller = LyricsController(
        scope = viewModelScope,
        findLrc = { recordingId -> findLrc(recordingId) },
        offsets = LyricsOffsetStore(File(application.filesDir, LyricsOffsetStore.FILE_NAME)),
        jobs = (application as IshellApplication).jobs,
    )

    val state: StateFlow<LyricsState> = controller.state

    init {
        viewModelScope.launch {
            NowPlayingLyricsTags.tags.filterNotNull().collect { tags ->
                controller.onEmbeddedTags(tags.mediaId, EmbeddedLyricsTags(tags.id3Frames, tags.texts))
            }
        }
    }

    /** Every location of the recording is tried (the preferred one first); the hint names the preferred one's `.lrc`. */
    private suspend fun findLrc(recordingId: String): LrcLookup {
        val library = getApplication<IshellApplication>().library()
        val uris = buildList {
            library.track(recordingId)?.uri?.let(::add)
            library.locations(recordingId).forEach { if (it.uri !in this) add(it.uri) }
        }
        var expected: String? = null
        for (uri in uris) {
            val lookup = locator.find(uri)
            if (expected == null) expected = lookup.expectedName
            if (lookup.bytes != null) return lookup
        }
        return LrcLookup(expected, null)
    }

    fun onTrackChanged(mediaId: String?, recordingId: String?) = controller.onTrackChanged(mediaId, recordingId)

    fun refresh() = controller.refresh()

    fun adjustOffset(deltaMs: Long): Long? = controller.adjustOffset(deltaMs)

    fun setOffset(offsetMs: Long): Long? = controller.setOffset(offsetMs)
}
