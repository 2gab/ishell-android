// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.history

import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.CancellationException

/** A track already played, for the home's `queue` (docs/design.md §6.1). */
data class RecentPlay(val recordingId: String, val title: String, val playedAtUnixMs: Long)

/**
 * The last tracks played, from the listening history: only plays that count
 * (docs/design.md §6.8), so a skipped track isn't in the past of the queue.
 *
 * The core has no "latest plays" query. It's answered with the two it has:
 * the recordings played in a window that grows back from now until it holds
 * enough of them, then when each was last played.
 */
object RecentPlays {
    private const val HOUR = 3_600_000L
    private val WINDOWS = longArrayOf(HOUR, 4 * HOUR, 24 * HOUR, 4 * 24 * HOUR, 16 * 24 * HOUR, 64 * 24 * HOUR, Long.MAX_VALUE)
    private const val WINDOW_LIMIT = 200

    /** Up to [limit] tracks other than [current], the latest last; empty if the history can't be read. */
    suspend fun <H> last(history: H, nowUnixMs: Long, limit: Int, current: String?): List<RecentPlay>
        where H : IshellCore.ListeningStatsApi, H : IshellCore.ListeningHistoryApi =
        last(history, history, nowUnixMs, limit, current)

    internal suspend fun last(
        stats: IshellCore.ListeningStatsApi,
        history: IshellCore.ListeningHistoryApi,
        nowUnixMs: Long,
        limit: Int,
        current: String?,
    ): List<RecentPlay> = try {
        var found = emptyList<IshellCore.RecordingPlays>()
        for (window in WINDOWS) {
            val from = if (window == Long.MAX_VALUE) 0L else (nowUnixMs - window).coerceAtLeast(0L)
            // `null`: the file left the library, so there is nothing to play again.
            found = stats.topRecordings(IshellCore.TimeRange(from, Long.MAX_VALUE), WINDOW_LIMIT)
                .filter { it.available && it.recordingId != null && it.recordingId != current && it.playCount > 0 }
            if (found.size >= limit || from == 0L) break
        }
        found.mapNotNull { row ->
            val id = row.recordingId ?: return@mapNotNull null
            history.recordingStats(id).lastPlayedAtUnixMs?.let { RecentPlay(id, row.title, it) }
        }.sortedBy { it.playedAtUnixMs }.takeLast(limit)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }
}
