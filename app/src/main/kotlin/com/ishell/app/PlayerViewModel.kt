// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.app.Application
import android.content.ComponentName
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ishell.app.command.PlayerActions
import com.ishell.app.command.RepeatMode
import com.ishell.coreffi.IshellCore
import com.ishell.player.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayerUiState(
    val isPlaying: Boolean = false,
    /** The current `MediaItem.mediaId` — the recording's ULID when it came from the library, `null` otherwise/when nothing's loaded. */
    val currentMediaId: String? = null,
    val currentTitle: String? = null,
    val currentArtist: String? = null,
    val nextTitle: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queueSize: Int = 0,
    val currentIndex: Int = 0,
    val queueTitles: List<String> = emptyList(),
    val volumePercent: Int = 0,
    /** Current track's remaining time plus the duration of any upcoming queued
     * item whose duration is already known (media3 only knows a local item's
     * duration once it's been prepared/played at least once — this
     * undercounts for a freshly queued, never-played track; best-effort, not
     * exact "time left in the queue"). */
    val queueRemainingMs: Long = 0L,
    // Tag-sourced metadata (docs/design.md §6.2) — all null until the current
    // track actually carries the tag; no invented placeholder values.
    val currentAlbum: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val totalTrackCount: Int? = null,
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    /** Embedded cover art bytes (any format `BitmapFactory` can decode), or `null` if the file has none. */
    @Suppress("ArrayInDataClass") val coverArt: ByteArray? = null,
    val repeatMode: RepeatMode = RepeatMode.Off,
    val shuffleEnabled: Boolean = false,
)

/**
 * Connects to [PlaybackService] through a [MediaController] (never binds
 * the service directly) and exposes a small, Compose-friendly UI state.
 */
@UnstableApi // PlaybackService itself is @UnstableApi (see its own KDoc); referencing its class here inherits that.
class PlayerViewModel(application: Application) : AndroidViewModel(application), PlayerActions {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var controller: MediaController? = null

    /**
     * Display name (from the content resolver, at [setPlaylist] time) for
     * each queued file — the final fallback title source (docs/design.md
     * §6.2) once neither live playback nor [queuedTitles] below has a tag
     * title yet.
     */
    private var fileDisplayNames: Map<Uri, String> = emptyMap()

