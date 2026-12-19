// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ishell.app.jobs.JobRow
import com.ishell.app.jobs.JobState
import com.ishell.app.monitor.MonitorFormat
import com.ishell.app.monitor.MonitorViewModel
import com.ishell.app.monitor.OutputState
import com.ishell.app.monitor.TrackFields
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.app.ui.theme.IshellTokens
import com.ishell.player.monitor.MeterFrame
import com.ishell.player.monitor.MonitorMeterDisplay
import com.ishell.player.monitor.StereoLevels
import com.ishell.player.monitor.WaveformWindow

/**
 * Mode `7` — `monitor` (docs/design.md §6.7, `07-monitor.png`): what's
 * playing, its levels, the output path and the app's background jobs.
 *
 * Collecting the flows here, lifecycle-aware, is what makes anything be
 * measured at all: when this leaves the screen every sampler and the PCM
 * capture stop. The ~10 Hz meter frame is only read while drawing
 * ([LevelsPane], [WaveformPane]), so it never recomposes the rest. For the
 * same reason it takes only the three player fields it shows, not the whole
 * `PlayerUiState`, which changes with the position five times a second.
 */
@Composable
fun MonitorMode(
    title: String?,
    mediaId: String?,
    durationMs: Long,
    viewModel: MonitorViewModel,
    onKill: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val track by viewModel.track.collectAsStateWithLifecycle()
    val output by viewModel.output.collectAsStateWithLifecycle()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val meter = MonitorMeterDisplay.frame.collectAsStateWithLifecycle()

    val fields = track?.takeIf { title != null && it.tech.mediaId == mediaId }
        ?.let { TrackFields.of(it.tech, it.file, durationMs) }
        ?: TrackFields()

    val density = IshellTheme.density
    val gap = density.space(6.dp)
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth > maxHeight
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = density.space(16.dp), start = 8.dp, end = 8.dp, bottom = density.space(8.dp)),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                        TrackPane(title, fields, Modifier.fillMaxWidth())
                        OutputPane(output, Modifier.fillMaxWidth())
                    }
                    Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        LevelsPane(meter, Modifier.fillMaxWidth())
                        WaveformPane(meter, Modifier.fillMaxWidth().weight(1f))
                    }
                }
            } else {
                TrackPane(title, fields, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    LevelsPane(meter, Modifier.weight(LEVELS_WEIGHT))
                    WaveformPane(meter, Modifier.weight(1f - LEVELS_WEIGHT).fillMaxHeight())
                }
                OutputPane(output, Modifier.fillMaxWidth())
            }
            JobsPane(jobs, onKill, Modifier.fillMaxWidth())
        }
    }
}

/** `levels` is wider than `waveform`, as on the board (395 : 331). */
private const val LEVELS_WEIGHT = 0.545f

private fun textStyle(color: Color, size: TextUnit, align: TextAlign = TextAlign.Unspecified) =
    TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = size, textAlign = align)

@Composable
private fun Line(text: AnnotatedString, modifier: Modifier = Modifier) {
    BasicText(text, modifier = modifier, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(IshellTheme.tokens.fg, IshellTheme.density.textSp()))
}

// --- Track ------------------------------------------------------------------

@Composable
private fun TrackPane(title: String?, fields: TrackFields, modifier: Modifier) {
    val density = IshellTheme.density
    val name = title ?: MonitorFormat.UNKNOWN
    Pane(
        label = "track · $name",
        // `Pane` lowercases its labels; a track title keeps its own case.
        labelText = "track · $name",
        contentDescription = "faixa $name: codec ${fields.codec}, rate ${fields.rate}, fmt ${fields.fmt}, size ${fields.size}, " +
            "mbid ${MonitorFormat.tag(fields.hasMbid)}, acoustid ${MonitorFormat.tag(fields.hasAcoustId)}",
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(density.space(4.dp))) {
            FieldRow("codec" to fields.codec, "rate" to fields.rate)
            FieldRow("fmt" to fields.fmt, "size" to fields.size)
            FieldRow(
                "mbid" to MonitorFormat.tag(fields.hasMbid),
                "acoustid" to MonitorFormat.tag(fields.hasAcoustId),
                leftOk = fields.hasMbid,
                rightOk = fields.hasAcoustId,
            )
        }
    }
}

@Composable
private fun FieldRow(left: Pair<String, String>, right: Pair<String, String>, leftOk: Boolean = false, rightOk: Boolean = false) {
    val tokens = IshellTheme.tokens
    Row {
        Line(field(left.first, left.second, tokens, if (leftOk) tokens.ok else tokens.fg), Modifier.weight(1f))
        Line(field(right.first, right.second, tokens, if (rightOk) tokens.ok else tokens.fg), Modifier.weight(1f))
    }
}

private fun field(key: String, value: String, tokens: IshellTokens, valueColor: Color = tokens.fg) = buildAnnotatedString {
    withStyle(SpanStyle(color = tokens.dim)) { append("$key ") }
    withStyle(SpanStyle(color = valueColor)) { append(value) }
}

// --- Levels and waveform ----------------------------------------------------

@Composable
private fun LevelsPane(meter: State<MeterFrame>, modifier: Modifier) {
    val density = IshellTheme.density
    val rms by remember(meter) { derivedStateOf { MonitorFormat.rms(meter.value.levels?.rmsDb) } }
    Pane(label = "levels", contentDescription = "níveis de áudio, esquerda e direita", modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(density.space(4.dp))) {
            LevelBar("L") { meter.value.levels?.leftDb }
            LevelBar("R") { meter.value.levels?.rightDb }
            BasicText(rms, maxLines = 1, style = textStyle(IshellTheme.tokens.dim, density.textSp()))
        }
    }
}

