// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobRow
import com.ishell.app.jobs.JobState
import com.ishell.app.ui.theme.IshellTokens
import com.ishell.coreffi.IshellCore
import com.ishell.player.monitor.TrackTech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.Locale

class MonitorFormatTest {

    @Test
    fun `codec says cbr or vbr only when known`() {
        assertEquals("mp3 cbr", MonitorFormat.codec("audio/mpeg", BitrateMode.Constant))
        assertEquals("mp3 vbr", MonitorFormat.codec("audio/mpeg", BitrateMode.Variable))
        assertEquals("mp3", MonitorFormat.codec("audio/mpeg", null))
        assertEquals("flac", MonitorFormat.codec("audio/flac", null))
        assertEquals("opus", MonitorFormat.codec("audio/opus", null))
        assertEquals("—", MonitorFormat.codec(null, null))
    }

    @Test
    fun `rate is the declared bitrate, else the file's average with a tilde`() {
        assertEquals("320k", MonitorFormat.rate(320_000, 12_300_000, 307_000))
        assertEquals("128k", MonitorFormat.rate(127_999, null, 0))
        // 12.3 MB over 307.5 s = 320 kbps on average.
        assertEquals("~320k", MonitorFormat.rate(null, 12_300_000, 307_500))
        assertEquals("—", MonitorFormat.rate(null, null, 307_500))
        assertEquals("—", MonitorFormat.rate(null, 12_300_000, 0))
    }

    @Test
    fun `fmt omits an unknown bit depth`() {
        assertEquals("44.1k 16b st", MonitorFormat.fmt(44_100, 16, 2))
        assertEquals("44.1k st", MonitorFormat.fmt(44_100, null, 2))
        assertEquals("48k 24b mono", MonitorFormat.fmt(48_000, 24, 1))
        assertEquals("22.05k 6ch", MonitorFormat.fmt(22_050, null, 6))
        assertEquals("—", MonitorFormat.fmt(null, null, null))
    }

    @Test
    fun `size, tags, latency, buffer and cpu`() {
        assertEquals("12.3 MB", MonitorFormat.size(12_300_000))
        assertEquals("42 kB", MonitorFormat.size(41_800))
        assertEquals("—", MonitorFormat.size(null))
        assertEquals("✓ tag", MonitorFormat.tag(true))
        assertEquals("—", MonitorFormat.tag(false))
        assertEquals("~82 ms", MonitorFormat.latency(82))
        assertEquals("—", MonitorFormat.latency(null))
        assertEquals(listOf("—", "0s", "32s"), listOf(null, 400L, 32_900L).map(MonitorFormat::buffer))
        assertEquals("3.1%", MonitorFormat.cpu(3.14))
        assertEquals("—", MonitorFormat.cpu(null))
    }

    @Test
    fun `rms has a real minus sign and a dot in any locale`() {
        val locale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("pt-BR"))
            assertEquals("rms −14.2 dB", MonitorFormat.rms(-14.2f))
            assertEquals("rms 0.0 dB", MonitorFormat.rms(-0.01f))
            assertEquals("rms —", MonitorFormat.rms(null))
            assertEquals("peak −3.1", MonitorFormat.peak(-3.1f))
            assertEquals("peak —", MonitorFormat.peak(null))
        } finally {
            Locale.setDefault(locale)
        }
    }

    @Test
    fun `level is the meter's fill, on its −60 to 0 dB scale`() {
        assertEquals(listOf("0%", "74%", "100%", "—"), listOf(-60f, -15.6f, 0f, null).map(MonitorFormat::level))
    }

    @Test
    fun `the home pane's jobs and today`() {
        val done = job(1, JobState.Done)
        assertEquals("0 run", MonitorFormat.jobsActive(listOf(done)))
        assertEquals("1 run · 1 wait", MonitorFormat.jobsActive(listOf(job(3, JobState.Run), job(2, JobState.Wait), done)))
        assertEquals("2h14 · 31 plays", MonitorFormat.today(IshellCore.ListeningSummary(playCount = 31, listeningMs = 134 * 60_000L)))
        assertEquals("—", MonitorFormat.today(null))
    }

    @Test
    fun `battery`() {
        assertEquals("—", MonitorFormat.battery(BatteryReading.Unknown))
        assertEquals("+", MonitorFormat.battery(BatteryReading.Charging))
        assertEquals("−2%/h", MonitorFormat.battery(BatteryReading.Drain(2.2)))
        assertEquals("−0.4%/h", MonitorFormat.battery(BatteryReading.Drain(0.41)))
        assertEquals("−1%/h", MonitorFormat.battery(BatteryReading.Drain(0.97)))
    }

    private fun job(id: Int, state: JobState) = JobRow(id, JobKind.LyricsLoad, state, null, killable = false)

    @Test
    fun `the entry echo counts jobs, naming wait only when something waits`() {
        val done = List(3) { job(it, JobState.Done) }
        assertEquals(": jobs · 1 run · 3 done", MonitorFormat.jobsEcho(done + job(9, JobState.Run)).commandText)
        assertEquals(": jobs · 0 run · 1 wait · 3 done", MonitorFormat.jobsEcho(done + job(9, JobState.Wait)).commandText)
        assertEquals(": jobs · 0 run · 0 done", MonitorFormat.jobsEcho(emptyList()).commandText)
    }

    @Test
    fun `the entry echo and the jobs pane count the same jobs`() {
        val jobs = listOf(job(5, JobState.Run), job(4, JobState.Wait), job(3, JobState.Done), job(2, JobState.Done))
        assertEquals(JobCounts(run = 1, wait = 1, done = 2), JobCounts.of(jobs))
        assertEquals(jobs.size, JobCounts.of(jobs).total)
        assertEquals(": jobs · ${MonitorFormat.jobsActive(jobs)} · 2 done", MonitorFormat.jobsEcho(jobs).commandText)
    }

    @Test
    fun `wait is warn, never the selection yellow`() {
        val tokens = IshellTokens.Ishell
        assertEquals(tokens.ok, MonitorFormat.stateColor(JobState.Run, tokens))
        assertEquals(tokens.warn, MonitorFormat.stateColor(JobState.Wait, tokens))
        assertNotEquals(tokens.selection, MonitorFormat.stateColor(JobState.Wait, tokens))
        assertEquals(tokens.dim, MonitorFormat.stateColor(JobState.Done, tokens))
    }

    @Test
    fun `the track pane is filled from the format and the file`() {
        val tech = TrackTech("item-1", "content://x", "audio/mpeg", 320_000, 44_100, 2, null, hasMusicBrainzId = true)
        assertEquals(
            TrackFields("mp3 cbr", "320k", "44.1k st", "12.3 MB", hasMbid = true, hasAcoustId = false),
            TrackFields.of(tech, AudioFileFacts(12_300_000, BitrateMode.Constant), 307_000),
        )
    }
}
