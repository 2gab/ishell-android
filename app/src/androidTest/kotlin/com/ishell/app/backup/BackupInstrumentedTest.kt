// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.backup

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import com.ishell.coreffi.IshellCore
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** `:export` and `:import!` (docs/design.md §6.9) with the real core and, for the commands, with the system's picker answered by the test. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class BackupInstrumentedTest : ScreenTest() {

    private val root get() = File(app.cacheDir, "backup-test")

    private fun device(name: String) = File(root, name).apply { mkdirs() }

    private fun backup(files: File) = Backup(files, device("cache"), "test")

    private fun track(n: Int) = IshellCore.ScannedTrack(
        uri = "content://invented/$n", title = "Faixa $n", artist = "Vela Norte", album = "Costa Clara", durationMs = 180_000, size = 1, mtime = 1,
    )

    /** Everything an import has to bring back. */
    private data class Contents(
        val playlists: List<String>,
        val commits: List<List<String>>,
        val queue: List<String>,
        val plays: IshellCore.ListeningSummary,
        val tracks: List<IshellCore.TrackRow>,
    )

    private suspend fun contentsOf(library: IshellCore.Library): Contents {
        val store = library.openPlaylistStore()
        val playlists = store.playlists()
        return Contents(
            playlists.map { it.name },
            playlists.map { playlist -> store.log(playlist.id).map { "${it.id} ${it.message}" } },
            store.worktree().items.map { "${it.itemId} ${it.title} ${it.available}" },
            library.openListeningHistory().summary(IshellCore.TimeRange(0, Long.MAX_VALUE)),
            library.tracks("Vela Norte", "Costa Clara"),
        )
    }

    @Test
    fun playlistsHistoryAndConfigGoToAnotherDeviceAndBackInTime() = runBlocking {
        root.deleteRecursively()
        val (here, there) = device("here") to device("there")
        try {
            val library = IshellCore.openLibrary(File(here, Backup.DATABASE).path)
            val scan = library.beginScan(IshellCore.SourceDescriptor(IshellCore.SourceKind.MediaStore, "external"))
            library.upsertBatch(scan, List(5) { track(it) })
            library.finishScan(scan)
            val ids = library.tracks("Vela Norte", "Costa Clara").map { it.id }
            val store = library.openPlaylistStore()
            store.worktreeReplace(ids.take(3))
            store.createPlaylist("estrada", IshellCore.PlaylistSource.Worktree)
            store.worktreeInsert(null, ids.takeLast(1))
            store.commit("abre com a última")
            library.openListeningHistory().recordPlay(
                IshellCore.PlayRecord(ids[0], 1_000_000, 1_180_000, 180_000, 180_000, IshellCore.EndReason.Completed, null),
            )
            val exported = contentsOf(library)
            assertEquals(1, exported.plays.playCount)
            assertEquals(2, exported.commits.single().size)

            // The database is open, with its log, as in the app.
            val file = ByteArrayOutputStream().also { backup(here).export(it, "[look]\nfont = 15\n") }.toByteArray()
            assertEquals(IshellCore.schemaVersion(), schemaIn(file))

            // On another device, over what it has.
            IshellCore.openLibrary(File(there, Backup.DATABASE).path).use { it.sources() }
            backup(there).stage(file.inputStream())
            assertTrue(backup(there).applyStaged())
            assertEquals("[look]\nfont = 15\n", File(there, "config.toml").readText())
            assertEquals(exported, contentsOf(IshellCore.openLibrary(File(there, Backup.DATABASE).path)))
        } finally {
            root.deleteRecursively()
        }
    }

    /** `export-schema-4.zip` was saved by 1.0.0-rc2, from invented tracks. */
    @Test
    fun anExportFromRc2IsMigratedOnImport() = runBlocking {
        root.deleteRecursively()
        val there = device("there")
        try {
            val export = instrumentation.context.assets.open("export-schema-4.zip").use { it.readBytes() }
            assertEquals(4, schemaIn(export))
            backup(there).stage(export.inputStream())
            assertTrue(backup(there).applyStaged())
            assertEquals(IshellCore.schemaVersion(), Backup.schemaOf(File(there, Backup.DATABASE)))
            IshellCore.openLibrary(File(there, Backup.DATABASE).path).use { library ->
                val store = library.openPlaylistStore()
                assertEquals(listOf("estrada"), store.playlists().map { it.name })
                assertEquals(listOf("mais o Cais", "+3 -0"), store.log(store.playlists().single().id).map { it.message })
                val queue = store.worktree().items
                assertEquals(listOf("Farol Aceso", "Maré Baixa", "Rua Sete", "Cais", "Sal Grosso"), queue.map { it.title })
                assertEquals(8, library.artists().sumOf { it.trackCount })
                val summary = library.openListeningHistory().summary(IshellCore.TimeRange(0, Long.MAX_VALUE))
                assertEquals("of two plays, one counts", 1, summary.playCount)
                // The migration gave each track an identity: gone from the library, it's known to be missing.
                val source = library.sources().single()
                library.finishScan(library.beginScan(IshellCore.SourceDescriptor(source.kind, source.root)))
                assertEquals(queue.map { it.title }.toSet(), library.missingTracks().map { it.title }.toSet())
            }
        } finally {
            root.deleteRecursively()
        }
    }

    private fun schemaIn(export: ByteArray): Int {
        val zip = File(root, "export.zip").apply { writeBytes(export) }
        val database = File(root, "schema.sqlite3")
        ZipFile(zip).use { file -> file.getInputStream(file.getEntry(Backup.DATABASE)).use { input -> database.outputStream().use(input::copyTo) } }
        return Backup.schemaOf(database)
    }

    /** The picker is another app: here it answers [file] at once. */
    private fun withPicker(action: String, type: String, file: File, block: () -> Unit) {
        val answer = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        val monitor = instrumentation.addMonitor(IntentFilter(action).apply { addDataType(type) }, answer, true)
        try {
            block()
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    private fun echoSays(text: String) = find { text in (it.text ?: "") || text in (it.contentDescription ?: "") } != null

    @Test
    fun theCommandsUseThePickerAndABadFileChangesNothing() {
        val file = File(app.cacheDir, "backup-commands-test.zip")
        try {
            withPicker(Intent.ACTION_CREATE_DOCUMENT, "application/zip", file) {
                typeCommand("export")
                await("the export") { echoSays("config salvos") }
            }
            assertEquals(
                setOf(Backup.MANIFEST, Backup.DATABASE, "config.toml"),
                ZipFile(file).use { zip -> zip.entries().toList().map { it.name }.toSet() },
            )

            typeCommand("import")
            await("the confirmation") { echoSays("confirme com import forçado") }

            file.writeText("isto não é um export")
            withPicker(Intent.ACTION_OPEN_DOCUMENT, "*/*", file) {
                typeCommand("import!")
                await("the refusal") { echoSays("não é um arquivo do :export") }
            }
        } finally {
            file.delete()
        }
    }
}
