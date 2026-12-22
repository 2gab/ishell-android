// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import com.ishell.app.command.Echo
import com.ishell.app.command.MoveDirection
import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobRegistry
import com.ishell.app.jobs.JobState
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val FORCE_WINDOW_MS = 5_000L

/** Default for how long a dirty worktree sits untouched before autosave groups it into one commit (docs/design.md §6.3 item 5) — config key `[playlist] autosave_interval`. */
private const val DEFAULT_AUTOSAVE_DEBOUNCE_MS = 30_000L

/**
 * A `:rm`'d item kept visible in the queue pane as a ghost row (docs/design.md
 * §6.3/03-playlist.png) at roughly the position it occupied, until the next
 * commit/checkout — see [QueueController.ghostRemovals]'s KDoc for how
 * [precedingItemId] is used to place it.
 */
data class GhostItem(val precedingItemId: String?, val item: IshellCore.ItemRow)

/** One queued Media3 item, addressed by the worktree's own `item_id` (docs/design.md §6.3) — see [QueuePlayer]'s KDoc. */
data class QueueMediaItem(
    val itemId: String,
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val trackNo: Int?,
    val discNo: Int?,
    val year: Int?,
    /** The core recording behind this entry — what a play is recorded against (docs/design.md §6.8). */
    val recordingId: String? = null,
    /** The library's duration, the play tracker's fallback until the player knows the real one. */
    val durationMs: Long? = null,
    /** On the track the user tapped, on a queue it replaced ([QueueController.playFromLibrary]), unique to that tap: what it cuts off was skipped (docs/design.md §6.8). */
    val pickId: Long? = null,
)

/**
 * The real Media3 queue, abstracted so [QueueController] is unit-testable
 * with a fake instead of a real `MediaController`. `mediaId` throughout is
 * the worktree `item_id`, not a recording id (docs/design.md §6.3 — unlike
 * the recording id, it's unique even across duplicate tracks and is what
 * `worktree_remove`/`worktree_move` address).
 */
interface QueuePlayer {
    fun mediaIds(): List<String>
    fun currentMediaId(): String?
    fun currentPositionMs(): Long
    fun setMediaItems(items: List<QueueMediaItem>, startIndex: Int, startPositionMs: Long = 0L)
    fun addMediaItem(index: Int, item: QueueMediaItem)
    fun removeMediaItem(index: Int)
    fun moveMediaItem(from: Int, to: Int)

    /** Jumps playback to the item already at [index] (the action row's `▶ tocar` on a selected queue row — docs/design.md §5.1), without rebuilding the queue. */
    fun seekToIndex(index: Int)
    fun prepare()
    fun play()
}

/**
 * The `afterItemId` to pass to `IshellCore.PlaylistStoreApi.worktreeMove` to
 * shift the item at [index] in [itemIds] by [rowsMoved] slots (negative =
 * up/earlier, positive = down/later) — shared by the queue row's drag
 * gesture ([com.ishell.app.ui.modes.QueuePane]) and the action row's `↑`/`↓`
 * tap ([QueueController.moveSelected]). `null` means "move to the front".
 */
fun afterItemIdForMove(itemIds: List<String>, index: Int, rowsMoved: Int): String? {
    val targetIndex = (index + rowsMoved).coerceIn(0, itemIds.lastIndex)
    return when {
        targetIndex <= 0 -> null
        rowsMoved > 0 -> itemIds[targetIndex]
        else -> itemIds[targetIndex - 1]
    }
}

/**
 * The single owner of worktree mutation + Media3 mirroring (docs/design.md
 * §6.3, item 2 of the etapa 4b task: "queue = worktree, source of truth in
 * the core"). Every public method is serialized behind [mutex] — one
 * operation at a time, in arrival order, so two fast taps/gestures never
 * race into interleaved core + Media3 calls — and, after any incremental
 * (non-wholesale) Media3 edit, [verifyConsistency] re-checks the mirror
 * against the worktree and rebuilds it wholesale on any drift.
 *
 * Plain class, not an `AndroidViewModel`, precisely so it's constructible
 * with fakes (a fake [IshellCore.PlaylistStore]-backed test double isn't
 * practical since that's a real uniffi object; tests instead fake
 * [QueuePlayer] and drive the controller against a real throwaway SQLite
 * [IshellCore.PlaylistStore], same fixture style as `LibraryInstrumentedTest`
 * — see `QueueControllerTest`/`QueueControllerInstrumentedTest`).
 */
