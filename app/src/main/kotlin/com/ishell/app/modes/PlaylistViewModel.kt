// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.modes

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ishell.app.IshellApplication
import com.ishell.app.command.Echo
import com.ishell.app.queue.toEcho
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** What's selected in mode 3's panels (docs/design.md §6.3) — drives [ContextPanel]. */
sealed interface PlaylistSelection {
    data object None : PlaylistSelection
    data class TrackSel(val itemId: String) : PlaylistSelection
    data class PlaylistSel(val playlistId: String) : PlaylistSelection
    data class CommitSel(val commitId: String) : PlaylistSelection
}

/** The bottom contextual panel's content (docs/design.md §6.3/§11 item 4). */
sealed interface ContextPanel {
    data object None : ContextPanel
    /**
     * [coverUri] resolves asynchronously (`null` until then, same as the
     * library's own preview) — see [PlaylistViewModel.selectTrack]. [uncommitted]
     * is true when this item doesn't exist yet in the checked-out playlist's
     * head (an `Added` line in `diffVsBase`), driving the "não commitado" line.
     */
    data class Preview(val item: IshellCore.ItemRow, val coverUri: String? = null, val uncommitted: Boolean = false) : ContextPanel
    data class DiffView(val title: String, val diff: IshellCore.Diff) : ContextPanel
}

/** Already resolved by [PlaylistViewModel.resolveCheckoutTarget] — see `:co`'s decision in docs/design.md §6.3 (6). */
sealed interface CheckoutTarget {
    data class Playlist(val id: String, val name: String) : CheckoutTarget
    data class Commit(val id: String, val label: String) : CheckoutTarget
}

data class PlaylistUiState(
    val playlists: List<IshellCore.PlaylistRow> = emptyList(),
    /** The checked-out playlist's commits, newest first; empty when detached. */
    val commits: List<IshellCore.CommitRow> = emptyList(),
    val selection: PlaylistSelection = PlaylistSelection.None,
    val contextPanel: ContextPanel = ContextPanel.None,
    /**
     * Worktree vs. the checked-out playlist's head — drives panel `[2]`'s
     * `+N -M` corner and per-row `+` markers; `null` when detached (no base
     * to diff against — docs/design.md §6.3 decision 4).
     */
    val diffVsBase: IshellCore.Diff? = null,
    /** Short hash of a commit loaded read-only via `:co <hash>`, distinct from a plain detached "(solta)" queue (docs/design.md §6.3). */
    val readOnlyCommitLabel: String? = null,
)

/**
 * Mode `3` — `playlist` (docs/design.md §6.3): read-only display state for
 * the playlists/commits/diff panels and the selection cursor. All queue
 * mutation + Media3 mirroring is `QueueController`'s job, reached through
 * `PlayerViewModel` — this class only reads `IshellCore.PlaylistStore` and
 * re-reads after every mutation ([refreshAfterMutation], mirroring
 * `LibraryViewModel.launchScan`'s reload-after-scan pattern).
 */
class PlaylistViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PlaylistUiState())
    val uiState: StateFlow<PlaylistUiState> = _uiState.asStateFlow()

    /** Each echo is delivered once, and waits for the screen while a rotation recreates it: a replayed one would come back over newer echoes. */
    private val _playlistEcho = Channel<Echo>(Channel.BUFFERED)
    val playlistEcho: Flow<Echo> = _playlistEcho.receiveAsFlow()

    private var latestWorktree = IshellCore.Worktree(checkedOut = null, items = emptyList(), dirty = false)

    init {
        viewModelScope.launch { refreshPlaylists() }
    }

    private suspend fun store(): IshellCore.PlaylistStoreApi = (getApplication<Application>() as IshellApplication).playlistStore()
    private suspend fun library(): IshellCore.Library = (getApplication<Application>() as IshellApplication).library()

    /** Call whenever `PlayerViewModel.worktreeState` changes (wired in `IshellApp`) — refreshes everything that depends on which playlist is checked out. */
    fun onWorktreeChanged(worktree: IshellCore.Worktree) {
        latestWorktree = worktree
        viewModelScope.launch {
            refreshCommits()
            refreshDiffSummary()
            refreshSelectedContextPanel()
        }
    }

    /** Call whenever `PlayerViewModel.readOnlyCommitLabel` changes (wired in `IshellApp`) — drives `[1]`'s "somente leitura" label. */
    fun onReadOnlyCommitChanged(label: String?) {
        _uiState.value = _uiState.value.copy(readOnlyCommitLabel = label)
    }

    /**
     * Shows the preview immediately with the already-known item fields, then
     * resolves its cover art's `uri` asynchronously (same "available now,
     * filled in a moment later" pattern as the library's own preview — see
     * [com.ishell.app.ui.modes.PreviewColumn]'s `loadCover`), bailing out if
     * the selection moved on by the time it resolves.
     */
    fun selectTrack(itemId: String) {
        val item = latestWorktree.items.firstOrNull { it.itemId == itemId } ?: return
        val uncommitted = _uiState.value.diffVsBase?.lines?.any { it.kind == IshellCore.DiffLineKind.Added && it.item.itemId == itemId } == true
        _uiState.value = _uiState.value.copy(selection = PlaylistSelection.TrackSel(itemId), contextPanel = ContextPanel.Preview(item, uncommitted = uncommitted))
        viewModelScope.launch {
            val uri = item.recordingId?.let { runCatching { library().track(it) }.getOrNull()?.uri }
            val stillSelected = (_uiState.value.selection as? PlaylistSelection.TrackSel)?.itemId == itemId
            if (uri != null && stillSelected) {
                _uiState.value = _uiState.value.copy(contextPanel = ContextPanel.Preview(item, uri, uncommitted))
            }
        }
    }

    fun selectPlaylist(playlistId: String) {
        _uiState.value = _uiState.value.copy(selection = PlaylistSelection.PlaylistSel(playlistId))
        viewModelScope.launch { loadDiffForPlaylistSelection(playlistId) }
    }

    fun selectCommit(commitId: String) {
        _uiState.value = _uiState.value.copy(selection = PlaylistSelection.CommitSel(commitId))
        viewModelScope.launch { loadDiffForCommitSelection(commitId) }
    }

    /** `:log` */
    fun refreshLog() {
        viewModelScope.launch {
            refreshCommits()
            _playlistEcho.send(Echo(": log", "${_uiState.value.commits.size} commits"))
        }
    }

    /** `:diff <nome>` */
    fun diffByName(name: String) {
        viewModelScope.launch {
            val target = _uiState.value.playlists.firstOrNull { it.name == name }
            if (target == null) {
                _playlistEcho.send(IshellCore.PlaylistError.UnknownPlaylist.toEcho())
                return@launch
            }
            selectPlaylist(target.id)
            val diff = loadDiffForPlaylistSelection(target.id)
            val added = diff?.lines?.count { it.kind == IshellCore.DiffLineKind.Added } ?: 0
            val removed = diff?.lines?.count { it.kind == IshellCore.DiffLineKind.Removed } ?: 0
            _playlistEcho.send(Echo(": diff $name", "diff com $name: +$added -$removed"))
        }
    }

    /** The queue row selected in mode 3, if any. `:play` works without one, so it asks here and nothing is an error. */
    fun selectedQueueItemId(): String? = (_uiState.value.selection as? PlaylistSelection.TrackSel)?.itemId

    /** `:rm` operates on whatever's currently selected in the queue pane; emits an error via [playlistEcho] if nothing is. */
    fun requireSelectedQueueItemId(): String? {
        val itemId = selectedQueueItemId()
        if (itemId == null) emitError("nenhum item selecionado", "nenhum item selecionado na fila")
        return itemId
    }

    /** The action row's `+ adicionar a…`/`▶ tocar` (docs/design.md §5.1): the selected queue item's recording id, needed to resolve a track rather than just a worktree-local item id; same "nothing selected" error as [requireSelectedQueueItemId]. */
    fun requireSelectedQueueItemRecordingId(): String? {
        val itemId = requireSelectedQueueItemId() ?: return null
        val recordingId = latestWorktree.items.firstOrNull { it.itemId == itemId }?.recordingId
        if (recordingId == null) emitError("faixa indisponível", "faixa indisponível")
        return recordingId
    }

    /** `:co <nome|hash>` resolution (docs/design.md §6.3 decision 6): an exact playlist name first, else a commit short-hash prefix already loaded in [PlaylistUiState.commits]; emits a not-found error otherwise. */
    fun resolveCheckoutTarget(target: String): CheckoutTarget? {
        _uiState.value.playlists.firstOrNull { it.name == target }?.let { return CheckoutTarget.Playlist(it.id, it.name) }
        _uiState.value.commits.firstOrNull { it.short == target || it.short.startsWith(target) }?.let { return CheckoutTarget.Commit(it.id, it.short) }
        emitError("$target não encontrado", "playlist ou commit $target não encontrado")
        return null
    }

    /** `:rename <novo>` acts on the checked-out playlist (no explicit target); emits "sem playlist ativa" when detached. */
    fun requireCheckedOutPlaylist(): IshellCore.PlaylistRow? {
        val checkedOut = latestWorktree.checkedOut
        if (checkedOut == null) emitError("sem playlist ativa", "sem playlist ativa")
        return checkedOut
    }

    /** `:delete <nome>` targets any playlist by name, not necessarily the checked-out one; emits a not-found error otherwise. */
    fun resolveDeleteTarget(name: String): IshellCore.PlaylistRow? {
        val target = _uiState.value.playlists.firstOrNull { it.name == name }
        if (target == null) emitError("$name não encontrada", "playlist $name não encontrada")
        return target
    }

    /** `:add-to <target>`/the `+ adicionar a…` picker (docs/design.md §5.1) with a [target] that's neither `queue` nor a known playlist name. */
    fun emitUnknownAddToTarget(target: String) {
        emitError("$target não encontrado", "fila ou playlist $target não encontrada")
    }

    private fun emitError(commandText: String, announcement: String) {
        viewModelScope.launch { _playlistEcho.send(Echo(commandText, announcement, isError = true)) }
    }

    /** Call after any mutation dispatched through `QueueController`/`PlayerViewModel` (docs/design.md §6.3). */
    fun refreshAfterMutation() {
        viewModelScope.launch {
            refreshPlaylists()
            refreshCommits()
            refreshDiffSummary()
        }
    }

    private suspend fun refreshPlaylists() {
        val playlists = runCatching { store().playlists() }.getOrDefault(emptyList())
        _uiState.value = _uiState.value.copy(playlists = playlists)
    }

    private suspend fun refreshCommits() {
        val checkedOutId = latestWorktree.checkedOut?.id
        val commits = checkedOutId?.let { id -> runCatching { store().log(id) }.getOrDefault(emptyList()) } ?: emptyList()
        _uiState.value = _uiState.value.copy(commits = commits)
    }

    private suspend fun refreshDiffSummary() {
        val checkedOutId = latestWorktree.checkedOut?.id
        if (checkedOutId == null) {
            _uiState.value = _uiState.value.copy(diffVsBase = null)
            return
        }
        // a=old (head/base), b=new (worktree): items only in the worktree are Added, items only
        // at head are Removed -- matches "what changed in the queue since the last commit".
        val diff = runCatching { store().diff(IshellCore.PlaylistRef.Head(checkedOutId), IshellCore.PlaylistRef.Worktree) }.getOrNull()
        _uiState.value = _uiState.value.copy(diffVsBase = diff)
    }

    private suspend fun refreshSelectedContextPanel() {
        when (val selection = _uiState.value.selection) {
            is PlaylistSelection.TrackSel -> selectTrack(selection.itemId)
            is PlaylistSelection.PlaylistSel -> loadDiffForPlaylistSelection(selection.playlistId)
            is PlaylistSelection.CommitSel -> loadDiffForCommitSelection(selection.commitId)
            PlaylistSelection.None -> Unit
        }
    }

    /** `diff · <atual>..<selecionada>` (docs/design.md §6.3/§11 item 4); `no changes vs itself` when selecting the checked-out playlist. */
    private suspend fun loadDiffForPlaylistSelection(playlistId: String): IshellCore.Diff? {
        val checkedOutId = latestWorktree.checkedOut?.id
        val target = _uiState.value.playlists.firstOrNull { it.id == playlistId } ?: return null
        if (playlistId == checkedOutId) {
            val empty = IshellCore.Diff(emptyList(), 0)
            _uiState.value = _uiState.value.copy(contextPanel = ContextPanel.DiffView("diff · ${target.name}..${target.name}", empty))
            return empty
        }
        val aRef = checkedOutId?.let { IshellCore.PlaylistRef.Head(it) } ?: IshellCore.PlaylistRef.Worktree
        val aName = checkedOutId?.let { id -> _uiState.value.playlists.firstOrNull { it.id == id }?.name } ?: "worktree"
        val diff = runCatching { store().diff(aRef, IshellCore.PlaylistRef.Head(playlistId)) }.getOrNull() ?: return null
        _uiState.value = _uiState.value.copy(contextPanel = ContextPanel.DiffView("diff · $aName..${target.name}", diff))
        return diff
    }

    /** `commit <hash>` (docs/design.md §6.3/§11 item 4). */
    private suspend fun loadDiffForCommitSelection(commitId: String) {
        val checkedOutId = latestWorktree.checkedOut?.id
        val aRef = checkedOutId?.let { IshellCore.PlaylistRef.Head(it) } ?: IshellCore.PlaylistRef.Worktree
        val diff = runCatching { store().diff(aRef, IshellCore.PlaylistRef.Commit(commitId)) }.getOrNull() ?: return
        val short = _uiState.value.commits.firstOrNull { it.id == commitId }?.short ?: commitId.take(5)
        _uiState.value = _uiState.value.copy(contextPanel = ContextPanel.DiffView("commit $short", diff))
    }
}
