// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobRegistryTest {
    private val registry = JobRegistry()
    private fun rows() = registry.jobs.value.map { Triple(it.id, it.kind, it.state) }

    @Test
    fun `rows go run, wait, done, newest first in each`() {
        registry.start(JobKind.LyricsLoad).finish() // 1
        registry.start(JobKind.PlaylistAutosave, JobState.Wait) // 2
        registry.start(JobKind.LibraryScan) // 3
        registry.start(JobKind.HistoryCheckpoint).finish() // 4
        registry.start(JobKind.LyricsLoad) // 5
        assertEquals(
            listOf(
                Triple(5, JobKind.LyricsLoad, JobState.Run),
                Triple(3, JobKind.LibraryScan, JobState.Run),
                Triple(2, JobKind.PlaylistAutosave, JobState.Wait),
                Triple(4, JobKind.HistoryCheckpoint, JobState.Done),
                Triple(1, JobKind.LyricsLoad, JobState.Done),
            ),
            rows(),
        )
    }

    @Test
    fun `only the latest finished job of each kind stays`() {
        registry.start(JobKind.LyricsLoad).finish()
        repeat(20) { registry.start(JobKind.HistoryCheckpoint).finish() }
        assertEquals(listOf(21 to JobKind.HistoryCheckpoint, 1 to JobKind.LyricsLoad), registry.jobs.value.map { it.id to it.kind })
    }

    @Test
    fun `progress is a percentage, unknown until reported, and 100 when finished`() {
        val scan = registry.start(JobKind.LibraryScan)
        assertNull(registry.jobs.value.single().percent)
        scan.progress(0, 0)
        assertNull(registry.jobs.value.single().percent)
        scan.progress(500, 1300)
        assertEquals(38, registry.jobs.value.single().percent)
        scan.progress(0, 0) // The next source, not counted yet.
        assertNull(registry.jobs.value.single().percent)
        scan.finish()
        assertEquals(100, registry.jobs.value.single().percent)
    }

    @Test
    fun `a waiting job keeps its number when it starts running, and can be dropped`() {
        val autosave = registry.start(JobKind.PlaylistAutosave, JobState.Wait)
        autosave.running()
        assertEquals(listOf(Triple(1, JobKind.PlaylistAutosave, JobState.Run)), rows())
        autosave.finish()

        val nothing = registry.start(JobKind.PlaylistAutosave, JobState.Wait)
        nothing.drop()
        nothing.finish()
        // The dropped one left no trace, not even by replacing the last finished.
        assertEquals(listOf(Triple(1, JobKind.PlaylistAutosave, JobState.Done)), rows())
    }

    @Test
    fun `kill stops a killable job, which keeps the percentage it got to`() {
        lateinit var scan: JobRegistry.Handle
        scan = registry.start(JobKind.LibraryScan, onKill = { scan.finish(stopped = true) })
        scan.progress(1, 4)
        assertTrue(registry.jobs.value.single().killable)
        assertEquals(KillResult.Killed, registry.kill(scan.id))
        val row = registry.jobs.value.single()
        assertEquals(JobState.Done, row.state)
        assertEquals(25, row.percent)
        assertFalse(row.killable)
        // Already over: nothing to stop.
        assertEquals(KillResult.NotKillable, registry.kill(scan.id))
    }

    @Test
    fun `kill is refused for a job that can't stop and unknown for a number that isn't listed`() {
        val lyrics = registry.start(JobKind.LyricsLoad)
        assertEquals(KillResult.NotKillable, registry.kill(lyrics.id))
        assertEquals(JobState.Run, registry.jobs.value.single().state)
        assertEquals(KillResult.Unknown, registry.kill(99))
    }
}
