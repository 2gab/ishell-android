// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.config.ConfigOption
import com.ishell.app.config.ConfigOptions
import com.ishell.app.config.IshellConfig
import com.ishell.app.config.SaveState
import com.ishell.app.ui.components.PickerPreview
import com.ishell.app.ui.components.RofiPicker
import com.ishell.app.ui.components.RofiPickerChip
import com.ishell.app.ui.components.RofiPickerEntry
import com.ishell.app.ui.components.RofiPickerEntryList
import com.ishell.app.ui.components.RofiPickerTextField
import com.ishell.app.ui.components.ScrollIndicator
import com.ishell.app.ui.components.Stepper
import com.ishell.app.ui.components.ThemePaletteRow
import com.ishell.app.ui.components.charsWidth
import com.ishell.app.ui.components.matchesRofiFilter
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.flow.first

/** Keys are padded to this many columns so every `=` lines up (the font is monospaced), like a hand-aligned config.toml: the longest key plus one space. */
private val KEY_COLUMNS = ConfigOptions.all.maxOf { it.key.length } + 1

/** `[sobre]`'s place in the list, counting back from its end: only `✕ restaurar padrões` comes after it. */
private const val ABOUT_FROM_END = 2

/**
 * Mode `C` (config, docs/design.md §6.9, mockup `c1-config.png`): the
 * settings in [IshellConfig] as a config.toml-style list — `[look]`,
 * `[playlist]`, `[sobre]` — under a header with the file's path and its
 * save state. Stateless: every interaction is a callback, which the app
 * routes through `:set` so the echo shows the equivalent command.
 *
 * Choice rows (`chave = valor ›`) open a picker; numbers have a [Stepper];
 * booleans switch inline. `theme` shows the current theme's palette
 * strip next to its name.
 */
@Composable
fun ConfigMode(
    config: IshellConfig,
    saveState: SaveState,
    filePath: String,
    about: AboutInfo,
    /** `:about` (or a tap on the home's logo) asked for `[sobre]`: scrolls to it, then [onAboutShown]. */
    aboutRequested: Boolean,
    onAboutShown: () -> Unit,
    onOpenChoice: (ConfigOption.Choice<*>) -> Unit,
    onStep: (option: ConfigOption.Ranged, up: Boolean) -> Unit,
    onToggle: (option: ConfigOption.Toggle, on: Boolean) -> Unit,
    onRequestReset: () -> Unit,
    onRequestClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val listState = rememberLazyListState()
    LaunchedEffect(aboutRequested) {
        if (!aboutRequested) return@LaunchedEffect
        val items = snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        listState.scrollToItem(items - ABOUT_FROM_END)
        onAboutShown()
    }

    Column(
        modifier = modifier.padding(top = density.space(16.dp), start = 8.dp, end = 8.dp, bottom = density.space(8.dp)),
        verticalArrangement = Arrangement.spacedBy(density.space(12.dp)),
    ) {
        ConfigHeader(filePath = filePath, saveState = saveState)

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(tokens.panel)
                .border(2.dp, tokens.accent)
                .padding(start = 2.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
        ) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxSize()) {
                val stacked = maxWidth - 16.dp < charsWidth(KEY_COLUMNS + 2) + rowValueWidth()
                CompositionLocalProvider(LocalStackedRows provides stacked) {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        item { SectionHeader("look") }
                        item {
                            OptionChoiceRow(ConfigOptions.theme, config, onOpenChoice) {
                                ThemePaletteRow(tokens = tokens, modifier = Modifier.width(56.dp).padding(end = 8.dp))
                            }
                        }
                        item { OptionChoiceRow(ConfigOptions.density, config, onOpenChoice) }
                        item { OptionChoiceRow(ConfigOptions.viz, config, onOpenChoice) }
                        item { OptionChoiceRow(ConfigOptions.cover, config, onOpenChoice) }
                        item { OptionChoiceRow(ConfigOptions.wallpaper, config, onOpenChoice) }
                        item { OptionChoiceRow(ConfigOptions.playerWallpaper, config, onOpenChoice) }
                        item { ToggleRow(ConfigOptions.playerCava, config, onToggle) }
                        item { StepperRow(ConfigOptions.wallpaperDim, config, onStep) }
                        item { OptionChoiceRow(ConfigOptions.lyricsStyle, config, onOpenChoice) }
                        item { StepperRow(ConfigOptions.font, config, onStep) }
                        item { StepperRow(ConfigOptions.panes, config, onStep) }
                        item { ToggleRow(ConfigOptions.fullscreen, config, onToggle) }

                        item { SectionHeader("playlist") }
                        item { ToggleRow(ConfigOptions.autosave, config, onToggle) }
                        item { StepperRow(ConfigOptions.autosaveInterval, config, onStep) }

                        // Listening history (docs/design.md §6.8): `off` stops recording, deletes nothing.
                        item { SectionHeader("history") }
                        item { ToggleRow(ConfigOptions.history, config, onToggle) }
                        item { DangerRow("✕ apagar histórico", onClickLabel = "apagar histórico", onClick = onRequestClearHistory) }

                        item { SectionHeader("lock") }
                        item { ToggleRow(ConfigOptions.lockOnScreenOff, config, onToggle) }

                        // One item, label included, so `:about` can scroll to it ([ABOUT_FROM_END]).
                        item {
                            Column {
                                SectionHeader("sobre", hint = ":about")
                                AboutPanel(about, Modifier.padding(start = 8.dp, top = density.space(4.dp), end = 8.dp, bottom = density.space(12.dp)))
                            }
                        }
                        item { DangerRow("✕ restaurar padrões", onClickLabel = "restaurar padrões", onClick = onRequestReset) }
                    }
                }
            }
            ScrollIndicator(listState = listState)
        }
    }
}

