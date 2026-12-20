// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.wallpaper

import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import androidx.compose.ui.graphics.ImageBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real pictures through the real decoder, in a folder of its own: the app's wallpaper isn't touched. */
@RunWith(AndroidJUnit4::class)
class WallpaperDecoderInstrumentedTest {

    private val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "wallpaper-test")
    private val file = File(folder, UserWallpaper.FILE_NAME)
    private val reported = mutableListOf<String>()
    private fun wallpaper() = UserWallpaper<ImageBitmap>(file, { decodeWallpaper(it, maxSidePx = 400) }, reported::add)

    @Before fun create() { folder.mkdirs() }
    @After fun delete() { folder.deleteRecursively() }

    private fun picture(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(250, 240, 220)) }
        return ByteArrayOutputStream().also { bitmap.compress(format, 90, it) }.toByteArray()
    }

    @Test
    fun aLargePictureIsShrunkAndAPhotoComesUpright() = runBlocking {
        val wallpaper = wallpaper()
        val sideways = File(folder, "sideways.jpg").apply { writeBytes(picture(1600, 800, Bitmap.CompressFormat.JPEG)) }
        ExifInterface(sideways.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        assertTrue(wallpaper.replace { sideways.inputStream() })
        val image = (wallpaper.image.value as UserImage.Ready).image
        assertEquals(200 to 400, image.width to image.height)
    }

    @Test
    fun whatIsNotAWholePictureIsRefusedOrReported() = runBlocking {
        val whole = picture(300, 600, Bitmap.CompressFormat.PNG)
        val wallpaper = wallpaper()
        assertFalse(wallpaper.replace { "not a picture".byteInputStream() })

        assertTrue(wallpaper.replace { whole.inputStream() })
        file.writeBytes(whole.copyOf(whole.size / 2))
        val nextLaunch = wallpaper()
        nextLaunch.load()
        assertEquals(UserImage.Unreadable, nextLaunch.image.value)
        assertEquals(listOf(UserWallpaper.FILE_NAME), reported)
    }
}
