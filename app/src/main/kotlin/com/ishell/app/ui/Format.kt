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
