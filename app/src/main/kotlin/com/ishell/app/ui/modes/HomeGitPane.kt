// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ishell.app.modes.PlaylistUiState
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.delay

/** How often `autosave em Ns` is looked at; the text only changes once a second. */
private const val COUNTDOWN_TICK_MS = 250L
private const val COMMIT_AGE_TICK_MS = 20_000L

/** The home's `playlist · git` (docs/design.md §6.1): mode 3 in two lines, only to read. A tap anywhere opens mode 3. */
@Composable
fun HomeGitPane(
    worktree: IshellCore.Worktree,
    playlists: PlaylistUiState,
    detachedEdited: Boolean,
    autosave: Boolean,
    autosaveAtMs: Long?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val now by produceState(System.currentTimeMillis(), autosaveAtMs, worktree) {
        while (true) {
            value = System.currentTimeMillis()
            delay(if (autosaveAtMs != null) COUNTDOWN_TICK_MS else COMMIT_AGE_TICK_MS)
        }
    }
    val git = HomeGit.of(
        worktree, playlists.playlists.size, playlists.commits, playlists.diffVsBase, playlists.readOnlyCommitLabel, detachedEdited, autosave, autosaveAtMs, now,
    )
    val style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp(), lineHeight = 1.32.em)
    // `:commit` is what to type: a long branch name makes the line smaller before it cuts it.
    val fit = TextAutoSize.StepBased(minFontSize = IshellTheme.density.textSp(-3), maxFontSize = IshellTheme.density.textSp(), stepSize = 0.5.sp)
    val changes = git.changes?.let { " +${it.added} −${it.removed}" }
    Pane(
        label = "playlist · git",
        modifier = modifier.clickable(onClick = onOpen),
        contentDescription = listOfNotNull("playlist, git: ${git.branch ?: git.loose?.status}", git.loose?.hint, changes?.let { "mudanças$it" }, git.hint, git.counts, "toque para abrir o modo playlist")
            .joinToString(", "),
        onOpenMode = onOpen,
        openModeDescription = "abrir modo playlist",
    ) {
        Column {
            BasicText(
                buildAnnotatedString {
                    git.branch?.let { withStyle(SpanStyle(color = tokens.accent)) { append("* $it") } }
                    git.loose?.let { loose ->
                        val edited = loose == HomeGit.Loose.Edited
                        withStyle(SpanStyle(color = if (edited) tokens.warn else tokens.dim)) { append(loose.status) }
                        withStyle(SpanStyle(color = if (edited) tokens.faint else tokens.dim)) { append(" · ${loose.hint}") }
                    }
                    changes?.let { withStyle(SpanStyle(color = tokens.warn)) { append(" ●$it") } }
                    git.hint?.let { append(" · $it") }
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = style,
                autoSize = fit,
            )
            BasicText(
                buildAnnotatedString {
                    git.head?.let { head ->
                        withStyle(SpanStyle(color = tokens.dim)) { append(head.short) }
                        withStyle(SpanStyle(color = tokens.ok)) { append(" +${head.added}") }
                        withStyle(SpanStyle(color = tokens.err)) { append(" −${head.removed}") }
                        append(" · ${head.age} · ")
                    }
                    append(git.counts)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = style,
                autoSize = fit,
            )
        }
    }
}
