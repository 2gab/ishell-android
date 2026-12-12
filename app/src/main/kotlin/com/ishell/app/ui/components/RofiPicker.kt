// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme

/** Optional track header atop a [RofiPicker] (docs/design.md §5.1) — a pixel cover plus `título` / `artista · álbum · duração`. */
data class RofiPickerContext(
    val title: String,
    val detail: String?,
    val coverArt: ByteArray?,
    val coverSeed: Int,
)

/** One footer chip (docs/design.md §5.1), e.g. `[↵ escolher]`/`[esc fechar]` — label text is caller-configurable. */
data class RofiPickerChip(val label: String, val onClick: () -> Unit)

/** One selectable row's data, for callers that just need a plain filterable list (see [RofiPickerList]). */
data class RofiPickerItem(val id: String, val label: String, val trailing: String? = null)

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
 * an optional [context] header, caller-supplied [content] (a filterable
 * list, a name field, or a bespoke menu), and an optional footer of
 * [chips] plus the [equivalentCommand] caption in `faint`
 * (`"= :add-to road-trip"`).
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(onClick = onDismiss)
            .semantics { contentDescription = title },
    ) {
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
                    style = TextStyle(color = tokens.panelOpaque, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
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

            if (chips.isNotEmpty() || equivalentCommand != null) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    if (chips.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            chips.forEach { chip ->
                                BasicText(
                                    text = "[${chip.label}]",
                                    modifier = Modifier
                                        .clickable(onClick = chip.onClick)
                                        .semantics { contentDescription = chip.label },
                                    style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                                )
                            }
                        }
                    }
                    equivalentCommand?.let {
                        BasicText(
                            text = "= $it",
                            modifier = Modifier.padding(top = if (chips.isNotEmpty()) 4.dp else 0.dp),
                            style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
                        )
                    }
                }
            }
        }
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
                style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
            context.detail?.let {
                BasicText(
                    text = it,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp),
                    style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
                )
            }
        }
    }
}

/**
 * The `›`-prefixed filter/name text field (docs/design.md §5.1) shared by
 * every [RofiPicker] that needs typed text — a filter query or a new name.
 * Grabs focus as soon as it's composed, which is what brings up the system
 * keyboard; a picker that never includes this field never does ("o filtro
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
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BasicText("› ", style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty() && placeholder != null) {
                BasicText(placeholder, style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .focusRequester(focusRequester)
                    .semantics { this.contentDescription = contentDescription },
                textStyle = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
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
            style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
        trailing?.let {
            BasicText(
                text = it,
                modifier = Modifier.padding(start = 8.dp),
                style = TextStyle(color = if (selected) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
        }
    }
}

/** A plain filterable list body for a [RofiPicker] — [filterQuery] narrows [items] via [matchesRofiFilter]. */
@Composable
fun RofiPickerList(
    items: List<RofiPickerItem>,
    onSelect: (RofiPickerItem) -> Unit,
    modifier: Modifier = Modifier,
    filterQuery: String = "",
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val filtered = items.filter { matchesRofiFilter(filterQuery, it.label) }
    Column(modifier = modifier) {
        if (filtered.isEmpty()) {
            BasicText("nada encontrado", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        } else {
            filtered.forEach { item ->
                RofiPickerRow(label = item.label, trailing = item.trailing, onClick = { onSelect(item) })
            }
        }
    }
}
