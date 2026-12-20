// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ishell.app.command.MoveDirection
import com.ishell.app.modes.ContextPanel
import com.ishell.app.modes.PlaylistSelection
import com.ishell.app.modes.PlaylistUiState
import com.ishell.app.queue.GhostItem
import com.ishell.app.queue.afterItemIdForMove
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.PlayingIndicator
import com.ishell.app.ui.components.PlayingState
import com.ishell.app.ui.components.RofiPicker
import com.ishell.app.ui.components.RofiPickerChip
import com.ishell.app.ui.components.RofiPickerEntry
import com.ishell.app.ui.components.RofiPickerEntryList
import com.ishell.app.ui.components.RofiPickerTextField
import com.ishell.app.ui.components.ScrollIndicator
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.components.backedOverPicture
import com.ishell.app.ui.components.matchesRofiFilter
import com.ishell.app.ui.components.textSizeDp
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.formatRelativeTime
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.coreffi.IshellCore
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** One row of panel `[2]`'s merged display (docs/design.md §6.3 review item #1) — see [buildQueueDisplayRows]. */
private sealed interface QueueDisplayRow {
    val itemId: String
    data class Real(val item: IshellCore.ItemRow) : QueueDisplayRow {
        override val itemId get() = item.itemId
    }

    /** A `:rm`'d item, kept visible read-only until the next commit/checkout. */
    data class Ghost(val item: IshellCore.ItemRow) : QueueDisplayRow {
        override val itemId get() = item.itemId
    }
}

/**
 * Re-inserts each [ghosts] entry right after the real (or already-placed
 * ghost) row matching its `precedingItemId` (or at the front, if `null`),
 * reconstructing the original order even across runs of adjacent removals
 * and removals done in a different order than the original list (see
 * `GhostItem`'s KDoc on `QueueController` for why `precedingItemId` alone is
 * enough): iterates to a fixed point since a later ghost's anchor can itself
 * be an earlier ghost not yet placed. Any left over whose anchor never
 * resolves (shouldn't happen in practice) are appended at the end.
 */
private fun buildQueueDisplayRows(items: List<IshellCore.ItemRow>, ghosts: List<GhostItem>): List<QueueDisplayRow> {
    val rows = items.map { QueueDisplayRow.Real(it) as QueueDisplayRow }.toMutableList()
    var remaining = ghosts
    while (remaining.isNotEmpty()) {
        val placeable = remaining.filter { it.precedingItemId == null || rows.any { row -> row.itemId == it.precedingItemId } }
        if (placeable.isEmpty()) break
        placeable.forEach { ghost ->
            val anchorIndex = if (ghost.precedingItemId == null) -1 else rows.indexOfLast { it.itemId == ghost.precedingItemId }
            var insertAt = anchorIndex + 1
            while (insertAt < rows.size && rows[insertAt] is QueueDisplayRow.Ghost) insertAt++
            rows.add(insertAt, QueueDisplayRow.Ghost(ghost.item))
        }
        remaining = remaining - placeable.toSet()
    }
    remaining.forEach { rows.add(QueueDisplayRow.Ghost(it.item)) }
    return rows
}

/** Which overlay (if any) sits atop the playlists pane (docs/design.md §6.3) — at most one of a `⋯` menu or the new-playlist prompt is ever open. */
private sealed interface PlaylistOverlay {
    /** The `⋯` menu for one playlist; [confirmingDelete] is the "toque de novo para apagar" second-tap state. */
    data class Menu(val playlist: IshellCore.PlaylistRow, val confirmingDelete: Boolean = false) : PlaylistOverlay
    data class RenamePrompt(val playlist: IshellCore.PlaylistRow, val name: String) : PlaylistOverlay
    data class DuplicatePrompt(val playlist: IshellCore.PlaylistRow, val name: String) : PlaylistOverlay

    /** The `[+ nova]` header button's flow: pick a source, then type a name. */
    data object NewPlaylistChooseSource : PlaylistOverlay
    data class NewPlaylistEnterName(val fromQueue: Boolean, val name: String) : PlaylistOverlay
}

/** Portrait: `playlists` and `commits`' share of the height, and the most the preview/diff may take. */
private const val LISTS_SHARE = 0.19f
private const val CONTEXT_MAX_SHARE = 0.4f

/**
 * Mode `3` — `playlist` (docs/design.md §6.3, `03-playlist.png`), `lazygit`-style:
 * `[2]` queue = working tree, `[3]` playlists = branches, `[4]` commits, with
 * `[1]` a slim header and a contextual panel underneath that shows either a
 * track preview or a diff, depending on [PlaylistUiState.selection].
 */
