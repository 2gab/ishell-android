// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ishell.app.jobs.JobRow
import com.ishell.app.jobs.JobState
import com.ishell.app.monitor.BlockMeter
import com.ishell.app.monitor.DotGrid
import com.ishell.app.monitor.JobCounts
import com.ishell.app.monitor.MonitorFormat
import com.ishell.app.monitor.MonitorViewModel
import com.ishell.app.monitor.OutputState
import com.ishell.app.monitor.TrackFields
import com.ishell.app.ui.components.BlockRow
import com.ishell.app.ui.components.DotBar
import com.ishell.app.ui.components.DotCell
import com.ishell.app.ui.components.DotLeader
import com.ishell.app.ui.components.DotSparkline
import com.ishell.app.ui.components.FirstThatFits
import com.ishell.app.ui.components.FitText
import com.ishell.app.ui.components.GrowingStack
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.charsWidth
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.player.monitor.MeterFrame
import com.ishell.player.monitor.MonitorMeterDisplay
import com.ishell.player.monitor.PlaybackProbe
import com.ishell.player.monitor.StereoLevels
import com.ishell.player.monitor.WaveformWindow

/**
 * Mode `7` — `monitor` (docs/design.md §6.7, `07-monitor.png`): the audio of
 * the last 30 s, its levels, the file, the output path and the app's
 * background jobs. The look is inspired by btop's (dot graphs, block meters).
 *
 * Collecting the flows here, lifecycle-aware, is what makes anything be
 * measured at all: when this leaves the screen every sampler and the PCM
 * capture stop. The ~10 Hz meter frame is only read while drawing, or behind
 * a `derivedStateOf`, so it never recomposes the rest. For the same reason
 * this takes only the three player fields it shows, not the whole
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
    val minFieldsWidth = charsWidth(FIELDS_MIN_CHARS, FIELD_DELTA) + PANE_SIDES
    val levelsTrackOutput: @Composable (width: Dp) -> Unit = { width ->
        LevelsPane(meter, Modifier.fillMaxWidth())
        if ((width - gap) / 2 >= minFieldsWidth) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                TrackPane(title, fields, Modifier.weight(TRACK_WEIGHT).fillMaxHeight())
                OutputPane(output, Modifier.weight(2f - TRACK_WEIGHT).fillMaxHeight())
            }
        } else {
            TrackPane(title, fields, Modifier.fillMaxWidth())
            OutputPane(output, Modifier.fillMaxWidth())
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth > maxHeight
        val top = density.space(if (isWide) 8.dp else 16.dp)
        val bottom = density.space(8.dp)
        val viewport = maxHeight - top - bottom
        val width = maxWidth - 16.dp
        val padding = Modifier.padding(top = top, start = 8.dp, end = 8.dp, bottom = bottom)
        if (isWide) {
            // Fits a 360dp-high phone without scrolling: `audio` over `jobs` (which scrolls by
            // itself when it's long), and the other three. Only a large `font` scrolls the right side.
            Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = padding) {
                Column(Modifier.weight(1f).height(viewport), verticalArrangement = Arrangement.spacedBy(gap)) {
                    AudioPane(meter, fields.fmt, Modifier.fillMaxWidth().weight(1f))
                    JobsPane(jobs, onKill, Modifier.fillMaxWidth().heightIn(max = viewport * JOBS_MAX_SHARE), dense = true)
                }
                Column(
                    Modifier.weight(WIDE_RIGHT_WEIGHT).heightIn(max = viewport).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) { levelsTrackOutput((width - gap) * (WIDE_RIGHT_WEIGHT / (1f + WIDE_RIGHT_WEIGHT))) }
            }
        } else {
            Box(Modifier.verticalScroll(rememberScrollState()).then(padding)) {
                GrowingStack(viewport = viewport, growing = 0, minGrowing = AUDIO_MIN_HEIGHT, gap = gap) {
                    AudioPane(meter, fields.fmt, Modifier.fillMaxSize())
                    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                        levelsTrackOutput(width)
                        JobsPane(jobs, onKill, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** Landscape: the right column is a little wider, for `track` and `output` side by side; `jobs` never takes most of the left one. */
