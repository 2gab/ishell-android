// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.modes

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ishell.app.IshellApplication
import com.ishell.app.command.Echo
import com.ishell.app.queue.toEcho
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    data class Preview(val item: IshellCore.ItemRow) : ContextPanel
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

    /** `replay = 1` — see `QueueController._playbackEcho`'s KDoc for why. */
    private val _playlistEcho = MutableSharedFlow<Echo>(replay = 1, extraBufferCapacity = 8)
    val playlistEcho: SharedFlow<Echo> = _playlistEcho

    private var latestWorktree = IshellCore.Worktree(checkedOut = null, items = emptyList(), dirty = false)

    init {
        viewModelScope.launch { refreshPlaylists() }
    }

    private suspend fun store(): IshellCore.PlaylistStoreApi = (getApplication<Application>() as IshellApplication).playlistStore()

    /** Call whenever `PlayerViewModel.worktreeState` changes (wired in `IshellApp`) — refreshes everything that depends on which playlist is checked out. */
    fun onWorktreeChanged(worktree: IshellCore.Worktree) {
        latestWorktree = worktree
        viewModelScope.launch {
            refreshCommits()
            refreshDiffSummary()
            refreshSelectedContextPanel()
        }
    }

    fun selectTrack(itemId: String) {
        val item = latestWorktree.items.firstOrNull { it.itemId == itemId } ?: return
        _uiState.value = _uiState.value.copy(selection = PlaylistSelection.TrackSel(itemId), contextPanel = ContextPanel.Preview(item))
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
            _playlistEcho.emit(Echo(": log", "${_uiState.value.commits.size} commits"))
        }
    }

    /** `:diff <nome>` */
    fun diffByName(name: String) {
        viewModelScope.launch {
            val target = _uiState.value.playlists.firstOrNull { it.name == name }
            if (target == null) {
                _playlistEcho.emit(IshellCore.PlaylistError.UnknownPlaylist.toEcho())
                return@launch
            }
            selectPlaylist(target.id)
            val diff = loadDiffForPlaylistSelection(target.id)
            val added = diff?.lines?.count { it.kind == IshellCore.DiffLineKind.Added } ?: 0
            val removed = diff?.lines?.count { it.kind == IshellCore.DiffLineKind.Removed } ?: 0
            _playlistEcho.emit(Echo(": diff $name", "diff com $name: +$added -$removed"))
        }
    }

    /** `:rm` operates on whatever's currently selected in the queue pane; emits an error via [playlistEcho] if nothing is. */
    fun requireSelectedQueueItemId(): String? {
        val itemId = (_uiState.value.selection as? PlaylistSelection.TrackSel)?.itemId
        if (itemId == null) emitError("nenhum item selecionado", "nenhum item selecionado na fila")
        return itemId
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

    private fun emitError(commandText: String, announcement: String) {
        viewModelScope.launch { _playlistEcho.emit(Echo(commandText, announcement, isError = true)) }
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
