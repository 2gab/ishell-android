// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.command.Echo
import com.ishell.app.stats.HeatmapGrid
import com.ishell.app.stats.StatsClock
import com.ishell.app.stats.StatsController
import com.ishell.app.stats.StatsFormat
import com.ishell.app.stats.StatsPeriod
import com.ishell.app.stats.StatsSnapshot
import com.ishell.app.stats.StatsTopKind
import com.ishell.app.stats.StatsUiState
import com.ishell.app.stats.TopRow
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.app.ui.theme.IshellTokens
import com.ishell.coreffi.IshellCore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Mode `8` — `stats` (docs/design.md §6.8, `08-stats.png`): period buttons,
 * the listening heatmap, `totals`, `top` and `by hour`. Portrait stacks them
 * as on the board (the wallpaper shows below); landscape follows the other
 * modes' pattern — the heatmap (52 weeks) across the whole width on top, and
 * below it two columns, `totals` + `top` | `by hour`.
 *
 * Everything shown comes from [StatsUiState.snapshot]; before the first load
 * ends (and with no history) the same panes are drawn empty.
 */
@Composable
fun StatsMode(
    state: StatsUiState,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onCycleTop: () -> Unit,
    onOpenTopRow: (TopRow) -> Unit,
    onEcho: (Echo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = IshellTheme.density
    val snapshot = state.snapshot
    val clock = snapshot?.clock ?: remember {
        val now = System.currentTimeMillis()
        StatsClock(now, StatsController.systemOffsetMinutes(now))
    }
    val firstDayOfWeek = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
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
            PeriodButtons(state.period, clock.today, onSelectPeriod)
            val weeks = if (isWide) HeatmapGrid.LANDSCAPE_WEEKS else HeatmapGrid.PORTRAIT_WEEKS
            HeatmapPane(snapshot, clock.today, weeks, firstDayOfWeek, onEcho, Modifier.fillMaxWidth())
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                        TotalsPane(snapshot, Modifier.fillMaxWidth())
                        TopPane(state.topKind, snapshot, onCycleTop, onOpenTopRow, Modifier.fillMaxWidth())
                    }
                    ByHourPane(snapshot, onEcho, Modifier.weight(1f).fillMaxHeight(), fillHeight = true)
                }
            } else {
                TotalsPane(snapshot, Modifier.fillMaxWidth())
                TopPane(state.topKind, snapshot, onCycleTop, onOpenTopRow, Modifier.fillMaxWidth())
                ByHourPane(snapshot, onEcho, Modifier.fillMaxWidth())
            }
        }
    }
}

private fun textStyle(color: Color, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight? = null, align: TextAlign? = null) =
    TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = size, fontWeight = weight, textAlign = align ?: TextAlign.Unspecified)

// --- Period buttons ---------------------------------------------------------

