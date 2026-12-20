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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ishell.app.command.Echo
import com.ishell.app.stats.HeatmapGrid
import com.ishell.app.stats.LibraryTarget
import com.ishell.app.stats.SkippedRow
import com.ishell.app.stats.StatsClock
import com.ishell.app.stats.StatsController
import com.ishell.app.stats.StatsFormat
import com.ishell.app.stats.StatsMath
import com.ishell.app.stats.StatsPeriod
import com.ishell.app.stats.StatsSnapshot
import com.ishell.app.stats.StatsTopKind
import com.ishell.app.stats.StatsUiState
import com.ishell.app.stats.TopRow
import com.ishell.app.ui.components.BlockMeterBar
import com.ishell.app.ui.components.DenseRows
import com.ishell.app.ui.components.DotCell
import com.ishell.app.ui.components.DotColumns
import com.ishell.app.ui.components.FirstThatFits
import com.ishell.app.ui.components.FitText
import com.ishell.app.ui.components.GrowingStack
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.charsWidth
import com.ishell.app.ui.components.lineHeightDp
import com.ishell.app.ui.components.paneVerticalChrome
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
 * `totals`, the listening heatmap, `top`, `by hour`, and `playlists · git`
 * beside `mais puladas`. In portrait `by hour` takes the height the others
 * leave; landscape has two columns that fit a 360dp-high phone without
 * scrolling: the buttons, the heatmap (52 weeks) and `totals` | `top` beside
 * `by hour`, over the last two panes ([WideStats]).
 *
 * Everything shown comes from [StatsUiState.snapshot]; before the first load
 * ends (and with no history) the same panes are drawn empty.
 */
