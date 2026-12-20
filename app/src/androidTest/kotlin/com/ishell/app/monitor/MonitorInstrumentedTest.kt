// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import android.Manifest
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ishell.app.IshellApplication
import com.ishell.app.MainActivity
import com.ishell.app.PlayerViewModel
import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobState
import com.ishell.app.library.LibraryScanner
import com.ishell.app.library.LibraryViewModel
import com.ishell.app.library.ScanSignatures
import com.ishell.app.library.ScanState
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.modes.ModeViewModel
import com.ishell.coreffi.IshellCore
import com.ishell.player.VizStyle
import com.ishell.player.monitor.MonitorMeterDisplay
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Mode 7 in the real app: the screen is read through the accessibility tree,
 * and the job row is held with an injected touch, as a finger would.
 *
 * `monitor-tagged.mp3` is two generated tones (left louder than right) with
 * invented tags, made with FFmpeg:
 * `sine=440` / `sine=330`, 12 s, `libmp3lame -b:a 64k`, plus `MusicBrainz
 * Track Id` and `Acoustid Id`.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MonitorInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as IshellApplication

    @Before
    fun noDialogsAndNoStartupScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_MEDIA_AUDIO).forEach {
                instrumentation.uiAutomation.grantRuntimePermission(app.packageName, it)
            }
        } else {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        app.getSharedPreferences("ishell_library", Context.MODE_PRIVATE)
            .edit(commit = true) { putLong("last_scan_completed_at_ms", System.currentTimeMillis()) }
    }

    private suspend fun <T : Any> await(what: String, timeoutMs: Long = 20_000, probe: suspend () -> T?): T {
        val found = withTimeoutOrNull(timeoutMs) {
            var value = probe()
            while (value == null) {
                delay(50)
                value = probe()
            }
            value
        }
        return found ?: throw AssertionError("timed out waiting for $what; jobs: ${app.jobs.jobs.value}; on screen: ${screen()}")
    }

    /** Every description on screen, for a failure's message. */
    private fun screen(): List<String> {
        fun collect(node: AccessibilityNodeInfo?): List<String> {
            if (node == null) return emptyList()
            return listOfNotNull(node.contentDescription?.toString()) + (0 until node.childCount).flatMap { collect(node.getChild(it)) }
        }
        return collect(instrumentation.uiAutomation.rootInActiveWindow)
    }

    private fun findNode(matches: (String) -> Boolean): AccessibilityNodeInfo? {
        fun search(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            node.refresh() // The client-side cache may still hold the text from before a change.
            if (node.contentDescription?.toString()?.let(matches) == true) return node
            for (i in 0 until node.childCount) search(node.getChild(i))?.let { return it }
            return null
        }
        return search(instrumentation.uiAutomation.rootInActiveWindow)
    }

    /** A finger resting on the middle of [node] for longer than a long press. */
    private suspend fun hold(node: AccessibilityNodeInfo) {
        val bounds = Rect().also(node::getBoundsInScreen)
        val downAt = SystemClock.uptimeMillis()
        fun touch(action: Int) {
            val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        delay(ViewConfiguration.getLongPressTimeout() * 2L)
        touch(MotionEvent.ACTION_UP)
    }

    private inline fun <reified T : androidx.lifecycle.ViewModel> ActivityScenario<MainActivity>.viewModel(): T {
        lateinit var model: T
        onActivity { model = ViewModelProvider(it)[T::class.java] }
        return model
    }

    @Test
    fun mode_7_shows_the_playing_file_and_measures_it_even_with_viz_off() = runBlocking {
        val file = File(app.cacheDir, "monitor-tagged.mp3")
        instrumentation.context.assets.open("monitor-tagged.mp3").use { input -> file.outputStream().use(input::copyTo) }
        val library = app.library()
        val source = IshellCore.SourceDescriptor(IshellCore.SourceKind.File, file.absolutePath)
        library.beginScan(source).let { scan ->
            library.upsertBatch(
                scan,
                listOf(IshellCore.ScannedTrack(uri = "file://${file.absolutePath}", title = "Maré de Teste", artist = "Vela Norte", album = "Maré Baixa", durationMs = 12_000)),
            )
            library.finishScan(scan)
        }
        val track = library.tracks("Vela Norte", "Maré Baixa").first { it.title == "Maré de Teste" }
        val vizBefore = app.configStore.current.viz
        app.configStore.update { it.copy(viz = VizStyle.Off) }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = scenario.viewModel<PlayerViewModel>()
            val modes = scenario.viewModel<ModeViewModel>()
            try {
                // Asked again until it plays: the player connects to its service asynchronously, and a
                // queue left by an earlier run may be restored meanwhile (hence also `force`).
                await("playback") {
                    scenario.onActivity { player.playFromLibrary(listOf(track), 0, force = true) }
                    withTimeoutOrNull(2_000) { player.uiState.first { it.isPlaying && it.currentTitle == track.title } }
                }
                await("the home's monitor pane") {
                    findNode { it.startsWith("monitor: cpu ") && "cpu —" !in it && "buf —" !in it && "today —" !in it }
                }
                assertTrue("the home pane captures no audio", !MonitorMeterDisplay.isCapturing)

                scenario.onActivity { modes.switchTo(ModeRegistry.MONITOR) }

                val expected = "faixa Maré de Teste: codec mp3 cbr, rate 64k, fmt 44.1k st, " +
                    "size ${MonitorFormat.size(file.length())}, mbid ✓ tag, acoustid ✓ tag"
                await("the track pane: $expected") { findNode { it == expected } }
                await("a cpu reading") { findNode { it.startsWith("saída ") && "cpu —" !in it && "buffer —" !in it } }

                val frame = await("levels") { MonitorMeterDisplay.frame.value.takeIf { it.levels != null } }
                val levels = frame.levels!!
                assertTrue("left is the louder tone: $levels", levels.leftDb > levels.rightDb && levels.rightDb > -40f)
                assertTrue(frame.waveform.peaks.isNotEmpty())

                scenario.onActivity { modes.switchTo(ModeRegistry.HOME) }
                await("the capture to stop") { true.takeIf { !MonitorMeterDisplay.isCapturing } }
            } finally {
                scenario.onActivity { player.pause() }
            }
        }
        app.configStore.update { it.copy(viz = vizBefore) }
        library.sources().filter { it.root == file.absolutePath }.forEach { library.removeSource(it.id) }
        file.delete()
        Unit
    }

    @Test
    fun holding_the_scan_row_kills_the_scan() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val modes = scenario.viewModel<ModeViewModel>()
            val libraryModel = scenario.viewModel<LibraryViewModel>()
            scenario.onActivity {
                modes.switchTo(ModeRegistry.MONITOR)
                // The real MediaStore scan, over and over: long enough to be caught running on any library.
                libraryModel.launchScan {
                    assertNotEquals("a scan must not block the screen", Looper.getMainLooper(), Looper.myLooper())
                    val signatures = ScanSignatures(app.getSharedPreferences("monitor-instrumented-test", Context.MODE_PRIVATE))
                    val scanner = LibraryScanner(app, app.library(), signatures)
                    while (true) scanner.pending(force = true).forEach { it.scan { _, _ -> } }
                    @Suppress("UNREACHABLE_CODE")
                    error("only a kill ends this scan")
                }
            }
            val scanning = await("the scan's row") { app.jobs.jobs.value.firstOrNull { it.kind == JobKind.LibraryScan && it.state == JobState.Run } }
            val row = await("the scan on screen") { findNode { it.startsWith("job ${scanning.id}, library scan, run") } }
            hold(row)

            val done = await("the scan to stop") { app.jobs.jobs.value.firstOrNull { it.id == scanning.id && it.state == JobState.Done } }
            assertEquals(null, done.percent)
            await("the row to say done") { findNode { it.startsWith("job ${scanning.id}, library scan, done") } }
            assertNotNull(libraryModel.uiState.value)
            assertEquals(ScanState.Idle, libraryModel.uiState.value.scanState)
        }
    }
}
