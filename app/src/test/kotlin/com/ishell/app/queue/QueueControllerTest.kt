// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import com.ishell.app.command.MoveDirection
import com.ishell.app.config.IshellConfig
import com.ishell.app.jobs.JobKind
import com.ishell.app.jobs.JobRegistry
import com.ishell.app.jobs.JobState
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** In-memory [IshellCore.PlaylistStoreApi] fake — just enough worktree/playlist/commit bookkeeping for [QueueControllerTest], not a full core reimplementation. */
private class FakeStore : IshellCore.PlaylistStoreApi {
    val calls = mutableListOf<String>()
    var worktreeValue = IshellCore.Worktree(checkedOut = null, items = emptyList(), dirty = false)
    var worktreeDelayMs = 0L
    var nextHeadCommitId = "head-1"
    var throwOnCommit: IshellCore.PlaylistError? = null
    var throwOnReplace: IshellCore.PlaylistError? = null
    var throwOnCreatePlaylist: IshellCore.PlaylistError? = null
    var throwOnAppendToPlaylist: IshellCore.PlaylistError? = null

    override suspend fun worktree(): IshellCore.Worktree {
        calls += "worktree"
        if (worktreeDelayMs > 0) delay(worktreeDelayMs)
        return worktreeValue
    }

    override suspend fun worktreeReplace(recordingIds: List<String>) {
        calls += "worktreeReplace"
        throwOnReplace?.let { throw it }
        worktreeValue = worktreeValue.copy(items = recordingIds.mapIndexed { i, id -> fakeItem(id, i) }, dirty = true)
    }

    override suspend fun worktreeInsert(afterItemId: String?, recordingIds: List<String>) {
        calls += "worktreeInsert"
        val start = worktreeValue.items.size
        val newItems = recordingIds.mapIndexed { i, id -> fakeItem(id, start + i) }
        val at = worktreeValue.items.indexOfFirst { it.itemId == afterItemId } + 1
        worktreeValue = worktreeValue.copy(items = worktreeValue.items.take(at) + newItems + worktreeValue.items.drop(at), dirty = true)
    }

    override suspend fun worktreeRemove(itemId: String) {
        calls += "worktreeRemove"
        worktreeValue = worktreeValue.copy(items = worktreeValue.items.filterNot { it.itemId == itemId }, dirty = true)
    }

    override suspend fun worktreeMove(itemId: String, afterItemId: String?) {
        calls += "worktreeMove"
        val items = worktreeValue.items.toMutableList()
        val moved = items.first { it.itemId == itemId }
        items.remove(moved)
        val index = afterItemId?.let { anchor -> items.indexOfFirst { it.itemId == anchor } + 1 } ?: 0
        items.add(index, moved)
        worktreeValue = worktreeValue.copy(items = items, dirty = true)
    }

    override suspend fun commit(message: String): IshellCore.CommitRow {
        calls += "commit"
        throwOnCommit?.let { throw it }
        worktreeValue = worktreeValue.copy(dirty = false)
        return IshellCore.CommitRow("commit-x", "cmtx", message, 0L, 1, 0)
    }

    override suspend fun playlists(): List<IshellCore.PlaylistRow> = emptyList()

    override suspend fun createPlaylist(name: String, from: IshellCore.PlaylistSource): IshellCore.PlaylistRow {
        calls += "createPlaylist"
        throwOnCreatePlaylist?.let { throw it }
        val trackCount = if (from == IshellCore.PlaylistSource.Empty) 0 else worktreeValue.items.size
        return IshellCore.PlaylistRow("playlist-x", name, trackCount, "hsh", 0L)
    }

    override suspend fun appendToPlaylist(playlistId: String, recordingIds: List<String>): IshellCore.CommitRow {
        calls += "appendToPlaylist($playlistId)"
        throwOnAppendToPlaylist?.let { throw it }
        return IshellCore.CommitRow("commit-y", "cmty", "+${recordingIds.size}", 0L, recordingIds.size, 0)
    }

    override suspend fun renamePlaylist(id: String, name: String) { calls += "renamePlaylist" }

    override suspend fun deletePlaylist(id: String) {
        calls += "deletePlaylist"
        if (worktreeValue.checkedOut?.id == id) worktreeValue = worktreeValue.copy(checkedOut = null)
    }

    override suspend fun checkout(playlistId: String, force: Boolean) {
        calls += "checkout($playlistId,force=$force)"
        if (worktreeValue.dirty && !force) throw IshellCore.PlaylistError.DirtyWorktree
        worktreeValue = worktreeValue.copy(dirty = false)
    }

    override suspend fun checkoutCommit(commitId: String) {
        calls += "checkoutCommit($commitId)"
        worktreeValue = worktreeValue.copy(checkedOut = null)
    }

    override suspend fun detach() {
        calls += "detach"
        worktreeValue = worktreeValue.copy(checkedOut = null)
    }

    override suspend fun log(playlistId: String): List<IshellCore.CommitRow> {
        calls += "log($playlistId)"
        return listOf(IshellCore.CommitRow(nextHeadCommitId, nextHeadCommitId.take(5), "msg", 0L, 0, 0))
    }

    override suspend fun diff(a: IshellCore.PlaylistRef, b: IshellCore.PlaylistRef): IshellCore.Diff = IshellCore.Diff(emptyList(), 0)
}

