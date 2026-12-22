// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobRegistry
import com.ishell.app.jobs.JobState
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FileDetailsJobTest {

    private class FakeLibrary(files: Map<String, Int>) : IshellCore.FileDetailsApi {
        val pending = files.mapValues { (source, count) -> List(count) { file("$source/$it") } }.toMutableMap()
        val written = ArrayList<List<String>>()
        var relinks = 0
        var beforeWrite: suspend () -> Unit = {}

        override suspend fun sources() = pending.keys.map { IshellCore.SourceRow(it, IshellCore.SourceKind.SafTree, it, 0) }
        override suspend fun filesNeedingDetails(sourceId: String, limit: Int) = pending.getValue(sourceId).take(limit)

        override suspend fun addFileDetails(sourceId: String, files: List<IshellCore.FileDetails>): Int {
            beforeWrite()
            val uris = files.map { it.uri }
            written += uris
            pending[sourceId] = pending.getValue(sourceId).filter { it.uri !in uris }
            return relinks
        }
    }

    private val jobs = JobRegistry()
    private var relinked = 0

    private fun TestScope.job(library: FakeLibrary, read: (IshellCore.FileRow) -> IshellCore.FileDetails? = ::details) = FileDetailsJob(
        library = { library },
        read = read,
        jobs = jobs,
        scope = backgroundScope,
        io = StandardTestDispatcher(testScheduler),
        onRelinked = { relinked++ },
    )

    @Test
    fun `reads what each source needs, in batches, and the next start has nothing to do`() = runTest {
        val library = FakeLibrary(mapOf("a" to 20, "b" to 3))
        val job = job(library)
        job.start()
        runCurrent()
        assertEquals(listOf(16, 4, 3), library.written.map { it.size })
        assertEquals(listOf(JobKind.AudioHash to 100), jobs.jobs.value.map { it.kind to it.percent })

        val listed = jobs.jobs.value
        job.start()
        runCurrent()
        assertEquals("nothing to do leaves no trace", listed, jobs.jobs.value)
        assertEquals(3, library.written.size)
    }

    @Test
    fun `a file that can't be read now is left for the next start, and stops no other`() = runTest {
        val library = FakeLibrary(mapOf("a" to 3))
        job(library) { file -> if (file.uri == "a/1") null else details(file) }.start()
        runCurrent()
        assertEquals(listOf(listOf("a/0", "a/2")), library.written)
        assertEquals(listOf("a/1"), library.pending.getValue("a").map { it.uri })
    }

    @Test
    fun `killed, it keeps what it had read and goes on from there`() = runTest {
        val library = FakeLibrary(mapOf("a" to 5))
        val job = job(library) { file ->
            if (file.uri == "a/2" && library.written.isEmpty()) jobs.kill(jobs.jobs.value.single().id)
            details(file)
        }
        job.start()
        runCurrent()
        assertEquals(listOf(listOf("a/0", "a/1", "a/2")), library.written)
        assertEquals(JobState.Done, jobs.jobs.value.single().state)
        assertFalse(jobs.jobs.value.single().percent == 100)

        job.start()
        runCurrent()
        assertEquals(listOf("a/3", "a/4"), library.written.last())
    }

    @Test
    fun `started again while the stopped one still writes, it waits and reads nothing twice`() = runTest {
        val library = FakeLibrary(mapOf("a" to 4))
        val writing = CompletableDeferred<Unit>()
        library.beforeWrite = { writing.await() }
        val job = job(library)
        job.start()
        runCurrent()
        job.stop()
        job.start()
        runCurrent()
        assertTrue(library.written.isEmpty())
        writing.complete(Unit)
        runCurrent()
        assertEquals(listOf("a/0", "a/1", "a/2", "a/3"), library.written.flatten())
    }

    @Test
    fun `says when a playlist got a track back`() = runTest {
        val library = FakeLibrary(mapOf("a" to 1))
        library.relinks = 2
        job(library).start()
        runCurrent()
        assertEquals(1, relinked)
    }

    private companion object {
        fun file(uri: String) = IshellCore.FileRow(uri, uri, uri, path = null, size = 1, mtime = 1, audioHash = null, hasDetails = false)
        fun details(file: IshellCore.FileRow) = IshellCore.FileDetails(file.uri, file.size, file.mtime, "a1:${file.uri}", emptyList())
    }
}
