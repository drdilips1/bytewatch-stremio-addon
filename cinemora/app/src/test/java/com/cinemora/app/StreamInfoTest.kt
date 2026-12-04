package com.cinemora.app

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.cinemora.app.core.data.addons.BadgeKind
import com.cinemora.app.core.data.addons.StreamInfo
import com.cinemora.app.core.player.DolbyVisionFallbackRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamInfoTest {
    @Test fun uhdRemuxWithDolbyVisionIsProfile7() {
        val i = StreamInfo.parse("[TB⚡] Torrentio\n4k DV | HDR", "Movie.2023.2160p.UHD.BluRay.REMUX.DV.HDR10P.HEVC.TrueHD.Atmos.7.1-FraMeSToR\n💾 58.2 GB")
        assertEquals("2160p", i.resolution)
        assertTrue(i.dolbyVision); assertTrue(i.dvProfile7); assertFalse(i.dvOnly)
        assertEquals("HDR10+", i.hdr); assertEquals("HEVC", i.codec); assertEquals("REMUX", i.source)
        assertEquals(listOf("Atmos", "TrueHD"), i.audio); assertEquals("7.1", i.channels)
        assertEquals("58.2 GB", i.size); assertEquals("TB", i.debrid); assertTrue(i.cached)
        val badges = i.badges(deviceSupportsDolbyVision = false)
        assertTrue(badges.any { it.text == "DV P7" && it.kind == BadgeKind.DolbyVision })
        assertTrue(badges.any { it.text == "Plays as HDR10" })
        assertFalse(badges.any { it.kind == BadgeKind.Size }) // size is in the text already
    }

    @Test fun webDlWithHdrIsNotProfile7() {
        val i = StreamInfo.parse("Torrentio\n4k", "Show.S01E01.2160p.NF.WEB-DL.DDP5.1.DV.HDR.H.265-GRP")
        assertTrue(i.dolbyVision); assertFalse(i.dvProfile7); assertFalse(i.dvOnly)
        assertEquals("Netflix", i.service); assertEquals("WEB-DL", i.source)
        assertEquals(listOf("DD+"), i.audio); assertEquals("5.1", i.channels); assertEquals("HEVC", i.codec)
    }

    @Test fun dolbyVisionWithoutHdr10IsFlaggedOnPhonesWithoutDv() {
        val i = StreamInfo.parse("Torrentio\n4k DV", "Show.S01E01.2160p.AMZN.WEB-DL.DV.H.265")
        assertTrue(i.dvOnly)
        assertTrue(i.badges(false).any { it.kind == BadgeKind.Warning })
        assertFalse(i.badges(true).any { it.kind == BadgeKind.Warning })
    }

    @Test fun plainFileHasNoDolbyVisionAndSizeInMb() {
        val i = StreamInfo.parse("Comet\n720p", "Show.720p.HDTV.x264.AAC 2.1 GB")
        assertFalse(i.dolbyVision); assertNull(i.hdr); assertEquals("AVC", i.codec)
        assertEquals("2.1 GB", i.size); assertNull(i.channels); assertNull(i.debrid); assertFalse(i.cached)
    }

    @Test fun profile7FormatPlaysAsHevc() {
        val p7 = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION).setCodecs("dvhe.07.06").build()
        assertTrue(DolbyVisionFallbackRenderer.isProfile7(p7))
        assertEquals(MimeTypes.VIDEO_H265, DolbyVisionFallbackRenderer.asBaseLayer(p7).sampleMimeType)
        val p8 = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION).setCodecs("dvhe.08.06").build()
        assertFalse(DolbyVisionFallbackRenderer.isProfile7(p8))
        assertEquals(MimeTypes.VIDEO_DOLBY_VISION, DolbyVisionFallbackRenderer.asBaseLayer(p8).sampleMimeType)
    }
}