private fun fakeItem(recordingId: String, index: Int) = IshellCore.ItemRow(
    itemId = "item-$recordingId-$index",
    recordingId = recordingId,
    title = "title-$recordingId",
    artist = null,
    album = null,
    durationMs = null,
    available = true,
)

private suspend fun fakeTrack(recordingId: String) = IshellCore.TrackRow(
    id = recordingId,
    title = "title-$recordingId",
    artist = null,
    album = null,
    albumArtist = null,
    trackNo = null,
    discNo = null,
    year = null,
    durationMs = null,
    codec = null,
    bitrate = null,
    sampleRate = null,
    mbid = null,
    addedAtUnixMs = 0L,
    updatedAtUnixMs = 0L,
    uri = "content://$recordingId",
)

/** In-memory [QueuePlayer] fake; [dropNextAdd] simulates a lost incremental update to exercise [QueueController]'s drift recovery. */
private class FakePlayer : QueuePlayer {
    val items = mutableListOf<QueueMediaItem>()
    var current: String? = null
    var position = 0L
    var dropNextAdd = false
    var setMediaItemsCalls = 0
    var playCalled = false

    override fun mediaIds(): List<String> = items.map { it.itemId }
    override fun currentMediaId(): String? = current
    override fun currentPositionMs(): Long = position

    override fun setMediaItems(items: List<QueueMediaItem>, startIndex: Int, startPositionMs: Long) {
        setMediaItemsCalls++
        this.items.clear()
        this.items.addAll(items)
        current = items.getOrNull(startIndex)?.itemId
        position = startPositionMs
    }

    override fun addMediaItem(index: Int, item: QueueMediaItem) {
        if (dropNextAdd) {
            dropNextAdd = false
            return
        }
        items.add(index, item)
    }

    override fun removeMediaItem(index: Int) {
        items.removeAt(index)
    }

    override fun moveMediaItem(from: Int, to: Int) {
        val moved = items.removeAt(from)
        items.add(to, moved)
    }

    override fun seekToIndex(index: Int) {
        current = items.getOrNull(index)?.itemId
    }

    override fun prepare() = Unit
    override fun play() { playCalled = true }
}

class QueueControllerTest {

    @Test
    fun `concurrent operations never interleave (mutex serializes them)`() = runBlocking {
        val store = FakeStore().apply { worktreeDelayMs = 20 }
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)

        val job1 = launch { controller.queueAdd(fakeTrack("a")) }
        val job2 = launch { controller.queueAdd(fakeTrack("b")) }
        job1.join()
        job2.join()

