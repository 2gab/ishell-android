// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.backup

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The file and the swap; `BackupInstrumentedTest` does it with the real core. */
class BackupTest {

    @get:Rule val temp = TemporaryFolder()
    private lateinit var files: File
    private lateinit var backup: Backup

    @Before
    fun setUp() {
        files = temp.newFolder("files")
        backup = Backup(files, temp.newFolder("cache"), "1.0.0", settle = {}, newestSchema = { 5 })
    }

    /** What SQLite's header says, and nothing else. */
    private fun database(schema: Int, mark: Byte = 0): ByteArray =
        ByteBuffer.allocate(200).put("SQLite format 3\u0000".toByteArray()).putInt(60, schema).put(150, mark).array()

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes) }
        }
    }.toByteArray()

    private fun manifest(format: Int = Backup.FORMAT) = Backup.MANIFEST to "format=$format\n".toByteArray()

    private fun refusal(bytes: ByteArray): String? =
        assertThrows(BackupException::class.java) { runBlocking { backup.stage(bytes.inputStream()) } }.message

    @Test
    fun `an exported file comes back whole, over what was there`() = runBlocking {
        File(files, "library.sqlite3").run { writeBytes(database(4, mark = 1)); setLastModified(1_000) }
        val out = ByteArrayOutputStream()
        backup.export(out, "schema_version = 1\n")

        File(files, "library.sqlite3").writeBytes(database(4, mark = 2))
        File(files, "library.sqlite3-wal").writeText("of the old one")
        File(files, "config.toml").writeText("old")
        File(files, "play-checkpoint.txt").writeText("old")
        backup.stage(out.toByteArray().inputStream())
        assertEquals("nothing changes before the next start", "old", File(files, "config.toml").readText())

        assertTrue(backup.applyStaged())
        assertArrayEquals(database(4, mark = 1), File(files, "library.sqlite3").readBytes())
        assertEquals("schema_version = 1\n", File(files, "config.toml").readText())
        assertEquals(setOf("library.sqlite3", "config.toml"), files.list()!!.toSet())
        assertFalse("only once", backup.applyStaged())
    }

    @Test
    fun `a swap interrupted halfway goes on the next time`() = runBlocking {
        backup.stage(zip(manifest(), Backup.DATABASE to database(4, mark = 1), "config.toml" to "a = 1\n".toByteArray()).inputStream())
        // As if the app had died right after the database went in and wrote to it.
        File(files, "import/library.sqlite3").renameTo(File(files, "library.sqlite3"))
        File(files, "library.sqlite3-wal").writeText("of the new one")
        assertTrue(backup.applyStaged())
        assertEquals("a = 1\n", File(files, "config.toml").readText())
        assertTrue("the new database's own log stays", File(files, "library.sqlite3-wal").exists())
    }

    @Test
    fun `what isn't a whole export of a known version is refused, and nothing is left behind`() {
        val config = "config.toml" to "a = 1\n".toByteArray()
        val database = Backup.DATABASE to database(4)
        assertEquals("não é um arquivo do :export", refusal("not a zip".toByteArray()))
        assertEquals("não é um arquivo do :export", refusal(zip(database, config)))
        assertEquals("feito por um ishell mais novo; atualize o app", refusal(zip(manifest(Backup.FORMAT + 1), database, config)))
        assertEquals("feito por um ishell mais novo; atualize o app", refusal(zip(manifest(), Backup.DATABASE to database(6), config)))
        assertEquals("o arquivo está incompleto", refusal(zip(manifest(), database)))
        assertEquals("o banco do arquivo não abre", refusal(zip(manifest(), Backup.DATABASE to ByteArray(300), config)))
        assertEquals("o config.toml do arquivo não abre", refusal(zip(manifest(), database, "config.toml" to "[[[".toByteArray())))
        val whole = zip(manifest(), database, config)
        refusal(whole.copyOf(whole.size / 3))
        assertEquals(emptyList<String>(), files.list()!!.toList())
        assertFalse(backup.applyStaged())
    }
}
