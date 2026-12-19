// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ishell.app.monitor.BlockMeter
import com.ishell.app.monitor.CPU_HISTORY
import com.ishell.app.monitor.DotGrid
import com.ishell.app.monitor.MonitorFormat
import com.ishell.app.monitor.MonitorViewModel
import com.ishell.app.ui.components.BlockRow
import com.ishell.app.ui.components.DotSparkline
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.player.monitor.PlaybackProbe

/**
 * The home's `monitor` pane (docs/design.md §6.1): mode 7 in five lines —
 * `cpu`, `buf`, `jobs`, `out` — plus `today`, from the local history. It never
 * collects the level meter, so it captures no audio; the rest is sampled once
 * a second and only while the home is on screen.
 */
@Composable
fun HomeMonitorPane(viewModel: MonitorViewModel, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.output.collectAsStateWithLifecycle()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()

    val tokens = IshellTheme.tokens
    val cpu = MonitorFormat.cpu(state.cpuPercent)
    val buffer = MonitorFormat.buffer(state.bufferAheadMs)
    val active = MonitorFormat.jobsActive(jobs)
    val out = "${state.output.route?.token ?: MonitorFormat.UNKNOWN} · ${MonitorFormat.latency(state.output.latencyMs)}"
    val todayText = MonitorFormat.today(today)
    Pane(
        label = "monitor",
        modifier = modifier.clickable(onClick = onOpen),
        contentDescription = "monitor: cpu $cpu, buf $buffer, jobs $active, out $out, today $todayText, toque para abrir o modo monitor",
        onOpenMode = onOpen,
        openModeDescription = "abrir modo monitor",
    ) {
        Column {
            PaneRow("cpu", cpu) { DotSparkline(DotGrid.sparkline(state.cpuHistory, CPU_HISTORY), tokens.ok, it) }
            PaneRow("buf", buffer) {
                BlockRow(BlockMeter.buffer(state.bufferAheadMs, PlaybackProbe.targetBufferMs), BlockMeter.BUFFER_BLOCKS, tokens.ok, it)
            }
            PaneRow("jobs", active)
            PaneRow("out", out)
            PaneRow("today", todayText)
        }
    }
}

/** `today` plus a gap: the widest key. */
private const val KEY_WIDTH = 6

@Composable
private fun PaneRow(key: String, value: String, graph: (@Composable (Modifier) -> Unit)? = null) {
    val tokens = IshellTheme.tokens
    val style = TextStyle(fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp())
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(key.padEnd(KEY_WIDTH), maxLines = 1, style = style.copy(color = tokens.dim))
        graph?.invoke(Modifier.padding(end = 8.dp))
        BasicText(value, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style.copy(color = tokens.fg))
    }
}
