// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ishell.app.command.Echo
import com.ishell.app.command.MoveDirection
import com.ishell.app.command.PlayerActions
import com.ishell.app.command.RepeatMode
import com.ishell.app.messages.UnreadableFile
import com.ishell.app.queue.GhostItem
import com.ishell.app.queue.PlaylistSettings
import com.ishell.app.queue.PrefsDetachedEdits
import com.ishell.app.queue.QueueController
import com.ishell.app.queue.QueueMediaItem
import com.ishell.app.queue.QueuePlayer
import com.ishell.coreffi.IshellCore
import com.ishell.player.PlayItemExtras
import com.ishell.player.PlaybackService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val isPlaying: Boolean = false,
    /** The currently playing worktree item's `item_id` (docs/design.md §6.3) — `null` when nothing's loaded. Not a recording id; see [currentRecordingId]. */
    val currentMediaId: String? = null,
    /** The currently playing item's recording id, resolved against the worktree (for [com.ishell.app.library.LibraryViewModel.setPlayingTrack]'s `▶`/`•` marks). */
    val currentRecordingId: String? = null,
    val currentTitle: String? = null,
    val currentArtist: String? = null,
    val nextTitle: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** The queue, read from the worktree's *available* items (docs/design.md §6.3 — "up next"/"next" read from the worktree, not from Media3's own tag-decoding). */
    val queueSize: Int = 0,
    val currentIndex: Int = 0,
    val queueTitles: List<String> = emptyList(),
    /** Same order as [queueTitles]: the `item_id` each is played by. */
    val queueItemIds: List<String> = emptyList(),
    /** Same order as [queueTitles], from the library; `null` where it has no duration. */
    val queueDurationsMs: List<Long?> = emptyList(),
    /** Rounded to the nearest percent from [volumeIndex]/[volumeMaxIndex] (docs/design.md §6.2 4d-fix) — display only; the `Stepper`/cover-drag gesture step [volumeIndex] directly, one `STREAM_MUSIC` step at a time, not this. */
    val volumePercent: Int = 0,
    /** The real `STREAM_MUSIC` index (`AudioManager.getStreamVolume`), `0..`[volumeMaxIndex]. */
    val volumeIndex: Int = 0,
    /** `AudioManager.getStreamMaxVolume(STREAM_MUSIC)` — varies by device (often 15-30); never 0, so it's always safe as a divisor. */
    val volumeMaxIndex: Int = 1,
    /** `AudioManager.isVolumeFixed` (docs/design.md §6.2 4d-fix) — some devices/profiles can't adjust `STREAM_MUSIC` at all; the volume `Stepper`/cover-drag gesture disable themselves and say so instead of pretending to work. */
    val volumeFixed: Boolean = false,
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
    /** Counted plays of [currentRecordingId] (docs/design.md §6.2 `track 1 / 14 · plays 14`) — `null` until known. */
    val currentPlays: Int? = null,
)

/**
 * Connects to [PlaybackService] through a [MediaController] (never binds
 * the service directly) and exposes a small, Compose-friendly UI state. The
 * queue itself is owned by a [QueueController] (docs/design.md §6.3): this
 * class only adapts [MediaController] to [QueuePlayer] and delegates every
 * queue-affecting call, plus folds the worktree's titles into [PlayerUiState]
 * alongside the live Media3 playback state.
 */
@UnstableApi // PlaybackService itself is @UnstableApi (see its own KDoc); referencing its class here inherits that.
class PlayerViewModel(application: Application) : AndroidViewModel(application), PlayerActions {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var controller: MediaController? = null
    private var queueController: QueueController? = null

    private val _worktreeState = MutableStateFlow(IshellCore.Worktree(checkedOut = null, items = emptyList(), dirty = false))
    val worktreeState: StateFlow<IshellCore.Worktree> = _worktreeState.asStateFlow()

    private val _ghostRemovals = MutableStateFlow<List<GhostItem>>(emptyList())
    val ghostRemovals: StateFlow<List<GhostItem>> = _ghostRemovals.asStateFlow()

    private val _readOnlyCommitLabel = MutableStateFlow<String?>(null)
    val readOnlyCommitLabel: StateFlow<String?> = _readOnlyCommitLabel.asStateFlow()