/** A destructive action row in `err` (`✕ restaurar padrões`, `✕ apagar histórico`); the tap only opens its two-tap confirmation. */
@Composable
private fun DangerRow(text: String, onClickLabel: String, onClick: () -> Unit) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = IshellDensity.MIN_TOUCH_DP.dp)
            .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = text,
            style = TextStyle(color = tokens.err, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
    }
}

/** `files/config.toml` on the left, the save state on the right: `salvo` (ok), `erro ao salvar` (err), or `padrões` (warn) after a corrupt file. */
@Composable
private fun ConfigHeader(filePath: String, saveState: SaveState) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val (stateText, stateColor) = when (saveState) {
        SaveState.Saved -> "salvo" to tokens.ok
        is SaveState.Failed -> "erro ao salvar" to tokens.err
        SaveState.UsingDefaults -> "padrões" to tokens.warn
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = IshellDensity.MIN_TOUCH_DP.dp)
            .background(tokens.panel)
            .border(1.dp, tokens.border)
            .padding(horizontal = 10.dp)
            .clearAndSetSemantics { contentDescription = "$filePath, $stateText" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = filePath,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
        BasicText(
            text = stateText,
            modifier = Modifier.padding(start = 8.dp),
            style = TextStyle(color = stateColor, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
    }
}

@Composable
private fun SectionHeader(name: String, hint: String? = null) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    BasicText(
        text = buildAnnotatedString {
            append("[$name]")
            hint?.let { withStyle(SpanStyle(color = tokens.faint)) { append(" · $it") } }
        },
        modifier = Modifier
            .padding(start = 8.dp, top = density.space(12.dp), bottom = density.space(4.dp))
            .semantics { heading() },
        style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
    )
}

/** Set when a key and its value don't fit on one line (a large system font): the value then goes under its key. */
private val LocalStackedRows = compositionLocalOf { false }

/** The least a row's right half needs: a [Stepper] with four characters. */
@Composable
private fun rowValueWidth(): Dp = IshellDensity.MIN_TOUCH_DP.dp * 2 + 16.dp + charsWidth(4)

/** One setting: its key, then [value]. */
@Composable
private fun ConfigRow(modifier: Modifier, key: String, value: @Composable RowScope.() -> Unit) {
    if (LocalStackedRows.current) {
        Column(modifier) {
            Row(Modifier.padding(top = 6.dp)) { KeyEquals(key) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = value)
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            KeyEquals(key)
            value()
        }
    }
}

/** `key       = ` — the left half every row shares. */
@Composable
private fun RowScope.KeyEquals(key: String) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    BasicText(
        text = if (LocalStackedRows.current) "$key " else key.padEnd(KEY_COLUMNS),
        maxLines = 1,
        style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()),
    )
    BasicText("= ", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()))
}

@Composable
private fun OptionChoiceRow(
    option: ConfigOption.Choice<*>,
    config: IshellConfig,
    onOpenChoice: (ConfigOption.Choice<*>) -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    ChoiceRow(option.key, option.display(config), onClick = { onOpenChoice(option) }, trailing = trailing)
}