class QueueController(
    private val store: IshellCore.PlaylistStoreApi,
    /** Resolves a recording id to its library row (for the playable `uri`/full metadata) — `IshellCore.Library::track`, a plain suspend lambda so this is fakeable in a JVM unit test. */
    private val resolveTrack: suspend (String) -> IshellCore.TrackRow?,
    private val queuePlayer: QueuePlayer,
    private val clock: () -> Long = System::currentTimeMillis,
    private val logWarn: (String) -> Unit = {},
    /** The autosave preference (docs/design.md §6.3 item 5) — [PlaylistSettings.autosaveEnabled] in production, a plain lambda here so it's fakeable in a JVM unit test. */
    private val autosaveEnabled: () -> Boolean = { true },
    /** The autosave debounce — [PlaylistSettings.autosaveDelayMs] in production; read each time a timer starts, so a new `autosave_interval` applies from the next edit on. */
    private val autosaveDelayMs: () -> Long = { DEFAULT_AUTOSAVE_DEBOUNCE_MS },
    /** Hosts the autosave debounce timer (see [scheduleAutosave]) — pass the owning `ViewModel`'s `viewModelScope` in production so the timer dies with it; a test passes its own `TestScope` to drive the delay with virtual time. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    /** Where the autosave shows up as a job (mode 7): `wait` while the debounce runs, `run` while it commits. */
    private val jobs: JobRegistry = JobRegistry(),
    private val detachedEdits: DetachedEdits = DetachedEdits.None,
) {
    private val mutex = Mutex()

    /** What each item in the player plays, which a `MediaController` doesn't tell. */
    private val mirroredUris = HashMap<String, String>()
    private var autosaveJob: Job? = null
    private var autosaveRow: JobRegistry.Handle? = null

    private val _worktreeState = MutableStateFlow(IshellCore.Worktree(checkedOut = null, items = emptyList(), dirty = false))
    val worktreeState: StateFlow<IshellCore.Worktree> = _worktreeState.asStateFlow()

    /** `replay = 1` so a late subscriber (a UI just collecting, or a test with no collector at all) can still read the latest result via [SharedFlow.replayCache] instead of racing to subscribe before the next mutation emits. */
    private val _playbackEcho = MutableSharedFlow<Echo>(replay = 1, extraBufferCapacity = 8)
    val playbackEcho: SharedFlow<Echo> = _playbackEcho

    /**
     * Items `:rm`'d from the checked-out playlist's worktree since its last
     * commit/checkout, oldest first. Each remembers the real item it
     * directly followed (`null` = was first) at the moment it was removed —
     * placing it back at that same spot reconstructs the original order even
     * for runs of adjacent removals, since by induction every later removal
     * in the run resolves to the same still-real anchor the first one did
     * (the ones in between are already gone from the live worktree, so they
     * can't be picked as an anchor). Only tracks removals from this process's
     * lifetime — like [restore], a relaunch doesn't reconstruct history from
     * before it; an accepted scope cut, since no core API exposes a ref's
     * full item list to rebuild this from after the fact.
     */
    private val _ghostRemovals = MutableStateFlow<List<GhostItem>>(emptyList())
    val ghostRemovals: StateFlow<List<GhostItem>> = _ghostRemovals.asStateFlow()

    /**
     * The short hash of a commit loaded read-only via [checkoutCommitRef],
     * distinct from a plain detached "(solta)" queue (docs/design.md §6.3) —
     * cleared by anything that moves the worktree away from that exact
     * loaded snapshot: a fresh [restore], a library replace, any queue edit,
     * or checking out a playlist/branch.
     */
    private val _readOnlyCommitLabel = MutableStateFlow<String?>(null)
    val readOnlyCommitLabel: StateFlow<String?> = _readOnlyCommitLabel.asStateFlow()

    /**
     * The queue is on no playlist and was edited by hand since it came to be:
     * tracks added, removed or reordered. Playing from the library, skipping
     * and [playAgain] are no edits. Replacing it would lose that work, so it
     * asks first ([playFromLibrary]); `:branch <nome>` saves it.
     */
    private val _detachedEdited = MutableStateFlow(false)
    val detachedEdited: StateFlow<Boolean> = _detachedEdited.asStateFlow()

    /** When the pending autosave fires, in [clock]'s time; `null` while none is waiting (the home's `autosave em Ns`). */
    private val _autosaveAtMs = MutableStateFlow<Long?>(null)
    val autosaveAtMs: StateFlow<Long?> = _autosaveAtMs.asStateFlow()

    /** Set when a [playFromLibrary] is blocked; a second call before this deadline forces through (docs/design.md §6.3 item 2). */
    private var blockedReplaceDeadlineMs: Long? = null

    /**
     * Restores the Media3 queue from the worktree at app startup. Position/
     * current index intentionally restart from zero (not preserved) — a
     * one-time startup simplification, not the drift-recovery path in
     * [verifyConsistency]. Prepares but does not play.
     */
    suspend fun restore() = mutex.withLock {
        val worktree = store.worktree()
        rebuildMedia3(worktree)
        _detachedEdited.value = detachedEdits.load()
        if (worktree.checkedOut != null) setDetachedEdited(false)
        _worktreeState.value = worktree
        _ghostRemovals.value = emptyList()
        _readOnlyCommitLabel.value = null
        // Changes the last process left uncommitted: its timer died with it.
        scheduleAutosave(worktree)
    }

    /**
     * The library changed under the queue: a track that was missing is back,
     * or an item's track is in another file. What's playing goes on; only the
     * other items come, go or change file.
     */
    suspend fun libraryChanged() = mutex.withLock {
        val worktree = store.worktree()
        _worktreeState.value = worktree
        val expected = resolveMediaItems(worktree)
        val uris = expected.associate { it.itemId to it.uri }
        val mirrored = queuePlayer.mediaIds().toMutableList()
        val current = queuePlayer.currentMediaId()
        // Its file is gone but it may still be playing: the next edit of the queue takes it out.
        if (current != null && current in mirrored && current !in uris) return@withLock
        for (index in mirrored.indices.reversed()) {
            val itemId = mirrored[index]
            if (itemId == current || (itemId in uris && uris[itemId] == mirroredUris[itemId])) continue
            queuePlayer.removeMediaItem(index)
            mirrored.removeAt(index)
        }
        val wasEmpty = mirrored.isEmpty()
        expected.forEachIndexed { index, item ->
            if (mirrored.getOrNull(index) == item.itemId) return@forEachIndexed
            addToPlayer(index, item)
            mirrored.add(index, item.itemId)
        }
        if (wasEmpty && expected.isNotEmpty()) queuePlayer.prepare()
        verifyConsistency(worktree)
    }

    /**
     * Replaces the queue with [tracks] starting at [startIndex] (docs/design.md
     * §6.4: tapping a track in library mode plays its album from there).
     * Detaches any checked-out playlist first, so it stays at its last commit,
     * never silently dirtied by an unrelated "play this instead" tap. If that
     * would lose work (a playlist's uncommitted changes, or a loose queue
     * [detachedEdited] by hand), refuses with an `E37` echo unless [force] is
     * set or this is a second call within [FORCE_WINDOW_MS] of a blocked one.
     */
    suspend fun playFromLibrary(tracks: List<IshellCore.TrackRow>, startIndex: Int, force: Boolean = false) = mutex.withLock {
        if (tracks.isEmpty()) return@withLock
        try {
            // Autosave (docs/design.md §6.3 item 5): commit the outgoing playlist's pending
            // changes first instead of blocking with E37 -- only `force`'s manual-mode discard
            // path still loses dirty work on purpose. No-ops (see autosaveCommitIfDirty) when
            // disabled, detached (nothing to commit onto), or already clean.
            if (autosaveEnabled()) autosaveCommitIfDirty()
            val current = store.worktree()
            val bypassGuard = force || withinForceWindow()
            // A loose queue is dirty to the core as soon as it's played: what counts is whether it was edited.
            val losesWork = if (current.checkedOut != null) current.dirty else _detachedEdited.value
            if (losesWork && !bypassGuard) {
                blockedReplaceDeadlineMs = clock() + FORCE_WINDOW_MS
                _playbackEcho.emit(IshellCore.PlaylistError.DirtyWorktree.toEcho(detachedEdited = _detachedEdited.value))
                return@withLock
            }
            blockedReplaceDeadlineMs = null

            if (current.checkedOut != null) {
                store.detach()
                setDetachedEdited(current.dirty)
                // Nothing was thrown away yet: if the replace below fails, this queue goes on, loose.
                _worktreeState.value = store.worktree()
            }
            store.worktreeReplace(tracks.map { it.id })
            val updated = store.worktree()

            val clampedIndex = startIndex.coerceIn(0, tracks.lastIndex)
            val targetItemId = updated.items.getOrNull(clampedIndex)?.itemId
            rebuildMedia3(updated, preserveCurrentItemId = targetItemId, pickedItemId = targetItemId)
            queuePlayer.play()
            setDetachedEdited(false)
            _worktreeState.value = updated
            _ghostRemovals.value = emptyList()
            _readOnlyCommitLabel.value = null

            val title = tracks.getOrNull(clampedIndex)?.title.orEmpty()
            _playbackEcho.emit(Echo(": play $title", "tocando $title"))
            verifyConsistency(updated)
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        }
    }

    /** Resolves [recordingId] through the library then appends it, same as [queueAdd] — for callers that only have a recording id: the action row's `+ adicionar a…` and the library preview's "add to queue" (docs/design.md §5.1/§6.4). */
    suspend fun queueAddRecording(recordingId: String) {
        val track = resolveTrack(recordingId) ?: run {
            _playbackEcho.emit(IshellCore.PlaylistError.UnknownRecording.toEcho())
            return
        }
        queueAdd(track)
    }

    /** Adds one library track to the end of the queue (docs/design.md §6.4 "hold: queue"); dirties any checked-out playlist. */
    suspend fun queueAdd(track: IshellCore.TrackRow) = mutex.withLock {
        try {
            val before = store.worktree()
            store.worktreeInsert(afterItemId = before.items.lastOrNull()?.itemId, recordingIds = listOf(track.id))
            val after = store.worktree()
            val newItem = after.items.last()
            addToPlayer(queuePlayer.mediaIds().size, track.toQueueItem(newItem.itemId))
            noteEdit(before, after)
            _worktreeState.value = after
            _readOnlyCommitLabel.value = null
            _playbackEcho.emit(Echo(": queue add ${track.title}", "${track.title} adicionado à fila"))
            verifyConsistency(after)
            scheduleAutosave(after)
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        }
    }

    /**
     * `:rm` — removes one item from the worktree, mirroring the removal into
     * Media3 if it was actually queued there, and keeps it as a [GhostItem]
     * (see that class's KDoc) so the queue pane can still show it until the
     * next commit/checkout.
     */
    suspend fun removeItem(itemId: String) = mutex.withLock {
        try {
            val before = store.worktree()
            val removedIndex = before.items.indexOfFirst { it.itemId == itemId }
            if (removedIndex == -1) return@withLock
            val removedItem = before.items[removedIndex]
            val precedingItemId = before.items.getOrNull(removedIndex - 1)?.itemId
            val mediaIndex = mediaIndexOf(before, itemId)
            store.worktreeRemove(itemId)
            val after = store.worktree()
            mediaIndex?.let { queuePlayer.removeMediaItem(it) }
            noteEdit(before, after)
            _worktreeState.value = after
            _ghostRemovals.value = _ghostRemovals.value + GhostItem(precedingItemId, removedItem)
            _readOnlyCommitLabel.value = null
            _playbackEcho.emit(Echo(": rm", "item removido da fila"))
            verifyConsistency(after)
            scheduleAutosave(after)
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        }
    }

    /** Drag-to-reorder in the queue pane (docs/design.md §6.3). */
    suspend fun moveItem(itemId: String, afterItemId: String?) = mutex.withLock {
        try {
            val before = store.worktree()
            val fromIndex = mediaIndexOf(before, itemId)
            store.worktreeMove(itemId, afterItemId)
            val after = store.worktree()
            val toIndex = mediaIndexOf(after, itemId)
            if (fromIndex != null && toIndex != null) queuePlayer.moveMediaItem(fromIndex, toIndex)
            noteEdit(before, after)
            _worktreeState.value = after
            _readOnlyCommitLabel.value = null
            _playbackEcho.emit(Echo(": move", "item reordenado"))
            verifyConsistency(after)
            scheduleAutosave(after)
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        }
    }

    /** The action row's `▶ tocar` (docs/design.md §5.1): jumps playback straight to [itemId], without replacing/rebuilding the queue. A no-op (with an error echo) if [itemId] isn't a currently playable (available) queue item. */
    suspend fun playSelected(itemId: String) = mutex.withLock {
        val worktree = store.worktree()
        val item = worktree.items.firstOrNull { it.itemId == itemId } ?: return@withLock
        val mediaIndex = mediaIndexOf(worktree, itemId)
        if (mediaIndex == null) {
            _playbackEcho.emit(Echo(": play", "faixa indisponível", isError = true))
            return@withLock
        }
        queuePlayer.seekToIndex(mediaIndex)
        queuePlayer.play()
        _playbackEcho.emit(Echo(": play ${item.title}", "tocando ${item.title}"))
    }

    /**
     * A tap on an already played track in the home's `queue` (docs/design.md
     * §6.1). Still in the queue, playback jumps to its entry closest to the
     * current one; otherwise it's inserted right after the current track and
     * played from there, so the rest of the queue stays as it is.
     */
    suspend fun playAgain(recordingId: String) = mutex.withLock {
        try {
            val before = store.worktree()
            val playable = before.items.filter { it.available }
            val currentIndex = playable.indexOfFirst { it.itemId == queuePlayer.currentMediaId() }
            val queued = playable.indices.filter { playable[it].recordingId == recordingId }.minByOrNull { kotlin.math.abs(it - currentIndex) }
            if (queued != null) {
                queuePlayer.seekToIndex(queued)
                queuePlayer.play()
                _playbackEcho.emit(Echo(": play ${playable[queued].title}", "tocando ${playable[queued].title}"))
                return@withLock
            }
            val track = resolveTrack(recordingId) ?: throw IshellCore.PlaylistError.UnknownRecording
            val anchor = playable.getOrNull(currentIndex) ?: before.items.lastOrNull()
            store.worktreeInsert(afterItemId = anchor?.itemId, recordingIds = listOf(recordingId))
            val after = store.worktree()
            val known = before.items.mapTo(HashSet()) { it.itemId }
            val inserted = after.items.first { it.itemId !in known }
            val mediaIndex = mediaIndexOf(after, inserted.itemId) ?: throw IshellCore.PlaylistError.UnknownRecording
            addToPlayer(mediaIndex, track.toQueueItem(inserted.itemId))
            _worktreeState.value = after
            _readOnlyCommitLabel.value = null
            verifyConsistency(after)
            queuePlayer.seekToIndex(mediaIndex)
            queuePlayer.prepare()
            queuePlayer.play()
            _playbackEcho.emit(Echo(": play ${track.title}", "tocando ${track.title}"))
            scheduleAutosave(after)
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        }
    }

    /** The action row's `↑`/`↓ mover` (docs/design.md §5.1): shifts [itemId] one slot via [afterItemIdForMove], same underlying op as [moveItem]'s drag gesture. */
    suspend fun moveSelected(itemId: String, direction: MoveDirection) = mutex.withLock {
        try {
            val before = store.worktree()
            val itemIds = before.items.map { it.itemId }
            val index = itemIds.indexOf(itemId)
            if (index == -1) return@withLock
            val rowsMoved = if (direction == MoveDirection.Up) -1 else 1
            val afterId = afterItemIdForMove(itemIds, index, rowsMoved)
            val fromIndex = mediaIndexOf(before, itemId)
            store.worktreeMove(itemId, afterId)
            val after = store.worktree()
            val toIndex = mediaIndexOf(after, itemId)
            if (fromIndex != null && toIndex != null) queuePlayer.moveMediaItem(fromIndex, toIndex)
            noteEdit(before, after)
            _worktreeState.value = after
            _readOnlyCommitLabel.value = null
            val token = if (direction == MoveDirection.Up) "up" else "down"
            _playbackEcho.emit(Echo(": mv $token", "item movido"))
            verifyConsistency(after)
            scheduleAutosave(after)
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        }
    }

    /** `:w [mensagem]` — commits the worktree's net change onto the checked-out playlist (manual, independent of [autosaveEnabled]). */
    suspend fun commit(message: String?) = mutex.withLock {
        try {
            cancelAutosaveTimer()
            takeAutosaveRow()?.drop() // `:w` does the waiting autosave's work.
            val row = store.commit(message.orEmpty())
            _worktreeState.value = store.worktree()
            _ghostRemovals.value = emptyList()
            _playbackEcho.emit(Echo(": w", "commit ${row.short}: +${row.added} -${row.removed}"))
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho(isWriteCommand = true))
        }
    }

    /**
     * Groups whatever's dirty into one commit right now, bypassing the 30s
     * debounce (docs/design.md §6.3 item 5) — the three event-driven
     * triggers: leaving mode 3, the app going to background, and (via
     * [checkoutPlaylist]/[checkoutCommitRef] calling [autosaveCommitIfDirty]
     * directly) switching playlists. A thin public wrapper so UI call sites
     * don't need their own mutex handling. Nothing happens with autosave off.
     */
    suspend fun autosaveNow() = mutex.withLock { if (autosaveEnabled()) autosaveCommitIfDirty() }

    /** `autosave` was switched in mode `C`: off drops the pending timer, on starts one for what's already uncommitted. */
    suspend fun onAutosaveToggled() = mutex.withLock { scheduleAutosave(store.worktree()) }

    /** `:branch <nome>` — snapshots the worktree into a new playlist and checks it out (core does the checkout itself). Returns whether it succeeded, so the new-playlist picker (docs/design.md §6.3) knows whether to close itself or keep showing a [IshellCore.PlaylistError.DuplicateName] echo. */
    suspend fun createBranch(name: String): Boolean = mutex.withLock {
        try {
            val row = store.createPlaylist(name, IshellCore.PlaylistSource.Worktree)
            setDetachedEdited(false)
            _worktreeState.value = store.worktree()
            _ghostRemovals.value = emptyList()
            _readOnlyCommitLabel.value = null
            _playbackEcho.emit(Echo(": branch ${row.name}", "playlist ${row.name} criada"))
            true
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
            false
        }
    }

    /** "criar vazia" in the new-playlist picker (docs/design.md §5.1/§6.3): creates a trackless playlist without touching the worktree or checking it out. Returns whether it succeeded, same contract as [createBranch]. */
    suspend fun createEmptyPlaylist(name: String): Boolean = mutex.withLock {
        try {
            val row = store.createPlaylist(name, IshellCore.PlaylistSource.Empty)
            _playbackEcho.emit(Echo("playlist ${row.name} criada vazia", "playlist ${row.name} criada vazia", isOk = true))
            true
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
            false
        }
    }

    /**
     * `+ adicionar a…` resolved to a playlist that isn't checked out
     * (docs/design.md §5.1): appends [recordingId] onto [playlistId] as one
     * new commit, without touching the live worktree. Falls back to
     * [queueAddRecording] — the same path as adding to the checked-out
     * playlist — if [playlistId] raced into becoming the checked-out one
     * between the picker resolving its target and this call running; that
     * race is never shown to the user as an error.
     */
    suspend fun appendToPlaylist(playlistId: String, playlistName: String, recordingId: String) {
        try {
            store.appendToPlaylist(playlistId, listOf(recordingId))
            _playbackEcho.emit(Echo(": add-to $playlistName", "+1 em $playlistName", isOk = true))
        } catch (_: IshellCore.PlaylistError.PlaylistCheckedOut) {
            queueAddRecording(recordingId)
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        }
    }

    /**
     * The playlist `⋯` menu's `duplicar` (docs/design.md §6.3): copies
     * [sourceId]'s current head commit into a new playlist named [newName]
     * via [IshellCore.PlaylistSource.Commit] — unlike `:branch`, this never
     * touches the worktree or checks the copy out, since it isn't creating a
     * snapshot of "what's playing now", just cloning another playlist's history.
     */
    suspend fun duplicatePlaylist(sourceId: String, sourceName: String, newName: String): Boolean = mutex.withLock {
        try {
            val headCommitId = store.log(sourceId).firstOrNull()?.id ?: throw IshellCore.PlaylistError.UnknownPlaylist
            val row = store.createPlaylist(newName, IshellCore.PlaylistSource.Commit(headCommitId))
            _playbackEcho.emit(Echo(": dup ${row.name}", "playlist ${row.name} duplicada de $sourceName"))
            true
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
            false
        }
    }

    /** `:co[!] <nome>` (already resolved to a playlist id by the caller — see `PlaylistViewModel`). */
    suspend fun checkoutPlaylist(id: String, name: String, force: Boolean) = mutex.withLock {
        try {
            // Autosave (docs/design.md §6.3 item 5): group pending edits onto the outgoing
            // playlist before switching away, rather than requiring `force` to discard them.
            if (autosaveEnabled()) autosaveCommitIfDirty()
            // A loose queue nobody edited has nothing to lose, though it's dirty to the core: same rule as [playFromLibrary].
            val unedited = store.worktree().checkedOut == null && !_detachedEdited.value
            store.checkout(id, force || unedited)
            setDetachedEdited(false)
            val after = store.worktree()
            rebuildMedia3(after)
            _worktreeState.value = after
            _ghostRemovals.value = emptyList()
            _readOnlyCommitLabel.value = null
            _playbackEcho.emit(Echo(": co $name", "playlist $name"))
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho(detachedEdited = _detachedEdited.value))
        }
    }

    /** `:co <hash>` (already resolved to a commit id) — always detached/read-only, no force override (matches the core). */
    suspend fun checkoutCommitRef(commitId: String, label: String) = mutex.withLock {
        try {
            // Same autosave-before-switching rationale as checkoutPlaylist.
            if (autosaveEnabled()) autosaveCommitIfDirty()
            store.checkoutCommit(commitId)
            setDetachedEdited(false)
            val after = store.worktree()
            rebuildMedia3(after)
            _worktreeState.value = after
            _ghostRemovals.value = emptyList()
            _readOnlyCommitLabel.value = label
            _playbackEcho.emit(Echo(": co $label", "commit $label, somente leitura"))
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho(detachedEdited = _detachedEdited.value))
        }
    }

    /** `:rename <novo>` — renames the checked-out playlist. */
    suspend fun renamePlaylist(id: String, newName: String): Boolean = mutex.withLock {
        try {
            store.renamePlaylist(id, newName)
            _worktreeState.value = store.worktree()
            _playbackEcho.emit(Echo(": rename $newName", "playlist renomeada para $newName"))
            true
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
            false
        }
    }

    /** `:delete! <nome>` (confirmation already required by the caller/parser). */
    suspend fun deletePlaylist(id: String, name: String) = mutex.withLock {
        try {
            val before = store.worktree()
            store.deletePlaylist(id)
            // Its queue goes on, loose, with whatever wasn't committed.
            if (before.checkedOut?.id == id) setDetachedEdited(before.dirty)
            _worktreeState.value = store.worktree()
            _playbackEcho.emit(Echo(": delete! $name", "playlist $name apagada"))
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        }
    }

    /**
     * Restarts the "no new changes" autosave debounce ([autosaveDelayMs], 30s by default) (docs/design.md
     * §6.3 item 5) on [worktree] — cancels any still-pending timer first, so
     * a burst of edits (e.g. 5 quick `:queue add`s) collapses into whatever
     * the *last* one schedules, rather than firing once per edit. No-ops
     * (and clears any stale pending timer) when autosave is off or there's
     * nothing dirty to group.
     */
    private fun scheduleAutosave(worktree: IshellCore.Worktree) {
        cancelAutosaveTimer()
        if (!autosaveEnabled() || worktree.checkedOut == null || !worktree.dirty) {
            takeAutosaveRow()?.drop()
            return
        }
        val delayMs = autosaveDelayMs()
        // A burst of edits is one waiting job, however often the timer restarts.
        val row = autosaveRow ?: jobs.start(JobKind.PlaylistAutosave, JobState.Wait).also { autosaveRow = it }
        _autosaveAtMs.value = clock() + delayMs
        autosaveJob = scope.launch {
            delay(delayMs)
            // Clear the reference to *this* job before calling autosaveCommitIfDirty -- its
            // first step is cancelAutosaveTimer(), and cancelling the job that's currently
            // running it would self-cancel, aborting before the commit ever runs.
            autosaveJob = null
            mutex.withLock { autosaveCommitIfDirty() }
        }.also { timer ->
            // The owning ViewModel went away with the timer pending: nothing is waiting anymore.
            timer.invokeOnCompletion { if (!scope.isActive) row.drop() }
        }
    }

    private fun takeAutosaveRow(): JobRegistry.Handle? = autosaveRow.also { autosaveRow = null }

    private fun cancelAutosaveTimer() {
        autosaveJob?.cancel()
        autosaveJob = null
        _autosaveAtMs.value = null
    }

    /**
     * Groups the dirty worktree's accumulated edits into one commit, using
     * the core's own auto-generated "+N -M" message (an empty message, same
     * as a bare `:w` — see `create_commit_row` in `ishell-core`). Only
     * called while [mutex] is already held — every call site either already
     * holds it ([playFromLibrary], [checkoutPlaylist], [checkoutCommitRef],
     * [autosaveNow]) or acquires it itself first ([scheduleAutosave]'s timer).
     * No-ops when there's nothing to commit onto (a detached/"solta"
     * worktree — same case manual `:w` would hit [IshellCore.PlaylistError.DetachedWorktree]
     * for) or nothing dirty. Silent on [IshellCore.PlaylistError.NoChanges]
     * (a burst that netted to zero, e.g. add-then-remove of the same track)
     * — nothing to group, not worth an echo.
     */
    private suspend fun autosaveCommitIfDirty() {
        cancelAutosaveTimer()
        val waiting = takeAutosaveRow()
        val worktree = store.worktree()
        if (worktree.checkedOut == null || !worktree.dirty) {
            waiting?.drop()
            return
        }
        val row = waiting?.also { it.running() } ?: jobs.start(JobKind.PlaylistAutosave)
        var saved = false
        try {
            val commit = store.commit("")
            saved = true
            _worktreeState.value = store.worktree()
            _ghostRemovals.value = emptyList()
            _playbackEcho.emit(Echo(": w (auto)", "commit automático ${commit.short}: +${commit.added} -${commit.removed}"))
        } catch (_: IshellCore.PlaylistError.NoChanges) {
            // Net-zero burst -- nothing to group.
            row.drop()
        } catch (e: IshellCore.PlaylistError) {
            _playbackEcho.emit(e.toEcho())
        } finally {
            row.finish(stopped = !saved)
        }
    }

    /** An edit that left the same items in the same order (a move at the edge) is none. */
    private suspend fun noteEdit(before: IshellCore.Worktree, after: IshellCore.Worktree) {
        if (after.checkedOut == null && before.items.map { it.itemId } != after.items.map { it.itemId }) setDetachedEdited(true)
    }

    private suspend fun setDetachedEdited(edited: Boolean) {
        if (_detachedEdited.value == edited) return
        detachedEdits.save(edited)
        _detachedEdited.value = edited
    }

    private fun withinForceWindow(): Boolean {
        val deadline = blockedReplaceDeadlineMs ?: return false
        return clock() <= deadline
    }

    private fun IshellCore.TrackRow.toQueueItem(itemId: String) = QueueMediaItem(
        itemId = itemId,
        uri = uri,
        title = title,
        artist = artist,
        album = album,
        trackNo = trackNo,
        discNo = discNo,
        year = year,
        recordingId = id,
        durationMs = durationMs,
    )

    private fun addToPlayer(index: Int, item: QueueMediaItem) {
        mirroredUris[item.itemId] = item.uri
        queuePlayer.addMediaItem(index, item)
    }

    /** Position (ignoring unavailable items, which Media3 never holds) of [itemId] in [worktree], or `null` if absent/unavailable. */
    private fun mediaIndexOf(worktree: IshellCore.Worktree, itemId: String): Int? {
        val index = worktree.items.filter { it.available }.indexOfFirst { it.itemId == itemId }
        return index.takeIf { it >= 0 }
    }

    /** Resolves each available worktree item's playable `uri`/full metadata through the library. */
    private suspend fun resolveMediaItems(worktree: IshellCore.Worktree): List<QueueMediaItem> =
        worktree.items.filter { it.available }.mapNotNull { item ->
            val recordingId = item.recordingId ?: return@mapNotNull null
            val track = resolveTrack(recordingId) ?: return@mapNotNull null
            QueueMediaItem(
                itemId = item.itemId,
                uri = track.uri,
                title = item.title,
                artist = item.artist,
                album = item.album,
                trackNo = track.trackNo,
                discNo = track.discNo,
                year = track.year,
                recordingId = recordingId,
                durationMs = track.durationMs,
            )
        }

    /** Wholesale Media3 rebuild from [worktree] — used for checkout/checkoutCommit/restore and drift recovery, never for a plain incremental edit. */
    private suspend fun rebuildMedia3(
        worktree: IshellCore.Worktree,
        preserveCurrentItemId: String? = null,
        preservePositionMs: Long = 0L,
        pickedItemId: String? = null,
    ) {
        val items = resolveMediaItems(worktree).map { if (it.itemId == pickedItemId) it.copy(pickId = System.nanoTime()) else it }
        val startIndex = items.indexOfFirst { it.itemId == preserveCurrentItemId }.let { if (it >= 0) it else 0 }
        mirroredUris.clear()
        items.associateTo(mirroredUris) { it.itemId to it.uri }
        queuePlayer.setMediaItems(items, startIndex, preservePositionMs)
        queuePlayer.prepare()
    }

    /**
     * After an incremental Media3 edit, re-checks the mirror against the
     * worktree's own ordered item_id list; on any mismatch, rebuilds the
     * whole Media3 queue from the worktree, preserving the current track (by
     * item_id) and playback position when that track is still present
     * (docs/design.md §6.3, etapa 4b adjustment 2).
     */
    private suspend fun verifyConsistency(worktree: IshellCore.Worktree) {
        val expected = worktree.items.filter { it.available }.map { it.itemId }
        val actual = queuePlayer.mediaIds()
        if (actual == expected) return
        logWarn("queue drifted from worktree (expected=$expected, actual=$actual); rebuilding")
        rebuildMedia3(worktree, preserveCurrentItemId = queuePlayer.currentMediaId(), preservePositionMs = queuePlayer.currentPositionMs())
    }
}
