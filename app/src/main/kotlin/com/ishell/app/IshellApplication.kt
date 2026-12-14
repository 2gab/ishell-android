// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.app.Application
import com.ishell.app.config.ConfigStore
import com.ishell.app.queue.PlaylistSettings
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.io.File

/**
 * Opens the single on-device [IshellCore.Library] instance for the whole app
 * (docs/adr/0006 level 1, the library mode spec) — its SQLite database lives
 * in [Application.getFilesDir], never external storage. Started eagerly at
 * process startup but off the main thread: [IshellCore.openLibrary] only
 * applies schema migrations here (cheap), not a scan, but there is no reason
 * to block [onCreate] on disk I/O when every real caller already goes
 * through the suspending [library] accessor.
 */
class IshellApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val libraryDeferred: Deferred<IshellCore.Library> by lazy {
        applicationScope.async(Dispatchers.IO) {
            IshellCore.openLibrary(File(filesDir, "library.sqlite3").absolutePath)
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

    override fun onCreate() {
        super.onCreate()
        libraryDeferred
    }

    suspend fun library(): IshellCore.Library = libraryDeferred.await()

    suspend fun playlistStore(): IshellCore.PlaylistStore = playlistStoreDeferred.await()
}