    private val _detachedEdited = MutableStateFlow(false)
    val detachedEdited: StateFlow<Boolean> = _detachedEdited.asStateFlow()

    private val _autosaveAtMs = MutableStateFlow<Long?>(null)
    val autosaveAtMs: StateFlow<Long?> = _autosaveAtMs.asStateFlow()

    private val _playbackEcho = MutableSharedFlow<Echo>(extraBufferCapacity = 8)
    val playbackEcho: SharedFlow<Echo> = _playbackEcho

    private val audioManager: AudioManager by lazy {
        getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    // Device volume is the real STREAM_MUSIC level, read/written straight through
    // AudioManager (docs/design.md §6.2 4d-fix), not Media3's own device-volume
    // control (see PlaybackService's own comment on why) -- this receiver is what
    // picks up a change from the hardware volume keys or another app, same as
    // onDeviceVolumeChanged used to for Media3's path. Both the action and the extra
    // key are long-standing, stable AOSP broadcast constants, just not part of the
    // public AudioManager SDK surface (no public field to reference), hence the
    // literal strings instead of AudioManager.VOLUME_CHANGED_ACTION/EXTRA_VOLUME_STREAM_TYPE.
    private val volumeChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) == AudioManager.STREAM_MUSIC) {
                refreshVolumeState()
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
        }

        override fun onPlayerError(error: PlaybackException) {
            val name = _uiState.value.currentTitle ?: return
            getApplication<IshellApplication>().messageLog.report(UnreadableFile(name, UnreadableFile.Source.Playback))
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
            val currentMediaId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
            val worktree = _worktreeState.value
            val currentWorktreeItem = worktree.items.firstOrNull { it.itemId == currentMediaId }
            val metadata = player.mediaMetadata
            val recordingId = currentWorktreeItem?.recordingId
            _uiState.value = _uiState.value.copy(
                currentMediaId = currentMediaId,
                currentRecordingId = recordingId,
                // Never show the previous track's count while the new one loads.
                currentPlays = _uiState.value.currentPlays.takeIf { recordingId == _uiState.value.currentRecordingId },
                currentTitle = resolveCurrentTitle(metadata.title?.toString(), currentWorktreeItem?.title),
                currentArtist = metadata.artist?.toString(),
                currentAlbum = metadata.albumTitle?.toString(),
                year = metadata.recordingYear ?: metadata.releaseYear,
                trackNumber = metadata.trackNumber,
                totalTrackCount = metadata.totalTrackCount,
                coverArt = metadata.artworkData,
            )
            refreshQueueFields(player)
        }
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

    /** Recomputes the worktree-sourced queue fields of [PlayerUiState] (docs/design.md §6.3: "up next"/"next" read from the worktree). */
    private fun refreshQueueFields(player: Player) {
        val available = _worktreeState.value.items.filter { it.available }
        val availableTitles = available.map { it.title }
        _uiState.value = _uiState.value.copy(
            durationMs = player.duration.coerceAtLeast(0L),
            queueSize = availableTitles.size,
            currentIndex = player.currentMediaItemIndex,
            queueTitles = availableTitles,
            queueItemIds = available.map { it.itemId },
            queueDurationsMs = available.map { it.durationMs },
            nextTitle = nextTitleFor(player, availableTitles),
        )
    }

    init {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val mediaController = MediaController.Builder(context, sessionToken).buildAsync().await()
            controller = mediaController
            mediaController.addListener(listener)
            refreshVolumeState()
            ContextCompat.registerReceiver(
                context,
                volumeChangeReceiver,
                IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            // Some devices/profiles can't adjust STREAM_MUSIC at all (docs/design.md §6.2
            // 4d-fix item 2) -- the volume Stepper/cover-drag gesture disable themselves
            // (PlayerUiState.volumeFixed), and this is the one-time heads-up explaining why.
            if (audioManager.isVolumeFixed) {
                _playbackEcho.emit(Echo(": vol", "volume controlado pelo sistema", isWarn = true))
            }

            val app = context as IshellApplication
            val playlistSettings = PlaylistSettings { app.configStore.current }
            val controllerAdapter = MediaControllerQueuePlayer { controller }
            val queue = QueueController(
                store = app.playlistStore(),
                resolveTrack = { id -> app.library().track(id) },
                queuePlayer = controllerAdapter,
                logWarn = { message -> android.util.Log.w("PlayerViewModel", message) },
                autosaveEnabled = playlistSettings::autosaveEnabled,
                autosaveDelayMs = playlistSettings::autosaveDelayMs,
                // Shares this ViewModel's own scope so the debounce timer dies with it, rather
                // than owning an independent one QueueController would need to cancel itself.
                scope = viewModelScope,
                jobs = app.jobs,
                detachedEdits = PrefsDetachedEdits(app),
            )
            queueController = queue
            launch {
                queue.worktreeState.collect { worktree ->
                    _worktreeState.value = worktree
                    app.checkedOutPlaylistId = worktree.checkedOut?.id
                    refreshQueueFields(mediaController)
                }
            }
            launch { app.playHistory.echoes.collect { echo -> _playbackEcho.emit(echo) } }
            // `plays N` for the current track: re-read when the track changes and whenever a play
            // is recorded or the history cleared, so it updates without reopening the screen.
            launch {
                combine(_uiState.map { it.currentRecordingId }.distinctUntilChanged(), app.playHistory.changes) { id, _ -> id }
                    .collectLatest { recordingId ->
                        val plays = recordingId?.let { app.playHistory.recordingStats(it)?.playCount }
                        if (_uiState.value.currentRecordingId == recordingId) _uiState.value = _uiState.value.copy(currentPlays = plays)
                    }
            }
            launch { queue.playbackEcho.collect { echo -> _playbackEcho.emit(echo) } }
            launch { queue.ghostRemovals.collect { ghosts -> _ghostRemovals.value = ghosts } }
            launch { queue.readOnlyCommitLabel.collect { label -> _readOnlyCommitLabel.value = label } }
            launch { queue.detachedEdited.collect { edited -> _detachedEdited.value = edited } }
            launch { queue.autosaveAtMs.collect { at -> _autosaveAtMs.value = at } }
            launch { app.configStore.config.map { it.autosave }.distinctUntilChanged().drop(1).collect { queue.onAutosaveToggled() } }
            // Restores the Media3 queue from the worktree at startup -- position/index
            // intentionally restart from zero (not preserved across process death), a
            // one-time startup simplification documented on QueueController.restore.
            queue.restore()

            // Autosave trigger (docs/design.md §6.3 item 5): the whole process going to the
            // background. ProcessLifecycleOwner, not this Activity's own lifecycle -- it only
            // fires onStop for a real backgrounding, not for an Activity recreated by a
            // configuration change (e.g. rotation, which this app doesn't override).
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    viewModelScope.launch { queueController?.autosaveNow() }
                }
            })

            while (isActive) {
                _uiState.value = _uiState.value.copy(
                    positionMs = mediaController.clampedPositionMs(),
                )
                delay(200)
            }
        }
    }

    /**
     * Plays [tracks] starting at [startIndex], replacing the queue (docs/design.md
     * §6.4: tapping a track in library mode plays its album from there) through
     * [QueueController] — see its KDoc for the dirty/detach rules.
     */
    fun playFromLibrary(tracks: List<IshellCore.TrackRow>, startIndex: Int, force: Boolean = false) {
        viewModelScope.launch { queueController?.playFromLibrary(tracks, startIndex, force) }
    }

    /** Adds one library track to the end of the queue without disturbing playback (docs/design.md §6.4 "hold: queue"). */
    fun queueAddFromLibrary(track: IshellCore.TrackRow) {
        viewModelScope.launch { queueController?.queueAdd(track) }
    }

    /** Tracks came, went or were put back: see [QueueController.libraryChanged]. Before the queue is restored there's nothing to do. */
    fun libraryChanged() {
        viewModelScope.launch { queueController?.libraryChanged() }
    }

    /** `:rm` on the selected queue item (mode 3). */
    fun removeQueueItem(itemId: String) {
        viewModelScope.launch { queueController?.removeItem(itemId) }
    }

    /** Drag-to-reorder in the queue pane (mode 3). */
    fun moveQueueItem(itemId: String, afterItemId: String?) {
        viewModelScope.launch { queueController?.moveItem(itemId, afterItemId) }
    }

    /** The action row's `▶ tocar` (docs/design.md §5.1) — jumps playback to the selected queue item. */
    fun playSelectedQueueItem(itemId: String) {
        viewModelScope.launch { queueController?.playSelected(itemId) }
    }

    /** A played track of the home's `queue` (docs/design.md §6.1). */
    fun playAgain(recordingId: String) {
        viewModelScope.launch { queueController?.playAgain(recordingId) }
    }

    /** The action row's `↑`/`↓ mover` (docs/design.md §5.1). */
    fun moveSelectedQueueItem(itemId: String, direction: MoveDirection) {
        viewModelScope.launch { queueController?.moveSelected(itemId, direction) }
    }

    /** `+ adicionar a…` resolved to `queue` (docs/design.md §5.1) — same op as [queueAddFromLibrary], addressed by recording id instead of a full [IshellCore.TrackRow]. */
    fun queueAddRecording(recordingId: String) {
        viewModelScope.launch { queueController?.queueAddRecording(recordingId) }
    }

    /** `+ adicionar a…` resolved to a playlist that isn't checked out (docs/design.md §5.1). */
    fun appendToPlaylist(playlistId: String, playlistName: String, recordingId: String) {
        viewModelScope.launch { queueController?.appendToPlaylist(playlistId, playlistName, recordingId) }
    }

    /**
     * The playlist `⋯` menu's `duplicar` (docs/design.md §6.3) and the `:dup`
     * raw command's handler. Returns whether it succeeded, so the duplicate
     * prompt (docs/design.md §6.3 review) can react to the real
     * [IshellCore.PlaylistError.DuplicateName] instead of polling the
     * playlist list for a name that showed up.
     */
    suspend fun duplicatePlaylist(sourceId: String, sourceName: String, newName: String): Boolean =
        queueController?.duplicatePlaylist(sourceId, sourceName, newName) ?: false

    /** "criar vazia" in the new-playlist picker (docs/design.md §5.1). Same success-reporting contract as [duplicatePlaylist]. */
    suspend fun createEmptyPlaylist(name: String): Boolean = queueController?.createEmptyPlaylist(name) ?: false

    /** `:w [mensagem]`. */
    fun commitPlaylist(message: String?) {
        viewModelScope.launch { queueController?.commit(message) }
    }

    /** `:branch <nome>` and the new-playlist picker's "a partir da fila" path. Same success-reporting contract as [duplicatePlaylist]. */
    suspend fun createBranch(name: String): Boolean = queueController?.createBranch(name) ?: false

    /** `:co[!] <nome>` — [id]/[name] already resolved by the caller (mode 3's `PlaylistViewModel`). */
    fun checkoutPlaylist(id: String, name: String, force: Boolean) {
        viewModelScope.launch { queueController?.checkoutPlaylist(id, name, force) }
    }

    /** `:co <hash>` — [commitId]/[label] already resolved by the caller. */
    fun checkoutCommitRef(commitId: String, label: String) {
        viewModelScope.launch { queueController?.checkoutCommitRef(commitId, label) }
    }

    /** `:rename <novo>` on the checked-out playlist, and the rename prompt's submit. Same success-reporting contract as [duplicatePlaylist]. */
    suspend fun renamePlaylist(id: String, newName: String): Boolean = queueController?.renamePlaylist(id, newName) ?: false

    /** `:delete! <nome>`. */
    fun deletePlaylist(id: String, name: String) {
        viewModelScope.launch { queueController?.deletePlaylist(id, name) }
    }

    /** Autosave trigger (docs/design.md §6.3 item 5): leaving mode 3 — wired from `IshellApp`'s own mode-switch observation, since [QueueController] doesn't know about modes. */
    fun autosaveOnLeaveMode3() {
        viewModelScope.launch { queueController?.autosaveNow() }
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

    /**
     * [percent] is rounded to the nearest real `STREAM_MUSIC` step and applied via
     * `AudioManager` directly (docs/design.md §6.2 4d-fix), not Media3's device-volume
     * control -- see [audioManager] use here and `PlaybackService`'s own comment on
     * why. Flags `0`: never shows Android's own volume UI on top of ours. A no-op
     * when [AudioManager.isVolumeFixed] (some devices/profiles can't adjust
     * `STREAM_MUSIC` at all) -- the caller (the volume `Stepper`/cover-drag gesture)
     * reads [PlayerUiState.volumeFixed] and disables itself instead of letting a tap
     * silently do nothing.
     */
    override fun setVolumePercent(percent: Int): Int {
        if (audioManager.isVolumeFixed) return _uiState.value.volumePercent
        val maxIndex = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetIndex = volumePercentToIndex(percent, maxIndex)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
        return refreshVolumeState()
    }

    /**
     * Re-reads the real `STREAM_MUSIC` index/max/fixed-ness into [PlayerUiState] --
     * after this ViewModel's own [setVolumePercent], and on every
     * [AudioManager.VOLUME_CHANGED_ACTION] broadcast ([volumeChangeReceiver]), which
     * covers the hardware volume keys and any other app changing the same stream.
     * Returns the resulting percent, for [setVolumePercent]'s own return value.
     */
    private fun refreshVolumeState(): Int {
        val maxIndex = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val index = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxIndex)
        val percent = volumeIndexToPercent(index, maxIndex)
        _uiState.value = _uiState.value.copy(
            volumeIndex = index,
            volumeMaxIndex = maxIndex,
            volumePercent = percent,
            volumeFixed = audioManager.isVolumeFixed,
        )
        return percent
    }

    /** Android's own volume panel, on the media stream (the tab bar's volume). Changes nothing by itself. */
    fun showVolumePanel() {
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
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
        try {
            getApplication<Application>().unregisterReceiver(volumeChangeReceiver)
        } catch (_: IllegalArgumentException) {
            // Never registered -- onCleared() can race init()'s own coroutine (e.g. the
            // ViewModel is cleared before MediaController.buildAsync() even resolves).
        }
    }

    /**
     * `currentPosition` can transiently read a few ms past `duration` near
     * the end of a track (review item #2) — clamping here means every
     * display site (progress bar, TalkBack) gets a sane value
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

/** Adapts [MediaController] to [QueuePlayer] (docs/design.md §6.3) — [controller] is a lambda since the real controller connects asynchronously after this adapter is built. */
@UnstableApi
private class MediaControllerQueuePlayer(private val controller: () -> MediaController?) : QueuePlayer {
    override fun mediaIds(): List<String> {
        val c = controller() ?: return emptyList()
        return (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
    }

    override fun currentMediaId(): String? = controller()?.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }

