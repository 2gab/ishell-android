// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import com.ishell.app.backup.Backup
import com.ishell.app.config.ConfigStore
import com.ishell.app.history.PlayHistoryRecorder
import com.ishell.app.jobs.JobRegistry
import com.ishell.app.library.LibraryViewModel
import com.ishell.app.lock.TouchLock
import com.ishell.app.messages.MessageLog
import com.ishell.app.messages.UnreadableFile
import com.ishell.app.queue.PlaylistSettings
import com.ishell.app.queue.PrefsDetachedEdits
import com.ishell.app.wallpaper.UserWallpaper
import com.ishell.app.wallpaper.decodeWallpaper
import com.ishell.coreffi.IshellCore
import com.ishell.player.PlayContextProvider
import com.ishell.player.VisualizerDisplay
import com.ishell.player.VizStyle
import com.ishell.player.history.PlayCheckpointFile
import com.ishell.player.history.PlayHistorySink
import java.io.File
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Opens the single on-device [IshellCore.Library] instance for the whole app
 * (docs/adr/0006 level 1, the library mode spec) — its SQLite database lives
 * in [Application.getFilesDir], never external storage. Started eagerly at
 * process startup but off the main thread: [IshellCore.openLibrary] only
 * applies schema migrations here (cheap), not a scan, but there is no reason
 * to block [onCreate] on disk I/O when every real caller already goes
 * through the suspending [library] accessor.
 */
class IshellApplication : Application(), PlayHistorySink.Provider, PlayContextProvider {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Mode 7's job list (docs/design.md §6.7): app-wide, since jobs also run in the service and outlive screens. */
    val jobs = JobRegistry()

    /** The files that couldn't be read, for `:messages` (docs/design.md §3.1). */
    val messageLog = MessageLog()

    /** `:lock` (docs/design.md §3.2). */
    val touchLock = TouchLock()

    private val libraryDeferred: Deferred<IshellCore.Library> by lazy {
        applicationScope.async(Dispatchers.IO) {
            IshellCore.openLibrary(File(filesDir, Backup.DATABASE).absolutePath)
        }
    }

    /** Shares the library's own connection (docs/design.md §6.3) — see `core-ffi::playlist`'s module doc. */
    private val playlistStoreDeferred: Deferred<IshellCore.PlaylistStore> by lazy {
        applicationScope.async(Dispatchers.IO) { library().openPlaylistStore() }
    }

    /**
     * `config.toml` (mode `C`, docs/design.md §6.9) in [getFilesDir] — app-wide
     * rather than in a ViewModel, since autosave (PlayerViewModel) and the
     * theme (IshellApp) both read it and it must outlive any one screen.
     */
    val configStore: ConfigStore by lazy {
        ConfigStore.open(
            file = File(filesDir, ConfigStore.FILE_NAME),
            scope = applicationScope,
            firstRun = { defaults -> PlaylistSettings.migrateLegacy(this, defaults) },
        )
    }

    /** The picture of `wallpaper = image` (docs/design.md §2), kept at about the size of the screen. */
    val userWallpaper: UserWallpaper<ImageBitmap> by lazy { userWallpaper(UserWallpaper.FILE_NAME) }

    /** The same for `player_wallpaper = image`. */
    val playerWallpaper: UserWallpaper<ImageBitmap> by lazy {
        userWallpaper(UserWallpaper.PLAYER_FILE_NAME, inheritFrom = File(filesDir, UserWallpaper.FILE_NAME))
    }

    private fun userWallpaper(name: String, inheritFrom: File? = null): UserWallpaper<ImageBitmap> {
        val longestSidePx = resources.displayMetrics.run { maxOf(widthPixels, heightPixels) }
        return UserWallpaper(
            file = File(filesDir, name),
            decode = { file -> decodeWallpaper(file, maxSidePx = longestSidePx) },
            report = { unreadable -> messageLog.report(UnreadableFile(unreadable, UnreadableFile.Source.Wallpaper)) },
            inheritFrom = inheritFrom,
        )
    }

    private val listeningHistoryDeferred: Deferred<IshellCore.ListeningHistory> by lazy {
        applicationScope.async(Dispatchers.IO) { library().openListeningHistory() }
    }

    /**
     * Listening history (docs/design.md §6.8): the playback service's play
     * tracker writes through this, the library preview and the player read
     * play counts from it. App-wide since the service records with no screen open.
     */
    val playHistory: PlayHistoryRecorder by lazy {
        PlayHistoryRecorder(
            history = { listeningHistoryDeferred.await() },
            checkpoints = PlayCheckpointFile(File(filesDir, PlayCheckpointFile.FILE_NAME)),
            enabled = { configStore.current.history },
            scope = applicationScope,
            logWarn = { message -> android.util.Log.w("PlayHistory", message) },
            jobs = jobs,
        )
    }

    override val playHistorySink: PlayHistorySink get() = playHistory

    /** Kept current by `PlayerViewModel` from the worktree; read by the play tracker when a play starts. */
    @Volatile
    override var checkedOutPlaylistId: String? = null

    val backup: Backup by lazy { Backup(filesDir, cacheDir, BuildConfig.VERSION_NAME) }

    /** An `:import!` has just taken effect, for the echo to say so once. */
    var justImported = false

    /** Before anything is open: an `:import!` waits for this start to take the files' place (docs/design.md §6.9). */
    private fun applyImport() {
        justImported = backup.applyStaged()
        if (!justImported) return
        // What these remember is about the library and the queue that left.
        listOf(LibraryViewModel.PREFS_NAME, PrefsDetachedEdits.PREFS_NAME).forEach {
            getSharedPreferences(it, MODE_PRIVATE).edit(commit = true) { clear() }
        }
    }

    /** Opens the app again in a new process, which is what lets go of the database. */
    @OptIn(UnstableApi::class)
    fun restart() {
        startActivity(Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)))
        exitProcess(0)
    }

    override fun onCreate() {
        super.onCreate()
        applyImport()
        libraryDeferred
        lockWhenScreenTurnsOff()
        // A play left half-recorded by a killed app is recorded (as `stopped`) before anything new.
        playHistory.recoverPending()
        // `viz = off` (mode C) stops the visualizer's capture and FFT app-wide, whatever
        // is on screen -- see VisualizerGate. Set synchronously first so the playback
        // service never starts capturing before the collector below has run.
        VisualizerDisplay.setEnabled(configStore.current.viz != VizStyle.Off)
        applicationScope.launch {
            configStore.config.map { it.viz != VizStyle.Off }.distinctUntilChanged().collect(VisualizerDisplay::setEnabled)
        }
    }

    /** The system only tells running code about the screen, so the receiver lives as long as the process. */
    private fun lockWhenScreenTurnsOff() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = touchLock.onScreenOff(configStore.current.lockOnScreenOff)
        }
        ContextCompat.registerReceiver(this, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    suspend fun library(): IshellCore.Library = libraryDeferred.await()

    suspend fun playlistStore(): IshellCore.PlaylistStore = playlistStoreDeferred.await()

    /** Mode 8's read-only queries, on the same history the recorder writes to. */
    suspend fun listeningStats(): IshellCore.ListeningStatsApi = listeningHistoryDeferred.await()

    /** The same history, with each recording's last play (the home's `queue`). */
    suspend fun listeningHistory(): IshellCore.ListeningHistory = listeningHistoryDeferred.await()

    /** Mode 8's `playlists · git`. */
    suspend fun playlistStats(): IshellCore.PlaylistStatsApi = playlistStoreDeferred.await()
}
