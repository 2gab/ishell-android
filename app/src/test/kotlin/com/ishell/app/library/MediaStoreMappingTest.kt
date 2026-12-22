// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private fun fullRow() = MediaStoreTrackColumns(
    id = 42L,
    title = "Digital Love",
    artist = "Daft Punk",
    album = "Discovery",
    albumArtist = "Daft Punk",
    track = 1003, // disc 1, track 3
    year = 2001,
    durationMs = 298_000L,
    mimeType = "audio/mpeg",
    bitrate = 320_000,
    size = 11_000_000L,
    dateModifiedSeconds = 1_700_000_000L,
    path = "Music/discovery/03.mp3",
)

class MediaStoreMappingTest {

    @Test
    fun maps_every_tagged_field() {
        val track = fullRow().toScannedTrack()

        assertEquals("content://media/external/audio/media/42", track.uri)
        assertEquals("Digital Love", track.title)
        assertEquals("Daft Punk", track.artist)
        assertEquals("Discovery", track.album)
        assertEquals("Daft Punk", track.albumArtist)
        assertEquals(3, track.trackNo)
        assertEquals(1, track.discNo)
        assertEquals(2001, track.year)
        assertEquals(298_000L, track.durationMs)
        assertEquals("mp3", track.codec)
        assertEquals(320_000, track.bitrate)
        assertEquals(11_000_000L, track.size)
        assertEquals(1_700_000_000L, track.mtime)
        assertEquals("Music/discovery/03.mp3", track.path)
        assertNull(track.sampleRate)
        assertNull(track.mbid)
    }

    @Test
    fun missing_tags_become_null_not_placeholders() {
        val untagged = MediaStoreTrackColumns(
            id = 7L,
            title = null,
            artist = null,
            album = null,
            albumArtist = null,
            track = null,
            year = null,
            durationMs = null,
            mimeType = null,
            bitrate = null,
            size = null,
            dateModifiedSeconds = null,
        )

        val track = untagged.toScannedTrack()

        assertEquals("content://media/external/audio/media/7", track.uri)
        assertEquals("unknown title", track.title)
        assertNull(track.artist)
        assertNull(track.album)
        assertNull(track.albumArtist)
        assertNull(track.trackNo)
        assertNull(track.discNo)
        assertNull(track.year)
        assertNull(track.durationMs)
        assertNull(track.codec)
        assertNull(track.bitrate)
        assertNull(track.size)
        assertNull(track.mtime)
    }

    @Test
    fun blank_tags_are_treated_as_absent() {
        val track = fullRow().copy(title = "  ", artist = "", album = null).toScannedTrack()

        assertEquals("unknown title", track.title)
        assertNull(track.artist)
        assertNull(track.album)
    }

    @Test
    fun zero_track_number_means_untagged_not_disc_zero_track_zero() {
        val track = fullRow().copy(track = 0).toScannedTrack()

        assertNull(track.trackNo)
        assertNull(track.discNo)
    }

    @Test
    fun track_number_without_a_disc_prefix_has_no_disc() {
        val track = fullRow().copy(track = 5).toScannedTrack()

        assertEquals(5, track.trackNo)
        assertNull(track.discNo)
    }

    @Test
    fun unrecognized_mime_type_has_no_codec_label() {
        val track = fullRow().copy(mimeType = "application/octet-stream").toScannedTrack()

        assertNull(track.codec)
    }
}
