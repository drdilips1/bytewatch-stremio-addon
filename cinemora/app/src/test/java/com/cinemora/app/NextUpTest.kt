package com.cinemora.app

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.cinemora.app.core.data.playback.NextUp
import com.cinemora.app.core.data.playback.PlaybackEntry
import com.cinemora.app.core.model.Episode
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.player.PlayerMath
import com.cinemora.app.feature.streams.StreamTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class NextUpTest {
    private val show = Title("tt1000000", TitleType.Series, "Show")
    private val episodes = listOf(
        ep(0, 1), ep(1, 1), ep(1, 2), ep(1, 3), ep(2, 1, "2030-01-01"),
    )
    private fun ep(s: Int, e: Int, released: String? = "2020-01-01") = Episode("tt1000000:$s:$e", s, e, "Ep $s.$e", null, null, released)
    private fun entry(s: Int, e: Int, pos: Long, finished: Boolean, at: Long) = PlaybackEntry("tt1000000:$s:$e", "u", "Show", "x", pos, 3_000_000, finished, at)
    private val today = LocalDate.of(2026, 1, 1)

    @Test fun nothingWatchedStartsAtFirstRegularEpisode() {
        assertEquals(1 to 1, NextUp.pick(episodes, emptyList(), today = today)!!.episode.let { it.season to it.number })
        assertNull(NextUp.pick(episodes, emptyList(), requireStarted = true, today = today))
    }

    @Test fun partWatchedResumes() {
        val p = NextUp.pick(episodes, listOf(entry(1, 1, 0, true, 1), entry(1, 2, 600_000, false, 2)), today = today)!!
        assertEquals(2, p.episode.number); assertTrue(p.resume)
    }

    @Test fun finishedMovesToNextUnwatched() {
        val p = NextUp.pick(episodes, listOf(entry(1, 1, 0, true, 1), entry(1, 3, 0, false, 0), entry(1, 2, 0, true, 5)), today = today)!!
        assertEquals(3, p.episode.number); assertFalse(p.resume)
    }

    @Test fun skipsWatchedAndStopsAtUnairedEpisodes() {
        val entries = listOf(entry(1, 2, 0, true, 3), entry(1, 3, 0, true, 1))
        assertNull(NextUp.pick(episodes, entries, today = today)) // S2E1 airs in 2030
        assertEquals(2 to 1, NextUp.pick(episodes, entries, today = LocalDate.of(2031, 1, 1))!!.episode.let { it.season to it.number })
    }

    @Test fun nextEpisodeTargetCrossesSeasons() {
        val t = StreamTarget.forEpisode(show, episodes[3], episodes) // S1E3
        val next = t.next()!!
        assertEquals(2 to 1, next.episode)
        assertEquals("tt1000000:2:1", next.videoId)
        assertNull(next.next())
        assertNull(StreamTarget.forMovie(Title("tt1", TitleType.Movie, "Film")).next())
    }

    @Test fun audioTrackLabels() {
        val hindi = Format.Builder().setLanguage("hi").setSampleMimeType(MimeTypes.AUDIO_E_AC3).setChannelCount(6).build()
        assertEquals("Hindi · DD+ 5.1", PlayerMath.audioLabel(hindi, 0))
        assertEquals("Track 2", PlayerMath.audioLabel(Format.Builder().build(), 1))
    }
}
