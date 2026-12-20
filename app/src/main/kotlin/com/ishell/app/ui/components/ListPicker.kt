// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ishell.app.ui.theme.IshellTheme

/** A [RofiPicker] that only lists (`:help`, `:messages`): each row a name in `accent` over its description in `dim`. */
@Composable
fun ListPicker(title: String, rows: List<Pair<String, String>>, command: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val listState = rememberLazyListState()
    RofiPicker(
        title = title,
        onDismiss = onDismiss,
        modifier = modifier,
        equivalentCommand = command,
        chips = listOf(RofiPickerChip("esc", "fechar", onClick = onDismiss)),
    ) {
        Row(Modifier.weight(1f, fill = false)) {
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(rows) { (name, description) ->
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp).semantics(mergeDescendants = true) {}) {
                        BasicText(name, style = barText(tokens.accent, density.textSp()))
                        BasicText(description, style = barText(tokens.dim, density.textSp(-1)))
                    }
                }
            }
            ScrollIndicator(listState = listState)
        }
    }
}
