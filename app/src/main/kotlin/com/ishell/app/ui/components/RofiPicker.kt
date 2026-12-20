// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.flow.first

/** How much of the screen behind a [RofiPicker] its `bg`-colored scrim hides. */
private const val SCRIM_ALPHA = 0.7f

/** With less height than this (landscape, keyboard open), the footer gives its place to the rows: enter and `✕` still do what its chips do. */
private val FOOTER_MIN_HEIGHT = 260.dp

/** Optional track header atop a [RofiPicker] (docs/design.md §5.1) — a pixel cover plus `título` / `artista · álbum · duração`. */
data class RofiPickerContext(
    val title: String,
    val detail: String?,
    val coverArt: ByteArray?,
    val coverSeed: Int,
)

/**
 * One footer chip (docs/design.md §5.1 review item 2): a bordered box with a
 * boxed [key] glyph (`"↵"`, `"esc"`) plus [word] next to it — `primary` (the
 * confirm/`↵` action) renders in `accent`, everything else (`esc`/cancel) in
 * `dim`; `danger` (a destructive confirm, like mode `C`'s `↵ restaurar`)
 * renders in `err` instead.
 */
data class RofiPickerChip(
    val key: String,
    val word: String,
    val primary: Boolean = false,
    val danger: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * One row of a [RofiPickerEntryList]: [filterText] is what the picker's own
 * typed filter matches against (docs/design.md §5.1), [commandHint] is the
 * `:`-command this row is equivalent to (used to build a dynamic
 * `equivalentCommand`, e.g. `"add-to road-trip"`), [backgroundOverride]
 * replaces the usual first-row `selection` highlight for a row with its own
 * state to show (the playlist `⋯` menu's `apagar` row, mid-confirm), and
 * [content] renders the row's own label/trailing/glyph, receiving whether
 * it's the (always first) selected row so it can switch to `selectionText`.
 */
class RofiPickerEntry(
    val filterText: String,
    val commandHint: String? = null,
    val backgroundOverride: Color? = null,
    val onActivate: () -> Unit,
    val content: @Composable RowScope.(selected: Boolean) -> Unit,
)

/**
 * Case-insensitive substring match used by the picker's `›` filter field
 * (docs/design.md §5.1) — pure so it's unit-testable without Compose. A blank
 * [query] matches everything (the filter hasn't narrowed anything down yet).
 */
fun matchesRofiFilter(query: String, label: String): Boolean =
    query.isBlank() || label.contains(query, ignoreCase = true)

/**
 * The shared overlay shell for every "pick one of these" / "type a name"
 * interaction (docs/design.md §5.1, `rofi`-style): a darkened scrim, a
 * 2dp-`accent`-bordered panel with an accent title bar and `✕` close glyph,
 * an optional [context] header, caller-supplied [content] (usually a
 * [RofiPickerTextField] filter row followed by a [RofiPickerEntryList], or a
 * bespoke name-entry field), and an optional footer of [chips] plus the
 * [equivalentCommand] caption in `faint` (`"= :add-to road-trip"` — the
 * caller supplies the leading `:`, since a multi-command hint like
 * `"= :co · :rename · :dup · :delete!"` has none of its own).
 *
 * Dismisses on the system back gesture or a tap on the scrim outside the
 * panel; a tap *inside* the panel is swallowed (its own `clickable`) so it
 * never falls through to the scrim's dismiss handler.
 */
@Composable
fun RofiPicker(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    context: RofiPickerContext? = null,
    equivalentCommand: String? = null,
    chips: List<RofiPickerChip> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density

    BackHandler(onBack = onDismiss)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg.copy(alpha = SCRIM_ALPHA))
            .clickable(onClick = onDismiss)
            // A drag on the picker that nothing in it wanted isn't a swipe on the mode behind.
            .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume() } }
            .semantics { contentDescription = title },
    ) {
        val showFooter = maxHeight >= FOOTER_MIN_HEIGHT
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.92f)
                .heightIn(max = 480.dp)
                .clickable(onClick = {})
                .background(tokens.panelOpaque)
                .border(2.dp, tokens.accent),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.accent)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = title,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    style = TextStyle(color = tokens.panelOpaque, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .wrapContentSize(Alignment.Center)
                        .clickable(onClick = onDismiss)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "fechar"
                            role = Role.Button
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    PaneActionGlyphIcon(glyph = PaneActionGlyph.Close, color = tokens.panelOpaque, modifier = Modifier.size(12.dp))
                }
            }

            context?.let { RofiPickerContextHeader(it) }

            Column(modifier = Modifier.weight(1f, fill = false).padding(8.dp), content = content)

            if (showFooter && (chips.isNotEmpty() || equivalentCommand != null)) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    if (chips.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            chips.forEach { RofiPickerChipView(it) }
                        }
                    }
                    equivalentCommand?.let {
                        BasicText(
                            text = "= $it",
                            modifier = Modifier.padding(top = if (chips.isNotEmpty()) 6.dp else 0.dp),
                            style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RofiPickerChipView(chip: RofiPickerChip) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val color = when {
        chip.danger -> tokens.err
        chip.primary -> tokens.accent
        else -> tokens.dim
    }
    Row(
        modifier = Modifier
            .border(1.dp, color)
            .clickable(onClick = chip.onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics { contentDescription = "${chip.key} ${chip.word}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = chip.key,
            modifier = Modifier.border(1.dp, color).padding(horizontal = 4.dp, vertical = 1.dp),
            style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
        )
        BasicText(
            text = " ${chip.word}",
            style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
    }
}

@Composable
private fun RofiPickerContextHeader(context: RofiPickerContext) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TrackCover(coverArt = context.coverArt, seed = context.coverSeed, modifier = Modifier.size(40.dp))
        Column(modifier = Modifier.padding(start = 10.dp)) {
            BasicText(
                text = context.title,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
            context.detail?.let {
                BasicText(
                    text = it,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp),
                    style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
                )
            }
        }
    }
}

/**
 * The `›`-prefixed filter/name text field (docs/design.md §5.1) shared by
 * every [RofiPicker] that needs typed text — a filter query or a new name.
 * Grabs focus as soon as it's composed (unless `autoFocus = false`), which
 * is what brings up the system keyboard; a picker that never includes this field never does ("o filtro
 * abre o teclado só se o picker tiver campo de texto").
 *
 * The cursor is drawn with the accent color via [cursorBrush] — a true
 * block-shaped cursor (vs. the platform's thin line) isn't exposed by
 * `BasicTextField`'s public API, so this is an accepted visual
 * approximation of the mockups' terminal-style block cursor.
 */
@Composable
fun RofiPickerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    contentDescription: String = "filtro",
    onSubmit: (() -> Unit)? = null,
    /** `false` for a short list (mode `C`'s pickers): the field is there, but the keyboard only opens on a tap. */
    autoFocus: Boolean = true,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) focusRequester.requestFocus() }

    // Local TextFieldValue, not just mirroring `value`, so the *initial* selection can start
    // after any pre-filled text (docs/design.md §5.1 review: renaming/duplicating a playlist
    // pre-fills its current name, cursor belongs at the end, not before the first character) --
    // `remember` with no key runs once per composable entry, same lifetime as `focusRequester`
    // above. Typing afterwards updates this directly from the field's own onValueChange, same
    // as any other text field; nothing outside this composable ever pushes a different `value`
    // in except via that same typing, so this never drifts from the caller's state.
    var fieldValue by remember { mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length))) }

    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BasicText("› ", style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()))
        Box(modifier = Modifier.weight(1f)) {
            // 4dp clearance from the "› " prefix (same gap Triad.kt's own command field uses) --
            // without it the cursor at position 0 sits flush against the prefix glyph, reading as
            // overlapping the text/placeholder's first character (docs/design.md §5.1 review).
            if (fieldValue.text.isEmpty() && placeholder != null) {
                BasicText(
                    placeholder,
                    modifier = Modifier.padding(start = 4.dp),
                    style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                )
            }
            BasicTextField(
                value = fieldValue,
                onValueChange = { new ->
                    fieldValue = new
                    onValueChange(new.text)
                },
                modifier = Modifier
                    .padding(start = 4.dp)
                    .focusRequester(focusRequester)
                    .semantics { this.contentDescription = contentDescription },
                textStyle = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                singleLine = true,
                cursorBrush = SolidColor(tokens.accent),
                keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Done else ImeAction.Default),
                keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
            )
        }
    }
}

