package com.cinemora.app

import com.cinemora.app.core.data.addons.AddonStream
import com.cinemora.app.core.data.addons.AddonStreams
import com.cinemora.app.core.data.addons.StreamInfo
import com.cinemora.app.feature.streams.StreamPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One-tap Play's choice, and language detection in stream titles. */
class StreamPickerTest {
    private fun s(name: String, desc: String, url: String? = "https://x/${desc.hashCode()}", hash: String? = null) =
        AddonStream("A", name, desc, url, hash, null, null, null, null, emptyMap(), emptyList())

    @Test fun takesFirstInstant1080pEnglishStraightAway() {
        val groups = listOf(AddonStreams("A", false, listOf(
            s("[TB⚡] 4K", "Film.2160p.WEB.HEVC.mkv"),
            s("[TB⚡] 1080p", "Film.1080p.Tamil.mkv"),
            s("[TB⚡] 1080p", "Film.1080p.WEB.x264.mkv"),
            s("[TB⚡] 1080p", "Film.1080p.Hindi.English.mkv"),
        )))
        assertEquals("Film.1080p.WEB.x264.mkv", StreamPicker.ideal(groups, null, true, false)!!.stream.description)
    }

    @Test fun noIdealMeansBestOfWhatArrived() {
        val groups = listOf(AddonStreams("A", false, listOf(
            s("[TB⚡] 720p", "Film.720p.mkv"),
            s("[TB⚡] 1080p", "Film.1080p.HINDI.mkv"),
            s("[TB⚡] 4K", "Film.2160p.WEB.mkv"),
        )))
        assertNull(StreamPicker.ideal(groups, null, true, false))
        // English (or unmarked) beats Hindi-only; among those, a smooth 720p beats 4K on a phone.
        assertEquals("Film.720p.mkv", StreamPicker.best(groups, null, true, false)!!.stream.description)
    }

    @Test fun avoidsRemuxAndHugeFilesForSmoothPlay() {
        val groups = listOf(AddonStreams("A", false, listOf(
            s("[TB⚡] 2160p", "Film.2160p.BDRemux.HEVC.HDR.TrueHD 💾 61.2 GB"),
            s("[TB⚡] 1080p", "Film.1080p.BluRay.REMUX.AVC 💾 31 GB"),
            s("[TB⚡] 1080p", "Film.1080p.BluRay.x264 💾 24.5 GB"),
            s("[TB⚡] 1080p", "Film.1080p.WEB-DL.DDP5.1.x264 💾 6.8 GB"),
        )))
        val c = StreamPicker.ideal(groups, null, true, false)!!
        assertEquals("Film.1080p.WEB-DL.DDP5.1.x264 💾 6.8 GB", c.stream.description)
        assertEquals("1080p · WEB-DL · 6.8 GB · TorBox", StreamPicker.describe(c))
        // Only REMUX, over-10 GB and 4K files: one-tap Play takes none of them (the list opens instead).
        val heavy = listOf(AddonStreams("A", false, groups.single().streams.take(3)))
        assertNull(StreamPicker.ideal(heavy, null, true, false))
        assertNull(StreamPicker.best(heavy, null, true, false))
        assertEquals(6.8, StreamPicker.sizeGb("6.8 GB")!!, 0.001)
        assertEquals(0.5, StreamPicker.sizeGb("512 MB")!!, 0.001)
    }

    @Test fun skipsCamsUncachedTorrentsAndDvOnly() {
        val groups = listOf(AddonStreams("A", false, listOf(
            s("1080p", "Film.1080p.CAM.mkv"),
            s("1080p", "Film.1080p.WEB.mkv", url = null, hash = "a".repeat(40)),
            s("[TB⚡] 2160p", "Film.2160p.DV.WEB.mkv"),
        )))
        assertNull(StreamPicker.best(groups, cached = emptySet(), debridConnected = true, dv = false))
        // TorBox reports the torrent cached: now it is ideal.
        assertEquals("Film.1080p.WEB.mkv", StreamPicker.ideal(groups, setOf("a".repeat(40)), true, false, "TB")!!.stream.description)
        // A service that can't say: allowed as a last resort, never as "ideal".
        assertNull(StreamPicker.ideal(groups, null, true, false, "AD"))
        assertEquals("Film.1080p.WEB.mkv", StreamPicker.best(groups, null, true, false, "AD")!!.stream.description)
        // Real-Debrid resolving the torrent: a WEB release is blocked there.
        assertNull(StreamPicker.best(groups, null, true, false, "RD"))
    }

    private fun g(vararg streams: AddonStream) = listOf(AddonStreams("A", false, streams.toList()))

