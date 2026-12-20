// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellTheme

/** A [RofiPicker] that only lists (`:help`, `:messages`, `:library ls`): each row a name in `accent` over its description in `dim`. */
@Composable
fun ListPicker(title: String, rows: List<Pair<String, String>>, command: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    var query by rememberSaveable { mutableStateOf("") }
    val visible = rows.filter { (name, description) -> matchesRofiFilter(query, "$name $description") }
    RofiPicker(
        title = title,
        onDismiss = onDismiss,
        modifier = modifier,
        equivalentCommand = command,
        chips = listOf(RofiPickerChip("esc", "fechar", onClick = onDismiss)),
    ) {
        RofiPickerTextField(
            value = query,
            onValueChange = { query = it },
            contentDescription = "filtro da lista",
            autoFocus = false,
            modifier = Modifier.heightIn(min = IshellDensity.MIN_TOUCH_DP.dp),
        )
        if (visible.isEmpty()) {
            BasicText("nada encontrado", style = barText(tokens.dim, density.textSp()))
        } else {
            PickerRows(visible.size) { index ->
                val (name, description) = visible[index]
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp).semantics(mergeDescendants = true) {}) {
                    BasicText(name, style = barText(tokens.accent, density.textSp()))
                    BasicText(description, style = barText(tokens.dim, density.textSp(-1)))
                }
            }
        }
    }
}