@Composable
private fun PeriodButtons(active: StatsPeriod, today: LocalDate, onSelect: (StatsPeriod) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        StatsPeriod.entries.forEach { period ->
            PeriodButton(
                label = period.label(today),
                selected = period == active,
                onClick = { onSelect(period) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PeriodButton(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    Box(
        modifier = modifier
            .heightIn(min = IshellDensity.MIN_TOUCH_DP.dp)
            // The board's active button: the 2dp `accent` border over a faint accent wash.
            .background(if (selected) lerp(tokens.panelOpaque, tokens.accent, 0.1f) else tokens.panel)
            .border(if (selected) 2.dp else 1.dp, if (selected) tokens.accent else tokens.border)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "período $label"
                role = Role.Tab
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, maxLines = 1, style = textStyle(if (selected) tokens.accent else tokens.fg, IshellTheme.density.textSp()))
    }
}

// --- Heatmap ----------------------------------------------------------------

/** Cell color for [HeatmapGrid.levelOf], the board's: `surface` for nothing heard, then `deepDark → deep → accent`. */
private fun heatColor(level: Int, tokens: IshellTokens): Color = when (level) {
    0 -> tokens.surface
    1 -> tokens.deepDark
    2 -> tokens.deep
    else -> tokens.accent
}

@Composable
private fun HeatmapPane(
    snapshot: StatsSnapshot?,
    today: LocalDate,
    weeks: Int,
    firstDayOfWeek: DayOfWeek,
    onEcho: (Echo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val grid = remember(today, weeks, firstDayOfWeek) { HeatmapGrid(today, weeks, firstDayOfWeek) }
    val days = snapshot?.days.orEmpty()
    val maxMs = remember(grid, days) { grid.days().maxOfOrNull { days[it]?.listeningMs ?: 0L } ?: 0L }

    Pane(
        label = "listening · last $weeks weeks",
        accentBorder = true,
        contentDescription = "escuta nas últimas $weeks semanas; toque num dia para ver o tempo e os plays",
        modifier = modifier,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fullWidth = maxWidth
            val pitch = fullWidth / weeks
            val cell = pitch * 0.82f
            Column {
                Canvas(
                    modifier = Modifier
                        .width(fullWidth)
                        .height(pitch * 6 + cell)
                        .pointerInput(grid, days) {
                            detectTapGestures { offset ->
                                val pitchPx = pitch.toPx()
                                val column = (offset.x / pitchPx).toInt()
                                val row = (offset.y / pitchPx).toInt()
                                if (column !in 0 until grid.weeks || row !in 0..6) return@detectTapGestures
                                val day = grid.dayAt(column, row) ?: return@detectTapGestures
                                val plays = days[day]
                                val text = StatsFormat.dayEcho(day, plays?.listeningMs ?: 0, plays?.playCount ?: 0)
                                onEcho(Echo(text, text.removePrefix(": ")))
                            }
                        },
                ) {
                    val pitchPx = pitch.toPx()
                    val cellPx = cell.toPx()
                    for (column in 0 until grid.weeks) {
                        for (row in 0..6) {
                            val day = grid.dayAt(column, row) ?: continue
                            val level = HeatmapGrid.levelOf(days[day]?.listeningMs ?: 0L, maxMs)
                            drawRect(heatColor(level, tokens), topLeft = Offset(column * pitchPx, row * pitchPx), size = Size(cellPx, cellPx))
                        }
                    }
                }
                val labelSize = density.textSp(-2)
                // The locale's longest month name, in monospace letters, plus a gap: labels closer than that are dropped.
                val longestMonth = remember { (1..12).maxOf { StatsFormat.monthLabel(it).length } }
                val labelWidth = with(androidx.compose.ui.platform.LocalDensity.current) { (labelSize.toDp() * 0.6f * longestMonth) + 8.dp }
                val minGap = (labelWidth / pitch).toInt() + 1
                AxisLabels(
                    labels = grid.monthLabels(minGap).map { (column, month) -> column to StatsFormat.monthLabel(month) },
                    columns = grid.weeks,
                    color = tokens.faint,
                    modifier = Modifier.fillMaxWidth().padding(top = density.space(6.dp)),
                )
            }
        }
    }
}

/**
 * A row of labels, each starting at its column (one of [columns] across the
 * width) and pulled back inside the row when it would run off the end (`dec`, `23h`).
 */
@Composable
private fun AxisLabels(labels: List<Pair<Int, String>>, columns: Int, color: Color, modifier: Modifier = Modifier) {
    val size = IshellTheme.density.textSp(-2)
    Layout(
        modifier = modifier,
        content = { labels.forEach { (_, text) -> BasicText(text, maxLines = 1, style = textStyle(color, size)) } },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
        val width = constraints.maxWidth
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val x = (labels[index].first * width / columns).coerceAtMost(width - placeable.width).coerceAtLeast(0)
                placeable.place(x, 0)
            }
        }
    }
}

// --- Totals -----------------------------------------------------------------

@Composable
private fun TotalsPane(snapshot: StatsSnapshot?, modifier: Modifier = Modifier) {
    val time = StatsFormat.totalTime(snapshot?.summary?.listeningMs ?: 0)
    val plays = (snapshot?.summary?.playCount ?: 0).toString()
    val streak = StatsFormat.streak(snapshot?.streak?.current ?: 0, snapshot?.streak?.best ?: 0)
    val new = StatsFormat.newTracks(snapshot?.newRecordings ?: 0)
    Pane(
        label = "totals",
        contentDescription = "totais: tempo $time, $plays plays, sequência $streak, novas $new",
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(IshellTheme.density.space(4.dp))) {
            Row {
                TotalCell("time", time, Modifier.weight(1f))
                TotalCell("plays", plays, Modifier.weight(1f))
            }
            Row {
                TotalCell("streak", streak, Modifier.weight(1f))
                TotalCell("new", new, Modifier.weight(1f))
            }
        }
    }
}

/** `time    412h`: the key in bold `accent`, padded (the font is monospace) so the values line up. */
@Composable
private fun TotalCell(key: String, value: String, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = tokens.accent, fontWeight = FontWeight.Bold)) { append(key.padEnd(TOTALS_KEY_WIDTH)) }
        withStyle(SpanStyle(color = tokens.fg)) { append(value) }
    }
    BasicText(text, modifier = modifier, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(tokens.fg, IshellTheme.density.textSp(1)))
}

/** `streak` plus a gap: the widest key. */
private const val TOTALS_KEY_WIDTH = 8