/** `key = valor ›`, the whole row tappable (a list row: 44dp, 36dp in `compact`). */
@Composable
private fun ChoiceRow(key: String, value: String, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    ConfigRow(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "$key, $value, toque para mudar"
                role = Role.Button
                onClick { onClick(); true }
            }
            .padding(horizontal = 8.dp),
        key = key,
    ) {
        BasicText(
            text = value,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
        trailing?.invoke()
        BasicText("›", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()))
    }
}

/** `key = [−] valor [+]`, the Stepper's own sides keeping their 44dp targets in both densities. */
@Composable
private fun StepperRow(option: ConfigOption.Ranged, config: IshellConfig, onStep: (ConfigOption.Ranged, Boolean) -> Unit) {
    val density = IshellTheme.density
    ConfigRow(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .padding(start = 8.dp),
        key = option.key,
    ) {
        Spacer(Modifier.weight(1f))
        Stepper(
            // Padded so the buttons don't shift between `95%` and `100%`.
            value = option.display(config).padStart(4),
            canDecrement = option.canDecrement(config),
            canIncrement = option.canIncrement(config),
            onDecrement = { onStep(option, false) },
            onIncrement = { onStep(option, true) },
            decrementContentDescription = "diminuir ${option.key}, agora ${option.display(config)}",
            incrementContentDescription = "aumentar ${option.key}, agora ${option.display(config)}",
        )
    }
}

/** `key = [on] [off]` — the current side in `accent`, the other in `dim`. */
@Composable
private fun ToggleRow(option: ConfigOption.Toggle, config: IshellConfig, onToggle: (ConfigOption.Toggle, Boolean) -> Unit) {
    val density = IshellTheme.density
    val isOn = option.get(config)
    ConfigRow(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .padding(start = 8.dp),
        key = option.key,
    ) {
        Spacer(Modifier.weight(1f))
        ToggleSide("on", option.key, selected = isOn) { onToggle(option, true) }
        ToggleSide("off", option.key, selected = !isOn) { onToggle(option, false) }
    }
}

@Composable
private fun ToggleSide(label: String, key: String, selected: Boolean, onClick: () -> Unit) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val color = if (selected) tokens.accent else tokens.dim
    Box(
        modifier = Modifier
            .sizeIn(minWidth = IshellDensity.MIN_TOUCH_DP.dp, minHeight = IshellDensity.MIN_TOUCH_DP.dp)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "$key $label"
                role = Role.RadioButton
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label.padEnd(3),
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .border(1.dp, if (selected) tokens.accent else tokens.border)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
    }
}

/**
 * The picker for one [ConfigOption.Choice] (`theme`, `density`, `viz`,
 * `cover`, `wallpaper`, `player_wallpaper`), as in `c2-config-theme.png`/`c3-config-viz.png`:
 * a `›` filter (the keyboard opens only when it's tapped), one row per
 * value with its [trailing] sample, the current value marked `●`.
 *
 * The highlight starts on the current value and moves with ↑/↓ (or the
 * filter); with [onPreview] set, each move previews that value live
 * ([PickerPreview]). `↵`, the `aplicar` chip or a tap on a row confirms
 * and saves; esc, back, `fechar` or a tap outside undoes the preview.
 * The footer shows the `:set` the highlight is equivalent to.
 */