private const val WIDE_RIGHT_WEIGHT = 1.3f
private const val JOBS_MAX_SHARE = 0.45f

/** `audio` still reads as a graph at this height; under it, the screen scrolls instead. */
private val AUDIO_MIN_HEIGHT = 120.dp

private fun textStyle(color: Color, size: TextUnit, align: TextAlign = TextAlign.Unspecified, weight: FontWeight? = null) =
    TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = size, textAlign = align, fontWeight = weight)

@Composable
private fun Line(text: AnnotatedString, modifier: Modifier = Modifier, sizeDelta: Int = 0) {
    BasicText(
        text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = textStyle(IshellTheme.tokens.fg, IshellTheme.density.textSp(sizeDelta)),
    )
}

/** The text a pane carries in its top-right corner: the first of [options] that fits beside the label, or nothing. */
@Composable
private fun Corner(vararg options: AnnotatedString) = FitText(
    options.asList(),
    textStyle(IshellTheme.tokens.fg, IshellTheme.density.textSp(CORNER_DELTA)),
    Modifier.padding(top = 1.dp, end = 8.dp),
    keepLast = false,
)

private const val CORNER_DELTA = -2

// --- Audio ------------------------------------------------------------------

/** The last 30 s mirrored around the middle, newest at the right, on a grid of dots; the color steps away from the middle. */
@Composable
private fun AudioPane(meter: State<MeterFrame>, fmt: String, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Pane(
        label = "audio · ${WaveformWindow.SECONDS}s",
        contentDescription = "áudio dos últimos ${WaveformWindow.SECONDS} segundos, $fmt",
        quietLabel = true,
        cornerContent = { Corner(AnnotatedString(fmt.replace(" ", " · "))) },
        cornerYields = true,
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val columns = (maxWidth / DotCell.WIDTH).toInt() * DotGrid.COLUMNS
                // An even number of cells, so the middle falls between two of them.
                val halfRows = (maxHeight / DotCell.HEIGHT).toInt() / 2 * DotGrid.ROWS
                val colors = listOf(tokens.deep, tokens.accent2, tokens.accent, tokens.ok)
                // Only changes when some dot does: the canvas isn't redrawn at the meter's 10 Hz.
                val heights = remember(meter, columns, halfRows) {
                    derivedStateOf { DotGrid.waveform(meter.value.waveform, columns, halfRows) }
                }
                val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
                val points = remember(columns, halfRows) { Array(colors.size) { FloatArray(columns * halfRows * 4) } }
                Canvas(
                    Modifier
                        .align(Alignment.Center)
                        .width(DotCell.WIDTH * (columns / DotGrid.COLUMNS))
                        .height(DotCell.HEIGHT * (halfRows * 2 / DotGrid.ROWS))
                        // Kept as a texture: otherwise every frame of the rest of the screen's animation
                        // draws these thousands of dots again, doubling the render thread's work.
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                ) {
                    with(DotCell) {
                        val counts = IntArray(colors.size)
                        heights.value.forEachIndexed { column, height ->
                            val x = dotX(column)
                            for (row in 0 until height) {
                                val band = DotGrid.band(row, halfRows)
                                val target = points[band]
                                var n = counts[band]
                                target[n++] = x
                                target[n++] = dotY(halfRows - 1 - row)
                                target[n++] = x
                                target[n++] = dotY(halfRows + row)
                                counts[band] = n
                            }
                        }
                        val base = DotGrid.baseline(heights.value)
                        val basePoints = FloatArray(base.size * 2) { if (it % 2 == 0) dotX(base[it / 2]) else size.height / 2 }
                        drawDots(basePoints, basePoints.size, tokens.faint, paint)
                        colors.forEachIndexed { band, color -> drawDots(points[band], counts[band], color, paint) }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(top = density.space(4.dp))) {
                val axis = textStyle(tokens.faint, density.textSp(-2))
                BasicText("−${WaveformWindow.SECONDS}s", Modifier.align(Alignment.CenterStart), style = axis)
                BasicText("−${WaveformWindow.SECONDS / 2}s", Modifier.align(Alignment.Center), style = axis)
                BasicText("now", Modifier.align(Alignment.CenterEnd), style = axis)
            }
        }
    }
}