@Composable
fun PlaylistMode(
    uiState: PlaylistUiState,
    worktree: IshellCore.Worktree,
    /** `:rm`'d items still shown as ghost rows until the next commit/checkout — see `QueueController.ghostRemovals`'s KDoc. */
    ghostRemovals: List<GhostItem>,
    /** The worktree `item_id` Media3 is currently playing (`PlayerUiState.currentMediaId`) — `▶` in the queue pane. */
    currentItemId: String?,
    isPlaying: Boolean,
    onSelectTrack: (String) -> Unit,
    onSelectPlaylist: (String) -> Unit,
    onSelectCommit: (String) -> Unit,
    onMoveItem: (itemId: String, afterItemId: String?) -> Unit,
    onRemoveItem: (String) -> Unit,
    onCheckoutPlaylist: (id: String, name: String) -> Unit,
    /** Action row equivalents (docs/design.md §5.1) — all act on [PlaylistUiState.selection]'s track, echoed by the caller via `CommandRouter`. */
    onPlaySelected: () -> Unit,
    onMoveSelected: (MoveDirection) -> Unit,
    onRemoveSelected: () -> Unit,
    onOpenAddTo: () -> Unit,
    /** Returns whether creation succeeded — `false` (a [IshellCore.PlaylistError.DuplicateName], surfaced separately via the echo area) keeps the new-playlist prompt open instead of closing it. */
    onCreateBranch: suspend (String) -> Boolean,
    onCreateEmptyPlaylist: suspend (String) -> Boolean,
    onRenamePlaylist: suspend (id: String, newName: String) -> Boolean,
    onDuplicatePlaylist: suspend (sourceId: String, sourceName: String, newName: String) -> Boolean,
    onDeletePlaylist: (id: String, name: String) -> Unit,
    loadCover: suspend (String) -> ByteArray?,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val addedItemIds = remember(uiState.diffVsBase) {
        uiState.diffVsBase?.lines?.filter { it.kind == IshellCore.DiffLineKind.Added }?.map { it.item.itemId }?.toSet() ?: emptySet()
    }
    // Hidden entirely rather than shown as "+0 -0" (docs/design.md §6.3 review) -- a clean,
    // checked-out playlist has nothing to report here, same as a detached queue (null).
    val addedRemoved = uiState.diffVsBase
        ?.let { diff -> diff.lines.count { it.kind == IshellCore.DiffLineKind.Added } to diff.lines.count { it.kind == IshellCore.DiffLineKind.Removed } }
        ?.takeIf { (added, removed) -> added > 0 || removed > 0 }
    val displayRows = remember(worktree.items, ghostRemovals) { buildQueueDisplayRows(worktree.items, ghostRemovals) }
    val selectedItemId = (uiState.selection as? PlaylistSelection.TrackSel)?.itemId

    // Nothing selected: no empty pane, the queue takes its place.
    val hasContext = uiState.contextPanel != ContextPanel.None

    var overlay by remember { mutableStateOf<PlaylistOverlay?>(null) }

    Box(modifier = modifier) {
        Column(modifier = Modifier.padding(top = density.space(16.dp), start = 8.dp, end = 8.dp, bottom = density.space(8.dp))) {
            Header(worktree, uiState.readOnlyCommitLabel)

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                val isWide = maxWidth > maxHeight
                val height = maxHeight
                if (isWide) {
                    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(density.space(8.dp))) {
                            QueuePane(
                                displayRows = displayRows,
                                itemCount = worktree.items.size,
                                selectedItemId = selectedItemId,
                                currentItemId = currentItemId,
                                isPlaying = isPlaying,
                                addedItemIds = addedItemIds,
                                addedRemoved = addedRemoved,
                                onTap = onSelectTrack,
                                onRemove = onRemoveItem,
                                onMove = onMoveItem,
                                onPlaySelected = onPlaySelected,
                                onMoveSelected = onMoveSelected,
                                onRemoveSelected = onRemoveSelected,
                                onOpenAddTo = onOpenAddTo,
                                modifier = Modifier.weight(3f, fill = false).fillMaxWidth(),
                            )
                            if (hasContext) ContextualPane(uiState.contextPanel, loadCover = loadCover, modifier = Modifier.weight(1f).fillMaxWidth())
                        }
                        Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(density.space(8.dp))) {
                            PlaylistsPane(
                                playlists = uiState.playlists,
                                checkedOutId = worktree.checkedOut?.id,
                                selectedId = (uiState.selection as? PlaylistSelection.PlaylistSel)?.playlistId,
                                onTap = onSelectPlaylist,
                                onHold = onCheckoutPlaylist,
                                onOpenMenu = { playlist -> overlay = PlaylistOverlay.Menu(playlist) },
                                onOpenNewPlaylist = { overlay = PlaylistOverlay.NewPlaylistChooseSource },
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                            CommitsPane(
                                commits = uiState.commits,
                                selectedId = (uiState.selection as? PlaylistSelection.CommitSel)?.commitId,
                                onTap = onSelectCommit,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(density.space(8.dp))) {
                        QueuePane(
                            displayRows = displayRows,
                            itemCount = worktree.items.size,
                            selectedItemId = selectedItemId,
                            currentItemId = currentItemId,
                            isPlaying = isPlaying,
                            addedItemIds = addedItemIds,
                            addedRemoved = addedRemoved,
                            onTap = onSelectTrack,
                            onRemove = onRemoveItem,
                            onMove = onMoveItem,
                            onPlaySelected = onPlaySelected,
                            onMoveSelected = onMoveSelected,
                            onRemoveSelected = onRemoveSelected,
                            onOpenAddTo = onOpenAddTo,
                            // A short queue stays as short as it is, the lists right under it.
                            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        )
                        // As tall as its content, up to a share of the screen: the rest is the queue's.
                        if (hasContext) ContextualPane(uiState.contextPanel, loadCover = loadCover, modifier = Modifier.heightIn(max = height * CONTEXT_MAX_SHARE).fillMaxWidth())
                        Row(modifier = Modifier.height(height * LISTS_SHARE).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlaylistsPane(
                                playlists = uiState.playlists,
                                checkedOutId = worktree.checkedOut?.id,
                                selectedId = (uiState.selection as? PlaylistSelection.PlaylistSel)?.playlistId,
                                onTap = onSelectPlaylist,
                                onHold = onCheckoutPlaylist,
                                onOpenMenu = { playlist -> overlay = PlaylistOverlay.Menu(playlist) },
                                onOpenNewPlaylist = { overlay = PlaylistOverlay.NewPlaylistChooseSource },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                            CommitsPane(
                                commits = uiState.commits,
                                selectedId = (uiState.selection as? PlaylistSelection.CommitSel)?.commitId,
                                onTap = onSelectCommit,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }

            BasicText(
                text = "hold+drag: ↕ reorder, ← remove · tap: select · hold: checkout",
                // Solid, as the bars: this line sits on the wallpaper, not in a pane.
                modifier = Modifier.padding(top = 6.dp).background(tokens.bar).padding(horizontal = 4.dp, vertical = 2.dp),
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
            )
        }

        overlay?.let { current ->
            PlaylistOverlayContent(
                overlay = current,
                onChange = { overlay = it },
                onDismiss = { overlay = null },
                onCheckoutPlaylist = onCheckoutPlaylist,
                onCreateBranch = onCreateBranch,
                onCreateEmptyPlaylist = onCreateEmptyPlaylist,
                onRenamePlaylist = onRenamePlaylist,
                onDuplicatePlaylist = onDuplicatePlaylist,
                onDeletePlaylist = onDeletePlaylist,
            )
        }
    }
}

@Composable
private fun PlaylistOverlayContent(
    overlay: PlaylistOverlay,
    onChange: (PlaylistOverlay?) -> Unit,
    onDismiss: () -> Unit,
    onCheckoutPlaylist: (id: String, name: String) -> Unit,
    onCreateBranch: suspend (String) -> Boolean,
    onCreateEmptyPlaylist: suspend (String) -> Boolean,
    onRenamePlaylist: suspend (id: String, newName: String) -> Boolean,
    onDuplicatePlaylist: suspend (sourceId: String, sourceName: String, newName: String) -> Boolean,
    onDeletePlaylist: (id: String, name: String) -> Unit,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val scope = rememberCoroutineScope()
    when (overlay) {
        is PlaylistOverlay.Menu -> {
            val playlist = overlay.playlist
            var filterQuery by remember(playlist.id) { mutableStateOf("") }
            val allEntries = listOf(
                RofiPickerEntry(filterText = "abrir checkout", onActivate = { onCheckoutPlaylist(playlist.id, playlist.name); onDismiss() }) { selected ->
                    BasicText(
                        text = "▶ abrir (checkout)",
                        modifier = Modifier.weight(1f),
                        style = TextStyle(color = if (selected) tokens.selectionText else tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    )
                },
                RofiPickerEntry(filterText = "renomear rename", onActivate = { onChange(PlaylistOverlay.RenamePrompt(playlist, playlist.name)) }) { selected ->
                    BasicText(
                        text = "✎ renomear",
                        modifier = Modifier.weight(1f),
                        style = TextStyle(color = if (selected) tokens.selectionText else tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    )
                },
                RofiPickerEntry(filterText = "duplicar duplicate", onActivate = { onChange(PlaylistOverlay.DuplicatePrompt(playlist, "${playlist.name}-copy")) }) { selected ->
                    BasicText(
                        text = "⎘ duplicar",
                        modifier = Modifier.weight(1f),
                        style = TextStyle(color = if (selected) tokens.selectionText else tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    )
                },
                RofiPickerEntry(
                    filterText = "apagar delete",
                    backgroundOverride = if (overlay.confirmingDelete) tokens.err.copy(alpha = 0.15f) else null,
                    onActivate = {
                        if (overlay.confirmingDelete) {
                            onDeletePlaylist(playlist.id, playlist.name)
                            onDismiss()
                        } else {
                            onChange(overlay.copy(confirmingDelete = true))
                        }
                    },
                ) { selected ->
                    BasicText(
                        text = if (overlay.confirmingDelete) "✕ toque de novo para apagar" else "✕ apagar",
                        modifier = Modifier.weight(1f),
                        style = TextStyle(
                            color = if (selected && !overlay.confirmingDelete) tokens.selectionText else tokens.err,
                            fontFamily = IshellFontFamily,
                            fontSize = density.textSp(),
                        ),
                    )
                    if (!overlay.confirmingDelete) {
                        BasicText("pede confirmação", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)))
                    }
                },
            )
            val filtered = allEntries.filter { matchesRofiFilter(filterQuery, it.filterText) }
            RofiPicker(
                title = "${playlist.name} · ${playlist.trackCount} faixas",
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxSize(),
                equivalentCommand = ":co · :rename · :dup · :delete!",
                chips = listOf(
                    RofiPickerChip("↵", "escolher", primary = true) { filtered.firstOrNull()?.onActivate?.invoke() },
                    RofiPickerChip("esc", "fechar", onClick = onDismiss),
                ),
            ) {
                RofiPickerTextField(value = filterQuery, onValueChange = { filterQuery = it }, contentDescription = "filtro do menu")
                RofiPickerEntryList(entries = filtered, modifier = Modifier.padding(top = 4.dp))
            }
        }
        is PlaylistOverlay.RenamePrompt -> {
            val submit: () -> Unit = {
                scope.launch { if (onRenamePlaylist(overlay.playlist.id, overlay.name)) onDismiss() }
            }
            RofiPicker(
                title = "renomear ${overlay.playlist.name}",
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxSize(),
                equivalentCommand = ":rename ${overlay.name}",
                chips = listOf(
                    RofiPickerChip("↵", "renomear", primary = true, onClick = submit),
                    RofiPickerChip("esc", "fechar", onClick = onDismiss),
                ),
            ) {
                RofiPickerTextField(
                    value = overlay.name,
                    onValueChange = { onChange(overlay.copy(name = it)) },
                    contentDescription = "novo nome",
                    onSubmit = submit,
                )
            }
        }
        is PlaylistOverlay.DuplicatePrompt -> {
            val submit: () -> Unit = {
                scope.launch { if (onDuplicatePlaylist(overlay.playlist.id, overlay.playlist.name, overlay.name)) onDismiss() }
            }
            RofiPicker(
                title = "duplicar ${overlay.playlist.name}",
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxSize(),
                equivalentCommand = ":dup ${overlay.name}",
                chips = listOf(
                    RofiPickerChip("↵", "duplicar", primary = true, onClick = submit),
                    RofiPickerChip("esc", "fechar", onClick = onDismiss),
                ),
            ) {
                RofiPickerTextField(
                    value = overlay.name,
                    onValueChange = { onChange(overlay.copy(name = it)) },
                    contentDescription = "nome da cópia",
                    onSubmit = submit,
                )
            }
        }
        PlaylistOverlay.NewPlaylistChooseSource -> {
            var filterQuery by remember { mutableStateOf("") }
            val allEntries = listOf(
                RofiPickerEntry(filterText = "criar a partir da fila", onActivate = { onChange(PlaylistOverlay.NewPlaylistEnterName(fromQueue = true, name = "")) }) { selected ->
                    BasicText(
                        text = "criar a partir da fila",
                        modifier = Modifier.weight(1f),
                        style = TextStyle(color = if (selected) tokens.selectionText else tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    )
                },
                RofiPickerEntry(filterText = "criar vazia", onActivate = { onChange(PlaylistOverlay.NewPlaylistEnterName(fromQueue = false, name = "")) }) { selected ->
                    BasicText(
                        text = "criar vazia",
                        modifier = Modifier.weight(1f),
                        style = TextStyle(color = if (selected) tokens.selectionText else tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    )
                },
            )
            val filtered = allEntries.filter { matchesRofiFilter(filterQuery, it.filterText) }
            RofiPicker(
                title = "nova playlist",
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxSize(),
                chips = listOf(
                    RofiPickerChip("↵", "escolher", primary = true) { filtered.firstOrNull()?.onActivate?.invoke() },
                    RofiPickerChip("esc", "fechar", onClick = onDismiss),
                ),
            ) {
                RofiPickerTextField(value = filterQuery, onValueChange = { filterQuery = it }, contentDescription = "filtro de origem")
                RofiPickerEntryList(entries = filtered, modifier = Modifier.padding(top = 4.dp))
            }
        }
        is PlaylistOverlay.NewPlaylistEnterName -> {
            val submit: () -> Unit = {
                scope.launch {
                    val created = if (overlay.fromQueue) onCreateBranch(overlay.name) else onCreateEmptyPlaylist(overlay.name)
                    if (created) onDismiss()
                }
            }
            RofiPicker(
                title = if (overlay.fromQueue) "nova playlist · a partir da fila" else "nova playlist · vazia",
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxSize(),
                equivalentCommand = if (overlay.fromQueue) ":branch ${overlay.name}" else null,
                chips = listOf(
                    RofiPickerChip("↵", "criar", primary = true, onClick = submit),
                    RofiPickerChip("esc", "fechar", onClick = onDismiss),
                ),
            ) {
                RofiPickerTextField(
                    value = overlay.name,
                    onValueChange = { onChange(overlay.copy(name = it)) },
                    placeholder = "nome-da-playlist",
                    contentDescription = "nome da nova playlist",
                    onSubmit = submit,
                )
            }
        }
    }
}

/**
 * `[1]` — not boxed like the other panels (docs/design.md §6.3): a slim
 * identity bar, not a lazygit pane. A commit loaded read-only via `:co
 * <hash>` ([readOnlyCommitLabel]) is distinct from a plain detached queue
 * ("(solta)") — the latter is a freely editable queue that just isn't tied
 * to any playlist, the former is a specific historical snapshot.
 */
@Composable
private fun Header(worktree: IshellCore.Worktree, readOnlyCommitLabel: String?) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val checkedOut = worktree.checkedOut
    val label = when {
        readOnlyCommitLabel != null -> "$readOnlyCommitLabel · somente leitura"
        checkedOut != null -> "${checkedOut.name}${if (worktree.dirty) " *" else ""}"
        else -> "(solta)"
    }
    val color = when {
        readOnlyCommitLabel != null -> tokens.dim
        checkedOut == null -> tokens.dim
        worktree.dirty -> tokens.warn
        else -> tokens.accent
    }
    Row(modifier = Modifier.backedOverPicture().semantics { contentDescription = "playlist atual: $label" }) {
        BasicText("[1] ", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()))
        BasicText(label, style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.textSp()))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueuePane(
    displayRows: List<QueueDisplayRow>,
    itemCount: Int,
    selectedItemId: String?,
    currentItemId: String?,
    isPlaying: Boolean,
    addedItemIds: Set<String>,
    addedRemoved: Pair<Int, Int>?,
    onTap: (String) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (itemId: String, afterItemId: String?) -> Unit,
    onPlaySelected: () -> Unit,
    onMoveSelected: (MoveDirection) -> Unit,
    onRemoveSelected: () -> Unit,
    onOpenAddTo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val corner = addedRemoved?.let { (added, removed) -> "+$added -$removed" }
    Pane(
        label = "[2] queue · working tree",
        modifier = modifier,
        contentDescription = "fila, $itemCount itens",
    ) {
        Column {
            corner?.let {
                BasicText(
                    text = it,
                    modifier = Modifier.align(Alignment.End).padding(bottom = 2.dp),
                    style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
                )
            }
            // Drag-reorder math addresses only real rows -- a ghost row isn't part of the
            // live worktree's order, so it's skipped entirely when computing neighbor indices.
            val itemIds = remember(displayRows) { displayRows.filterIsInstance<QueueDisplayRow.Real>().map { it.item.itemId } }
            val listState = rememberLazyListState()
            // Scrolls the selected row into view when it's cut off at either edge -- cramped
            // landscape heights (docs/design.md §6.3 review) make this the norm, not an edge case.
            // Also when the list gets shorter: selecting a row opens the preview below it.
            val viewportHeight by remember { derivedStateOf { listState.layoutInfo.viewportSize.height } }
            LaunchedEffect(selectedItemId, displayRows, viewportHeight) {
                val index = selectedItemId?.let { id -> displayRows.indexOfFirst { it.itemId == id } }?.takeIf { it >= 0 } ?: return@LaunchedEffect
                val layoutInfo = listState.layoutInfo
                val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                val fullyVisible = visibleItem != null &&
                    visibleItem.offset >= layoutInfo.viewportStartOffset &&
                    visibleItem.offset + visibleItem.size <= layoutInfo.viewportEndOffset
                if (!fullyVisible) listState.animateScrollToItem(index)
            }
            Box(modifier = Modifier.weight(1f, fill = false).fillMaxWidth()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                    items(displayRows.size, key = { displayRows[it].itemId }) { position ->
                        when (val row = displayRows[position]) {
                            is QueueDisplayRow.Real -> {
                                val realIndex = itemIds.indexOf(row.item.itemId)
                                QueueRow(
                                    item = row.item,
                                    index = realIndex,
                                    itemIds = itemIds,
                                    selected = row.item.itemId == selectedItemId,
                                    isCurrent = row.item.itemId == currentItemId,
                                    isPlaying = isPlaying,
                                    added = row.item.itemId in addedItemIds,
                                    onTap = { onTap(row.item.itemId) },
                                    onRemove = { onRemove(row.item.itemId) },
                                    onMove = onMove,
                                )
                            }
                            is QueueDisplayRow.Ghost -> GhostQueueRow(row.item)
                        }
                    }
                }
                ScrollIndicator(listState = listState, modifier = Modifier.matchParentSize().wrapContentWidth(Alignment.End))
            }
            QueueActionsRow(
                hasSelection = selectedItemId != null,
                onPlay = onPlaySelected,
                onMoveUp = { onMoveSelected(MoveDirection.Up) },
                onMoveDown = { onMoveSelected(MoveDirection.Down) },
                onAddTo = onOpenAddTo,
                onRemove = onRemoveSelected,
            )
        }
    }
}

/**
 * The equivalence row (docs/design.md §5.1): every one of these four taps
 * acts on [PlaylistUiState.selection]'s queue item and echoes the `:`
 * command it's equivalent to (`:play`/`:mv`/`:add-to`/`:rm`). Disabled
 * (`faint`, not clickable) rather than hidden when nothing is selected, so
 * the row stays a discoverability hint instead of disappearing.
 */
@Composable
private fun QueueActionsRow(
    hasSelection: Boolean,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onAddTo: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // One row, or more when a large font leaves no room for that.
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ActionChip("▶ tocar", hasSelection, onPlay)
        Row {
            ActionChip("↑", hasSelection, onMoveUp, contentDescription = "mover para cima")
            ActionChip("↓", hasSelection, onMoveDown, contentDescription = "mover para baixo")
        }
        ActionChip("+ adicionar a…", hasSelection, onAddTo)
        ActionChip("✕ remover", hasSelection, onRemove)
    }
}

@Composable
private fun ActionChip(label: String, enabled: Boolean, onClick: () -> Unit, contentDescription: String = label, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val color = if (enabled) tokens.dim else tokens.faint
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .combinedClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp)
            .semantics { this.contentDescription = contentDescription },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.textSp()))
    }
}

