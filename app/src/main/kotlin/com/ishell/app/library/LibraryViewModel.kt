// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.ishell.app.IshellApplication
import com.ishell.app.command.Echo
import com.ishell.app.command.RemoveRootResult
import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobRegistry
import com.ishell.app.messages.MessageLog
import com.ishell.app.messages.UnreadableFile
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Mode `4` — `library` (docs/design.md §6.4): owns scanning (MediaStore +
 * SAF-tree sources, ADR 0006 level 1) and the artists -> albums -> tracks
 * browse cursor. Playback itself is someone else's job — [onPlayAlbumFrom]/
 * [onQueueAdd] are supplied by whoever wires this into [PlayerViewModel][com.ishell.app.PlayerViewModel],
 * so this class stays testable without a real `MediaController`.
 */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val signatures = ScanSignatures(application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    private val _uiState = MutableStateFlow(LibraryUiState(permissionGranted = hasAudioPermission()))
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _scanEcho = MutableSharedFlow<Echo>(extraBufferCapacity = 8)
    val scanEcho: SharedFlow<Echo> = _scanEcho

    private var scanJob: Job? = null

    /** The running scan's row in mode 7's job list. */
    private var scanRow: JobRegistry.Handle? = null

    /** The running scan was asked for, so it tells its progress in the echo too, not only in the modeline. */
    private var scanWasAsked = false

    private val _libraryChanges = MutableStateFlow(0)

    /** Bumped when tracks came, went or were put back in playlists, for what shows or plays them to read them again. */
    val libraryChanges: StateFlow<Int> = _libraryChanges.asStateFlow()

    /** Runs only while no scan does: each scan stops it, and starts it again when it ends. */
    private val details = FileDetailsJob(
        library = ::library,
        read = { file -> readFileDetails(application.contentResolver, file) },
        jobs = jobs,
        scope = viewModelScope,
        onRelinked = { _libraryChanges.update { it + 1 } },
    )

    /** `:relink`. */
    val relink = RelinkController(
        library = ::library,
        places = { ids -> library().placesOf(ids) },
        onRelinked = { _libraryChanges.update { it + 1 } },
    )

    private val autoScan = AutoScan(viewModelScope) { scanChanges() }

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = autoScan.mediaChanged()
    }

    /** In the background nothing is watched: coming back looks at everything again. */
    private val whileOpen = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            getApplication<Application>().contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
            _uiState.value = _uiState.value.copy(permissionGranted = hasAudioPermission())
            autoScan.appOpened()
        }

        override fun onStop(owner: LifecycleOwner) = getApplication<Application>().contentResolver.unregisterContentObserver(mediaObserver)
    }

    init {
        viewModelScope.launch {
            loadArtists()
            loadSources()
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(whileOpen)
        // The preview's `plays N · last 2d`: re-read when the previewed track changes and whenever
        // a play is recorded or the history cleared, so it updates without reopening the screen.
        viewModelScope.launch {
            val playHistory = (getApplication<Application>() as IshellApplication).playHistory
            combine(_uiState.map { it.previewTrack?.id }.distinctUntilChanged(), playHistory.changes) { id, _ -> id }
                .collectLatest { recordingId ->
                    val plays = recordingId?.let { id ->
                        playHistory.recordingStats(id)?.let { PreviewPlays(id, it.playCount, it.lastPlayedAtUnixMs) }
                    }
                    _uiState.value = _uiState.value.copy(previewPlays = plays)
                }
        }
    }

    override fun onCleared() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(whileOpen)
        getApplication<Application>().contentResolver.unregisterContentObserver(mediaObserver)
    }

    fun hasAudioPermission(): Boolean {
        val context = getApplication<Application>()
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    /** Call after a permission request returns: Compose has no other way to learn this changed. */
    fun refreshPermission() {
        _uiState.value = _uiState.value.copy(permissionGranted = hasAudioPermission())
        autoScan.appOpened()
    }

    /** `:scan`: every source (MediaStore and the added folders), changed or not. */
    fun scan() {
        if (!hasAudioPermission()) return
        launchScan {
            messageLog.scanStarted()
            scanEach(scanner().pending(force = true))
        }
    }

    /** The same, but only what changed since the last scan; nothing shows if nothing did. */
    private suspend fun scanChanges() {
        if (!hasAudioPermission()) return
        scanJob?.join()
        val pending = try {
            withContext(Dispatchers.IO) { scanner().pending(force = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(scanState = ScanState.Failed(e.message ?: "scan failed"))
            return
        }
        // `:scan`, typed meanwhile, already takes care of them.
        if (scanJob?.isActive == true) return
        if (pending.isEmpty()) {
            details.start()
            return
        }
        launchScan(asked = false) { scanEach(pending) }
        scanJob?.join()
    }

    private suspend fun scanner() = LibraryScanner(getApplication(), library(), signatures, onUnreadable = ::reportUnreadable)

    private suspend fun scanEach(pending: List<PendingScan>) = pending.fold(IshellCore.ScanSummary(0, 0, 0)) { total, source ->
        scanRow?.progress(0, 0) // Each source counts from zero; the previous one's 100% isn't this one's.
        val summary = source.scan(::reportProgress)
        IshellCore.ScanSummary(
            added = total.added + summary.added,
            updated = total.updated + summary.updated,
            removed = total.removed + summary.removed,
            relinked = total.relinked + summary.relinked,
            doubtful = summary.doubtful, // Of the whole library, so the last one counts.
        )
    }

    /** `:library ls`. */
    fun rootRows(): List<Pair<String, String>> = rootRows(_uiState.value.addedRoots.map { pathOf(it) })

    private fun pathOf(root: IshellCore.SourceRow): String =
        rootPath(runCatching { DocumentsContract.getTreeDocumentId(root.root.toUri()) }.getOrDefault(root.root))

    fun openRelink() {
        viewModelScope.launch { relink.open() }
    }

    fun chooseMissing(identityId: String) {
        viewModelScope.launch { relink.choose(identityId) }
    }

    fun relinkTo(recordingId: String) {
        viewModelScope.launch { relink.relink(recordingId) }
    }

    /** `:library rm <n>`: out of the index, and its permission given back. The files stay, and so do the playlists (§6.3). */
    fun removeRoot(number: Int): RemoveRootResult {
        if (number == FIRST_ADDED_ROOT - 1) return RemoveRootResult.Default
        val root = _uiState.value.addedRoots.getOrNull(number - FIRST_ADDED_ROOT) ?: return RemoveRootResult.Unknown
        _uiState.value = _uiState.value.copy(sources = _uiState.value.sources - root)
        viewModelScope.launch {
            scanJob?.cancelAndJoin() // It may be writing to this very source.
            library().removeSource(root.id)
            signatures.forget(root.id)
            try {
                getApplication<Application>().contentResolver
                    .releasePersistableUriPermission(root.root.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Already revoked in the system's settings.
            }
            loadArtists()
            loadSources()
            refreshCurrentLevel()
            autoScan.appOpened() // What the cancelled scan had left to do.
        }
        return RemoveRootResult.Removed(pathOf(root))
    }

    /** `:library add` — the user just granted a new SAF tree via `ACTION_OPEN_DOCUMENT_TREE`. */
    fun addFolder(treeUri: Uri) {
        val context = getApplication<Application>()
        context.contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        launchScan { scanEach(listOfNotNull(scanner().newFolder(treeUri))) }
    }

    private fun reportUnreadable(name: String) = messageLog.report(UnreadableFile(name, UnreadableFile.Source.Scan))

    /** Called from the scan's IO thread; the state it touches belongs to Main. */
    private suspend fun reportProgress(scanned: Int, total: Int) = withContext(Dispatchers.Main.immediate) {
        _uiState.value = _uiState.value.copy(scanState = ScanState.Scanning(scanned, total))
        scanRow?.progress(scanned, total)
        if (scanWasAsked) _scanEcho.emit(Echo(commandText = ": scan $scanned/$total", announcement = "escaneando, $scanned de $total", isWarn = true))
    }

    /**
     * Cancels/awaits any previous scan before starting [block] (fixes the
     * same "old background job overwrites fresher state" class of bug
     * `PlayerViewModel.setPlaylist`'s eager-tag loader hit — see its own
     * KDoc): a new scan request always wins over one already running.
     *
     * The scan is the one job `:kill` can stop (docs/design.md §6.7): the
     * library keeps what was already there plus the batches written so far,
     * and the next scan starts from the beginning.
     */
    internal fun launchScan(asked: Boolean = true, block: suspend () -> IshellCore.ScanSummary) {
        val previous = scanJob
        scanJob = viewModelScope.launch {
            previous?.cancelAndJoin()
            details.stop()
            _uiState.value = _uiState.value.copy(scanState = ScanState.Scanning(scanned = 0, total = 0))
            val self = coroutineContext[Job]
            val row = jobs.start(JobKind.LibraryScan, onKill = { self?.cancel() })
            scanRow = row
            scanWasAsked = asked
            var completed = false
            try {
                // Reading each file's tags blocks: on Main it froze the screen for seconds at a
                // time, long presses (mode 7's `hold: :kill`) included.
                val summary = withContext(Dispatchers.IO) { block() }
                completed = true
                _uiState.value = _uiState.value.copy(scanState = ScanState.Done(summary))
                if (asked || summary != IshellCore.ScanSummary(0, 0, 0)) _scanEcho.emit(scanDoneEcho(summary))
                loadArtists()
                loadSources()
                refreshCurrentLevel()
                if (summary.run { added + updated + removed + relinked } > 0) _libraryChanges.update { it + 1 }
            } catch (e: CancellationException) {
                // Killed, not replaced by a newer scan (which sets its own state): nothing is scanning now.
                _uiState.value = _uiState.value.copy(scanState = ScanState.Idle)
                // What it had already indexed shows up.
                viewModelScope.launch {
                    loadArtists()
                    loadSources()
                }
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(scanState = ScanState.Failed(e.message ?: "scan failed"))
            } finally {
                row.finish(stopped = !completed)
                details.start()
            }
        }
    }

    private val messageLog: MessageLog get() = (getApplication<Application>() as IshellApplication).messageLog

    private val jobs: JobRegistry get() = (getApplication<Application>() as IshellApplication).jobs

    private suspend fun library(): IshellCore.Library = (getApplication<Application>() as IshellApplication).library()

    private suspend fun loadArtists() {
        val artists = runCatching { library().artists() }.getOrDefault(emptyList())
        _uiState.value = _uiState.value.copy(artists = artists)
    }

    private suspend fun loadSources() {
        val sources = runCatching { library().sources() }.getOrDefault(emptyList())
        _uiState.value = _uiState.value.copy(sources = sources)
    }

    // --- Browse cursor -------------------------------------------------

    fun openArtist(index: Int) {
        val artist = _uiState.value.artists.getOrNull(index) ?: return
        viewModelScope.launch {
            val albums = runCatching { library().albums(artist.name) }.getOrDefault(emptyList())
            _uiState.value = _uiState.value.copy(
                level = LibraryLevel.Albums(artist.name),
                albums = albums,
                selectedIndex = 0,
            )
        }
    }

    fun openAlbum(index: Int) {
        val level = _uiState.value.level as? LibraryLevel.Albums ?: return
        val album = _uiState.value.albums.getOrNull(index) ?: return
        viewModelScope.launch {
            val tracks = runCatching { library().tracks(level.artist, album.title) }.getOrDefault(emptyList())
            _uiState.value = _uiState.value.copy(
                level = LibraryLevel.Tracks(level.artist, album.title),
                tracks = tracks,
                selectedIndex = 0,
            )
        }
    }

    // --- Opening a place by name (mode 8's `top` rows, docs/design.md §6.8) ---

    /** Opens [name]'s albums; `false` (nothing changes) if the library has no such artist anymore. */
    suspend fun revealArtist(name: String): Boolean {
        val albums = runCatching { library().albums(name) }.getOrDefault(emptyList())
        if (albums.isEmpty()) return false
        loadArtists()
        _uiState.value = _uiState.value.copy(level = LibraryLevel.Albums(name), albums = albums, selectedIndex = 0)
        return true
    }

    /** Opens [album]'s tracks; `false` if the library has no such album by [artist] anymore. */
    suspend fun revealAlbum(artist: String, album: String): Boolean {
        val albums = runCatching { library().albums(artist) }.getOrDefault(emptyList())
        if (albums.none { it.title == album }) return false
        val tracks = runCatching { library().tracks(artist, album) }.getOrDefault(emptyList())
        if (tracks.isEmpty()) return false
        loadArtists()
        _uiState.value = _uiState.value.copy(level = LibraryLevel.Tracks(artist, album), albums = albums, tracks = tracks, selectedIndex = 0)
        return true
    }

    /** Opens the album of [recordingId] with that track focused (it becomes the preview); `false` if it's gone. */
    suspend fun revealTrack(recordingId: String): Boolean {
        val track = runCatching { library().track(recordingId) }.getOrNull() ?: return false
        val artist = effectiveArtist(track)
        val tracks = runCatching { library().tracks(artist, track.album) }.getOrDefault(emptyList())
        val index = tracks.indexOfFirst { it.id == recordingId }
        if (index < 0) return false
        val albums = runCatching { library().albums(artist) }.getOrDefault(emptyList())
        loadArtists()
        _uiState.value = _uiState.value.copy(level = LibraryLevel.Tracks(artist, track.album), albums = albums, tracks = tracks, selectedIndex = index)
        return true
    }

    /** Tapping a track: handled by the caller (plays the album from here) — this only moves the highlight. */
    fun selectTrack(index: Int) {
        if (_uiState.value.level !is LibraryLevel.Tracks) return
        _uiState.value = _uiState.value.copy(selectedIndex = index)
    }

    /**
     * Up one level (docs/design.md §6.4); nothing at the root. The upper column is already loaded, so this
     * takes effect at once: two quick steps back go up two levels.
     */
    fun up() {
        val state = _uiState.value
        _uiState.value = when (val level = state.level) {
            LibraryLevel.Artists -> return
            is LibraryLevel.Albums ->
                state.copy(level = LibraryLevel.Artists, selectedIndex = state.artists.indexOfFirst { it.name == level.artist }.coerceAtLeast(0))
            is LibraryLevel.Tracks ->
                state.copy(level = LibraryLevel.Albums(level.artist), selectedIndex = state.albums.indexOfFirst { it.title == level.album }.coerceAtLeast(0))
        }
        refreshCurrentLevel()
    }

    /**
     * Called whenever the player's current track changes (any source, not
     * just this library), so the browse columns can mark it: `▶` on the
     * exact track, a discrete `•` on its artist/album rows (docs/design.md
     * §6.4) — those can be in a different artist/album than what's currently
     * being browsed, hence resolving the full row via [IshellCore.Library.track]
     * rather than assuming it's already loaded in [LibraryUiState.tracks].
     */
    fun setPlayingTrack(mediaId: String?) {
        if (mediaId == _uiState.value.playingTrackId) return
        if (mediaId == null) {
            _uiState.value = _uiState.value.copy(playingTrackId = null, playingArtist = null, playingAlbum = null)
            return
        }
        viewModelScope.launch {
            val track = runCatching { library().track(mediaId) }.getOrNull() ?: return@launch
            _uiState.value = _uiState.value.copy(
                playingTrackId = mediaId,
                playingArtist = effectiveArtist(track),
                playingAlbum = track.album,
            )
        }
    }

    private fun refreshCurrentLevel() {
        when (val level = _uiState.value.level) {
            LibraryLevel.Artists -> Unit
            is LibraryLevel.Albums -> viewModelScope.launch {
                val albums = runCatching { library().albums(level.artist) }.getOrDefault(emptyList())
                if (_uiState.value.level == level) _uiState.value = _uiState.value.copy(albums = albums)
            }
            is LibraryLevel.Tracks -> viewModelScope.launch {
                val tracks = runCatching { library().tracks(level.artist, level.album) }.getOrDefault(emptyList())
                val state = _uiState.value
                if (state.level != level) return@launch
                // A file that came or went moves the rows: the selection stays on its track.
                val selected = state.previewTrack?.id
                val index = tracks.indexOfFirst { it.id == selected }.takeIf { it >= 0 } ?: state.selectedIndex.coerceIn(0, maxOf(0, tracks.lastIndex))
                _uiState.value = state.copy(tracks = tracks, selectedIndex = index)
            }
        }
    }

    companion object {
        /** Where [ScanSignatures] are kept. */
        const val PREFS_NAME = "ishell_library"
    }
}
