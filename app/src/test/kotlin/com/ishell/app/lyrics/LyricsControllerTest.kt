// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lyrics

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

// Invented lyrics only.
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsControllerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val lrcByRecording = mutableMapOf(
        "rec-a" to "[00:01.00]linha de a",
        "rec-b" to "[00:01.00]linha de b",
    )

    private fun TestScope.controller(
        offsetsFile: File = File(tmp.root, LyricsOffsetStore.FILE_NAME),
        findLrc: suspend (String) -> LrcLookup = { id -> LrcLookup("$id.lrc", lrcByRecording[id]?.toByteArray()) },
    ): LyricsController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return LyricsController(scope = this, findLrc = findLrc, offsets = LyricsOffsetStore(offsetsFile), io = dispatcher)
    }

    @Test
    fun `loads the lrc for the current track`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        val state = controller.state.value
        assertEquals(LyricsOrigin.LrcFile, state.loaded!!.origin)
        assertEquals("linha de a", state.synced!!.lines.single().text)
    }

    @Test
    fun `no lyrics keeps the expected lrc name for the hint`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-9", "rec-sem-letra")
        advanceUntilIdle()
        assertNull(controller.state.value.loaded)
        assertEquals("rec-sem-letra.lrc", controller.state.value.expectedLrcName)
    }

    @Test
    fun `offset is saved per recording and restored when the track comes back`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        assertEquals(100L, controller.adjustOffset(100))
        assertEquals(200L, controller.adjustOffset(100))
        advanceUntilIdle()

        controller.onTrackChanged("item-2", "rec-b")
        advanceUntilIdle()
        assertEquals(0L, controller.state.value.userOffsetMs)
        assertEquals(-100L, controller.adjustOffset(-100))
        advanceUntilIdle()

        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        assertEquals(200L, controller.state.value.userOffsetMs)

        // A fresh controller (app restart) reads the same file.
        val restarted = controller()
        restarted.onTrackChanged("item-7", "rec-b")
        advanceUntilIdle()
        assertEquals(-100L, restarted.state.value.userOffsetMs)
    }

    @Test
    fun `setting the offset to zero resets it`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        controller.adjustOffset(300)
        assertEquals(0L, controller.setOffset(0))
        advanceUntilIdle()
        assertEquals(0L, LyricsOffsetStore(File(tmp.root, LyricsOffsetStore.FILE_NAME)).get("rec-a"))
    }

    @Test
    fun `the total offset adds the lrc's own offset tag`() = runTest {
        lrcByRecording["rec-a"] = "[offset:+50]\n[00:01.00]x"
        val controller = controller()
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        controller.adjustOffset(100)
        assertEquals(150L, controller.state.value.totalOffsetMs)
    }

    @Test
    fun `offset is refused without synced lyrics`() = runTest {
        lrcByRecording["rec-a"] = "só texto"
        val controller = controller()
        assertNull(controller.adjustOffset(100)) // no track yet
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        assertNull(controller.adjustOffset(100)) // plain
        assertEquals(0L, controller.state.value.userOffsetMs)
    }

    @Test
    fun `offset is kept within 30 seconds`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        assertEquals(LyricsController.MAX_OFFSET_MS, controller.setOffset(99_999))
    }

    @Test
    fun `embedded tags fill in when there is no lrc, even if they arrive late`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-3", "rec-tags")
        advanceUntilIdle()
        assertNull(controller.state.value.loaded)

        controller.onEmbeddedTags("item-3", EmbeddedLyricsTags(texts = listOf("LYRICS" to "texto da tag")))
        advanceUntilIdle()
        assertEquals(LyricsOrigin.TagPlain, controller.state.value.loaded!!.origin)
    }

    @Test
    fun `tags for another item are ignored`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-3", "rec-tags")
        controller.onEmbeddedTags("item-old", EmbeddedLyricsTags(texts = listOf("LYRICS" to "de outra faixa")))
        advanceUntilIdle()
        assertNull(controller.state.value.loaded)
    }

    @Test
    fun `the lrc wins over embedded synced tags`() = runTest {
        val controller = controller()
        controller.onEmbeddedTags("item-1", EmbeddedLyricsTags(texts = listOf("LYRICS" to "[00:02.00]da tag")))
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        assertEquals(LyricsOrigin.LrcFile, controller.state.value.loaded!!.origin)
    }

    @Test
    fun `a slow load for a track already skipped is dropped`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val controller = controller(findLrc = { id ->
            if (id == "rec-a") gate.await()
            LrcLookup("$id.lrc", lrcByRecording[id]?.toByteArray())
        })
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        controller.onTrackChanged("item-2", "rec-b")
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("rec-b", controller.state.value.recordingId)
        assertEquals("linha de b", controller.state.value.synced!!.lines.single().text)
    }

    @Test
    fun `refresh picks up an lrc added after the track started`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-5", "rec-new")
        advanceUntilIdle()
        assertNull(controller.state.value.loaded)
        lrcByRecording["rec-new"] = "[00:01.00]acabou de chegar"
        controller.refresh()
        advanceUntilIdle()
        assertEquals("acabou de chegar", controller.state.value.synced!!.lines.single().text)
    }

    @Test
    fun `nothing playing clears the state`() = runTest {
        val controller = controller()
        controller.onTrackChanged("item-1", "rec-a")
        advanceUntilIdle()
        controller.onTrackChanged(null, null)
        advanceUntilIdle()
        assertNull(controller.state.value.loaded)
        assertNull(controller.state.value.recordingId)
    }
}