/** A `:rm`'d item, still shown read-only at roughly its original position (docs/design.md §6.3 review item #1). */
@Composable
private fun GhostQueueRow(item: IshellCore.ItemRow) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = "− ${item.title}",
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            style = TextStyle(color = tokens.err, fontFamily = IshellFontFamily, fontSize = density.textSp()),
        )
    }
}

/**
 * One queue row. ← → alone change modes and ↕ scrolls, as everywhere
 * (docs/design.md §4), so the row's own gestures start by holding it. A
 * single 2D drag covers both, picked by whichever axis moved more at
 * release: mostly-horizontal + leftward beyond the swipe threshold removes
 * the item; mostly-vertical beyond one row's height reorders it past that
 * many neighbors. No floating ghost row / reorder animation — the repo has
 * no existing drag-reorder component to build on, and a
 * lazygit-style dense list doesn't need one.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    item: IshellCore.ItemRow,
    index: Int,
    itemIds: List<String>,
    selected: Boolean,
    /** Whether [item] is the one Media3 currently has loaded — distinct from [isPlaying] (the global playing/paused state), so this row can show a frozen [PlayingState.Paused] indicator instead of hiding it entirely while paused. */
    isCurrent: Boolean,
    isPlaying: Boolean,
    added: Boolean,
    onTap: () -> Unit,
    onRemove: () -> Unit,
    onMove: (itemId: String, afterItemId: String?) -> Unit,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val background = if (selected) tokens.selection else Color.Transparent
    // isCurrent (the track Media3 has loaded) outranks added (ok-green): a track freshly
    // added to the fila that's also already playing is still foremost "the one playing now".
    val foreground = when {
        selected -> tokens.selectionText
        !item.available -> tokens.faint
        isCurrent -> tokens.accent
        added -> tokens.ok
        else -> tokens.fg
    }
    var rowHeightPx by remember { mutableIntStateOf(1) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .onSizeChanged { rowHeightPx = it.height.coerceAtLeast(1) }
            .background(background)
            .pointerInput(item.itemId, index, itemIds) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { dragX = 0f; dragY = 0f },
                    onDrag = { change, dragAmount ->
                        dragX += dragAmount.x
                        dragY += dragAmount.y
                        change.consume()
                    },
                    onDragEnd = {
                        if (kotlin.math.abs(dragX) > kotlin.math.abs(dragY)) {
                            if (dragX < -72f) onRemove()
                        } else {
                            val rowsMoved = (dragY / rowHeightPx).roundToInt()
                            if (rowsMoved != 0) {
                                val afterId = afterItemIdForMove(itemIds, index, rowsMoved)
                                onMove(item.itemId, afterId)
                            }
                        }
                    },
                )
            }
            .combinedClickable(onClick = onTap)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (isCurrent) {
                val playbackState = if (isPlaying) PlayingState.Playing else PlayingState.Paused
                PlayingIndicator(state = playbackState, modifier = Modifier.size(width = 10.dp, height = textSizeDp(-2)))
                BasicText(" ", style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp()))
            } else {
                val marker = if (added) "+" else " "
                BasicText(
                    text = "$marker ",
                    style = TextStyle(color = if (added) tokens.ok else tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                )
            }
            BasicText(
                text = item.title,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        }
        if (!item.available) {
            BasicText(
                text = "indisponível",
                modifier = Modifier.padding(start = 8.dp),
                style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistsPane(
    playlists: List<IshellCore.PlaylistRow>,
    checkedOutId: String?,
    selectedId: String?,
    onTap: (String) -> Unit,
    onHold: (id: String, name: String) -> Unit,
    onOpenMenu: (IshellCore.PlaylistRow) -> Unit,
    onOpenNewPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val listState = rememberLazyListState()
    Pane(
        label = "[3] playlists",
        modifier = modifier,
        contentDescription = "playlists",
        cornerContent = {
            BasicText(
                text = "[+ nova]",
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .combinedClickable(onClick = onOpenNewPlaylist)
                    .padding(horizontal = 6.dp)
                    .semantics { contentDescription = "nova playlist" },
                style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(playlists.size, key = { playlists[it].id }) { index ->
                        val playlist = playlists[index]
                        val isCheckedOut = playlist.id == checkedOutId
                        val background = if (playlist.id == selectedId) tokens.selection else Color.Transparent
                        val foreground = if (playlist.id == selectedId) tokens.selectionText else tokens.fg
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(maxOf(density.minLineHeightDp, 44).dp)
                                .clipToBounds()
                                .background(background)
                                .combinedClickable(onClick = { onTap(playlist.id) }, onLongClick = { onHold(playlist.id, playlist.name) })
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BasicText(
                                text = "${if (isCheckedOut) "* " else "  "}${playlist.name}",
                                overflow = TextOverflow.Ellipsis,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                                style = TextStyle(color = if (isCheckedOut && playlist.id != selectedId) tokens.accent else foreground, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                            )
                            BasicText(
                                text = "${playlist.trackCount}",
                                modifier = Modifier.padding(start = 8.dp),
                                style = TextStyle(color = if (playlist.id == selectedId) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                            )
                            Box(
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .fillMaxHeight()
                                    .widthIn(min = 44.dp)
                                    .combinedClickable(onClick = { onOpenMenu(playlist) })
                                    .semantics { contentDescription = "menu da playlist ${playlist.name}" },
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = "...",
                                    style = TextStyle(color = if (playlist.id == selectedId) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                                )
                            }
                        }
                    }
                }
                ScrollIndicator(listState = listState, modifier = Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommitsPane(
    commits: List<IshellCore.CommitRow>,
    selectedId: String?,
    onTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val now = remember { System.currentTimeMillis() }
    val listState = rememberLazyListState()
    Pane(label = "[4] commits", modifier = modifier, contentDescription = "histórico de commits") {
        if (commits.isEmpty()) {
            BasicText("sem commits", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()))
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(commits.size, key = { commits[it].id }) { index ->
                        val commit = commits[index]
                        val background = if (commit.id == selectedId) tokens.selection else Color.Transparent
                        val foreground = if (commit.id == selectedId) tokens.selectionText else tokens.fg
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = density.minLineHeightDp.dp)
                                .background(background)
                                .combinedClickable(onClick = { onTap(commit.id) })
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = commit.short,
                                style = TextStyle(color = if (commit.id == selectedId) foreground else tokens.accent2, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                            )
                            BasicText(
                                text = " ${commit.message}",
                                overflow = TextOverflow.Ellipsis,
                                maxLines = 1,
                                modifier = Modifier.weight(1f).padding(start = 4.dp),
                                style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                            )
                            BasicText(
                                text = formatRelativeTime(now, commit.createdAtUnixMs),
                                modifier = Modifier.padding(start = 8.dp),
                                style = TextStyle(color = if (commit.id == selectedId) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
                            )
                        }
                    }
                }
                ScrollIndicator(listState = listState, modifier = Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

@Composable
private fun ContextualPane(contextPanel: ContextPanel, loadCover: suspend (String) -> ByteArray?, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    when (contextPanel) {
        ContextPanel.None -> Unit
        is ContextPanel.Preview -> Pane(label = "preview", modifier = modifier, contentDescription = "preview, ${contextPanel.item.title}") {
            // Same cover component/pattern as the library's own preview (LibraryMode's
            // PreviewPaneHorizontal) -- coverUri resolves asynchronously, so it's null for a
            // beat. A side-by-side row, not a tall column: this pane shares its landscape
            // column 50/50 with the queue pane above it, nowhere near tall enough for a
            // full-width cover plus text stacked under it.
            val cover by produceState<ByteArray?>(initialValue = null, contextPanel.coverUri) {
                value = contextPanel.coverUri?.let { loadCover(it) }
            }
            Row {
                TrackCover(coverArt = cover, seed = contextPanel.item.itemId.hashCode(), modifier = Modifier.size(64.dp))
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    BasicText(contextPanel.item.title, style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()))
                    val detail = buildString {
                        contextPanel.item.artist?.let { append(it) }
                        contextPanel.item.album?.let { if (isNotEmpty()) append(" · "); append(it) }
                        contextPanel.item.durationMs?.let { if (isNotEmpty()) append(" · "); append(formatMs(it)) }
                    }
                    if (detail.isNotEmpty()) {
                        BasicText(detail, modifier = Modifier.padding(top = 2.dp), style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)))
                    }
                    if (!contextPanel.item.available) {
                        BasicText("indisponível", modifier = Modifier.padding(top = 4.dp), style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)))
                    }
                    if (contextPanel.uncommitted) {
                        BasicText("não commitado", modifier = Modifier.padding(top = 4.dp), style = TextStyle(color = tokens.warn, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)))
                    }
                }
            }
        }
        is ContextPanel.DiffView -> Pane(label = "diff", modifier = modifier, contentDescription = contextPanel.title) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BasicText(contextPanel.title, style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()))
                val diff = contextPanel.diff
                if (diff.lines.isEmpty() && diff.unchanged == 0) {
                    BasicText("no changes vs itself", modifier = Modifier.padding(top = 4.dp), style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)))
                } else {
                    diff.lines.forEach { line ->
                        val (prefix, color) = when (line.kind) {
                            IshellCore.DiffLineKind.Added -> "+" to tokens.ok
                            IshellCore.DiffLineKind.Removed -> "-" to tokens.err
                            IshellCore.DiffLineKind.Moved -> "~" to tokens.dim
                        }
                        BasicText(
                            text = "$prefix ${line.item.title}",
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 2.dp),
                            style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                        )
                    }
                    BasicText(
                        text = "${diff.unchanged} unchanged",
                        modifier = Modifier.padding(top = 4.dp),
                        style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
                    )
                }
            }
        }
    }
}
