// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import com.ishell.app.volumeIndexToPercent
import com.ishell.player.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin

/** The tab bar's gestures (docs/design.md §4), and what must keep working with the screen locked (§3.2). */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class BarsInstrumentedTest : ScreenTest() {

    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val volume get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    @Test
    fun swipingTheTabBarWalksTheModes() {
        val bar = boundsOf("modo 4, library")
        val (left, right) = bar.left to bar.left + SWIPE_PX
        swipe(right, left, bar.centerY())
        awaitMode("modo 2, player")
        swipe(left, right, bar.centerY())
        awaitMode("modo 1, ishell")
        // Round the corner, skipping the config.
        swipe(left, right, bar.centerY())
        awaitMode("modo 8, stats")
        swipe(right, left, bar.centerY())
        awaitMode("modo 1, ishell")
    }

    @Test
    fun tappingTheVolumeOpensTheSystemsPanelAndChangesNothing() {
        val before = volume
        tap(boundsOf(volumeLabel()))
        await("the system's volume panel") { VOLUME_PANEL in shell("dumpsys window windows") }
        assertEquals(before, volume)
    }

    /** With the tone playing: in silence, Android's first volume key only opens the panel, locked or not. */
    @Test
    fun theVolumeKeysWorkLocked() = whilePlaying {
        val before = volume
        try {
            // Room to go up, whatever the device was at.
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
            lock()
            shell("input keyevent KEYCODE_VOLUME_UP")
            await("the volume to go up") { volume == 4 }
            shell("input keyevent KEYCODE_VOLUME_DOWN")
            await("the volume to go down") { volume == 3 }
            assertTrue(app.touchLock.locked.value)
        } finally {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0)
        }
    }

    @Test
    fun thePlayPauseKeyWorksLocked() = whilePlaying { controller ->
        lock()
        shell("input keyevent KEYCODE_MEDIA_PLAY_PAUSE")
        await("the pause") { !onMain { controller.isPlaying } }
        shell("input keyevent KEYCODE_MEDIA_PLAY_PAUSE")
        await("the tone to play again") { onMain { controller.isPlaying } }
        assertTrue(app.touchLock.locked.value)
    }

    /** Runs [block] with a tone playing in the app's own [PlaybackService], and empties the player afterwards. */
    private fun whilePlaying(block: (MediaController) -> Unit) {
        val tone = File(app.cacheDir, "bars-instrumented-test.wav").apply { writeBytes(tone(seconds = 30)) }
        val controller = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java)))
            .buildAsync().get(10, TimeUnit.SECONDS)
        try {
            onMain {
                // No recording id: the listening history ignores it.
                controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(tone)))
                controller.prepare()
                controller.play()
            }
            await("the tone to play") { onMain { controller.isPlaying } }
            block(controller)
        } finally {
            onMain {
                controller.stop()
                controller.clearMediaItems()
                controller.release()
            }
            tone.delete()
        }
    }

    private fun lock() {
        app.touchLock.lock()
        await("the lock overlay") { find { it.contentDescription?.startsWith("tela travada, segure") == true } != null }
    }

    private fun awaitMode(description: String) = await(description) { node(description)?.isSelected == true }

    private fun volumeLabel(): String {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return "volume ${volumeIndexToPercent(volume, max)} por cento, toque para ajustar"
    }

    private fun swipe(fromX: Int, toX: Int, y: Int) = shell("input swipe $fromX $y $toX $y 250")

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        assertNotNull(result)
        return result!!.getOrThrow()
    }

    /** A quiet 440 Hz mono WAV, so the test needs no music on the device. */
    private fun tone(seconds: Int): ByteArray {
        val samples = SAMPLE_RATE * seconds
        val buffer = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
        buffer.putInt(16).putShort(1).putShort(1).putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort(2).putShort(16)
        buffer.put("data".toByteArray()).putInt(samples * 2)
        repeat(samples) { buffer.putShort((sin(2 * PI * 440 * it / SAMPLE_RATE) * 1_000).toInt().toShort()) }
        return buffer.array()
    }

    private companion object {
        const val SAMPLE_RATE = 22_050

        /** Well past the 56dp a swipe needs, on any density up to 640dpi. */
        const val SWIPE_PX = 400

        /** SystemUI's window title. */
        const val VOLUME_PANEL = "VolumeDialog"
    }
}