@Composable
fun StatsMode(
    state: StatsUiState,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onCycleTop: () -> Unit,
    onOpen: (LibraryTarget?) -> Unit,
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
        val top = density.space(if (isWide) 8.dp else 16.dp)
        val bottom = density.space(8.dp)
        val viewport = maxHeight - top - bottom
        val width = maxWidth - 16.dp
        val minHalfWidth = charsWidth(HALF_PANE_MIN_CHARS) + 16.dp
        // Landscape fits by itself; it only scrolls with a `font` too large for the screen.
        Box(Modifier.verticalScroll(rememberScrollState()).padding(top = top, start = 8.dp, end = 8.dp, bottom = bottom)) {
            if (isWide) {
                DenseRows {
                    WideStats(state, clock.today, firstDayOfWeek, viewport, gap, onSelectPeriod, onCycleTop, onOpen, onEcho)
                }
            } else {
                GrowingStack(viewport = viewport, growing = 4, minGrowing = BY_HOUR_MIN_HEIGHT, gap = gap) {
                    PeriodButtons(state.period, clock.today, onSelectPeriod)
                    TotalsPane(snapshot, clock.today, firstDayOfWeek, Modifier.fillMaxWidth())
                    HeatmapPane(snapshot, clock.today, HeatmapGrid.PORTRAIT_WEEKS, firstDayOfWeek, onEcho, Modifier.fillMaxWidth())
                    TopPane(state.topKind, snapshot, onCycleTop, onOpen, Modifier.fillMaxWidth())
                    ByHourPane(snapshot, onEcho, Modifier.fillMaxSize())
                    if ((width - gap) / 2 >= minHalfWidth) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            GitPane(snapshot, Modifier.weight(1f).fillMaxHeight())
                            SkippedPane(snapshot, onOpen, Modifier.weight(1f).fillMaxHeight())
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                            GitPane(snapshot, Modifier.fillMaxWidth())
                            SkippedPane(snapshot, onOpen, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

/**
 * Landscape. The right column's nine rows (five of `top`, four of `mais
 * puladas`) share the height, from one text line each up to the portrait's
 * row; on the left, the period buttons take what the heatmap and `totals`
 * leave, up to the usual touch size (38dp on a 360dp-high phone).
 */
@Composable
private fun WideStats(
    state: StatsUiState,
    today: LocalDate,
    firstDayOfWeek: DayOfWeek,
    viewport: Dp,
    gap: Dp,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onCycleTop: () -> Unit,
    onOpen: (LibraryTarget?) -> Unit,
    onEcho: (Echo) -> Unit,
) {
    val snapshot = state.snapshot
    val chrome = paneVerticalChrome()
    val line = lineHeightDp(WIDE_DELTA)
    val rowCount = StatsController.TOP_LIMIT + StatsController.SKIPPED_LIMIT
    val rowHeight = ((viewport - gap - chrome * 2) / rowCount).coerceAtMost(denseRowHeight()).coerceAtLeast(line)
    CompositionLocalProvider(LocalWideRow provides rowHeight) {
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            GrowingStack(
                viewport = viewport,
                growing = 0,
                minGrowing = WIDE_BUTTON_MIN,
                gap = gap,
                modifier = Modifier.weight(WIDE_LEFT),
                maxGrowing = IshellDensity.MIN_TOUCH_DP.dp,
            ) {
                PeriodButtons(state.period, today, onSelectPeriod, Modifier.fillMaxSize())
                HeatmapPane(snapshot, today, HeatmapGrid.LANDSCAPE_WEEKS, firstDayOfWeek, onEcho, Modifier.fillMaxWidth())
                TotalsPane(snapshot, today, firstDayOfWeek, Modifier.fillMaxWidth())
            }
            Column(Modifier.weight(1f - WIDE_LEFT), verticalArrangement = Arrangement.spacedBy(gap)) {
                Row(Modifier.height(chrome + rowHeight * StatsController.TOP_LIMIT), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    TopPane(state.topKind, snapshot, onCycleTop, onOpen, Modifier.weight(WIDE_TOP).fillMaxHeight())
                    ByHourPane(snapshot, onEcho, Modifier.weight(1f - WIDE_TOP).fillMaxHeight())
                }
                Row(Modifier.height(chrome + rowHeight * StatsController.SKIPPED_LIMIT), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    GitPane(snapshot, Modifier.weight(1f).fillMaxHeight())
                    SkippedPane(snapshot, onOpen, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

/** The height of a row in landscape ([WideStats]), where text is also one size down; null in portrait. */
private val LocalWideRow = compositionLocalOf<Dp?> { null }

private const val WIDE_DELTA = -1
private const val WIDE_LEFT = 0.47f
private const val WIDE_TOP = 0.62f
private val WIDE_BUTTON_MIN = 36.dp

/** [portrait]'s text size offset there, [WIDE_DELTA] in landscape. */
@Composable
private fun rowDelta(portrait: Int = 0): Int = if (LocalWideRow.current == null) portrait else WIDE_DELTA

/** With less room than this for a key, its meter and the count, the last two panes go one under the other. */
private const val HALF_PANE_MIN_CHARS = 16

/** `by hour` still reads as a graph at this height; under it, the screen scrolls instead. */
private val BY_HOUR_MIN_HEIGHT = 130.dp

private fun textStyle(color: Color, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight? = null, align: TextAlign? = null) =
    TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = size, fontWeight = weight, textAlign = align ?: TextAlign.Unspecified)

/** The text a pane carries in its top-right corner: the first of [options] that fits beside the label, or nothing. */
@Composable
private fun Corner(vararg options: AnnotatedString) = FitText(
    options.asList(),
    textStyle(IshellTheme.tokens.dim, IshellTheme.density.textSp(-2)),
    Modifier.padding(top = 1.dp, end = 8.dp),
    keepLast = false,
)

// --- Period buttons ---------------------------------------------------------

@Composable
private fun PeriodButtons(active: StatsPeriod, today: LocalDate, onSelect: (StatsPeriod) -> Unit, modifier: Modifier = Modifier) {
    val wide = LocalWideRow.current != null
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.fillMaxWidth()) {
        StatsPeriod.entries.forEach { period ->
            PeriodButton(
                label = period.label(today),
                selected = period == active,
                onClick = { onSelect(period) },
                modifier = if (wide) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f).heightIn(min = IshellDensity.MIN_TOUCH_DP.dp),
            )
        }
    }
}

@Composable
private fun PeriodButton(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            // The board's active button: the 2dp `accent` border over a faint accent wash.
            Modifier
                .matchParentSize()
                .background(if (selected) lerp(tokens.panelOpaque, tokens.accent, 0.1f) else tokens.panel)
                .border(if (selected) 2.dp else 1.dp, if (selected) tokens.accent else tokens.border),
        )
        // In landscape the button is drawn shorter than a finger needs: what takes the touch is
        // this layer, which reaches into the gaps above and below without moving anything.
        Box(
            Modifier
                .matchParentSize()
                .reachingHeight(PERIOD_TOUCH_HEIGHT)
                .clickable(interactionSource = null, indication = null, onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = "período $label"
                    role = Role.Tab
                    this.selected = selected
                    onClick { onClick(); true }
                },
        )
        BasicText(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle(if (selected) tokens.accent else tokens.fg, IshellTheme.density.textSp()),
            autoSize = TextAutoSize.StepBased(minFontSize = IshellTheme.density.textSp(-4), maxFontSize = IshellTheme.density.textSp(), stepSize = 0.5.sp),
        )
    }
}

/** The touch target's floor for a [PeriodButton], however short it's drawn. */
private val PERIOD_TOUCH_HEIGHT = 48.dp

/** At least [height] tall, centered over the space it takes in the layout, which stays what it was. */
private fun Modifier.reachingHeight(height: Dp): Modifier = layout { measurable, constraints ->
    val taken = constraints.minHeight
    val placeable = measurable.measure(constraints.copy(minHeight = maxOf(taken, height.roundToPx()), maxHeight = maxOf(taken, height.roundToPx())))
    layout(placeable.width, taken) { placeable.place(0, (taken - placeable.height) / 2) }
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
    val wide = LocalWideRow.current != null
    val grid = remember(today, weeks, firstDayOfWeek) { HeatmapGrid(today, weeks, firstDayOfWeek) }
    val days = snapshot?.days.orEmpty()
    val maxMs = remember(grid, days) { grid.days().maxOfOrNull { days[it]?.listeningMs ?: 0L } ?: 0L }

    Pane(
        label = "listening · last $weeks weeks",
        accentBorder = true,
        quietLabel = true,
        // Landscape has no height to spare for a line of its own.
        cornerContent = if (wide) ({ FirstThatFits(listOf { HeatLegend(9.dp, Modifier.padding(top = 1.dp, end = 8.dp)) }) }) else null,
        cornerYields = true,
        contentDescription = "escuta nas últimas $weeks semanas; toque num dia para ver o tempo e os plays",
        modifier = modifier,
    ) {
        val weekdays = remember(grid) { grid.weekdayRows().map { (row, day) -> row to StatsFormat.weekdayLabel(day) } }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val gutter = charsWidth(weekdays.maxOf { it.second.length } + 1, sizeDelta = -2)
            val gridWidth = maxWidth - gutter
            val pitch = gridWidth / weeks
            val cell = pitch * 0.82f
            WeekdayLabels(weekdays, pitch, cell)
            Column(Modifier.padding(start = gutter)) {
                Canvas(
                    modifier = Modifier
                        .width(gridWidth)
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
                // The locale's longest month name, in monospace letters, plus a gap: labels closer than that are dropped.
                val longestMonth = remember { (1..12).maxOf { StatsFormat.monthLabel(it).length } }
                val labelWidth = charsWidth(longestMonth, sizeDelta = -2) + 8.dp
                val minGap = (labelWidth / pitch).toInt() + 1
                AxisLabels(
                    labels = grid.monthLabels(minGap).map { (column, month) -> column to StatsFormat.monthLabel(month) },
                    columns = grid.weeks,
                    color = tokens.faint,
                    modifier = Modifier.fillMaxWidth().padding(top = density.space(4.dp)),
                )
                if (!wide) HeatLegend(cell, Modifier.align(Alignment.End).padding(top = density.space(2.dp)))
            }
        }
    }
}

/** The days' names beside the grid, each centered on its row; one that would run into the previous isn't drawn. */
@Composable
private fun WeekdayLabels(labels: List<Pair<Int, String>>, pitch: Dp, cell: Dp) {
    val style = textStyle(IshellTheme.tokens.faint, IshellTheme.density.textSp(-2))
    Layout(content = { labels.forEach { (_, text) -> BasicText(text, maxLines = 1, style = style) } }) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        layout(placeables.maxOfOrNull { it.width } ?: 0, (pitch * 6 + cell).roundToPx()) {
            var lastCenter: Int? = null
            placeables.forEachIndexed { index, placeable ->
                val center = (pitch * labels[index].first + cell / 2).roundToPx()
                // Letters are about 0.75 of the line: at that distance they still don't touch.
                if (lastCenter?.let { center - it < placeable.height * 3 / 4 } == true) return@forEachIndexed
                placeable.place(0, center - placeable.height / 2)
                lastCenter = center
            }
        }
    }
}

/** `menos ■■■■ mais`: the four cell colors, empty first. */
@Composable
private fun HeatLegend(cell: Dp, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val style = textStyle(tokens.faint, IshellTheme.density.textSp(-2))
    val (less, more) = remember { StatsFormat.legend() }
    val size = cell.coerceAtMost(9.dp)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(less, style = style)
        (0..HeatmapGrid.LEVELS).forEach { Box(Modifier.size(size).background(heatColor(it, tokens))) }
        BasicText(more, style = style)
    }
}

/**
 * A row of labels, each starting at its column (one of [columns] across the
 * width) and pulled back inside the row when it would run off the end (`dec`, `23h`).
 * One that would touch the label before it isn't drawn.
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
            var end = 0
            placeables.forEachIndexed { index, placeable ->
                val x = (labels[index].first * width / columns).coerceAtMost(width - placeable.width).coerceAtLeast(0)
                if (index > 0 && x < end + 4.dp.roundToPx()) return@forEachIndexed
                placeable.place(x, 0)
                end = x + placeable.width
            }
        }
    }
}

// --- Totals -----------------------------------------------------------------

@Composable
private fun TotalsPane(snapshot: StatsSnapshot?, today: LocalDate, firstDayOfWeek: DayOfWeek, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val time = StatsFormat.totalTime(snapshot?.summary?.listeningMs ?: 0)
    val plays = (snapshot?.summary?.playCount ?: 0).toString()
    val perDay = StatsFormat.perDay(snapshot?.playsPerDay ?: 0.0)
    val streak = StatsFormat.streak(snapshot?.streak?.current ?: 0, snapshot?.streak?.best ?: 0)
    val new = StatsFormat.newTracks(snapshot?.newRecordings ?: 0)
    val versus = snapshot?.versus
    val versusLabel = snapshot?.let { StatsFormat.versusLabel(it.period, today) }.orEmpty()
    val days = snapshot?.days.orEmpty()
    val trend = remember(days, today, firstDayOfWeek) { StatsMath.dotHeights(StatsMath.weeklyMs(days, today, firstDayOfWeek)) }
    Pane(
        label = "totals",
        contentDescription = "totais: tempo $time, $plays plays, média $perDay, sequência $streak, novas $new" +
            versus?.let { ", $versusLabel ${it.percent}%" }.orEmpty(),
        quietLabel = true,
        cornerContent = versus?.let {
            {
                Corner(
                    *listOf("$versusLabel ", "").map { label ->
                        buildAnnotatedString {
                            append(label)
                            when {
                                it.percent > 0 -> withStyle(SpanStyle(color = tokens.ok)) { append("▲ ${it.percent}%") }
                                it.percent < 0 -> withStyle(SpanStyle(color = tokens.warn)) { append("▼ ${-it.percent}%") }
                                else -> append("0%")
                            }
                        }
                    }.toTypedArray(),
                )
            }
        },
        cornerYields = true,
        modifier = modifier,
    ) {
        val rowGap = if (LocalWideRow.current == null) IshellTheme.density.space(4.dp) else 0.dp
        Column(verticalArrangement = Arrangement.spacedBy(rowGap)) {
            val cells = listOf<@Composable (Modifier, Int) -> Unit>(
                { cell, _ -> TotalCell("time", time, "", cell) },
                { cell, key -> TotalCell("plays", plays, " · $perDay", cell, keyWidth = key) },
                { cell, _ -> TotalCell("streak", streak.substringBefore(" · "), " · " + streak.substringAfter(" · "), cell) },
                { cell, key -> TotalCell("new", new.substringBefore(" "), " " + new.substringAfter(" "), cell, keyWidth = key, noteColor = tokens.fg) },
            )
            BoxWithConstraints {
                // Two to a row, unless a number would be cut.
                val width = maxWidth
                val inPairs = width * (1f - TOTALS_LEFT) >= charsWidth(TOTALS_KEY_WIDTH - 1 + TOTALS_NUMBER_CHARS, totalsDelta())
                Column(verticalArrangement = Arrangement.spacedBy(rowGap)) {
                    if (inPairs) {
                        val char = charsWidth(1, totalsDelta())
                        val leftWidth = totalsLeftWidth(
                            width, char,
                            leftChars = TOTALS_KEY_WIDTH + maxOf(time.length, streak.length),
                            rightChars = TOTALS_KEY_WIDTH - 1 + maxOf("$plays · $perDay".length, new.length),
                        )
                        cells.chunked(2).forEach { (left, right) ->
                            Row {
                                left(Modifier.width(leftWidth).padding(end = char), TOTALS_KEY_WIDTH)
                                right(Modifier.weight(1f), TOTALS_KEY_WIDTH - 1)
                            }
                        }
                    } else {
                        cells.forEach { it(Modifier, TOTALS_KEY_WIDTH) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TotalCell("trend", "", "")
                DotColumns(trend, tokens.accent2, Modifier.weight(1f), emptyColor = tokens.border)
                BasicText(
                    "${StatsMath.TREND_WEEKS} sem",
                    modifier = Modifier.padding(start = 8.dp),
                    style = textStyle(tokens.faint, IshellTheme.density.textSp(-1)),
                )
            }
        }
    }
}

/** `time    412h`: the key in bold `accent`, padded (the font is monospace) so the values line up; [note] is the quieter part after the value, left out when there's no room for it. */
@Composable
private fun TotalCell(key: String, value: String, note: String, modifier: Modifier = Modifier, keyWidth: Int = TOTALS_KEY_WIDTH, noteColor: Color = IshellTheme.tokens.faint) {
    val tokens = IshellTheme.tokens
    fun text(note: String) = buildAnnotatedString {
        withStyle(SpanStyle(color = tokens.accent, fontWeight = FontWeight.Bold)) { append(key.padEnd(keyWidth)) }
        withStyle(SpanStyle(color = tokens.fg)) { append(value) }
        withStyle(SpanStyle(color = noteColor)) { append(note) }
    }
    FitText(listOf(text(note), text("")), modifier = modifier, style = textStyle(
        tokens.fg,
        IshellTheme.density.textSp(totalsDelta()),
    ))
}

/** Landscape: the size at which `14d · best 58` fits beside the other column. */
@Composable
private fun totalsDelta(): Int = if (LocalWideRow.current == null) 1 else WIDE_DELTA - 1

/** A number of plays. */
private const val TOTALS_NUMBER_CHARS = 4

/** `streak` plus a gap: the widest key. */
private const val TOTALS_KEY_WIDTH = 8

/** The left column's share: `48d · best 58` is longer than anything on the right. */
private const val TOTALS_LEFT = 0.54f

/**
 * The left column, a space ([char] wide) at its end included, so that nothing
 * in it touches the right one: its share, or more for a `108d · best 108`
 * if the right one can spare it.
 */
internal fun totalsLeftWidth(width: Dp, char: Dp, leftChars: Int, rightChars: Int): Dp {
    val share = width * TOTALS_LEFT
    val needed = char * (leftChars + 1)
    return if (needed > share && width - needed >= char * rightChars) needed else share
}

// --- Top --------------------------------------------------------------------

/** Dense rows, as on the board: a list row's 44dp would make these panes twice its height. */
@Composable
private fun denseRowHeight(): Dp = LocalWideRow.current ?: maxOf(if (IshellTheme.density.compact) 20.dp else 24.dp, lineHeightDp(1))

@Composable
private fun TopPane(
    kind: StatsTopKind,
    snapshot: StatsSnapshot?,
    onCycle: () -> Unit,
    onOpen: (LibraryTarget?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val rows = snapshot?.top?.get(kind).orEmpty()
    val first = rows.firstOrNull()?.playCount ?: 0
    Pane(
        label = "top ${kind.token}",
        labelText = buildAnnotatedString {
            append("top ·")
            StatsTopKind.entries.forEach {
                append(" ")
                withStyle(SpanStyle(color = if (it == kind) tokens.fg else tokens.faint)) { append(it.token) }
            }
        },
        quietLabel = true,
        contentDescription = "top ${kind.token}",
        onLabelClick = onCycle,
        labelClickDescription = "top ${kind.token}; tocar mostra top ${kind.next().token}",
        modifier = modifier,
    ) {
        BoxWithConstraints {
            val delta = rowDelta(1)
            val nameShare = topNameWeight() / (topNameWeight() + TOP_METER_WEIGHT)
            val showMeter = (maxWidth - charsWidth(8, delta)) * nameShare >= charsWidth(TOP_NAME_MIN_CHARS, delta)
            Column {
                // Always five rows, so the pane keeps its height with fewer (or no) entries.
                repeat(StatsController.TOP_LIMIT) { index -> TopRowView(index, rows.getOrNull(index), first, showMeter, onOpen) }
            }
        }
    }
}

/** The name's share of the row; the meter has [TOP_METER_WEIGHT]. */
@Composable
private fun topNameWeight(): Float = if (LocalWideRow.current == null) 0.4f else 1.1f

private const val TOP_METER_WEIGHT = 0.5f

/** With less room than this for the name, the meter goes away: the count says the same. */
private const val TOP_NAME_MIN_CHARS = 8

@Composable
private fun TopRowView(index: Int, row: TopRow?, firstCount: Int, showMeter: Boolean, onOpen: (LibraryTarget?) -> Unit) {
    val tokens = IshellTheme.tokens
    val delta = rowDelta(1)
    val wide = LocalWideRow.current != null
    val size = IshellTheme.density.textSp(delta)
    // A missing row (fewer than five, or no history) stays blank: no empty meter.
    if (row == null) {
        Spacer(Modifier.height(denseRowHeight()))
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(denseRowHeight())
            .clickable { onOpen(row.target) }
            .clearAndSetSemantics { contentDescription = "${row.label}, ${row.playCount} plays" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText("${index + 1}", Modifier.width(charsWidth(2, sizeDelta = delta)), style = textStyle(tokens.faint, size))
        BasicText(
            text = row.label,
            modifier = Modifier.weight(topNameWeight()).padding(end = if (wide) 4.dp else 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle(tokens.fg, size),
        )
        if (showMeter) BlockMeterBar(row.playCount, firstCount, if (index == 0) tokens.accent else tokens.deep, Modifier.weight(TOP_METER_WEIGHT))
        BasicText(
            text = row.playCount.toString(),
            modifier = Modifier.width(charsWidth(if (wide) 5 else 6, sizeDelta = delta)),
            maxLines = 1,
            style = textStyle(tokens.dim, size, align = TextAlign.End),
        )
    }
}

// --- By hour ----------------------------------------------------------------

/** `by hour`: 24 solid bars of the time heard, `cava`-like, as tall as the pane allows. */
@Composable
private fun ByHourPane(snapshot: StatsSnapshot?, onEcho: (Echo) -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val hours = snapshot?.hours ?: remember { (0..23).map { IshellCore.HourPlays(it, 0, 0) } }
    val max = hours.maxOf { it.listeningMs }
    val peak = StatsMath.peakHour(hours)
    Pane(
        label = "by hour",
        contentDescription = "tempo ouvido por hora do dia${peak?.let { ", pico às ${it}h" }.orEmpty()}; toque numa barra para ver a hora",
        quietLabel = true,
        cornerContent = peak?.let {
            {
                Corner(
                    buildAnnotatedString {
                        append("pico ")
                        withStyle(SpanStyle(color = tokens.fg)) { append("${it}h") }
                    },
                )
            }
        },
        cornerYields = true,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(hours) {
                        detectTapGestures { offset ->
                            val hour = (offset.x / (size.width / 24f)).toInt().coerceIn(0, 23)
                            val row = hours[hour]
                            val text = StatsFormat.hourEcho(hour, row.playCount, row.listeningMs)
                            onEcho(Echo(text, text.removePrefix(": ")))
                        }
                    },
            ) {
                val barPx = size.width / 24f * 0.8f
                // The last bar ends at the pane's edge, as the heatmap's last column does.
                val pitchPx = (size.width - barPx) / 23f
                val stubPx = 4.dp.toPx()
                hours.forEachIndexed { index, row ->
                    val barHeight = if (max > 0) (size.height * (row.listeningMs.toDouble() / max)).toFloat().coerceAtLeast(stubPx) else stubPx
                    val top = size.height - barHeight
                    // The heatmap's thirds: low bars stay `deep`, the others rise from it to `accent2` or, the busiest, `accent`.
                    val brush = when (HeatmapGrid.levelOf(row.listeningMs, max)) {
                        0 -> SolidColor(tokens.surface)
                        1 -> SolidColor(tokens.deep)
                        2 -> Brush.verticalGradient(listOf(tokens.accent2, tokens.deep), startY = top, endY = size.height)
                        else -> Brush.verticalGradient(listOf(tokens.accent, tokens.deep), startY = top, endY = size.height)
                    }
                    drawRect(brush, topLeft = Offset(index * pitchPx, top), size = Size(barPx, barHeight))
                }
            }
            AxisLabels(
                labels = (if (LocalWideRow.current == null) listOf(0, 6, 12, 18, 23) else listOf(0, 6, 12, 18)).map { it to "${it}h" },
                columns = 24,
                color = tokens.faint,
                modifier = Modifier.fillMaxWidth().padding(top = density.space(4.dp)),
            )
        }
    }
}

// --- Playlists and skips ----------------------------------------------------

/** `playlists · git`: the core also counts merges, left out here since nothing can make one yet. */
@Composable
private fun GitPane(snapshot: StatsSnapshot?, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val git = snapshot?.git
    val commits = git?.commits ?: 0
    val branches = git?.branches ?: 0
    val added = git?.added ?: 0
    val removed = git?.removed ?: 0
    val max = maxOf(commits, branches)
    Pane(
        label = "playlists · git",
        contentDescription = "playlists: $commits commits, $branches branches, $added faixas adicionadas, $removed removidas",
        quietLabel = true,
        modifier = modifier,
    ) {
        Column {
            GitRow("commit") {
                BlockMeterBar(commits, max, tokens.accent, Modifier.weight(1f))
                GitCount(commits)
            }
            GitRow("branch") {
                BlockMeterBar(branches, max, tokens.deep, Modifier.weight(1f))
                GitCount(branches)
            }
            GitRow("diff") {
                val size = IshellTheme.density.textSp(rowDelta())
                BasicText(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = tokens.ok)) { append("+$added") }
                        append(" ")
                        withStyle(SpanStyle(color = tokens.err)) { append("−$removed") }
                    },
                    maxLines = 1,
                    style = textStyle(tokens.fg, size),
                )
                Box(Modifier.weight(1f).padding(start = 6.dp), contentAlignment = Alignment.CenterEnd) {
                    FitText(listOf(AnnotatedString("faixas")), textStyle(tokens.faint, IshellTheme.density.textSp(-2)), keepLast = false)
                }
            }
        }
    }
}

@Composable
private fun GitRow(key: String, value: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(denseRowHeight()), verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            key,
            modifier = Modifier.width(charsWidth(7, rowDelta())),
            maxLines = 1,
            style = textStyle(IshellTheme.tokens.accent, IshellTheme.density.textSp(rowDelta()), weight = FontWeight.Bold),
        )
        value()
    }
}

