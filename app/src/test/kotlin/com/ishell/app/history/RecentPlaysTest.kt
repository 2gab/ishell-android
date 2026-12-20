// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.history

import com.ishell.app.ui.formatPlayedAgo
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentPlaysTest {
    private val minute = 60_000L
    private val day = 24 * 60 * minute
    private val now = 1_000 * day

    /** recording (`null`: no longer in the library), title, minutes ago. */
    private class Fake(private val now: Long, private val plays: List<Triple<String?, String, Long>>) : IshellCore.ListeningStatsApi, IshellCore.ListeningHistoryApi {
        var windows = 0
        private fun at(ago: Long) = now - ago * 60_000L

        override suspend fun topRecordings(range: IshellCore.TimeRange, limit: Int): List<IshellCore.RecordingPlays> {
            windows++
            return plays.filter { at(it.third) in range.fromUnixMs until range.toUnixMs }
                .groupBy { it.first to it.second }
                .map { (key, rows) -> IshellCore.RecordingPlays(key.first, key.second, "Vela Norte", null, rows.size, 0L, key.first != null) }
                .take(limit)
        }

        override suspend fun recordingStats(recordingId: String) =
            plays.filter { it.first == recordingId }.let { rows -> IshellCore.RecordingStats(rows.size, rows.maxOfOrNull { at(it.third) }) }

        override suspend fun recordPlay(play: IshellCore.PlayRecord): String = error("unused")
        override suspend fun deleteAllHistory(): Int = error("unused")
        override suspend fun summary(range: IshellCore.TimeRange) = error("unused")
        override suspend fun newRecordings(range: IshellCore.TimeRange) = error("unused")
        override suspend fun listeningStreak(nowUnixMs: Long, utcOffsetMinutes: Int) = error("unused")
        override suspend fun playsByDay(range: IshellCore.TimeRange, utcOffsetMinutes: Int) = error("unused")
        override suspend fun playsByHour(range: IshellCore.TimeRange, utcOffsetMinutes: Int) = error("unused")
        override suspend fun topArtists(range: IshellCore.TimeRange, limit: Int) = error("unused")
        override suspend fun topAlbums(range: IshellCore.TimeRange, limit: Int) = error("unused")
        override suspend fun mostSkipped(range: IshellCore.TimeRange, limit: Int) = error("unused")
    }

    private fun last(fake: Fake, current: String? = null) = runBlocking { RecentPlays.last(fake, now, limit = 2, current = current) }

    @Test
    fun `the two latest, oldest first, each once`() {
        val fake = Fake(now, listOf(Triple("a", "Cais Antigo", 60), Triple("b", "Onda Mansa", 12), Triple("a", "Cais Antigo", 300), Triple("c", "Sargaço", 900)))
        assertEquals(listOf("Cais Antigo", "Onda Mansa"), last(fake).map { it.title })
        assertEquals(listOf("1h", "12m"), last(fake).map { formatPlayedAgo(now, it.playedAtUnixMs) })
    }

    @Test
    fun `the playing track and files gone from the library are not the past`() {
        val fake = Fake(now, listOf(Triple("a", "Cais Antigo", 1), Triple(null, "Perdida", 2), Triple("b", "Onda Mansa", 3)))
        assertEquals(listOf("Onda Mansa"), last(fake, current = "a").map { it.title })
    }

    @Test
    fun `it looks as far back as it has to, and no further`() {
        val old = Fake(now, listOf(Triple("a", "Cais Antigo", 200 * 24 * 60), Triple("b", "Onda Mansa", 2 * 24 * 60)))
        assertEquals(listOf("6mo", "2d"), last(old).map { formatPlayedAgo(now, it.playedAtUnixMs) })
        val recent = Fake(now, listOf(Triple("a", "Cais Antigo", 5), Triple("b", "Onda Mansa", 9)))
        last(recent)
        assertEquals(1, recent.windows)
        assertEquals(emptyList<RecentPlay>(), last(Fake(now, emptyList())))
    }

    @Test
    fun `how long ago, at each step`() {
        val agos = listOf(0L, 59_999L, minute, 59 * minute, 60 * minute, 23 * 60 * minute, day, 29 * day, 30 * day)
        assertEquals(listOf("agora", "agora", "1m", "59m", "1h", "23h", "1d", "29d", "1mo"), agos.map { formatPlayedAgo(now, now - it) })
        assertEquals("a clock set back is not the future", "agora", formatPlayedAgo(now, now + day))
    }
}