    @Test fun torBoxFirstThenRealDebridInTheUsersOrder() {
        val tb1080 = s("[TB⚡] 1080p", "Film.1080p.BluRay.x264 💾 8.1 GB")
        val tb720 = s("[TB⚡] 720p", "Film.720p.BluRay.x264 💾 4.0 GB")
        val rd1080 = s("[RD⚡] 1080p", "Film.1080p.BluRay.x264 💾 7.2 GB")
        val rd720 = s("[RD⚡] 720p", "Film.720p.BluRay.x264 💾 3.1 GB")
        // Real-Debrid streams first in the add-on's order: TorBox still wins, 720p TorBox before 1080p Real-Debrid.
        assertEquals(tb1080, StreamPicker.best(g(rd1080, rd720, tb720, tb1080), null, true, false)!!.stream)
        assertEquals(tb720, StreamPicker.best(g(rd1080, rd720, tb720), null, true, false)!!.stream)
        assertEquals(rd1080, StreamPicker.best(g(rd720, rd1080), null, true, false)!!.stream)
        assertEquals(rd720, StreamPicker.best(g(rd720), null, true, false)!!.stream)
        // Only a TorBox 1080p starts at once; Real-Debrid waits for the short wait in case TorBox answers.
        assertNull(StreamPicker.ideal(g(rd1080, tb720), null, true, false))
        assertEquals(tb1080, StreamPicker.ideal(g(rd1080, tb1080), null, true, false)!!.stream)
    }

    @Test fun realDebridWebReleasesAndBigFilesAreSkipped() {
        val rdWeb = s("[RD⚡] 1080p", "Film.1080p.WEB-DL.DDP5.1 💾 5.0 GB")
        val rdRip = s("[RD⚡] 1080p", "Film.1080p.WEBRip.x265 💾 2.0 GB")
        val tbWeb = s("[TB⚡] 1080p", "Film.1080p.WEB-DL.DDP5.1 💾 5.0 GB")
        val rdBig = s("[RD⚡] 1080p", "Film.1080p.BluRay.x264 💾 14.6 GB")
        assertNull(StreamPicker.best(g(rdWeb, rdRip, rdBig), null, true, false))
        assertEquals(tbWeb, StreamPicker.best(g(rdWeb, tbWeb), null, true, false)!!.stream)
        assertEquals(true, rdWeb.info().blockedOnRealDebrid)
        assertEquals(false, tbWeb.info().blockedOnRealDebrid)
    }

    @Test fun sizeComesFromVideoSizeAndServiceFromTheAddon() {
        // TorBox's own add-on: no [TB] tag, no size in the text, the size in behaviorHints.videoSize.
        val json = """{"streams":[{"name":"TorBox\n1080p","description":"Spider-Man.No.Way.Home.2021.1080p.BluRay.REMUX.AVC.DTS-HD.MA-FGT.mkv",
            "url":"https://tb/1","behaviorHints":{"videoSize":26843545600,"filename":"Spider-Man.No.Way.Home.2021.1080p.BluRay.REMUX.mkv"}},
            {"name":"TorBox\n720p","description":"Spider-Man.No.Way.Home.2021.720p.BluRay.x264.mkv","url":"https://tb/2","behaviorHints":{"videoSize":8482560410}}]}"""
        val list = com.cinemora.app.core.data.addons.AddonRepository.parseStreamsForTest("TorBox", json)
        val big = list[0].info()
        assertEquals("25.0 GB", big.size)
        assertEquals("TB", big.debrid)
        assertEquals("7.9 GB", list[1].info().size)
        // The 25 GB REMUX is skipped; the 7.9 GB 720p TorBox file plays.
        assertEquals(list[1], StreamPicker.best(g(*list.toTypedArray()), null, true, false)!!.stream)
        val badges = big.badges(false)
        assertEquals(com.cinemora.app.core.data.addons.BadgeKind.SizeLarge, badges.first { it.text == "25.0 GB" }.kind)
    }

    @Test fun detectsLanguagesAndLabels() {
        val i = StreamInfo.parse("Comet", "Movie.2023.1080p.Hindi.Eng.DDP5.1.mkv 🇮🇳")
        assertEquals(setOf("hi", "en"), i.languages)
        assertEquals("Eng + Hin", i.languageLabel())
        assertNull(StreamInfo.parse("x", "Movie.2023.1080p.WEB.mkv").languageLabel())
        assertEquals("Multi audio", StreamInfo.parse("x", "Movie.MULTi.1080p.mkv").languageLabel())
        // "Tel" inside words like "Hotel" must not count as Telugu.
        assertEquals(emptySet<String>(), StreamInfo.parse("x", "Grand.Hotel.1080p.mkv").languages)
    }
}
