// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.wallpaper

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UserWallpaperTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = File(folder.root, UserWallpaper.FILE_NAME)
    private val reported = mutableListOf<String>()

    /** A "picture" here is any text starting with `img:`. */
    private fun wallpaper(name: String = UserWallpaper.FILE_NAME, inheritFrom: File? = null) = UserWallpaper(
        file = File(folder.root, name),
        decode = { it.readText().takeIf { text -> text.startsWith("img:") } },
        report = reported::add,
        io = Dispatchers.Unconfined,
        inheritFrom = inheritFrom,
    )

    private fun stream(text: String) = { ByteArrayInputStream(text.toByteArray()) }

    @Test
    fun `a picked picture is copied and read again by the next launch`() = runBlocking {
        val first = wallpaper()
        assertFalse(first.exists)
        assertTrue(first.replace(stream("img:a")))
        assertEquals(UserImage.Ready("img:a"), first.image.value)

        val next = wallpaper()
        assertTrue(next.exists)
        assertEquals(UserImage.Pending, next.image.value)
        next.load()
        assertEquals(UserImage.Ready("img:a"), next.image.value)
        assertTrue(reported.isEmpty())
    }

    @Test
    fun `the player starts from the picture both shared, and from then on each has its own`() = runBlocking {
        val general = wallpaper()
        general.replace(stream("img:a"))
        val player = wallpaper(UserWallpaper.PLAYER_FILE_NAME, inheritFrom = file)
        assertFalse("nothing was chosen for it", player.exists)
        player.load()
        assertEquals(UserImage.Ready("img:a"), player.image.value)

        general.replace(stream("img:b"))
        val next = wallpaper(UserWallpaper.PLAYER_FILE_NAME, inheritFrom = file).also { it.load() }
        assertEquals(UserImage.Ready("img:a"), next.image.value)
        next.replace(stream("img:c"))
        assertEquals("img:b", file.readText())
        assertEquals(setOf("wallpaper", "wallpaper-player"), folder.root.list()!!.toSet())
    }

    @Test
    fun `a missing copy is reported and unreadable`() = runBlocking {
        val wallpaper = wallpaper()
        wallpaper.load()
        assertEquals(UserImage.Unreadable, wallpaper.image.value)
        assertEquals(listOf("wallpaper"), reported)
    }

    @Test
    fun `a corrupted copy is reported, and another pick fixes it`() = runBlocking {
        file.writeText("garbage")
        val wallpaper = wallpaper()
        wallpaper.load()
        assertEquals(UserImage.Unreadable, wallpaper.image.value)
        assertEquals(listOf("wallpaper"), reported)

        assertTrue(wallpaper.replace(stream("img:b")))
        assertEquals(UserImage.Ready("img:b"), wallpaper.image.value)
    }

    @Test
    fun `a copy deleted while the app is open is noticed on the next load`() = runBlocking {
        val wallpaper = wallpaper()
        wallpaper.replace(stream("img:a"))
        file.delete()
        wallpaper.load()
        assertEquals(UserImage.Unreadable, wallpaper.image.value)
    }

    @Test
    fun `a pick that can't be read keeps the previous picture and leaves nothing behind`() = runBlocking {
        val wallpaper = wallpaper()
        wallpaper.replace(stream("img:a"))
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("gone")
        }
        listOf<() -> InputStream?>(stream("not a picture"), { null }, { broken }, { throw SecurityException("no grant") }).forEach { open ->
            assertFalse(wallpaper.replace(open))
            assertEquals(UserImage.Ready("img:a"), wallpaper.image.value)
            assertEquals("img:a", file.readText())
        }
        assertEquals(listOf("wallpaper"), folder.root.list()!!.toList())
    }

    @Test
    fun `a large picture is shrunk, but never below the screen`() {
        assertEquals(1, sampleSizeFor(1080, 2400, 2400))
        assertEquals(1, sampleSizeFor(4000, 3000, 2400))
        assertEquals(2, sampleSizeFor(4800, 3000, 2400))
        assertEquals(4, sampleSizeFor(3000, 12000, 2400))
    }
}