        // Each queueAdd does worktree -> worktreeInsert -> worktree (2nd read) in order;
        // interleaving would show e.g. "worktree, worktree, worktreeInsert, worktreeInsert".
        val perCall = store.calls.chunked(3)
        assertEquals(2, perCall.size)
        for (chunk in perCall) assertEquals(listOf("worktree", "worktreeInsert", "worktree"), chunk)
        assertEquals(2, player.items.size)
    }

    @Test
    fun `a dropped incremental Media3 update is detected and the queue is rebuilt, preserving track and position`() = runBlocking {
        val store = FakeStore()
        store.worktreeValue = store.worktreeValue.copy(items = listOf(fakeItem("a", 0)))
        val player = FakePlayer().apply {
            items += QueueMediaItem("item-a-0", "content://a", "title-a", null, null, null, null, null)
            current = "item-a-0"
            position = 42_000L
            dropNextAdd = true
        }
        var warned = false
        val controller = QueueController(store, ::fakeTrack, player, logWarn = { warned = true })

        controller.queueAdd(fakeTrack("b"))

        assertTrue("expected a drift warning", warned)
        assertEquals(1, player.setMediaItemsCalls)
        assertEquals(listOf("item-a-0", "item-b-1"), player.items.map { it.itemId })
        assertEquals("item-a-0", player.current)
        assertEquals(42_000L, player.position)
    }

    // --- the library changing under the queue --------------------------------

    @Test
    fun `a missing track that came back enters the queue in its place, and playback isn't touched`() = runBlocking {
        val store = FakeStore()
        fun items(back: Boolean) = listOf(fakeItem("a", 0), fakeItem("b", 1).copy(available = back), fakeItem("c", 2))
        store.worktreeValue = store.worktreeValue.copy(items = items(back = false))
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)
        controller.restore()
        player.current = "item-c-2"
        player.position = 42_000L

        store.worktreeValue = store.worktreeValue.copy(items = items(back = true))
        controller.libraryChanged()

        assertEquals(listOf("item-a-0", "item-b-1", "item-c-2"), player.mediaIds())
        assertEquals("only by restore", 1, player.setMediaItemsCalls)
        assertEquals("item-c-2" to 42_000L, player.current to player.position)
        assertTrue(controller.worktreeState.value.items.all { it.available })
    }

    @Test
    fun `an item whose track is in another file plays from there, except the one playing now`() = runBlocking {
        val store = FakeStore()
        store.worktreeValue = store.worktreeValue.copy(items = listOf(fakeItem("a", 0), fakeItem("b", 1), fakeItem("c", 2)))
        var folder = "old"
        val player = FakePlayer()
        val controller = QueueController(store, { id -> fakeTrack(id).copy(uri = "content://$folder/$id") }, player)
        controller.restore()
        player.current = "item-b-1"

        folder = "new"
        controller.libraryChanged()

        assertEquals(listOf("content://new/a", "content://old/b", "content://new/c"), player.items.map { it.uri })
        assertEquals(1, player.setMediaItemsCalls)
    }

    @Test
    fun `a file that left the library leaves the player, but not while it's the one playing`() = runBlocking {
        val store = FakeStore()
        val all = listOf(fakeItem("a", 0), fakeItem("b", 1))
        store.worktreeValue = store.worktreeValue.copy(items = all)
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)
        controller.restore()

        store.worktreeValue = store.worktreeValue.copy(items = listOf(all[0].copy(available = false), all[1]))
        controller.libraryChanged()
        assertEquals("a is playing", listOf("item-a-0", "item-b-1"), player.mediaIds())

        player.current = "item-b-1"
        controller.libraryChanged()
        assertEquals(listOf("item-b-1"), player.mediaIds())
    }

    // --- the loose queue and E37 (docs/design.md §6.3) ---------------------

    private class FakeEdits(var edited: Boolean = false) : DetachedEdits {
        override suspend fun load() = edited
        override suspend fun save(edited: Boolean) { this.edited = edited }
    }

    private fun QueueController.lastEcho() = playbackEcho.replayCache.last().commandText

    @Test
    fun `a loose queue nobody edited is replaced without E37, however it was played`() = runBlocking {
        val player = FakePlayer()
        val controller = QueueController(FakeStore(), ::fakeTrack, player)
        controller.playFromLibrary(listOf(fakeTrack("a"), fakeTrack("b")), startIndex = 0)
        assertTrue("to the core it's dirty", controller.worktreeState.value.dirty)

        controller.playSelected("item-b-1")
        controller.playAgain("old")
        // The first item up, the last one down: nothing moves.
        controller.moveSelected("item-a-0", MoveDirection.Up)
        assertFalse(controller.detachedEdited.value)

        controller.playFromLibrary(listOf(fakeTrack("c")), startIndex = 0)
        assertEquals(": play title-c", controller.lastEcho())
        assertEquals(listOf("content://c"), player.items.map { it.uri })
    }

    @Test
    fun `adding, removing or moving a track by hand marks the loose queue as edited`() = runBlocking {
        val edits = mapOf<String, suspend (QueueController) -> Unit>(
            "add" to { it.queueAdd(fakeTrack("c")) },
            "add by id" to { it.queueAddRecording("c") },
            "remove" to { it.removeItem("item-a-0") },
            "drag" to { it.moveItem("item-a-0", "item-b-1") },
            "move" to { it.moveSelected("item-a-0", MoveDirection.Down) },
        )
        for ((name, edit) in edits) {
            val controller = QueueController(FakeStore(), ::fakeTrack, FakePlayer())
            controller.playFromLibrary(listOf(fakeTrack("a"), fakeTrack("b")), startIndex = 0)
            edit(controller)
            assertTrue(name, controller.detachedEdited.value)
        }
    }

    @Test
    fun `an edited loose queue blocks playFromLibrary with E37, unless forced or retried within 5s`() = runBlocking {
        val store = FakeStore()
        val player = FakePlayer()
        var now = 0L
        // `replay = 1` on QueueController.playbackEcho (see its KDoc) means the last echo is
        // always readable synchronously here, with no collector/subscribe-timing race to manage.
        val controller = QueueController(store, ::fakeTrack, player, clock = { now })
        controller.queueAdd(fakeTrack("mine"))
        suspend fun playOther(force: Boolean = false) = controller.playFromLibrary(listOf(fakeTrack("other")), startIndex = 0, force = force)
        fun queued() = store.worktreeValue.items.map { it.recordingId }

        playOther()
        assertEquals("E37: fila não salva · :branch <nome> ou !", controller.lastEcho())
        assertEquals(listOf("mine"), queued())

        // Too late (> 5s since the first blocked attempt): still blocked, and resets its own new deadline.
        now = 6_000L
        playOther()
        assertTrue(controller.lastEcho().startsWith("E37"))
        assertEquals(listOf("mine"), queued())

        // Within 5s of that second blocked attempt: forces through, and the new queue is nobody's edit.
        now = 8_000L
        playOther()
        assertEquals(listOf("other"), queued())
        assertFalse(controller.detachedEdited.value)

        controller.queueAdd(fakeTrack("mine"))
        now = 60_000L
        playOther(force = true)
        assertEquals(listOf("other"), queued())
    }

    @Test
    fun `checking out a playlist over a loose queue asks only if it was edited`() = runBlocking {
        val store = FakeStore()
        val controller = QueueController(store, ::fakeTrack, FakePlayer())
        suspend fun checkout(force: Boolean = false) = controller.checkoutPlaylist("playlist-1", "mare-cheia", force)

        controller.playFromLibrary(listOf(fakeTrack("a")), startIndex = 0)
        assertTrue("to the core it's dirty", store.worktreeValue.dirty)
        checkout()
        assertEquals(": co mare-cheia", controller.lastEcho())

        controller.queueAdd(fakeTrack("mine"))
        checkout()
        assertTrue(controller.lastEcho().startsWith("E37: fila não salva"))
        assertTrue("still there", controller.detachedEdited.value)

        checkout(force = true)
        assertEquals(": co mare-cheia", controller.lastEcho())
        assertFalse(controller.detachedEdited.value)
    }

    @Test
    fun `checking out another playlist over a dirty one is still E37, with autosave off`() = runBlocking {
        val controller = QueueController(checkedOutDirty(), ::fakeTrack, FakePlayer(), autosaveEnabled = { false })
        controller.checkoutPlaylist("playlist-2", "mare-vazante", force = false)
        assertEquals("E37: No write since last change (add ! to override)", controller.lastEcho())
    }

    @Test
    fun `a dirty playlist keeps its own E37, with autosave off`() = runBlocking {
        val store = checkedOutDirty()
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), autosaveEnabled = { false })
        controller.queueAdd(fakeTrack("mine"))
        assertFalse("the flag is only for a loose queue", controller.detachedEdited.value)

        controller.playFromLibrary(listOf(fakeTrack("other")), startIndex = 0)

        assertEquals("E37: No write since last change (add ! to override)", controller.lastEcho())
        assertFalse(store.calls.contains("detach"))
    }

    @Test
    fun `saving the loose queue, or leaving it for a playlist, clears the mark`() = runBlocking {
        val leave = mapOf<String, suspend (QueueController) -> Unit>(
            "branch" to { it.createBranch("mare-cheia") },
            "checkout" to { it.checkoutPlaylist("playlist-1", "mare-cheia", force = true) },
        )
        for ((name, action) in leave) {
            val edits = FakeEdits()
            val controller = QueueController(FakeStore(), ::fakeTrack, FakePlayer(), detachedEdits = edits)
            controller.queueAdd(fakeTrack("mine"))
            assertTrue(name, edits.edited)
            action(controller)
            assertFalse(name, controller.detachedEdited.value)
            assertFalse(name, edits.edited)
        }
    }

    @Test
    fun `the mark survives the process, but not on a playlist`() = runBlocking {
        val loose = QueueController(FakeStore(), ::fakeTrack, FakePlayer(), detachedEdits = FakeEdits(edited = true))
        loose.restore()
        assertTrue(loose.detachedEdited.value)

        val stale = FakeEdits(edited = true)
        val onPlaylist = QueueController(checkedOutDirty(), ::fakeTrack, FakePlayer(), autosaveEnabled = { false }, detachedEdits = stale)
        onPlaylist.restore()
        assertFalse(onPlaylist.detachedEdited.value)
        assertFalse(stale.edited)
    }

    @Test
    fun `deleting the playlist in checkout leaves its uncommitted changes loose and unsaved`() = runBlocking {
        for (dirty in listOf(true, false)) {
            val store = checkedOutDirty().apply { worktreeValue = worktreeValue.copy(dirty = dirty) }
            val controller = QueueController(store, ::fakeTrack, FakePlayer(), autosaveEnabled = { false })
            controller.deletePlaylist("playlist-1", "mare-cheia")
            assertEquals(null, controller.worktreeState.value.checkedOut)
            assertEquals(dirty, controller.detachedEdited.value)
        }
    }

    @Test
    fun `only the track tapped in the library is marked as picked`() = runBlocking {
        val player = FakePlayer()
        val controller = QueueController(FakeStore(), ::fakeTrack, player)

        controller.playFromLibrary(listOf(fakeTrack("a"), fakeTrack("b"), fakeTrack("c")), startIndex = 1)
        assertEquals(listOf(false, true, false), player.items.map { it.pickId != null })

        // The same queue restored later wasn't picked by anyone.
        controller.restore()
        assertTrue(player.items.all { it.pickId == null })
    }

    @Test
    fun `playFromLibrary detaches a clean checked-out playlist before replacing, leaving it untouched`() = runBlocking {
        val checkedOut = IshellCore.PlaylistRow("playlist-1", "daft-mix", 1, "abcde", 0L)
        val store = FakeStore().apply {
            worktreeValue = IshellCore.Worktree(checkedOut = checkedOut, items = listOf(fakeItem("old", 0)), dirty = false)
        }
        val controller = QueueController(store, ::fakeTrack, FakePlayer())

        controller.playFromLibrary(listOf(fakeTrack("new")), startIndex = 0)

        assertEquals(listOf("detach", "worktreeReplace"), store.calls - setOf("worktree"))
        assertEquals(null, controller.worktreeState.value.checkedOut)
    }

    @Test
    fun `playFromLibrary discards a dirty checked-out playlist's pending changes before detaching, when autosave is disabled`() = runBlocking {
        val checkedOut = IshellCore.PlaylistRow("playlist-1", "daft-mix", 1, "abcde", 0L)
        val store = FakeStore().apply {
            worktreeValue = IshellCore.Worktree(checkedOut = checkedOut, items = listOf(fakeItem("old", 0)), dirty = true)
        }
        val player = FakePlayer()
        // Autosave on (the default) would commit this dirty state instead of discarding it --
        // see the `autosave` test group below for that behavior; this test is specifically the
        // manual-mode "force through and lose it" path.
        val controller = QueueController(store, ::fakeTrack, player, autosaveEnabled = { false })

        controller.playFromLibrary(listOf(fakeTrack("new")), startIndex = 0, force = true)

        // The pending changes only ever leave the queue: nothing writes them to the playlist.
        assertEquals(listOf("detach", "worktreeReplace"), store.calls - setOf("worktree"))
        assertEquals(listOf("new"), store.worktreeValue.items.map { it.recordingId })
    }

    @Test
    fun `a replace that fails after the detach keeps the queue and its changes, loose`() = runBlocking {
        val store = checkedOutDirty().apply { throwOnReplace = IshellCore.PlaylistError.UnknownRecording }
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), autosaveEnabled = { false })

        controller.playFromLibrary(listOf(fakeTrack("gone")), startIndex = 0, force = true)

        assertEquals(store.worktreeValue, controller.worktreeState.value)
        assertEquals(null, store.worktreeValue.checkedOut)
        assertEquals(listOf("old"), store.worktreeValue.items.map { it.recordingId })
        assertTrue(store.worktreeValue.dirty)
        assertTrue("they were edits, and only `:branch` saves them now", controller.detachedEdited.value)
        assertTrue(controller.playbackEcho.replayCache.last().isError)
    }

    @Test
    fun `removeItem keeps a ghost remembering the real item it followed, and commit clears all ghosts`() = runBlocking {
        val store = FakeStore()
        store.worktreeValue = store.worktreeValue.copy(items = listOf(fakeItem("a", 0), fakeItem("b", 1), fakeItem("c", 2)))
        val controller = QueueController(store, ::fakeTrack, FakePlayer())
        controller.restore()

        controller.removeItem("item-b-1")
        assertEquals(listOf(GhostItem("item-a-0", fakeItem("b", 1))), controller.ghostRemovals.value)

        // "c" is now the second item (right after "a"); removing it should anchor on "a", not on
        // the already-removed "b" -- the worktree it reads has already dropped "b" by this point.
        controller.removeItem("item-c-2")
        assertEquals(
            listOf(GhostItem("item-a-0", fakeItem("b", 1)), GhostItem("item-a-0", fakeItem("c", 2))),
            controller.ghostRemovals.value,
        )

        controller.commit(null)
        assertEquals(emptyList<GhostItem>(), controller.ghostRemovals.value)
    }

    @Test
    fun `checkoutCommitRef sets the read-only label, cleared by checking out a playlist`() = runBlocking {
        val checkedOut = IshellCore.PlaylistRow("playlist-1", "daft-mix", 1, "abcde", 0L)
        val store = FakeStore().apply { worktreeValue = worktreeValue.copy(checkedOut = checkedOut) }
        val controller = QueueController(store, ::fakeTrack, FakePlayer())

        controller.checkoutCommitRef("commit-1", "c0ffee")
        assertEquals("c0ffee", controller.readOnlyCommitLabel.value)

        controller.checkoutPlaylist("playlist-1", "daft-mix", force = false)
        assertEquals(null, controller.readOnlyCommitLabel.value)
    }

    // --- autosave (docs/design.md §6.3 item 5) ---------------------------

    private fun checkedOutDirty(items: List<IshellCore.ItemRow> = listOf(fakeItem("old", 0))) =
        FakeStore().apply {
            worktreeValue = IshellCore.Worktree(
                checkedOut = IshellCore.PlaylistRow("playlist-1", "daft-mix", items.size, "abcde", 0L),
                items = items,
                dirty = true,
            )
        }

    @Test
    fun `a burst of edits debounces into a single autosave commit after 30s of inactivity`() = runTest {
        val store = checkedOutDirty(emptyList())
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player, scope = this)

        repeat(5) { i -> controller.queueAdd(fakeTrack("t$i")) }
        assertEquals(0, store.calls.count { it == "commit" })

        advanceTimeBy(29_999)
        runCurrent()
        assertEquals("not yet -- still inside the 30s debounce window", 0, store.calls.count { it == "commit" })

        advanceTimeBy(2)
        runCurrent()
        assertEquals("the burst collapses into exactly one commit, not one per edit", 1, store.calls.count { it == "commit" })
        assertEquals(5, player.items.size)
    }

    @Test
    fun `the autosave is one job - waiting through the burst, done after the commit`() = runTest {
        val jobs = JobRegistry()
        fun states() = jobs.jobs.value.map { Triple(it.id, it.kind, it.state) }
        val controller = QueueController(checkedOutDirty(emptyList()), ::fakeTrack, FakePlayer(), scope = this, jobs = jobs)

        repeat(3) { i -> controller.queueAdd(fakeTrack("t$i")) }
        assertEquals(listOf(Triple(1, JobKind.PlaylistAutosave, JobState.Wait)), states())
        advanceUntilIdle()
        assertEquals(listOf(Triple(1, JobKind.PlaylistAutosave, JobState.Done)), states())
    }

    @Test
    fun `an autosave that a manual commit made pointless, or with nothing to commit, leaves the job list`() = runTest {
        val jobs = JobRegistry()
        val controller = QueueController(checkedOutDirty(), ::fakeTrack, FakePlayer(), scope = this, jobs = jobs)
        controller.queueAdd(fakeTrack("a"))
        controller.commit("feito à mão")
        assertTrue(jobs.jobs.value.isEmpty())

        val netZero = checkedOutDirty().apply { throwOnCommit = IshellCore.PlaylistError.NoChanges }
        QueueController(netZero, ::fakeTrack, FakePlayer(), scope = this, jobs = jobs).queueAdd(fakeTrack("b"))
        assertEquals(1, jobs.jobs.value.size)
        advanceUntilIdle()
        assertTrue(jobs.jobs.value.isEmpty())
    }

    @Test
    fun `autosave waits the interval read from the config, re-read on every new timer`() = runTest {
        var config = IshellConfig(autosaveIntervalS = 10)
        val settings = PlaylistSettings { config }
        val store = checkedOutDirty(emptyList())
        val controller = QueueController(
            store, ::fakeTrack, FakePlayer(), scope = this,
            autosaveEnabled = settings::autosaveEnabled,
            autosaveDelayMs = settings::autosaveDelayMs,
        )

        controller.queueAdd(fakeTrack("a"))
        advanceTimeBy(9_999)
        runCurrent()
        assertEquals(0, store.calls.count { it == "commit" })
        advanceTimeBy(2)
        runCurrent()
        assertEquals("committed after 10s, not the 30s default", 1, store.calls.count { it == "commit" })

        config = config.copy(autosaveIntervalS = 120)
        controller.queueAdd(fakeTrack("b"))
        advanceTimeBy(119_000)
        runCurrent()
        assertEquals("the new 120s interval applies to the next timer", 1, store.calls.count { it == "commit" })
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(2, store.calls.count { it == "commit" })
    }

    @Test
    fun `autosave off in the config schedules nothing`() = runTest {
        val settings = PlaylistSettings { IshellConfig(autosave = false) }
        val store = checkedOutDirty(emptyList())
        val controller = QueueController(
            store, ::fakeTrack, FakePlayer(), scope = this,
            autosaveEnabled = settings::autosaveEnabled,
            autosaveDelayMs = settings::autosaveDelayMs,
        )
        controller.queueAdd(fakeTrack("a"))
        advanceUntilIdle()
        assertEquals(0, store.calls.count { it == "commit" })
    }

    @Test
    fun `the deadline the home counts down to follows the timer`() = runTest {
        val controller = QueueController(checkedOutDirty(), ::fakeTrack, FakePlayer(), scope = this, clock = { testScheduler.currentTime })
        assertEquals(null, controller.autosaveAtMs.value)
        controller.queueAdd(fakeTrack("a"))
        assertEquals(30_000L, controller.autosaveAtMs.value)
        advanceTimeBy(10_000)
        controller.queueAdd(fakeTrack("b"))
        assertEquals("another edit restarts it", 40_000L, controller.autosaveAtMs.value)
        advanceUntilIdle()
        assertEquals("nothing waits after the commit", null, controller.autosaveAtMs.value)

        controller.queueAdd(fakeTrack("c"))
        controller.commit(null)
        assertEquals("`:w` took its place", null, controller.autosaveAtMs.value)
    }

    @Test
    fun `changes left uncommitted by the last process get a timer of their own`() = runTest {
        val store = checkedOutDirty()
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), scope = this, clock = { testScheduler.currentTime })
        controller.restore()
        assertEquals(30_000L, controller.autosaveAtMs.value)
        advanceUntilIdle()
        assertEquals(1, store.calls.count { it == "commit" })
    }

    @Test
    fun `switching autosave off drops the timer, on starts one`() = runTest {
        var enabled = true
        val store = checkedOutDirty()
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), scope = this, clock = { testScheduler.currentTime }, autosaveEnabled = { enabled })
        controller.queueAdd(fakeTrack("a"))
        enabled = false
        controller.onAutosaveToggled()
        assertEquals(null, controller.autosaveAtMs.value)
        advanceUntilIdle()
        assertEquals(0, store.calls.count { it == "commit" })

        enabled = true
        controller.onAutosaveToggled()
        advanceUntilIdle()
        assertEquals(1, store.calls.count { it == "commit" })
    }

    @Test
    fun `with autosave off, leaving mode 3 or the app commits nothing`() = runTest {
        val store = checkedOutDirty()
        QueueController(store, ::fakeTrack, FakePlayer(), scope = this, autosaveEnabled = { false }).autosaveNow()
        assertFalse(store.calls.contains("commit"))
    }

    @Test
    fun `a net-zero burst reports NoChanges instead of leaving a bogus commit`() = runTest {
        val store = checkedOutDirty().apply { throwOnCommit = IshellCore.PlaylistError.NoChanges }
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), scope = this)

        controller.queueAdd(fakeTrack("a"))
        advanceUntilIdle()

        assertEquals(1, store.calls.count { it == "commit" })
        assertFalse(controller.playbackEcho.replayCache.last().commandText.startsWith(": w"))
    }

    @Test
    fun `autosaveNow commits immediately and cancels the pending debounce timer`() = runTest {
        val store = checkedOutDirty()
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), scope = this)

        controller.queueAdd(fakeTrack("a"))
        controller.autosaveNow()
        assertEquals(1, store.calls.count { it == "commit" })

        advanceUntilIdle()
        assertEquals("the debounce job this replaced must not also fire", 1, store.calls.count { it == "commit" })
    }

    @Test
    fun `autosaveNow does nothing when detached (nothing to commit onto) or already clean`() = runTest {
        val detached = FakeStore().apply { worktreeValue = worktreeValue.copy(dirty = true) }
        QueueController(detached, ::fakeTrack, FakePlayer(), scope = this).autosaveNow()
        assertFalse(detached.calls.contains("commit"))

        val clean = checkedOutDirty().apply { worktreeValue = worktreeValue.copy(dirty = false) }
        QueueController(clean, ::fakeTrack, FakePlayer(), scope = this).autosaveNow()
        assertFalse(clean.calls.contains("commit"))
    }

    @Test
    fun `checkoutPlaylist autosave-commits dirty changes before switching away`() = runTest {
        val store = checkedOutDirty()
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), scope = this)

        controller.checkoutPlaylist("playlist-2", "other-mix", force = false)

        val commitIndex = store.calls.indexOf("commit")
        val checkoutIndex = store.calls.indexOf("checkout(playlist-2,force=false)")
        assertTrue(commitIndex >= 0 && commitIndex < checkoutIndex)
    }

    @Test
    fun `checkoutPlaylist does not autosave when autosave is disabled`() = runTest {
        val store = checkedOutDirty()
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), scope = this, autosaveEnabled = { false })

        controller.checkoutPlaylist("playlist-2", "other-mix", force = true)

        assertFalse(store.calls.contains("commit"))
    }

    @Test
    fun `checkoutCommitRef autosave-commits dirty changes before loading a read-only commit`() = runTest {
        val store = checkedOutDirty()
        val controller = QueueController(store, ::fakeTrack, FakePlayer(), scope = this)

        controller.checkoutCommitRef("commit-1", "c0ffee")

        val commitIndex = store.calls.indexOf("commit")
        val checkoutIndex = store.calls.indexOf("checkoutCommit(commit-1)")
        assertTrue(commitIndex >= 0 && commitIndex < checkoutIndex)
    }

    @Test
    fun `playFromLibrary autosave-commits a dirty checked-out queue first, avoiding E37, then detaches and replaces`() = runTest {
        val store = checkedOutDirty()
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player, scope = this)

        controller.playFromLibrary(listOf(fakeTrack("new")), startIndex = 0)

        assertFalse(controller.playbackEcho.replayCache.last().commandText.startsWith("E37"))
        assertEquals(listOf("commit", "detach", "worktreeReplace"), store.calls - setOf("worktree"))
        assertEquals(1, player.items.size)
    }

    // --- action row equivalents (docs/design.md §5.1) ---------------------

    @Test
    fun `playSelected seeks Media3 to the item and plays, echoing its title`() = runBlocking {
        val store = FakeStore()
        store.worktreeValue = store.worktreeValue.copy(items = listOf(fakeItem("a", 0), fakeItem("b", 1)))
        val player = FakePlayer().apply {
            items += QueueMediaItem("item-a-0", "content://a", "title-a", null, null, null, null, null)
            items += QueueMediaItem("item-b-1", "content://b", "title-b", null, null, null, null, null)
            current = "item-a-0"
        }
        val controller = QueueController(store, ::fakeTrack, player)

        controller.playSelected("item-b-1")

        assertEquals("item-b-1", player.current)
        assertTrue(player.playCalled)
        assertEquals(": play title-b", controller.playbackEcho.replayCache.last().commandText)
    }

    @Test
    fun `playSelected on an item Media3 doesn't have emits an error, without seeking`() = runBlocking {
        val store = FakeStore()
        store.worktreeValue = store.worktreeValue.copy(items = listOf(fakeItem("a", 0).copy(available = false)))
        val player = FakePlayer().apply { current = null }
        val controller = QueueController(store, ::fakeTrack, player)

        controller.playSelected("item-a-0")

        assertFalse(player.playCalled)
        val echo = controller.playbackEcho.replayCache.last()
        assertEquals(": play", echo.commandText)
        assertTrue(echo.isError)
    }

    private fun queued(vararg recordingIds: String, current: Int): Pair<FakeStore, FakePlayer> {
        val items = recordingIds.mapIndexed { i, id -> fakeItem(id, i) }
        val store = FakeStore().apply { worktreeValue = worktreeValue.copy(items = items) }
        val player = FakePlayer().apply {
            this.items += items.map { QueueMediaItem(it.itemId, "content://${it.recordingId}", it.title, null, null, null, null, null) }
            this.current = items[current].itemId
        }
        return store to player
    }

    @Test
    fun `playAgain jumps to the closest entry of a track still in the queue`() = runBlocking {
        val (store, player) = queued("a", "b", "c", "a", current = 2)
        val controller = QueueController(store, ::fakeTrack, player)
        controller.playAgain("a")
        assertEquals("item-a-3", player.current)
        assertTrue(player.playCalled)
        assertFalse(store.calls.contains("worktreeInsert"))
        assertEquals(": play title-a", controller.playbackEcho.replayCache.last().commandText)
    }

    @Test
    fun `playAgain puts a track that left the queue after the current one, keeping the rest`() = runBlocking {
        val (store, player) = queued("a", "b", "c", current = 1)
        val controller = QueueController(store, ::fakeTrack, player)
        controller.playAgain("old")
        assertEquals(listOf("a", "b", "old", "c"), store.worktreeValue.items.map { it.recordingId })
        assertEquals(store.worktreeValue.items.map { it.itemId }, player.items.map { it.itemId })
        assertEquals("item-old-3", player.current)
        assertTrue(player.playCalled)
        assertEquals(": play title-old", controller.playbackEcho.replayCache.last().commandText)
    }

    @Test
    fun `playAgain of a track gone from the library is an error and changes nothing`() = runBlocking {
        val (store, player) = queued("a", current = 0)
        val controller = QueueController(store, { null }, player)
        controller.playAgain("gone")
        assertFalse(player.playCalled)
        assertFalse(store.calls.contains("worktreeInsert"))
        assertTrue(controller.playbackEcho.replayCache.last().isError)
    }

    @Test
    fun `moveSelected moves the item in both the worktree and Media3`() = runBlocking {
        val store = FakeStore()
        store.worktreeValue = store.worktreeValue.copy(items = listOf(fakeItem("a", 0), fakeItem("b", 1), fakeItem("c", 2)))
        val player = FakePlayer().apply {
            items += QueueMediaItem("item-a-0", "content://a", "title-a", null, null, null, null, null)
            items += QueueMediaItem("item-b-1", "content://b", "title-b", null, null, null, null, null)
            items += QueueMediaItem("item-c-2", "content://c", "title-c", null, null, null, null, null)
        }
        val controller = QueueController(store, ::fakeTrack, player)

        controller.moveSelected("item-c-2", MoveDirection.Up)

        assertEquals(listOf("item-a-0", "item-c-2", "item-b-1"), store.worktreeValue.items.map { it.itemId })
        assertEquals(listOf("item-a-0", "item-c-2", "item-b-1"), player.items.map { it.itemId })
    }

    @Test
    fun `queueAddRecording resolves the recording and queues it like queueAdd`() = runBlocking {
        val store = FakeStore()
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)

        controller.queueAddRecording("a")

        assertEquals(1, player.items.size)
        assertTrue(store.calls.contains("worktreeInsert"))
    }

    @Test
    fun `queueAddRecording on an unknown recording emits an error without touching the worktree`() = runBlocking {
        val store = FakeStore()
        val player = FakePlayer()
        val controller = QueueController(store, { null }, player)

        controller.queueAddRecording("ghost")

        assertEquals(0, player.items.size)
        assertFalse(store.calls.contains("worktreeInsert"))
        assertEquals("faixa desconhecida", controller.playbackEcho.replayCache.last().commandText)
    }

    @Test
    fun `duplicatePlaylist creates a new playlist from the source's head commit, leaving the worktree untouched`() = runBlocking {
        val store = FakeStore().apply { nextHeadCommitId = "head-7" }
        val controller = QueueController(store, ::fakeTrack, FakePlayer())

        controller.duplicatePlaylist("playlist-1", "road-trip", "road-trip-copy")

        assertTrue(store.calls.contains("log(playlist-1)"))
        assertTrue(store.calls.contains("createPlaylist"))
        assertFalse(store.calls.any { it.startsWith("checkout") })
        val echo = controller.playbackEcho.replayCache.last()
        assertEquals(": dup road-trip-copy", echo.commandText)
    }

    // --- real ishell-core bump (f26b905): append/empty-create, DuplicateName ---

    @Test
    fun `appendToPlaylist commits onto the target playlist without touching the worktree or queue`() = runBlocking {
        val store = FakeStore()
        store.worktreeValue = store.worktreeValue.copy(items = listOf(fakeItem("a", 0)))
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)

        controller.appendToPlaylist("playlist-2", "road-trip", "b")

        assertTrue(store.calls.contains("appendToPlaylist(playlist-2)"))
        assertFalse(store.calls.contains("worktreeInsert"))
        assertEquals(0, player.items.size)
        val echo = controller.playbackEcho.replayCache.last()
        assertEquals(": add-to road-trip", echo.commandText)
        assertEquals("+1 em road-trip", echo.announcement)
        assertTrue(echo.isOk)
    }

    @Test
    fun `appendToPlaylist falls back to a plain queue add on a PlaylistCheckedOut race, without an error echo`() = runBlocking {
        val store = FakeStore().apply { throwOnAppendToPlaylist = IshellCore.PlaylistError.PlaylistCheckedOut }
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)

        controller.appendToPlaylist("playlist-2", "road-trip", "b")

        assertTrue(store.calls.contains("appendToPlaylist(playlist-2)"))
        assertTrue(store.calls.contains("worktreeInsert"))
        assertEquals(1, player.items.size)
        val echo = controller.playbackEcho.replayCache.last()
        assertFalse(echo.isError)
        assertEquals(": queue add title-b", echo.commandText)
    }

    @Test
    fun `appendToPlaylist surfaces any other PlaylistError as an echo, without falling back`() = runBlocking {
        val store = FakeStore().apply { throwOnAppendToPlaylist = IshellCore.PlaylistError.UnknownPlaylist }
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)

        controller.appendToPlaylist("playlist-2", "road-trip", "b")

        assertFalse(store.calls.contains("worktreeInsert"))
        assertEquals(0, player.items.size)
        assertTrue(controller.playbackEcho.replayCache.last().isError)
    }

    @Test
    fun `createEmptyPlaylist creates a trackless playlist without checking it out`() = runBlocking {
        val store = FakeStore()
        store.worktreeValue = store.worktreeValue.copy(items = listOf(fakeItem("a", 0)))
        val controller = QueueController(store, ::fakeTrack, FakePlayer())

        val created = controller.createEmptyPlaylist("mix")

        assertTrue(created)
        assertTrue(store.calls.contains("createPlaylist"))
        assertFalse(store.calls.any { it.startsWith("checkout") })
        assertEquals(null, store.worktreeValue.checkedOut)
        val echo = controller.playbackEcho.replayCache.last()
        assertTrue(echo.isOk)
        assertFalse(echo.isError)
    }

    @Test
    fun `createBranch, createEmptyPlaylist, duplicatePlaylist and renamePlaylist all report false and echo the error on DuplicateName`() = runBlocking {
        val store = FakeStore().apply { throwOnCreatePlaylist = IshellCore.PlaylistError.DuplicateName }
        val controller = QueueController(store, ::fakeTrack, FakePlayer())

        assertFalse(controller.createBranch("mix"))
        assertTrue(controller.playbackEcho.replayCache.last().isError)

        assertFalse(controller.createEmptyPlaylist("mix"))
        assertTrue(controller.playbackEcho.replayCache.last().isError)

        assertFalse(controller.duplicatePlaylist("playlist-1", "road-trip", "mix"))
        assertTrue(controller.playbackEcho.replayCache.last().isError)

        val renameStore = FakeStore()
        val renameController = QueueController(renameStore, ::fakeTrack, FakePlayer())
        assertTrue(renameController.renamePlaylist("playlist-1", "unique-name"))
    }
}