@Composable
private fun LevelBar(side: String, db: () -> Float?) {
    val tokens = IshellTheme.tokens
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(side, style = textStyle(tokens.dim, IshellTheme.density.textSp()))
        Canvas(Modifier.padding(start = 6.dp).fillMaxWidth().height(8.dp)) {
            drawRect(tokens.surface)
            val fraction = db()?.let(StereoLevels::fraction) ?: 0f
            drawRect(tokens.ok, size = Size(size.width * fraction, size.height))
        }
    }
}

/** One bar per second, mirrored around the middle; the window's newest second sits at the right edge. */
@Composable
private fun WaveformPane(meter: State<MeterFrame>, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    Pane(
        label = "waveform · ${WaveformWindow.SECONDS}s",
        contentDescription = "picos dos últimos ${WaveformWindow.SECONDS} segundos",
        modifier = modifier,
    ) {
        Canvas(Modifier.fillMaxSize().heightIn(min = 32.dp)) {
            val peaks = meter.value.waveform
            val pitch = size.width / WaveformWindow.SECONDS
            val first = WaveformWindow.SECONDS - peaks.size
            peaks.forEachIndexed { index, peak ->
                val height = (size.height * peak).coerceAtLeast(1.dp.toPx())
                drawRect(
                    tokens.deep,
                    topLeft = Offset((first + index) * pitch, (size.height - height) / 2),
                    size = Size(pitch * 0.62f, height),
                )
            }
        }
    }
}

// --- Output -----------------------------------------------------------------

@Composable
private fun OutputPane(state: OutputState, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val route = state.output.route?.token ?: MonitorFormat.UNKNOWN
    val latency = MonitorFormat.latency(state.output.latencyMs)
    val buffer = MonitorFormat.percent(state.bufferPercent)
    val cpu = MonitorFormat.cpu(state.cpuPercent)
    val battery = MonitorFormat.battery(state.battery)
    Pane(
        label = "output",
        contentDescription = "saída $route: latency $latency, buffer $buffer, cpu $cpu, bat $battery",
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(density.space(4.dp))) {
            Line(
                buildAnnotatedString {
                    val arrow = SpanStyle(color = tokens.faint)
                    append("media3")
                    withStyle(arrow) { append(" → ") }
                    append("audiotrack")
                    withStyle(arrow) { append(" → ") }
                    append(route)
                },
            )
            Line(field("latency", latency, tokens))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Line(buildAnnotatedString { withStyle(SpanStyle(color = tokens.dim)) { append("buffer ") } })
                BufferBar(MonitorFormat.bufferBlocks(state.bufferPercent))
                Line(
                    buildAnnotatedString {
                        append(" $buffer · ")
                        append(field("cpu", cpu, tokens))
                        append(" · ")
                        append(field("bat", battery, tokens))
                    },
                )
            }
        }
    }
}

@Composable
private fun BufferBar(lit: Int) {
    val tokens = IshellTheme.tokens
    val pitch: Dp = 7.dp
    Canvas(Modifier.width(pitch * MonitorFormat.BUFFER_BLOCKS).height(7.dp)) {
        repeat(MonitorFormat.BUFFER_BLOCKS) { index ->
            drawRect(
                if (index < lit) tokens.ok else tokens.border,
                topLeft = Offset(index * pitch.toPx(), 0f),
                size = Size(pitch.toPx() * 0.55f, size.height),
            )
        }
    }
}

// --- Jobs -------------------------------------------------------------------

@Composable
private fun JobsPane(jobs: List<JobRow>, onKill: (Int) -> Unit, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Pane(
        label = "jobs",
        accentBorder = true,
        cornerContent = {
            BasicText("hold: :kill", modifier = Modifier.padding(end = 10.dp), style = textStyle(tokens.dim, density.textSp(-2)))
        },
        modifier = modifier,
    ) {
        Column {
            JobCells("pid", "job", "state", "%", tokens.faint, tokens.faint, tokens.faint, Modifier.padding(bottom = density.space(4.dp)))
            jobs.forEachIndexed { index, job ->
                // The list starts with what's running: the board's highlighted row.
                JobRowView(job, active = index == 0 && job.state == JobState.Run, onKill = { onKill(job.id) })
            }
        }
    }
}

@Composable
private fun JobRowView(job: JobRow, active: Boolean, onKill: () -> Unit) {
    val tokens = IshellTheme.tokens
    val percent = job.percent?.toString() ?: MonitorFormat.UNKNOWN
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = IshellTheme.density.minLineHeightDp.dp)
            .background(if (active) lerp(tokens.panelOpaque, tokens.accent, 0.1f) else Color.Transparent)
            .combinedClickable(onClick = {}, onLongClick = onKill)
            .clearAndSetSemantics {
                contentDescription = "job ${job.id}, ${job.kind.label}, ${job.state.token}, $percent%"
                onLongClick(label = "parar o job") { onKill(); true }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        JobCells(job.id.toString(), job.kind.label, job.state.token, percent, tokens.dim, tokens.fg, MonitorFormat.stateColor(job.state, tokens))
    }
}

@Composable
private fun JobCells(pid: String, job: String, state: String, percent: String, pidColor: Color, color: Color, stateColor: Color, modifier: Modifier = Modifier) {
    val size = IshellTheme.density.textSp()
    Row(modifier) {
        BasicText(pid, Modifier.weight(0.12f), maxLines = 1, style = textStyle(pidColor, size))
        BasicText(job, Modifier.weight(0.64f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(color, size))
        BasicText(state, Modifier.weight(0.13f), maxLines = 1, style = textStyle(stateColor, size))
        BasicText(percent, Modifier.weight(0.11f), maxLines = 1, style = textStyle(color, size, TextAlign.End))
    }
}