// --- Levels -----------------------------------------------------------------

@Composable
private fun LevelsPane(meter: State<MeterFrame>, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    Pane(
        label = "levels",
        contentDescription = "níveis de áudio, esquerda e direita",
        quietLabel = true,
        cornerContent = {
            val rms by remember(meter) { derivedStateOf { MonitorFormat.rms(meter.value.levels?.rmsDb) } }
            val peak by remember(meter) { derivedStateOf { MonitorFormat.peak(meter.value.levels?.peakDb) } }
            fun text(withRms: Boolean) = buildAnnotatedString {
                val key = SpanStyle(color = tokens.dim)
                if (withRms) {
                    withStyle(key) { append("rms ") }
                    append(rms.removePrefix("rms "))
                    withStyle(key) { append(" · ") }
                }
                withStyle(key) { append("peak ") }
                append(peak.removePrefix("peak "))
            }
            Corner(text(withRms = true), text(withRms = false))
        },
        cornerYields = true,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(IshellTheme.density.space(2.dp))) {
            LevelRow("L", meter) { it.leftDb }
            LevelRow("R", meter) { it.rightDb }
        }
    }
}

@Composable
private fun LevelRow(side: String, meter: State<MeterFrame>, db: (StereoLevels) -> Float) {
    val tokens = IshellTheme.tokens
    val size = IshellTheme.density.textSp()
    val percent by remember(meter) { derivedStateOf { MonitorFormat.level(meter.value.levels?.let(db)) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(side, Modifier.width(charsWidth(2)), style = textStyle(tokens.accent, size, weight = FontWeight.Bold))
        Canvas(Modifier.weight(1f).height(LEVEL_BLOCK)) {
            val cells = (this.size.width / LEVEL_PITCH.toPx()).toInt().coerceAtLeast(1)
            // Whatever is left over widens the gaps, so the meter ends exactly at its edge.
            val block = LEVEL_BLOCK.toPx()
            val pitch = if (cells > 1) (this.size.width - block) / (cells - 1) else 0f
            val lit = BlockMeter.lit(meter.value.levels?.let { StereoLevels.fraction(db(it)) } ?: 0f, cells)
            repeat(cells) { index ->
                val color = when {
                    index >= lit -> tokens.surface
                    else -> when (BlockMeter.zone(index, cells)) {
                        BlockMeter.Zone.Ok -> tokens.ok
                        BlockMeter.Zone.Warn -> tokens.warn
                        BlockMeter.Zone.Err -> tokens.err
                    }
                }
                drawRect(color, topLeft = Offset(index * pitch, 0f), size = Size(block, block))
            }
        }
        BasicText(percent, Modifier.width(charsWidth(5)), maxLines = 1, style = textStyle(tokens.fg, size, TextAlign.End))
    }
}

private val LEVEL_PITCH = 8.2.dp
private val LEVEL_BLOCK = 7.2.dp

// --- Track and output -------------------------------------------------------

/** These two share a row, so on a narrow phone their values are one size down (as on the board). */
private const val FIELD_DELTA = -1

/** The widest key of each pane (`acoustid`, `latency`) plus one character of space before the values. */
private const val TRACK_KEY_CHARS = 9
private const val OUTPUT_KEY_CHARS = 8

/** Out of 2: the few dp more than half that let `acoustid` + a space + `44.1k 16b st` fit on a 360dp screen. */
private const val TRACK_WEIGHT = 1.02f

/** With less room than this for a key and its value, `track` and `output` go one under the other. */
private const val FIELDS_MIN_CHARS = 17

/** A pane's own padding, both sides. */
private val PANE_SIDES = 16.dp

/** Padded with spaces, not to a dp width: the gap is then a whole character at any font size. */
@Composable
private fun FieldKey(key: String, chars: Int) = BasicText(
    key.padEnd(chars),
    softWrap = false,
    maxLines = 1,
    style = textStyle(IshellTheme.tokens.accent, IshellTheme.density.textSp(FIELD_DELTA), weight = FontWeight.Bold),
)

@Composable
private fun Field(key: String, value: String, color: Color = IshellTheme.tokens.fg, keyChars: Int = TRACK_KEY_CHARS) {
    Row {
        FieldKey(key, keyChars)
        BasicText(value, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(color, IshellTheme.density.textSp(FIELD_DELTA)))
    }
}

@Composable
private fun TrackPane(title: String?, fields: TrackFields, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    val name = title ?: MonitorFormat.UNKNOWN
    val mbid = MonitorFormat.tag(fields.hasMbid)
    val acoustid = MonitorFormat.tag(fields.hasAcoustId)
    Pane(
        label = "track · $name",
        // `Pane` lowercases its labels; a track title keeps its own case.
        labelText = AnnotatedString("track · $name"),
        quietLabel = true,
        contentDescription = "faixa $name: codec ${fields.codec}, rate ${fields.rate}, fmt ${fields.fmt}, size ${fields.size}, " +
            "mbid $mbid, acoustid $acoustid",
        modifier = modifier,
    ) {
        Column {
            Field("codec", fields.codec)
            Field("rate", fields.rate)
            Field("fmt", fields.fmt)
            Field("size", fields.size)
            Field("mbid", mbid, if (fields.hasMbid) tokens.ok else tokens.faint)
            Field("acoustid", acoustid, if (fields.hasAcoustId) tokens.ok else tokens.faint)
        }
    }
}

@Composable
private fun OutputPane(state: OutputState, modifier: Modifier) {
    val tokens = IshellTheme.tokens
    val route = state.output.route?.token ?: MonitorFormat.UNKNOWN
    val latency = MonitorFormat.latency(state.output.latencyMs)
    val buffer = MonitorFormat.buffer(state.bufferAheadMs)
    val cpu = MonitorFormat.cpu(state.cpuPercent)
    val battery = MonitorFormat.battery(state.battery)
    Pane(
        label = "output",
        quietLabel = true,
        contentDescription = "saída $route: latency $latency, buffer $buffer, cpu $cpu, bat $battery",
        modifier = modifier,
    ) {
        Column {
            // The route is what can change: the fixed steps before it are the first to go.
            val steps = listOf("media3", "track")
            FitText(
                (0..steps.size).map { dropped ->
                    buildAnnotatedString {
                        steps.drop(dropped).forEach { step ->
                            append(step)
                            withStyle(SpanStyle(color = tokens.faint)) { append("→") }
                        }
                        withStyle(SpanStyle(color = tokens.accent)) { append(route) }
                    }
                },
                textStyle(tokens.fg, IshellTheme.density.textSp(FIELD_DELTA)),
            )
            Field("latency", latency, keyChars = OUTPUT_KEY_CHARS)
            GraphField("buffer", buffer) {
                BlockRow(BlockMeter.buffer(state.bufferAheadMs, PlaybackProbe.targetBufferMs), BlockMeter.BUFFER_BLOCKS, tokens.accent)
            }
            GraphField("cpu", cpu) { DotSparkline(state.cpuHistory, DotGrid.BAR_CELLS, tokens.ok) }
            Field("bat", battery, keyChars = OUTPUT_KEY_CHARS)
        }
    }
}

/** A key, a small graph (if there's room for it) and the value at the right edge. */
@Composable
private fun GraphField(key: String, value: String, graph: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        FieldKey(key, OUTPUT_KEY_CHARS)
        FirstThatFits(listOf(graph), Modifier.weight(1f))
        BasicText(
            value,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle(IshellTheme.tokens.fg, IshellTheme.density.textSp(FIELD_DELTA), TextAlign.End),
        )
    }
}

