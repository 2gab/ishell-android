// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import com.ishell.app.config.ConfigOption
import com.ishell.app.config.ConfigOptions
import com.ishell.app.config.IshellConfig
import com.ishell.app.config.SaveState
import com.ishell.app.ui.components.RofiPicker
import com.ishell.app.ui.components.RofiPickerChip
import com.ishell.app.ui.components.RofiPickerEntry
import com.ishell.app.ui.components.RofiPickerEntryList
import com.ishell.app.ui.components.ScrollIndicator
import com.ishell.app.ui.components.Stepper
import com.ishell.app.ui.components.ThemePaletteRow
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme

/** Keys are padded to this many columns so every `=` lines up (the font is monospaced), like a hand-aligned config.toml: the longest key plus one space. */
private val KEY_COLUMNS = (ConfigOptions.all.map { it.key } + listOf("theme", "viz")).maxOf { it.length } + 1

/**
 * Mode `C` (config, docs/design.md §6.9, mockup `c1-config.png`): the
 * settings in [IshellConfig] as a config.toml-style list — `[look]`,
 * `[playlist]`, `[sobre]` — under a header with the file's path and its
 * save state. Stateless: every interaction is a callback, which the app
 * routes through `:set` so the echo shows the equivalent command.
 *
 * Choice rows (`chave = valor ›`) open a picker; numbers have a [Stepper];
 * booleans switch inline. `theme` and `viz` are listed with their current
 * value but are changed in etapa C2 — [onReadOnlyTap] just echoes that.
 */
@Composable
fun ConfigMode(
    config: IshellConfig,
    saveState: SaveState,
    filePath: String,
    themeName: String,
    vizName: String,
    aboutLine: String,
    onOpenChoice: (ConfigOption.Choice<*>) -> Unit,
    onReadOnlyTap: (key: String) -> Unit,
    onStep: (option: ConfigOption.Ranged, up: Boolean) -> Unit,
    onToggle: (option: ConfigOption.Toggle, on: Boolean) -> Unit,
    onRequestReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val listState = rememberLazyListState()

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
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxSize()) {
                item { SectionHeader("look") }
                item {
                    ChoiceRow("theme", themeName, onClick = { onReadOnlyTap("theme") }) {
                        ThemePaletteRow(tokens = tokens, modifier = Modifier.width(56.dp).padding(end = 8.dp))
                    }
                }
                item { OptionChoiceRow(ConfigOptions.density, config, onOpenChoice) }
                item { ChoiceRow("viz", vizName, onClick = { onReadOnlyTap("viz") }) }
                item { OptionChoiceRow(ConfigOptions.cover, config, onOpenChoice) }
                item { OptionChoiceRow(ConfigOptions.wallpaper, config, onOpenChoice) }
                item { StepperRow(ConfigOptions.font, config, onStep) }
                item { StepperRow(ConfigOptions.panes, config, onStep) }

                item { SectionHeader("playlist") }
                item { ToggleRow(ConfigOptions.autosave, config, onToggle) }
                item { StepperRow(ConfigOptions.autosaveInterval, config, onStep) }

                item { SectionHeader("sobre") }
                item {
                    BasicText(
                        text = aboutLine,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = density.space(8.dp)),
                        style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    )
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = IshellDensity.MIN_TOUCH_DP.dp)
                            .clickable(onClickLabel = "restaurar padrões", role = Role.Button, onClick = onRequestReset)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "✕ restaurar padrões",
                            style = TextStyle(color = tokens.err, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                        )
                    }
                }
            }
            ScrollIndicator(listState = listState)
        }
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
private fun SectionHeader(name: String) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    BasicText(
        text = "[$name]",
        modifier = Modifier
            .padding(start = 8.dp, top = density.space(12.dp), bottom = density.space(4.dp))
            .semantics { heading() },
        style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
    )
}

/** `key       = ` — the left half every row shares. */
@Composable
private fun RowScope.KeyEquals(key: String) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    BasicText(
        text = key.padEnd(KEY_COLUMNS),
        maxLines = 1,
        style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()),
    )
    BasicText("= ", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()))
}

@Composable
private fun OptionChoiceRow(option: ConfigOption.Choice<*>, config: IshellConfig, onOpenChoice: (ConfigOption.Choice<*>) -> Unit) {
    ChoiceRow(option.key, option.display(config), onClick = { onOpenChoice(option) })
}

/** `key = valor ›`, the whole row tappable (a list row: 44dp, 36dp in `compact`). */
@Composable
private fun ChoiceRow(key: String, value: String, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(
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
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyEquals(key)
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyEquals(option.key)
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyEquals(option.key)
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
 * The picker for one [ConfigOption.Choice] (`density`, `cover`,
 * `wallpaper`), in the `c3-config-viz.png` style: one row per value, the
 * current one marked `●`, the first row highlighted as every
 * [RofiPicker]'s. Tapping a row applies it and closes. No filter field —
 * two options don't need one, and it would pop the keyboard.
 */
@Composable
fun ConfigChoicePicker(
    option: ConfigOption.Choice<*>,
    config: IshellConfig,
    onPick: (token: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val currentToken = option.token(config)
    val entries = option.tokens.map { token ->
        RofiPickerEntry(filterText = token, commandHint = "set ${option.key}=$token", onActivate = { onPick(token) }) { selected ->
            val prefix = if (token == currentToken) "● " else "  "
            BasicText(
                text = prefix + token,
                modifier = Modifier.weight(1f),
                style = TextStyle(color = if (selected) tokens.selectionText else tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        }
    }
    RofiPicker(
        title = option.key,
        onDismiss = onDismiss,
        equivalentCommand = entries.first().commandHint?.let { ":$it" },
        chips = listOf(
            RofiPickerChip("↵", "aplicar", primary = true) { entries.first().onActivate() },
            RofiPickerChip("esc", "fechar", onClick = onDismiss),
        ),
        modifier = modifier,
    ) {
        RofiPickerEntryList(entries = entries)
    }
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
