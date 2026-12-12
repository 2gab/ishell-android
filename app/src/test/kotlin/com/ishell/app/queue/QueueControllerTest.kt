// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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

    override suspend fun worktree(): IshellCore.Worktree {
        calls += "worktree"
        if (worktreeDelayMs > 0) delay(worktreeDelayMs)
        return worktreeValue
    }

    override suspend fun worktreeReplace(recordingIds: List<String>) {
        calls += "worktreeReplace"
        worktreeValue = worktreeValue.copy(items = recordingIds.mapIndexed { i, id -> fakeItem(id, i) }, dirty = true)
    }

    override suspend fun worktreeInsert(afterItemId: String?, recordingIds: List<String>) {
        calls += "worktreeInsert"
        val start = worktreeValue.items.size
        val newItems = recordingIds.mapIndexed { i, id -> fakeItem(id, start + i) }
        worktreeValue = worktreeValue.copy(items = worktreeValue.items + newItems, dirty = true)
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
        worktreeValue = worktreeValue.copy(dirty = false)
        return IshellCore.CommitRow("commit-x", "cmtx", message, 0L, 1, 0)
    }

    override suspend fun playlists(): List<IshellCore.PlaylistRow> = emptyList()

    override suspend fun createPlaylist(name: String, from: IshellCore.PlaylistSource): IshellCore.PlaylistRow {
        calls += "createPlaylist"
        return IshellCore.PlaylistRow("playlist-x", name, worktreeValue.items.size, "hsh", 0L)
    }

    override suspend fun renamePlaylist(id: String, name: String) { calls += "renamePlaylist" }

    override suspend fun deletePlaylist(id: String) { calls += "deletePlaylist" }

    override suspend fun checkout(playlistId: String, force: Boolean) {
        calls += "checkout($playlistId,force=$force)"
        worktreeValue = worktreeValue.copy(dirty = false)
    }

    override suspend fun checkoutCommit(commitId: String) {
        calls += "checkoutCommit($commitId)"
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

    override fun prepare() = Unit
    override fun play() = Unit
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

    @Test
    fun `a dirty worktree blocks playFromLibrary with E37, unless forced or retried within 5s`() = runBlocking {
        val store = FakeStore().apply { worktreeValue = worktreeValue.copy(dirty = true) }
        val player = FakePlayer()
        var now = 0L
        // `replay = 1` on QueueController.playbackEcho (see its KDoc) means the last echo is
        // always readable synchronously here, with no collector/subscribe-timing race to manage.
        val controller = QueueController(store, ::fakeTrack, player, clock = { now })

        controller.playFromLibrary(listOf(fakeTrack("a")), startIndex = 0)
        assertTrue(controller.playbackEcho.replayCache.last().commandText.startsWith("E37"))
        assertEquals(0, player.items.size) // not replaced

        // Too late (> 5s since the first blocked attempt): still blocked, and resets its own new deadline.
        now = 6_000L
        controller.playFromLibrary(listOf(fakeTrack("a")), startIndex = 0)
        assertTrue(controller.playbackEcho.replayCache.last().commandText.startsWith("E37"))
        assertEquals(0, player.items.size)

        // Within 5s of that second blocked attempt: forces through.
        now = 8_000L
        controller.playFromLibrary(listOf(fakeTrack("a")), startIndex = 0)
        assertEquals(1, player.items.size)
    }

    @Test
    fun `playFromLibrary detaches a clean checked-out playlist before replacing, leaving it untouched`() = runBlocking {
        val checkedOut = IshellCore.PlaylistRow("playlist-1", "daft-mix", 1, "abcde", 0L)
        val store = FakeStore().apply {
            worktreeValue = IshellCore.Worktree(checkedOut = checkedOut, items = listOf(fakeItem("old", 0)), dirty = false)
            nextHeadCommitId = "head-99"
        }
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)

        controller.playFromLibrary(listOf(fakeTrack("new")), startIndex = 0)

        // Clean worktree: no force-discard checkout, but still detaches via log + checkoutCommit before replacing.
        assertFalse(store.calls.any { it.startsWith("checkout(") })
        assertTrue(store.calls.contains("log(playlist-1)"))
        assertTrue(store.calls.contains("checkoutCommit(head-99)"))
        assertTrue(store.calls.indexOf("checkoutCommit(head-99)") < store.calls.indexOf("worktreeReplace"))
    }

    @Test
    fun `playFromLibrary discards a dirty checked-out playlist's pending changes before detaching`() = runBlocking {
        val checkedOut = IshellCore.PlaylistRow("playlist-1", "daft-mix", 1, "abcde", 0L)
        val store = FakeStore().apply {
            worktreeValue = IshellCore.Worktree(checkedOut = checkedOut, items = listOf(fakeItem("old", 0)), dirty = true)
            nextHeadCommitId = "head-99"
        }
        val player = FakePlayer()
        val controller = QueueController(store, ::fakeTrack, player)

        controller.playFromLibrary(listOf(fakeTrack("new")), startIndex = 0, force = true)

        val order = listOf("checkout(playlist-1,force=true)", "log(playlist-1)", "checkoutCommit(head-99)", "worktreeReplace")
        assertEquals(order, store.calls.filter { it in order })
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
}
