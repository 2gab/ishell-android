// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ishell.app.library.RelinkState
import com.ishell.app.library.displayPlace
import com.ishell.app.library.label
import com.ishell.app.library.missingUse
import com.ishell.app.library.trackDetail
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellTheme

/** More rows than this and the list has a filter. */
private const val FILTER_FROM = 6

/** `:relink` (docs/design.md §6.4): the missing tracks and, after a tap on one, the files it may be. */
@Composable
fun RelinkPicker(state: RelinkState, onChoose: (identityId: String) -> Unit, onRelink: (recordingId: String) -> Unit, onBack: () -> Unit) {
    val chosen = state.chosen
    key(chosen?.identityId) {
        if (chosen == null) {
            FilteredPicker(
                title = "relink · faixas sumidas",
                confirm = "ver candidatos",
                cancel = "fechar",
                empty = "nenhuma faixa sumida",
                entries = state.missing.map { track ->
                    val lines = listOf(trackDetail(track.artist, track.album, track.durationMs), missingUse(track))
                    entry(track.title, lines, trailing = if (track.candidates == 0) "sem candidato" else "${track.candidates}") { onChoose(track.identityId) }
                },
                onBack = onBack,
            )
        } else {
            FilteredPicker(
                title = "relink · ${chosen.title}",
                confirm = "religar",
                cancel = "voltar",
                empty = "nenhum candidato na biblioteca",
                note = listOfNotNull(
                    trackDetail(chosen.artist, chosen.album, chosen.durationMs).ifEmpty { null },
                    chosen.place?.let(::displayPlace)?.let { "estava em $it" },
                ).joinToString("\n"),
                entries = state.options.map { option ->
                    val track = option.track
                    val lines = listOf(trackDetail(track.artist, track.album, track.durationMs), option.place.orEmpty())
                    entry(track.title, lines, trailing = option.reason.label) { onRelink(track.id) }
                },
                onBack = onBack,
            )
        }
    }
}

/** A title over its details, as in [ListPicker], that can be chosen. */
private fun entry(title: String, details: List<String>, trailing: String, onActivate: () -> Unit) =
    RofiPickerEntry(filterText = "$title ${details.joinToString(" ")}", onActivate = onActivate) { selected ->
        val tokens = IshellTheme.tokens
        val density = IshellTheme.density
        Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
            BasicText(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = barText(if (selected) tokens.selectionText else tokens.fg, density.textSp()))
            for (detail in details) if (detail.isNotEmpty()) {
                BasicText(detail, maxLines = 2, overflow = TextOverflow.Ellipsis, style = barText(if (selected) tokens.selectionText else tokens.dim, density.textSp(-1)))
            }
        }
        BasicText(trailing, modifier = Modifier.padding(start = 8.dp), style = barText(if (selected) tokens.selectionText else tokens.dim, density.textSp(-1)))
    }

@Composable
private fun FilteredPicker(
    title: String,
    confirm: String,
    cancel: String,
    empty: String,
    entries: List<RofiPickerEntry>,
    onBack: () -> Unit,
    note: String = "",
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    var query by rememberSaveable { mutableStateOf("") }
    val visible = entries.filter { matchesRofiFilter(query, it.filterText) }
    RofiPicker(
        title = title,
        onDismiss = onBack,
        equivalentCommand = ":relink",
        chips = listOfNotNull(
            visible.firstOrNull()?.let { RofiPickerChip("↵", confirm, primary = true, onClick = it.onActivate) },
            RofiPickerChip("esc", cancel, onClick = onBack),
        ),
    ) {
        if (note.isNotEmpty()) BasicText(note, modifier = Modifier.padding(bottom = 4.dp), style = barText(tokens.dim, density.textSp(-1)))
        if (entries.isEmpty()) {
            BasicText(empty, style = barText(tokens.dim, density.textSp()))
        } else {
            // In landscape the filter would take the place of a row, and a few need none.
            if (entries.size > FILTER_FROM) RofiPickerTextField(
                value = query,
                onValueChange = { query = it },
                contentDescription = "filtro da lista",
                autoFocus = false,
                modifier = Modifier.heightIn(min = IshellDensity.MIN_TOUCH_DP.dp),
            )
            RofiPickerEntryList(visible, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
