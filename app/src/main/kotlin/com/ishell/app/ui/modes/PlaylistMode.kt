// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ishell.app.modes.ContextPanel
import com.ishell.app.modes.PlaylistSelection
import com.ishell.app.modes.PlaylistUiState
import com.ishell.app.queue.GhostItem
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.formatRelativeTime
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.coreffi.IshellCore
import androidx.compose.runtime.produceState
import kotlin.math.roundToInt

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
    onSelectTrack: (String) -> Unit,
    onSelectPlaylist: (String) -> Unit,
    onSelectCommit: (String) -> Unit,
    onMoveItem: (itemId: String, afterItemId: String?) -> Unit,
    onRemoveItem: (String) -> Unit,
    onCheckoutPlaylist: (id: String, name: String) -> Unit,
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

    Column(modifier = modifier.padding(top = 16.dp, start = 8.dp, end = 8.dp, bottom = 8.dp)) {
        Header(worktree, uiState.readOnlyCommitLabel)

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
            val isWide = maxWidth > maxHeight
            if (isWide) {
                Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        QueuePane(
                            displayRows = displayRows,
                            itemCount = worktree.items.size,
                            selectedItemId = (uiState.selection as? PlaylistSelection.TrackSel)?.itemId,
                            currentItemId = currentItemId,
                            addedItemIds = addedItemIds,
                            addedRemoved = addedRemoved,
                            onTap = onSelectTrack,
                            onRemove = onRemoveItem,
                            onMove = onMoveItem,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                        ContextualPane(uiState.contextPanel, loadCover = loadCover, modifier = Modifier.weight(1f).fillMaxWidth())
                    }
                    Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaylistsPane(
                            playlists = uiState.playlists,
                            checkedOutId = worktree.checkedOut?.id,
                            selectedId = (uiState.selection as? PlaylistSelection.PlaylistSel)?.playlistId,
                            onTap = onSelectPlaylist,
                            onHold = onCheckoutPlaylist,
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
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QueuePane(
                        displayRows = displayRows,
                        itemCount = worktree.items.size,
                        selectedItemId = (uiState.selection as? PlaylistSelection.TrackSel)?.itemId,
                        currentItemId = currentItemId,
                        addedItemIds = addedItemIds,
                        addedRemoved = addedRemoved,
                        onTap = onSelectTrack,
                        onRemove = onRemoveItem,
                        onMove = onMoveItem,
                        modifier = Modifier.weight(2f).fillMaxWidth(),
                    )
                    ContextualPane(uiState.contextPanel, loadCover = loadCover, modifier = Modifier.weight(2f).fillMaxWidth())
                    Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaylistsPane(
                            playlists = uiState.playlists,
                            checkedOutId = worktree.checkedOut?.id,
                            selectedId = (uiState.selection as? PlaylistSelection.PlaylistSel)?.playlistId,
                            onTap = onSelectPlaylist,
                            onHold = onCheckoutPlaylist,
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
            text = "drag: reorder · swipe ←: remove · tap: select · hold: checkout",
            modifier = Modifier.padding(top = 6.dp),
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
        )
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
    Row(modifier = Modifier.semantics { contentDescription = "playlist atual: $label" }) {
        BasicText("[1] ", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        BasicText(label, style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueuePane(
    displayRows: List<QueueDisplayRow>,
    itemCount: Int,
    selectedItemId: String?,
    currentItemId: String?,
    addedItemIds: Set<String>,
    addedRemoved: Pair<Int, Int>?,
    onTap: (String) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (itemId: String, afterItemId: String?) -> Unit,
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
        Column(modifier = Modifier.fillMaxSize()) {
            corner?.let {
                BasicText(
                    text = it,
                    modifier = Modifier.align(Alignment.End).padding(bottom = 2.dp),
                    style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
                )
            }
            // Drag-reorder math addresses only real rows -- a ghost row isn't part of the
            // live worktree's order, so it's skipped entirely when computing neighbor indices.
            val itemIds = remember(displayRows) { displayRows.filterIsInstance<QueueDisplayRow.Real>().map { it.item.itemId } }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(displayRows.size, key = { displayRows[it].itemId }) { position ->
                    when (val row = displayRows[position]) {
                        is QueueDisplayRow.Real -> {
                            val realIndex = itemIds.indexOf(row.item.itemId)
                            QueueRow(
                                item = row.item,
                                index = realIndex,
                                itemIds = itemIds,
                                selected = row.item.itemId == selectedItemId,
                                isPlaying = row.item.itemId == currentItemId,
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
        }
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
            style = TextStyle(color = tokens.err, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
    }
}

/**
 * One queue row. A single 2D drag gesture covers both spec gestures, picked
 * by whichever axis moved more at release (no two separate detectors
 * fighting over the same touch stream): mostly-horizontal + leftward beyond
 * the swipe threshold removes the item (mirrors [LibraryMode]'s
 * swipe-right-to-go-up); mostly-vertical beyond one row's height reorders it
 * past that many neighbors. No floating ghost row / reorder animation — the
 * repo has no existing drag-reorder component to build on, and a
 * lazygit-style dense list doesn't need one.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    item: IshellCore.ItemRow,
    index: Int,
    itemIds: List<String>,
    selected: Boolean,
    isPlaying: Boolean,
    added: Boolean,
    onTap: () -> Unit,
    onRemove: () -> Unit,
    onMove: (itemId: String, afterItemId: String?) -> Unit,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val background = if (selected) tokens.selection else Color.Transparent
    val foreground = when {
        selected -> tokens.selectionText
        !item.available -> tokens.faint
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
                detectDragGestures(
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
                                val targetIndex = (index + rowsMoved).coerceIn(0, itemIds.lastIndex)
                                val afterId = when {
                                    targetIndex <= 0 -> null
                                    rowsMoved > 0 -> itemIds[targetIndex]
                                    else -> itemIds[targetIndex - 1]
                                }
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
            val marker = if (isPlaying) "▶" else if (added) "+" else " "
            BasicText(
                text = "$marker ",
                style = TextStyle(color = if (added && !isPlaying) tokens.ok else tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
            BasicText(
                text = item.title,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
        }
        if (!item.available) {
            BasicText(
                text = "indisponível",
                modifier = Modifier.padding(start = 8.dp),
                style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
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
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Pane(label = "[3] playlists", modifier = modifier, contentDescription = "playlists") {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(playlists.size, key = { playlists[it].id }) { index ->
                val playlist = playlists[index]
                val isCheckedOut = playlist.id == checkedOutId
                val background = if (playlist.id == selectedId) tokens.selection else Color.Transparent
                val foreground = if (playlist.id == selectedId) tokens.selectionText else tokens.fg
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = density.minLineHeightDp.dp)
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
                        style = TextStyle(color = if (isCheckedOut && playlist.id != selectedId) tokens.accent else foreground, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                    )
                    BasicText(
                        text = "${playlist.trackCount}",
                        modifier = Modifier.padding(start = 8.dp),
                        style = TextStyle(color = if (playlist.id == selectedId) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                    )
                }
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
    Pane(label = "[4] commits", modifier = modifier, contentDescription = "histórico de commits") {
        if (commits.isEmpty()) {
            BasicText("sem commits", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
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
                            style = TextStyle(color = if (commit.id == selectedId) foreground else tokens.accent2, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                        )
                        BasicText(
                            text = " ${commit.message}",
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            modifier = Modifier.weight(1f).padding(start = 4.dp),
                            style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                        )
                        BasicText(
                            text = formatRelativeTime(now, commit.createdAtUnixMs),
                            modifier = Modifier.padding(start = 8.dp),
                            style = TextStyle(color = if (commit.id == selectedId) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextualPane(contextPanel: ContextPanel, loadCover: suspend (String) -> ByteArray?, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    when (contextPanel) {
        ContextPanel.None -> Pane(label = "preview", modifier = modifier, contentDescription = "nada selecionado") {
            BasicText("selecione um item", style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        }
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
                    BasicText(contextPanel.item.title, style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
                    val detail = buildString {
                        contextPanel.item.artist?.let { append(it) }
                        contextPanel.item.album?.let { if (isNotEmpty()) append(" · "); append(it) }
                        contextPanel.item.durationMs?.let { if (isNotEmpty()) append(" · "); append(formatMs(it)) }
                    }
                    if (detail.isNotEmpty()) {
                        BasicText(detail, modifier = Modifier.padding(top = 2.dp), style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp))
                    }
                    if (!contextPanel.item.available) {
                        BasicText("indisponível", modifier = Modifier.padding(top = 4.dp), style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp))
                    }
                    if (contextPanel.uncommitted) {
                        BasicText("não commitado", modifier = Modifier.padding(top = 4.dp), style = TextStyle(color = tokens.warn, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp))
                    }
                }
            }
        }
        is ContextPanel.DiffView -> Pane(label = "diff", modifier = modifier, contentDescription = contextPanel.title) {
            Column {
                BasicText(contextPanel.title, style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
                val diff = contextPanel.diff
                if (diff.lines.isEmpty() && diff.unchanged == 0) {
                    BasicText("no changes vs itself", modifier = Modifier.padding(top = 4.dp), style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp))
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
                            style = TextStyle(color = color, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
                        )
                    }
                    BasicText(
                        text = "${diff.unchanged} unchanged",
                        modifier = Modifier.padding(top = 4.dp),
                        style = TextStyle(color = tokens.faint, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
                    )
                }
            }
        }
    }
}
