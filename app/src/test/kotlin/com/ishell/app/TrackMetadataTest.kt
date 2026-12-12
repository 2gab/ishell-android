// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMetadataTest {

    @Test
    fun `tag title wins when present`() {
        assertEquals("One More Time", resolveTitle("One More Time", "track01.mp3"))
    }

    @Test
    fun `falls back to the file name when there is no title tag`() {
        assertEquals("track01.mp3", resolveTitle(null, "track01.mp3"))
    }

    @Test
    fun `falls back to the file name when the title tag is blank`() {
        assertEquals("track01.mp3", resolveTitle("   ", "track01.mp3"))
    }

    @Test
    fun `resolveCurrentTitle is null when nothing's loaded, not a question-mark placeholder`() {
        assertNull(resolveCurrentTitle(tagTitle = null, worktreeItemTitle = null))
        assertNull(resolveCurrentTitle(tagTitle = "stray metadata", worktreeItemTitle = null))
    }

    @Test
    fun `resolveCurrentTitle resolves normally once a worktree item is loaded`() {
        assertEquals("One More Time", resolveCurrentTitle(tagTitle = "One More Time", worktreeItemTitle = "track01.mp3"))
        assertEquals("track01.mp3", resolveCurrentTitle(tagTitle = null, worktreeItemTitle = "track01.mp3"))
    }

    @Test
    fun `codec label recognizes common mime types`() {
        assertEquals("mp3", codecLabel(MimeTypes.AUDIO_MPEG))
        assertEquals("flac", codecLabel(MimeTypes.AUDIO_FLAC))
        assertEquals("aac", codecLabel(MimeTypes.AUDIO_AAC))
        assertEquals("opus", codecLabel(MimeTypes.AUDIO_OPUS))
        assertNull(codecLabel("audio/x-mystery"))
        assertNull(codecLabel(null))
    }

    @Test
    fun `codec summary joins known parts and omits unknown ones`() {
        assertEquals("mp3 320k 44.1k", formatCodecSummary("mp3", 320, 44100))
        assertEquals("flac 48.0k", formatCodecSummary("flac", null, 48000))
        assertEquals("—", formatCodecSummary(null, null, null))
    }
}