@Composable
fun ConfigChoicePicker(
    option: ConfigOption.Choice<*>,
    config: IshellConfig,
    onPick: (token: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = option.key,
    subtitle: String? = null,
    onPreview: ((token: String?) -> Unit)? = null,
    trailing: (@Composable (token: String) -> Unit)? = null,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val latestOnPick by rememberUpdatedState(onPick)
    val latestOnPreview by rememberUpdatedState(onPreview)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val currentToken = option.token(config)
    val preview = remember(option.key) {
        PickerPreview(
            current = currentToken,
            onPreview = { token -> latestOnPreview?.invoke(token) },
            onCommit = { token -> latestOnPick(token) },
        )
    }
    var query by remember(option.key) { mutableStateOf("") }
    val visible = option.tokens.filter { matchesRofiFilter(query, it) }
    val dismiss = {
        preview.cancel()
        latestOnDismiss()
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val entries = visible.map { token ->
        RofiPickerEntry(filterText = token, commandHint = "set ${option.key}=$token", onActivate = { preview.confirm(token) }) { selected ->
            val prefix = if (token == preview.current) "● " else "  "
            BasicText(
                text = prefix + token,
                modifier = Modifier.weight(1f),
                style = TextStyle(color = if (selected) tokens.selectionText else tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
            trailing?.invoke(token)
        }
    }
    RofiPicker(
        title = title,
        onDismiss = dismiss,
        equivalentCommand = ":set ${option.key}=${preview.highlighted}",
        chips = listOf(
            RofiPickerChip("↵", "aplicar", primary = true) { preview.confirm() },
            RofiPickerChip("esc", "fechar", onClick = dismiss),
        ),
        modifier = modifier
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionDown, Key.Tab -> { preview.move(visible, +1); true }
                    Key.DirectionUp -> { preview.move(visible, -1); true }
                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> {
                        if (preview.highlighted in visible) preview.confirm()
                        true
                    }
                    Key.Escape -> { dismiss(); true }
                    else -> false
                }
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        subtitle?.let {
            BasicText(
                text = it,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
            )
            PickerDivider()
        }
        RofiPickerTextField(
            value = query,
            onValueChange = { text ->
                query = text
                preview.onFilterChanged(option.tokens.filter { matchesRofiFilter(text, it) })
            },
            contentDescription = "filtro de ${option.key}",
            onSubmit = { if (preview.highlighted in visible) preview.confirm() },
            autoFocus = false,
            modifier = Modifier.heightIn(min = IshellDensity.MIN_TOUCH_DP.dp),
        )
        PickerDivider()
        RofiPickerEntryList(
            entries = entries,
            selectedIndex = visible.indexOf(preview.highlighted),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** The `border`-colored rule between a choice picker's caption, filter and rows (`c2-config-theme.png`). */
@Composable
private fun PickerDivider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(IshellTheme.tokens.border))
}

/**
 * Restore-defaults confirmation (`c4-config-reset.png`), shared by the
 * `✕ restaurar padrões` row and `:set all&`. It opens already armed — the
 * tap that opened it was the first of the two — so the second tap, on
 * `✕ toque de novo para restaurar` or `↵ restaurar`, resets.
 */
@Composable
fun ConfigResetPicker(onConfirm: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val entries = listOf(
        RofiPickerEntry(filterText = "restaurar", backgroundOverride = tokens.err.copy(alpha = 0.15f), onActivate = onConfirm) {
            BasicText(
                text = "✕ toque de novo para restaurar",
                modifier = Modifier.weight(1f),
                style = TextStyle(color = tokens.err, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        },
        RofiPickerEntry(filterText = "cancelar", backgroundOverride = Color.Transparent, onActivate = onDismiss) {
            BasicText(
                text = "cancelar",
                modifier = Modifier.weight(1f),
                style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        },
    )
    RofiPicker(
        title = "restaurar padrões",
        onDismiss = onDismiss,
        equivalentCommand = ":set all& · tema, aparência e playlist voltam ao padrão",
        chips = listOf(
            RofiPickerChip("↵", "restaurar", danger = true, onClick = onConfirm),
            RofiPickerChip("esc", "cancelar", onClick = onDismiss),
        ),
        modifier = modifier,
    ) {
        BasicText(
            text = buildAnnotatedString {
                append("playlists, histórico e biblioteca ")
                withStyle(SpanStyle(color = tokens.ok)) { append("não") }
                append(" são apagados")
            },
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
        RofiPickerEntryList(entries = entries)
    }
}

/**
 * Delete-history confirmation, the same two-tap [RofiPicker] as
 * [ConfigResetPicker], shared by `✕ apagar histórico` and `:history clear`.
 * It opens already armed; the second tap deletes every play on this device.
 */
@Composable
fun ConfigHistoryClearPicker(onConfirm: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val entries = listOf(
        RofiPickerEntry(filterText = "apagar", backgroundOverride = tokens.err.copy(alpha = 0.15f), onActivate = onConfirm) {
            BasicText(
                text = "✕ toque de novo para apagar",
                modifier = Modifier.weight(1f),
                style = TextStyle(color = tokens.err, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        },
        RofiPickerEntry(filterText = "cancelar", backgroundOverride = Color.Transparent, onActivate = onDismiss) {
            BasicText(
                text = "cancelar",
                modifier = Modifier.weight(1f),
                style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        },
    )
    RofiPicker(
        title = "apagar histórico",
        onDismiss = onDismiss,
        equivalentCommand = ":history clear · todos os plays deste aparelho",
        chips = listOf(
            RofiPickerChip("↵", "apagar", danger = true, onClick = onConfirm),
            RofiPickerChip("esc", "cancelar", onClick = onDismiss),
        ),
        modifier = modifier,
    ) {
        BasicText(
            text = buildAnnotatedString {
                append("playlists, biblioteca e config ")
                withStyle(SpanStyle(color = tokens.ok)) { append("não") }
                append(" são apagados")
            },
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
        RofiPickerEntryList(entries = entries)
    }
}
