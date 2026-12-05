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
        // English (or unmarked) 4K beats a Hindi-only 1080p, which beats nothing.
        assertEquals("Film.2160p.WEB.mkv", StreamPicker.best(groups, null, true, false)!!.stream.description)
    }

    @Test fun skipsCamsUncachedTorrentsAndDvOnly() {
        val groups = listOf(AddonStreams("A", false, listOf(
            s("1080p", "Film.1080p.CAM.mkv"),
            s("1080p", "Film.1080p.WEB.mkv", url = null, hash = "a".repeat(40)),
            s("[TB⚡] 2160p", "Film.2160p.DV.WEB.mkv"),
        )))
        assertNull(StreamPicker.best(groups, cached = emptySet(), debridConnected = true, dv = false))
        // TorBox reports the torrent cached: now it is ideal.
        assertEquals("Film.1080p.WEB.mkv", StreamPicker.ideal(groups, setOf("a".repeat(40)), true, false)!!.stream.description)
        // Real-Debrid can't say: allowed as a last resort, never as "ideal".
        assertNull(StreamPicker.ideal(groups, null, true, false))
        assertEquals("Film.1080p.WEB.mkv", StreamPicker.best(groups, null, true, false)!!.stream.description)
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
