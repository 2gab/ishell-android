// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.monitor

import android.media.AudioDeviceInfo
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented ids throughout. */
@OptIn(UnstableApi::class)
class NowPlayingTechTest {
    private val uuid = "00000000-1111-4222-8333-444444444444"
    private fun txxx(description: String, value: String) = TextInformationFrame("TXXX", description, listOf(value))

    @Test
    fun `musicbrainz track ids in each container`() {
        listOf(
            BinaryFrame("UFID", "http://musicbrainz.org".toByteArray() + 0 + uuid.toByteArray()),
            txxx("MusicBrainz Track Id", uuid),
            VorbisComment("MUSICBRAINZ_TRACKID", uuid),
            InternalFrame("com.apple.iTunes", "MusicBrainz Track Id", uuid),
        ).forEach { assertTrue(it.toString(), IdentityTags.hasMusicBrainzTrackId(Metadata(it))) }
        listOf(
            BinaryFrame("UFID", "http://example.org".toByteArray() + 0 + uuid.toByteArray()),
            txxx("MusicBrainz Album Id", uuid),
            VorbisComment("MUSICBRAINZ_TRACKID", ""),
            txxx("Acoustid Id", uuid),
        ).forEach { assertFalse(it.toString(), IdentityTags.hasMusicBrainzTrackId(Metadata(it))) }
        assertFalse(IdentityTags.hasMusicBrainzTrackId(null))
    }

    @Test
    fun `acoustid counts only as an id`() {
        assertTrue(IdentityTags.hasAcoustId(Metadata(txxx("Acoustid Id", uuid))))
        assertTrue(IdentityTags.hasAcoustId(Metadata(VorbisComment("acoustid_id", uuid))))
        assertTrue(IdentityTags.hasAcoustId(Metadata(InternalFrame("com.apple.iTunes", "Acoustid Id", uuid))))
        assertFalse(IdentityTags.hasAcoustId(Metadata(txxx("Acoustid Fingerprint", "AQAB"))))
    }

    @Test
    fun `what the format doesn't know stays null`() {
        val lossy = Format.Builder().setSampleMimeType("audio/mpeg").setAverageBitrate(320_000).setSampleRate(44_100).setChannelCount(2).build()
        assertEquals(TrackTech("a", "content://a", "audio/mpeg", 320_000, 44_100, 2, null), NowPlayingTech.describe("a", "content://a", lossy))
        val flac = Format.Builder().setSampleMimeType("audio/flac").setSampleRate(48_000).setChannelCount(2).setPcmEncoding(C.ENCODING_PCM_24BIT).build()
        val tech = NowPlayingTech.describe("b", null, flac)
        assertEquals(24, tech.bitsPerSample)
        assertNull(tech.bitrateBps)
        assertEquals(TrackTech("c"), NowPlayingTech.describe("c", null, null))
    }

    @Test
    fun `routes`() {
        assertEquals("speaker", OutputRoute.ofDeviceType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)?.token)
        assertEquals("wired", OutputRoute.ofDeviceType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)?.token)
        assertEquals("bt", OutputRoute.ofDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)?.token)
        assertEquals("usb", OutputRoute.ofDeviceType(AudioDeviceInfo.TYPE_USB_HEADSET)?.token)
        assertNull(OutputRoute.ofDeviceType(AudioDeviceInfo.TYPE_HDMI))
    }

    @Test
    fun `latency is the distance from the mixer to the speaker`() {
        val second = 1_000_000_000L
        // At t=10 s frame 48000 was audible; 0.5 s later frame 72000 is, and the mixer is at 75936: 82 ms ahead.
        assertEquals(82, OutputLatency.estimateMs(75_936, 48_000, 10 * second, 10 * second + second / 2, 48_000))
        // No timestamp yet, a stale one, or nonsense: unknown.
        assertNull(OutputLatency.estimateMs(75_936, 0, 10 * second, 10 * second, 48_000))
        assertNull(OutputLatency.estimateMs(75_936, 48_000, 0, 60 * second, 48_000))
        assertNull(OutputLatency.estimateMs(48_000, 72_000, 10 * second, 10 * second, 48_000))
        assertNull(OutputLatency.estimateMs(900_000, 48_000, 10 * second, 10 * second, 48_000))
    }
}