/** One 44dp-min row inside a [RofiPicker]'s [content] slot — `selection` background when [selected]. */
@Composable
fun RofiPickerRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    selected: Boolean = false,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val background = if (selected) tokens.selection else Color.Transparent
    val foreground = if (selected) tokens.selectionText else tokens.fg
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = label,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            modifier = Modifier.weight(1f),
            style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
        trailing?.let {
            BasicText(
                text = it,
                modifier = Modifier.padding(start = 8.dp),
                style = TextStyle(color = if (selected) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        }
    }
}

/**
 * Renders already-filtered [entries] (docs/design.md §5.1 review item 1): the
 * row at [selectedIndex] — the first one, unless the picker moves its own
 * highlight with the keyboard (mode `C`'s pickers) — is the selected row
 * (`selection` background, unless it supplies its own
 * [RofiPickerEntry.backgroundOverride]). There's no separate "highlight
 * without choosing" gesture on a touchscreen, so tapping
 * *any* row both selects and activates it in the same gesture, and a
 * picker's "↵ escolher" chip is just `entries.firstOrNull()?.onActivate`.
 * Filtering itself is the caller's job (via [matchesRofiFilter]) since the
 * same filtered list also drives that confirm chip and the dynamic
 * `equivalentCommand` hint.
 *
 * The rows scroll in the height the picker leaves them, and the selected one
 * is always in view: when the list opens, and when the highlight moves.
 */
@Composable
fun RofiPickerEntryList(entries: List<RofiPickerEntry>, modifier: Modifier = Modifier, selectedIndex: Int = 0) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    if (entries.isEmpty()) {
        BasicText("nada encontrado", modifier = modifier, style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()))
        return
    }
    PickerRows(entries.size, modifier, selectedIndex) { index ->
        val entry = entries[index]
        val selected = index == selectedIndex
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .background(entry.backgroundOverride ?: if (selected) tokens.selection else Color.Transparent)
                .clickable(onClick = entry.onActivate)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            entry.content(this, selected)
        }
    }
}

/** The scrolling rows of every picker, with the scrollbar beside them when they don't fit. */
@Composable
internal fun PickerRows(count: Int, modifier: Modifier = Modifier, selectedIndex: Int = 0, row: @Composable (index: Int) -> Unit) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 1).coerceAtLeast(0))
    LaunchedEffect(selectedIndex, count) {
        // Only once laid out is it known what fits.
        val layout = snapshotFlow { listState.layoutInfo }.first { it.totalItemsCount == count }
        val shown = layout.visibleItemsInfo.any {
            it.index == selectedIndex && it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset
        }
        if (selectedIndex in 0 until count && !shown) listState.scrollToItem(selectedIndex)
    }
    Box(modifier) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            items(count) { row(it) }
        }
        ScrollIndicator(listState, Modifier.matchParentSize().wrapContentWidth(Alignment.End))
    }
}