// --- Jobs -------------------------------------------------------------------

@Composable
private fun JobsPane(jobs: List<JobRow>, onKill: (Int) -> Unit, modifier: Modifier, /** Landscape: short rows, and no summary line (the echo line has it). */ dense: Boolean = false) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Pane(
        label = "jobs",
        accentBorder = true,
        quietLabel = true,
        cornerContent = {
            Corner(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = tokens.dim)) { append("hold ") }
                    withStyle(SpanStyle(color = tokens.err)) { append(":kill") }
                },
            )
        },
        cornerYields = true,
        modifier = modifier,
    ) {
        BoxWithConstraints {
            // The percentage says the same as its bar, so the bar gives way to the job's name.
            val fixed = charsWidth(JOB_ID_CHARS + JOB_STATE_CHARS + JOB_PERCENT_CHARS) + JOB_GAPS
            val showBar = maxWidth - fixed - DotCell.WIDTH * DotGrid.BAR_CELLS >= charsWidth(JOB_MIN_CHARS)
            Column(if (dense) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
                val header = textStyle(tokens.faint, density.textSp())
                JobCells(
                    showBar,
                    id = { BasicText("id", it, style = header.copy(textAlign = TextAlign.End)) },
                    job = { BasicText("job", it, style = header) },
                    state = { BasicText("state", it, style = header) },
                    bar = { Spacer(it) },
                    percent = { BasicText("%", it, style = header.copy(textAlign = TextAlign.End)) },
                )
                jobs.forEach { job -> JobRowView(job, if (dense) DENSE_JOB_ROW else density.minLineHeightDp.dp, showBar, onKill = { onKill(job.id) }) }
                if (!dense) Line(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = tokens.dim)) { append("${MonitorFormat.jobsActive(jobs)} · ") }
                        append(JobCounts.of(jobs).total.toString())
                    },
                    Modifier.align(Alignment.End),
                    sizeDelta = CORNER_DELTA,
                )
            }
        }
    }
}