    override fun currentPositionMs(): Long = controller()?.currentPosition ?: 0L

    override fun setMediaItems(items: List<QueueMediaItem>, startIndex: Int, startPositionMs: Long) {
        val c = controller() ?: return
        if (items.isEmpty()) {
            c.clearMediaItems()
            return
        }
        c.setMediaItems(items.map { it.toMediaItem() }, startIndex.coerceIn(0, items.lastIndex), startPositionMs)
    }

    override fun addMediaItem(index: Int, item: QueueMediaItem) {
        controller()?.addMediaItem(index, item.toMediaItem())
    }

    override fun removeMediaItem(index: Int) {
        controller()?.removeMediaItem(index)
    }

    override fun moveMediaItem(from: Int, to: Int) {
        controller()?.moveMediaItem(from, to)
    }

    override fun seekToIndex(index: Int) {
        controller()?.seekTo(index, 0L)
    }

    override fun prepare() {
        controller()?.prepare()
    }

    override fun play() {
        controller()?.play()
    }
}

/** [PlayItemExtras] carry what the playback service's play tracker needs (docs/design.md §6.8). */
private fun QueueMediaItem.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(itemId)
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setTrackNumber(trackNo)
            .setDiscNumber(discNo)
            .setRecordingYear(year)
            .setExtras(
                Bundle().apply {
                    recordingId?.let { putString(PlayItemExtras.RECORDING_ID, it) }
                    durationMs?.let { putLong(PlayItemExtras.DURATION_MS, it) }
                    pickId?.let { putLong(PlayItemExtras.PICK_ID, it) }
                },
            )
            .build(),
    )
    .build()
