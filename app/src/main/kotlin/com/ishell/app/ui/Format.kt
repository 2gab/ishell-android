// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui

fun formatMs(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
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