    /**
     * Title (tag if the file has one, else the file name — already through
     * [resolveTitle]) for every queued file, read eagerly in [setPlaylist]
     * via [MediaMetadataRetriever] rather than waiting for Media3 to extract
     * it from the stream, which only happens once a track actually becomes
     * current and is (re-)decoded (review item #7 — `next`/`up next`
     * otherwise showed a file name for anything not yet played).
     */
    private var queuedTitles: Map<Uri, String> = emptyMap()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
        }

        // Status-line volume is the device's media volume, not the player's own gain
        // (docs/design.md §3 review item #1) -- this fires immediately on a physical
        // volume-button press, rather than waiting for the next poll tick.
        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
            controller?.let { _uiState.value = _uiState.value.copy(volumePercent = it.deviceVolumePercent()) }
        }

        // Codec/bitrate/sample rate (docs/design.md §6.2) come from the actually
        // selected audio track's Format, not from MediaMetadata (which doesn't carry them).
        override fun onTracksChanged(tracks: Tracks) {
            val format = tracks.selectedAudioFormat()
            _uiState.value = _uiState.value.copy(
                codec = codecLabel(format?.sampleMimeType),
                bitrateKbps = format?.bitrate?.takeIf { it > 0 }?.let { it / 1000 },
                sampleRateHz = format?.sampleRate?.takeIf { it > 0 },
            )
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _uiState.value = _uiState.value.copy(repeatMode = repeatMode.toRepeatMode())
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _uiState.value = _uiState.value.copy(shuffleEnabled = shuffleModeEnabled)
        }

        override fun onEvents(player: Player, events: Player.Events) {
            // Reads straight from player.mediaMetadata (the authoritative "current" getter,
            // not the mediaMetadata passed to onMediaMetadataChanged) -- going back to a
            // previously-played item (e.g. :prev) doesn't reliably re-fire
            // onMediaMetadataChanged with its embedded artwork, since Media3 only extracts
            // in-band ID3/APIC data as the stream is actually (re-)decoded; querying the
            // getter here on every batch of events, including a plain item transition,
            // avoids depending on that re-firing at all.
            val currentFileName = player.currentMediaItem?.localConfiguration?.uri?.let { fileDisplayNames[it] } ?: "?"
            val metadata = player.mediaMetadata
            _uiState.value = _uiState.value.copy(
                currentMediaId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() },
                currentTitle = resolveTitle(metadata.title?.toString(), currentFileName),
                currentArtist = metadata.artist?.toString(),
                currentAlbum = metadata.albumTitle?.toString(),
                year = metadata.recordingYear ?: metadata.releaseYear,
                trackNumber = metadata.trackNumber,
                totalTrackCount = metadata.totalTrackCount,
                coverArt = metadata.artworkData,
            )

            val queueTitles = computeQueueTitles(player)
            _uiState.value = _uiState.value.copy(
                durationMs = player.duration.coerceAtLeast(0L),
                queueSize = player.mediaItemCount,
                currentIndex = player.currentMediaItemIndex,
                queueTitles = queueTitles,
                nextTitle = nextTitleFor(player, queueTitles),
            )
        }
    }

    /**
     * The current item prefers its *live* tag (Media3 may have decoded more than
     * [queuedTitles]'s eager, pre-playback read did); every other item prefers
     * [queuedTitles], falling back to [fileDisplayNames] only if that eager read
     * hasn't completed yet.
     */
    private fun computeQueueTitles(player: Player): List<String> =
        (0 until player.mediaItemCount).map { index ->
            val uri = player.getMediaItemAt(index).localConfiguration?.uri
            val fileName = uri?.let { fileDisplayNames[it] } ?: "?"
            val eagerTitle = uri?.let { queuedTitles[it] } ?: fileName
            val liveTagTitle = if (index == player.currentMediaItemIndex) player.mediaMetadata.title?.toString() else null
            resolveTitle(liveTagTitle, eagerTitle)
        }

    /**
     * Follows the real `:repeat` behavior (review item #1), not just "current index + 1":
     * `one` loops the same track, so "next" is the current track again; `all` wraps the
     * last track back to the first instead of reading "—"; `off` is the only case where
     * running out of queue means there genuinely isn't a next track.
     */
    private fun nextTitleFor(player: Player, queueTitles: List<String>): String? {
        if (queueTitles.isEmpty()) return null
        val nextIndex = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> player.currentMediaItemIndex
            Player.REPEAT_MODE_ALL -> (player.currentMediaItemIndex + 1) % queueTitles.size
            else -> player.currentMediaItemIndex + 1
        }
        return queueTitles.getOrNull(nextIndex)
    }

    /** Recomputes [PlayerUiState.queueTitles]/[PlayerUiState.nextTitle] once [queuedTitles] resolves, without waiting for the next player event. */
    private fun refreshQueueTitles(player: Player) {
        val queueTitles = computeQueueTitles(player)
        _uiState.value = _uiState.value.copy(
            queueTitles = queueTitles,
            nextTitle = nextTitleFor(player, queueTitles),
        )
    }

    init {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val mediaController = MediaController.Builder(context, sessionToken).buildAsync().await()
            controller = mediaController
            mediaController.addListener(listener)

            while (isActive) {
                _uiState.value = _uiState.value.copy(
                    positionMs = mediaController.clampedPositionMs(),
                    volumePercent = mediaController.deviceVolumePercent(),
                    queueRemainingMs = mediaController.queueRemainingMs(),
                )
                delay(200)
            }
        }
    }

    fun setPlaylist(uris: List<Uri>) {
        val context = getApplication<Application>()
        fileDisplayNames = uris.associateWith { it.queryDisplayName(context) ?: it.toString() }
        val items = uris.map { uri -> MediaItem.fromUri(uri) }
        controller?.apply {
            setMediaItems(items)
            prepare()
            play()
        }

        // MediaMetadataRetriever does blocking I/O, one file at a time -- all of it off
        // the main thread, so a large queue never stalls the UI. Each title is applied
        // (a quick hop to Main, since queuedTitles/_uiState are only ever touched from
        // there) as soon as that one file resolves, not batched until the whole queue
        // has been read -- on a large queue, `next`/`up next` fill in progressively
        // instead of sitting on file names for however long the full scan takes.
        viewModelScope.launch(Dispatchers.IO) {
            val resolved = mutableMapOf<Uri, String>()
            for (uri in uris) {
                resolved[uri] = resolveTitle(context.readTagTitle(uri), fileDisplayNames[uri] ?: uri.toString())
                withContext(Dispatchers.Main) {
                    queuedTitles = resolved.toMap()
                    controller?.let { refreshQueueTitles(it) }
                }
            }
        }
    }

    /**
     * Plays [tracks] starting at [startIndex], replacing the queue (docs/design.md
     * §6.4: tapping a track in library mode plays its album from there). Metadata
     * comes straight from the library index, not a tag re-read — [IshellCore.TrackRow.toMediaItem]
     * builds it synchronously, so unlike [setPlaylist] there's no background pass needed.
     */
    fun playFromLibrary(tracks: List<IshellCore.TrackRow>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val titles = tracks.associate { it.uri.toUri() to it.title }
        fileDisplayNames = titles
        queuedTitles = titles
        controller?.apply {
            setMediaItems(tracks.map { it.toMediaItem() }, startIndex.coerceIn(0, tracks.lastIndex), C.TIME_UNSET)
            prepare()
            play()
        }
    }

    /** Adds one library track to the end of the queue without disturbing playback (docs/design.md §6.4 "hold: queue"). */
    fun queueAddFromLibrary(track: IshellCore.TrackRow) {
        val uri = track.uri.toUri()
        fileDisplayNames = fileDisplayNames + (uri to track.title)
        queuedTitles = queuedTitles + (uri to track.title)
        controller?.let { controller ->
            controller.addMediaItem(track.toMediaItem())
            refreshQueueTitles(controller)
        }
    }

    private fun IshellCore.TrackRow.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setTrackNumber(trackNo)
                .setDiscNumber(discNo)
                .setRecordingYear(year)
                .build(),
        )
        .build()

    private fun Application.readTagTitle(uri: Uri): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
        } catch (e: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    override fun play() {
        controller?.play()
    }

    override fun pause() {
        controller?.pause()
    }

    override fun togglePlayPause() {
        controller?.apply { if (isPlaying) pause() else play() }
    }

    override fun next() = skipToNext()

    override fun previous() = skipToPrevious()

    override fun isPlaying(): Boolean = controller?.isPlaying ?: false

    override fun seekTo(ms: Long) {
        controller?.seekTo(ms)
    }

    override fun setVolumePercent(percent: Int) {
        val c = controller ?: return
        val info = c.deviceInfo
        val range = (info.maxVolume - info.minVolume).coerceAtLeast(1)
        val volume = info.minVolume + (range * percent.coerceIn(0, 100) + 50) / 100
        c.setDeviceVolume(volume, /* flags = */ 0)
    }

    override fun cycleRepeat(): RepeatMode {
        val next = (controller?.repeatMode ?: Player.REPEAT_MODE_OFF).toRepeatMode().next()
        controller?.repeatMode = next.toPlayerRepeatMode()
        return next
    }

    override fun toggleShuffle(): Boolean {
        val next = !(controller?.shuffleModeEnabled ?: false)
        controller?.shuffleModeEnabled = next
        return next
    }

    fun skipToNext() {
        controller?.seekToNextMediaItem()
    }

    fun skipToPrevious() {
        controller?.seekToPreviousMediaItem()
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    /**
     * The device's real `STREAM_MUSIC` volume (docs/design.md §3 review item #1), via
     * [Player.getDeviceVolume]/[Player.getDeviceInfo] -- requires
     * `setDeviceVolumeControlEnabled(true)` on the service's `ExoPlayer` (see
     * `PlaybackService`), without which both would just echo an internal, unconnected
     * value rather than the hardware level.
     */
    private fun Player.deviceVolumePercent(): Int {
        val info = deviceInfo
        val range = (info.maxVolume - info.minVolume).coerceAtLeast(1)
        return (100 * (deviceVolume - info.minVolume) / range).coerceIn(0, 100)
    }

    /**
     * `currentPosition` can transiently read a few ms past `duration` near
     * the end of a track (review item #2) — clamping here means every
     * display site (progress bar, status line, TalkBack) gets a sane value
     * for free, rather than each needing its own `.coerceAtMost(durationMs)`.
     */
    private fun Player.clampedPositionMs(): Long {
        val maxPosition = duration.coerceAtLeast(0L)
        return currentPosition.coerceIn(0L, maxPosition)
    }

    private fun Int.toRepeatMode(): RepeatMode = when (this) {
        Player.REPEAT_MODE_ALL -> RepeatMode.All
        Player.REPEAT_MODE_ONE -> RepeatMode.One
        else -> RepeatMode.Off
    }

    private fun RepeatMode.toPlayerRepeatMode(): Int = when (this) {
        RepeatMode.Off -> Player.REPEAT_MODE_OFF
        RepeatMode.All -> Player.REPEAT_MODE_ALL
        RepeatMode.One -> Player.REPEAT_MODE_ONE
    }

    private fun Player.queueRemainingMs(): Long {
        val currentRemaining = (duration.coerceAtLeast(0L) - currentPosition).coerceAtLeast(0L)
        val window = Timeline.Window()
        var upcoming = 0L
        for (index in currentMediaItemIndex + 1 until mediaItemCount) {
            currentTimeline.getWindow(index, window)
            if (window.durationMs != C.TIME_UNSET) upcoming += window.durationMs
        }
        return currentRemaining + upcoming
    }

    private fun Uri.queryDisplayName(context: Application): String? =
        context.contentResolver.query(this, null, null, null, null)?.use { cursor ->
            val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameColumn >= 0) cursor.getString(nameColumn) else null
        }

    /** The selected track's [Format][androidx.media3.common.Format] in the first audio group, or `null`. */
    private fun Tracks.selectedAudioFormat(): androidx.media3.common.Format? {
        for (group in groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) return group.getTrackFormat(i)
            }
        }
        return null
    }
}