private val DENSE_JOB_ROW = 24.dp

private const val JOB_ID_CHARS = 3
private const val JOB_STATE_CHARS = 5
private const val JOB_PERCENT_CHARS = 4
private val JOB_GAPS = 14.dp

/** The name's least room beside the bar. */
private const val JOB_MIN_CHARS = 10

@Composable
private fun JobRowView(job: JobRow, minHeight: Dp, showBar: Boolean, onKill: () -> Unit) {
    val tokens = IshellTheme.tokens
    val size = IshellTheme.density.textSp()
    val percent = job.percent?.toString() ?: MonitorFormat.UNKNOWN
    val textColor = if (job.state == JobState.Done) tokens.dim else tokens.fg
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .combinedClickable(onClick = {}, onLongClick = onKill)
            .clearAndSetSemantics {
                contentDescription = "job ${job.id}, ${job.kind.label}, ${job.state.token}, $percent%"
                onLongClick(label = "parar o job") { onKill(); true }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        JobCells(
            showBar,
            id = { BasicText(job.id.toString(), it, maxLines = 1, style = textStyle(tokens.dim, size, TextAlign.End)) },
            job = { BasicText(job.kind.label, it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(textColor, size)) },
            state = { BasicText(job.state.token, it, maxLines = 1, style = textStyle(MonitorFormat.stateColor(job.state, tokens), size)) },
            bar = {
                when (job.state) {
                    JobState.Wait -> DotLeader(DotGrid.BAR_CELLS, tokens.faint, it)
                    else -> DotBar(DotGrid.progress(job.percent), DotGrid.BAR_CELLS, if (job.state == JobState.Run) tokens.ok else tokens.deep, tokens.surface, it)
                }
            },
            percent = { BasicText(percent, it, maxLines = 1, style = textStyle(textColor, size, TextAlign.End)) },
        )
    }
}

/** The jobs table's columns, for the header and every row. */
@Composable
private fun JobCells(
    showBar: Boolean,
    id: @Composable (Modifier) -> Unit,
    job: @Composable (Modifier) -> Unit,
    state: @Composable (Modifier) -> Unit,
    bar: @Composable (Modifier) -> Unit,
    percent: @Composable (Modifier) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        id(Modifier.width(charsWidth(JOB_ID_CHARS)))
        job(Modifier.padding(start = 6.dp).weight(1f))
        state(Modifier.width(charsWidth(JOB_STATE_CHARS) + 8.dp))
        if (showBar) bar(Modifier.width(DotCell.WIDTH * DotGrid.BAR_CELLS))
        percent(Modifier.width(charsWidth(JOB_PERCENT_CHARS)))
    }
}
