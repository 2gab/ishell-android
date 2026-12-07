// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ishell.app.command.PlayerActions
import com.ishell.player.PlaybackService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val isPlaying: Boolean = false,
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

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            _uiState.value = _uiState.value.copy(
                currentTitle = mediaMetadata.title?.toString(),
                currentArtist = mediaMetadata.artist?.toString(),
            )
        }

        // Status-line volume is the device's media volume, not the player's own gain
        // (docs/design.md §3 review item #1) -- this fires immediately on a physical
        // volume-button press, rather than waiting for the next poll tick.
        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
            controller?.let { _uiState.value = _uiState.value.copy(volumePercent = it.deviceVolumePercent()) }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            val queueTitles = (0 until player.mediaItemCount).map { index ->
                player.getMediaItemAt(index).mediaMetadata.title?.toString() ?: "?"
            }
            val nextIndex = player.currentMediaItemIndex + 1
            _uiState.value = _uiState.value.copy(
                durationMs = player.duration.coerceAtLeast(0L),
                queueSize = player.mediaItemCount,
                currentIndex = player.currentMediaItemIndex,
                queueTitles = queueTitles,
                nextTitle = queueTitles.getOrNull(nextIndex),
            )
        }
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
                    positionMs = mediaController.currentPosition.coerceAtLeast(0L),
                    volumePercent = mediaController.deviceVolumePercent(),
                    queueRemainingMs = mediaController.queueRemainingMs(),
                )
                delay(200)
            }
        }
    }

    fun setPlaylist(uris: List<Uri>) {
        val context = getApplication<Application>()
        val items = uris.map { uri -> uri.toMediaItem(context) }
        controller?.apply {
            setMediaItems(items)
            prepare()
            play()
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

    private fun Uri.toMediaItem(context: Application): MediaItem {
        val displayName = context.contentResolver.query(this, null, null, null, null)?.use { cursor ->
            val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameColumn >= 0) cursor.getString(nameColumn) else null
        }
        return MediaItem.Builder()
            .setUri(this)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(displayName ?: toString()).build())
            .build()
    }
}
