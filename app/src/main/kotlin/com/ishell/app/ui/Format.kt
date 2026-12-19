// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

fun formatMs(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

/** Truncates to [maxChars] with a trailing `…` (docs/design.md §5.1's status-line title, ~12 chars in portrait). */
fun truncateTitle(title: String, maxChars: Int): String =
    if (title.length <= maxChars) title else title.take((maxChars - 1).coerceAtLeast(1)) + "…"

/**
 * The status line's ` título 1:13 72%` in at most [maxChars] characters: the
 * title is capped at 12 (docs/design.md §5.1); on a narrow screen the volume
 * goes first, then the title is cut shorter, then dropped. The time stays.
 */
fun fitPlaybackText(title: String?, time: String, volume: String, maxChars: Int): String {
    val shortTitle = title?.let { " ${truncateTitle(it, STATUS_TITLE_CHARS)}" }.orEmpty()
    val full = "$shortTitle $time $volume"
    if (full.length <= maxChars) return full
    val titleChars = maxChars - time.length - 2 // The space before each of them.
    return when {
        title != null && titleChars >= MIN_TITLE_CHARS -> " ${truncateTitle(title, minOf(titleChars, STATUS_TITLE_CHARS))} $time"
        else -> " $time"
    }
}

private const val STATUS_TITLE_CHARS = 12

/** Fewer letters than this (`Ru…`) say nothing. */
private const val MIN_TITLE_CHARS = 3

/**
 * The library preview's plays line (docs/design.md §6.4, `04-library.png`):
 * `plays 9 · last 2d`, or `plays 0 · nunca` for a track with no counted play.
 */
fun formatPlaysLine(playCount: Int, lastPlayedAtMs: Long?, nowMs: Long): String =
    if (playCount <= 0 || lastPlayedAtMs == null) {
        "plays 0 · nunca"
    } else {
        "plays $playCount · last ${formatRelativeTime(nowMs, lastPlayedAtMs)}"
    }

/** `"3h"`, `"2d"`, ... for mode 3's commit log (docs/design.md §6.3) — [nowMs]/[thenMs] are both `System.currentTimeMillis()`-style unix millis. */
fun formatRelativeTime(nowMs: Long, thenMs: Long): String {
    val diffMs = (nowMs - thenMs).coerceAtLeast(0L)
    val minutes = diffMs / 60_000
    val hours = diffMs / 3_600_000
    val days = diffMs / 86_400_000
    return when {
        minutes < 1 -> "agora"
        minutes < 60 -> "${minutes}min"
        hours < 24 -> "${hours}h"
        days < 30 -> "${days}d"
        else -> "${days / 30}mo"
    }
}

/** [formatRelativeTime] as the home's `queue` writes it, minutes as `12m`: a column of its own, where `min` would take the title's room. */
fun formatPlayedAgo(nowMs: Long, playedAtMs: Long): String = formatRelativeTime(nowMs, playedAtMs).replace("min", "m")