// --- Top --------------------------------------------------------------------

@Composable
private fun TopPane(
    kind: StatsTopKind,
    snapshot: StatsSnapshot?,
    onCycle: () -> Unit,
    onOpen: (TopRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = snapshot?.top?.get(kind).orEmpty()
    val first = rows.firstOrNull()?.playCount ?: 0
    Pane(
        label = "top ${kind.token}",
        contentDescription = "top ${kind.token}",
        onLabelClick = onCycle,
        labelClickDescription = "top ${kind.token}; tocar mostra top ${kind.next().token}",
        modifier = modifier,
    ) {
        Column {
            // Always five rows, so the pane keeps its height with fewer (or no) entries.
            repeat(StatsController.TOP_LIMIT) { index ->
                TopRowView(rows.getOrNull(index), isFirst = index == 0, firstCount = first, onOpen = onOpen)
            }
        }
    }
}

@Composable
private fun TopRowView(row: TopRow?, isFirst: Boolean, firstCount: Int, onOpen: (TopRow) -> Unit) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    // As on the board: dense rows (a list row's 44dp would make `top` twice the board's height).
    val rowHeight = if (density.compact) 20.dp else 24.dp
    val clickable = row?.let { Modifier.clickable { onOpen(it) } } ?: Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .then(clickable)
            .clearAndSetSemantics { if (row != null) contentDescription = "${row.label}, ${row.playCount} plays" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = row?.label.orEmpty(),
            modifier = Modifier.weight(0.42f).padding(end = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle(tokens.fg, density.textSp(1)),
        )
        val fraction = if (row != null && firstCount > 0) (row.playCount.toFloat() / firstCount).coerceIn(0f, 1f) else 0f
        // A missing row (fewer than five, or no history) stays blank: no empty bar track.
        Box(modifier = Modifier.weight(0.5f).height(8.dp).background(if (row != null) tokens.surface else Color.Transparent)) {
            if (fraction > 0f) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(if (isFirst) tokens.accent else tokens.deep))
            }
        }
        BasicText(
            text = row?.playCount?.toString().orEmpty(),
            modifier = Modifier.weight(0.12f),
            maxLines = 1,
            style = textStyle(tokens.dim, density.textSp(1), align = TextAlign.End),
        )
    }
}

// --- By hour ----------------------------------------------------------------

/**
 * `by hour`: 24 bars of counted plays. [fillHeight] (landscape) lets the bars
 * grow to the pane's height, so it lines up with `totals` + `top` beside it.
 */
@Composable
private fun ByHourPane(snapshot: StatsSnapshot?, onEcho: (Echo) -> Unit, modifier: Modifier = Modifier, fillHeight: Boolean = false) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val hours = snapshot?.hours ?: remember { (0..23).map { IshellCore.HourPlays(it, 0, 0) } }
    val max = hours.maxOf { it.playCount }
    Pane(
        label = "by hour",
        contentDescription = "plays por hora do dia; toque numa barra para ver a hora",
        modifier = modifier,
    ) {
        Column(modifier = if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fillHeight) Modifier.weight(1f).heightIn(min = BY_HOUR_HEIGHT) else Modifier.height(BY_HOUR_HEIGHT))
                    .pointerInput(hours) {
                        detectTapGestures { offset ->
                            val hour = (offset.x / (size.width / 24f)).toInt().coerceIn(0, 23)
                            val row = hours[hour]
                            val text = StatsFormat.hourEcho(hour, row.playCount, row.listeningMs)
                            onEcho(Echo(text, text.removePrefix(": ")))
                        }
                    },
            ) {
                val pitchPx = size.width / 24f
                val barPx = pitchPx * 0.8f
                val stubPx = 4.dp.toPx()
                hours.forEachIndexed { index, row ->
                    val barHeight = if (max > 0) (size.height * row.playCount / max).coerceAtLeast(stubPx) else stubPx
                    // Only the busiest hours (the heatmap's top level) light up in `accent`.
                    val color = when {
                        row.playCount == 0 -> tokens.surface
                        HeatmapGrid.levelOf(row.playCount.toLong(), max.toLong()) == HeatmapGrid.LEVELS -> tokens.accent
                        else -> tokens.deep
                    }
                    drawRect(color, topLeft = Offset(index * pitchPx, size.height - barHeight), size = Size(barPx, barHeight))
                }
            }
            AxisLabels(
                labels = listOf(0, 6, 12, 18, 23).map { it to "${it}h" },
                columns = 24,
                color = tokens.faint,
                modifier = Modifier.fillMaxWidth().padding(top = density.space(6.dp)),
            )
        }
    }
}

private val BY_HOUR_HEIGHT = 56.dp