@Composable
private fun GitCount(count: Int) = BasicText(
    count.toString(),
    modifier = Modifier.width(charsWidth(5, rowDelta())),
    maxLines = 1,
    style = textStyle(IshellTheme.tokens.fg, IshellTheme.density.textSp(rowDelta()), align = TextAlign.End),
)

@Composable
private fun SkippedPane(snapshot: StatsSnapshot?, onOpen: (LibraryTarget?) -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val rows = snapshot?.skipped
    val most = rows?.firstOrNull()?.skips ?: 0
    Pane(
        label = "mais puladas",
        contentDescription = if (rows?.isEmpty() == true) "mais puladas: nada pulado" else "mais puladas",
        quietLabel = true,
        cornerContent = { Corner(AnnotatedString("skips")) },
        cornerYields = true,
        modifier = modifier,
    ) {
        Column {
            // Always four rows, so the panes above don't move when the period changes.
            repeat(StatsController.SKIPPED_LIMIT) { index ->
                val row = rows?.getOrNull(index)
                when {
                    row != null -> SkippedRowView(row, most, onOpen)
                    index == 0 && rows != null -> Box(Modifier.height(denseRowHeight()), contentAlignment = Alignment.CenterStart) {
                        BasicText("nada pulado", style = textStyle(tokens.faint, IshellTheme.density.textSp(rowDelta())))
                    }
                    else -> Spacer(Modifier.height(denseRowHeight()))
                }
            }
        }
    }
}

@Composable
private fun SkippedRowView(row: SkippedRow, most: Int, onOpen: (LibraryTarget?) -> Unit) {
    val tokens = IshellTheme.tokens
    val size = IshellTheme.density.textSp(rowDelta())
    val cells = StatsMath.skipCells(row.skips, most)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(denseRowHeight())
            .clickable { onOpen(row.target) }
            .clearAndSetSemantics { contentDescription = "${row.label}, pulada ${row.skips} vezes" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            row.label,
            modifier = Modifier.weight(1f).padding(end = 6.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle(tokens.fg, size),
        )
        DotColumns(cells, tokens.warn, Modifier.width(DotCell.WIDTH * cells.size))
        BasicText(
            "×${row.skips}",
            modifier = Modifier.widthIn(min = charsWidth(4, sizeDelta = -1)),
            maxLines = 1,
            style = textStyle(tokens.warn, IshellTheme.density.textSp(-1), align = TextAlign.End),
        )
    }
}
