// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.media.AudioManager
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ishell.app.ScreenTest
import com.ishell.app.silentWav
import com.ishell.player.PlaybackService
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The same swipes mean the same everywhere (docs/design.md §4), with the player's exceptions (§6.2). */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class GesturesInstrumentedTest : ScreenTest() {

    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val volume get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    private var volumeBefore = 0

    private val screen get() = Rect().also { find { node -> node.parent == null }!!.getBoundsInScreen(it) }

    @Before
    fun midVolume() {
        volumeBefore = volume
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0)
    }

    @After
    fun restoreVolume() = audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBefore, 0)

    private fun swipe(fromX: Int, fromY: Int, dx: Int = 0, dy: Int = 0) = shell("input swipe $fromX $fromY ${fromX + dx} ${fromY + dy} 250")

    private fun awaitMode(description: String) = await(description) { node(description)?.isSelected == true }

    @Test
    fun aSwipeInTheMiddleOfTheScreenChangesModes() {
        val (x, y) = screen.centerX() to screen.centerY()
        swipe(x + SWIPE / 2, y, dx = -SWIPE)
        awaitMode("modo 2, player")
        typeCommand("4")
        awaitMode("modo 4, library")
        swipe(x - SWIPE / 2, y, dx = SWIPE)
        awaitMode("modo 3, playlist")
        assertEquals("↔ is never the volume", 6, volume)
    }

    @Test
    fun outsideThePlayerAVerticalSwipeIsNotTheVolume() {
        swipe(screen.centerX(), screen.centerY(), dy = -SWIPE)
        typeCommand("2")
        awaitMode("modo 2, player")
        assertEquals(6, volume)
    }

    @Test
    fun inThePlayerAVerticalSwipeIsTheVolumeEverywhere() {
        typeCommand("2")
        awaitMode("modo 2, player")
        val button = boundsOf("próxima faixa")
        swipe(button.centerX(), button.centerY(), dy = -SWIPE)
        await("the volume to go up, from the buttons") { volume > 6 }
        val up = volume
        val cover = boundsOf(COVER)
        swipe(cover.centerX(), cover.centerY(), dy = SWIPE / 2)
        await("the volume to go down, from the cover") { volume < up }
        assertTrue(node("modo 2, player")!!.isSelected)
    }

    @Test
    fun onTheCoverASwipeSkipsTheTrackAndBesideItChangesModes() {
        val tone = File(app.cacheDir, "gestures-instrumented-test.wav").apply { writeBytes(silentWav(seconds = 60)) }
        val controller = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java)))
            .buildAsync().get(10, TimeUnit.SECONDS)
        try {
            instrumentation.runOnMainSync {
                controller.setMediaItems(List(2) { MediaItem.Builder().setMediaId("invented-$it").setUri(Uri.fromFile(tone)).build() })
                controller.prepare()
            }
            typeCommand("2")
            awaitMode("modo 2, player")
            val cover = boundsOf(COVER)
            swipe(cover.centerX() + SWIPE / 2, cover.centerY(), dx = -SWIPE)
            await("the second track") {
                var index = 0
                instrumentation.runOnMainSync { index = controller.currentMediaItemIndex }
                index == 1
            }
            assertTrue(node("modo 2, player")!!.isSelected)

            val button = boundsOf("próxima faixa")
            swipe(button.centerX(), button.centerY(), dx = -SWIPE)
            awaitMode("modo 3, playlist")
        } finally {
            instrumentation.runOnMainSync {
                controller.stop()
                controller.clearMediaItems()
                controller.release()
            }
            tone.delete()
        }
    }

    /** With gesture navigation, from the edge it's Android's back: home, and not the next mode. */
    @Test
    fun theEdgesAreAndroids() {
        typeCommand("2")
        awaitMode("modo 2, player")
        swipe(screen.right - 2, screen.centerY(), dx = -SWIPE)
        Thread.sleep(500)
        assertTrue("not the next mode", node("modo 3, playlist")?.isSelected == false)
    }

    @Test
    fun aSwipeOverAPickerChangesNothingBehindIt() {
        typeCommand("theme")
        await("the picker") { node("filtro de theme") != null }
        swipe(screen.centerX() + SWIPE / 2, screen.centerY(), dx = -SWIPE)
        shell("input keyevent KEYCODE_BACK")
        await("the picker to close") { node("filtro de theme") == null }
        assertTrue(node("modo 1, ishell")!!.isSelected)
    }

    private companion object {
        const val COVER = "capa do álbum, arraste para os lados para trocar de faixa, para cima ou para baixo para o volume"

        /** Past the 56dp a swipe needs, on any density up to 480dpi, and short enough for a landscape screen. */
        const val SWIPE = 300
    }
}
