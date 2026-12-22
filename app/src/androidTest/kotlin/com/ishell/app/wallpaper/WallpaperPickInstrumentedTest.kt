// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.wallpaper

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.ishell.app.ScreenTest
import com.ishell.app.config.IshellConfig
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Choosing the picture of each wallpaper key, with the system's picker answered by the test. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class WallpaperPickInstrumentedTest : ScreenTest() {

    private val general get() = File(app.filesDir, UserWallpaper.FILE_NAME)
    private val player get() = File(app.filesDir, UserWallpaper.PLAYER_FILE_NAME)

    private fun picture(color: Int) = File(app.cacheDir, "pick-$color.png").apply {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Types [command], answers the picker it opens with [picture], and waits for the copy in [target]. */
    private fun pick(command: String, picture: File, target: File) {
        val answer = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(picture)))
        val filter = IntentFilter(MediaStore.ACTION_PICK_IMAGES).apply { addDataType("image/*") }
        val monitor = instrumentation.addMonitor(filter, answer, true)
        try {
            typeCommand(command)
            await("the picker, for $command") { monitor.hits == 1 }
            await("the picture, for $command") { target.isFile && target.readBytes().contentEquals(picture.readBytes()) }
        } finally {
            instrumentation.removeMonitor(monitor)
            picture.delete()
        }
    }

    @Test
    fun eachKeyHasItsPictureAndImageAgainChoosesAnother() {
        val before = app.configStore.current
        val saved = listOf(general, player).associateWith { if (it.isFile) it.readBytes() else null }
        try {
            pick("wallpaper%spick", picture(0xff102030.toInt()), general)
            await("the key to be image") { app.configStore.current.wallpaper == IshellConfig.Wallpaper.Image }
            assertEquals("the player's key stays", before.playerWallpaper, app.configStore.current.playerWallpaper)
            val first = general.readBytes()

            pick("wallpaper%spick%splayer", picture(0xff405060.toInt()), player)
            await("the player's key to be image") { app.configStore.current.playerWallpaper == IshellConfig.Wallpaper.Image }
            assertArrayEquals(first, general.readBytes())

            pick("set%splayer_wallpaper=image", picture(0xff708090.toInt()), player)
            pick("set%swallpaper=image", picture(0xffa0b0c0.toInt()), general)
        } finally {
            app.configStore.update { before }
            saved.forEach { (file, bytes) -> if (bytes != null) file.writeBytes(bytes) else file.delete() }
        }
    }
}
