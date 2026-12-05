package com.cinemora.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.sources.LocationCodec
import com.cinemora.app.core.data.sources.PlaybackMarkers
import com.cinemora.app.core.data.sources.ResumeChoice
import com.cinemora.app.core.data.sources.ResumeParsing
import com.cinemora.app.core.data.sources.Segment
import com.cinemora.app.core.data.sources.SegmentKind
import com.cinemora.app.core.data.sources.ServerResume
import com.cinemora.app.core.data.sources.Smb
import com.cinemora.app.core.data.sources.SourceNode
import com.cinemora.app.core.data.sources.NodeStyle
import com.cinemora.app.core.data.sources.WebDav
import com.cinemora.app.core.player.CornerSchedule
import com.cinemora.app.core.security.MemorySecretStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Phase13And14Test {
    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject

    // ---- Phase 14: the corner check sleeps until something can change

    @Test fun cornerCheckSleepsUntilTheNextBoundary() {
        val m = PlaybackMarkers(segments = listOf(Segment(SegmentKind.Intro, 60_000, 150_000), Segment(SegmentKind.Credits, 2_500_000, 2_600_000)))
        assertNull(CornerSchedule.nextCheckIn(PlaybackMarkers(), 10_000, 2_600_000, hasNext = false, speed = 1f))   // nothing can ever show
        assertEquals(1_000L, CornerSchedule.nextCheckIn(m, 70_000, 2_600_000, true, 1f))                           // pill showing
        assertEquals(20_000L, CornerSchedule.nextCheckIn(m, 40_000, 2_600_000, true, 1f))                          // 20 s to the intro
        assertEquals(10_000L, CornerSchedule.nextCheckIn(m, 40_000, 2_600_000, true, 2f))                          // twice as fast at 2×
        assertEquals(30_000L, CornerSchedule.nextCheckIn(m, 200_000, 2_600_000, true, 1f))                         // credits far away: capped
        // No markers, next episode: wakes for the 90%/last-90-s point.
        assertEquals(5_000L, CornerSchedule.nextCheckIn(PlaybackMarkers(), 2_335_000, 2_600_000, true, 1f))
    }

    // ---- Phase 13: resume from the server

    @Test fun serverResumePointsAreRead() {
        val jf = ResumeParsing.jellyfin(json("""{"UserData":{"PlaybackPositionTicks":18000000000,"Played":false,"LastPlayedDate":"2026-12-04T21:15:00.0000000Z"}}"""))!!
        assertEquals(1_800_000L, jf.positionMs)
        assertEquals(java.time.Instant.parse("2026-12-04T21:15:00Z").toEpochMilli(), jf.playedAtMs)
        assertNull(ResumeParsing.jellyfin(json("""{"UserData":{"PlaybackPositionTicks":0,"Played":true}}""")))
        assertNull(ResumeParsing.jellyfin(json("""{"Name":"x"}""")))
        val px = ResumeParsing.plex(json("""{"viewOffset":1234000,"lastViewedAt":1764882000}"""))!!
        assertEquals(1_234_000L, px.positionMs); assertEquals(1_764_882_000_000L, px.playedAtMs)
        assertNull(ResumeParsing.plex(json("""{"title":"x"}""")))
    }

    @Test fun theMoreRecentPlaceWins() {
        val day = 86_400_000L
        val tv = ServerResume(1_800_000, playedAtMs = 10 * day)
        assertEquals(ResumeChoice.Start(5_000, false), ResumeChoice.pick(5_000, 900_000, false, 9 * day, tv))     // exact start wins
        assertEquals(ResumeChoice.Start(1_800_000, true), ResumeChoice.pick(null, null, false, null, tv))         // only the server knows
        assertEquals(ResumeChoice.Start(1_800_000, true), ResumeChoice.pick(null, 900_000, false, 9 * day, tv))   // watched on the TV since
        assertEquals(ResumeChoice.Start(900_000, false), ResumeChoice.pick(null, 900_000, false, 11 * day, tv))   // watched here since
        assertEquals(ResumeChoice.Start(900_000, false), ResumeChoice.pick(null, 900_000, false, 9 * day, ServerResume(1_800_000, null)))
        assertEquals(ResumeChoice.Start(0, false), ResumeChoice.pick(null, 0, true, 11 * day, tv))               // finished here after
        assertEquals(ResumeChoice.Start(0, false), ResumeChoice.pick(null, 20_000, false, 9 * day, ServerResume(10_000, 10 * day)))
    }

    // ---- Phase 13: several folders

    @Test fun locationListRoundTrips() {
        val list = listOf(mapOf("b" to "https://nas/dav/", "u" to "me", "p" to "p,w\"d"), mapOf("b" to "https://cloud/x/", "u" to "", "p" to ""))
        assertEquals(list, LocationCodec.decode(LocationCodec.encode(list)))
        assertTrue(LocationCodec.decode("not json").isEmpty())
    }

    @Test fun smbSharesAndMigration() {
        assertTrue(Smb.isBrowsableShare(0, "Films"))
        assertFalse(Smb.isBrowsableShare(0, "C$"))
        assertFalse(Smb.isBrowsableShare(0x80000003.toInt(), "IPC$"))
        assertFalse(Smb.isBrowsableShare(1, "Printer"))
        assertFalse(Smb.isBrowsableShare(0, null))
        // A share saved by 1.5 moves into the new list without asking the user again.
        val old = MemorySecretStore().apply { put("smb_host", "nas.local"); put("smb_share", "Films"); put("smb_user", "me"); put("smb_pass", "pw"); put("smb_domain", "") }
        val smb = Smb(old)
        assertEquals(listOf("me · \\\\nas.local\\Films"), smb.locations.value)
        assertEquals("me · \\\\nas.local\\Films", smb.status.value)
        assertNull(old.get("smb_host"))
        val again = Smb(old)
        assertEquals(1, again.locations.value.size)
        val p = runBlocking { again.playable(SourceNode("nas.local/films|Heat (1995)\\Heat.mkv", "Heat.mkv", false, NodeStyle.File)) }
        assertEquals("smb://nas.local/Films/Heat%20(1995)/Heat.mkv", p.uri)
        again.removeLocation(0)
        assertNull(again.status.value)
    }

    @Test fun webDavKeepsSeveralFolders() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                val path = r.path.orEmpty()
                val expected = if (path.startsWith("/a/")) Credentials.basic("anna", "1") else Credentials.basic("ben", "2")
                if (r.getHeader("Authorization") != expected) return MockResponse().setResponseCode(401)
                val name = if (path.startsWith("/a/")) "Alien.mkv" else "Brazil.mkv"
                val dir = path.substringBefore('?')
                return MockResponse().setResponseCode(207).setBody(
                    """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">
                    <d:response><d:href>$dir</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                    <d:response><d:href>$dir$name</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>10</d:getcontentlength></d:prop></d:propstat></d:response>
                    </d:multistatus>"""
                )
            }
        }
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        // Migration from the single-folder secrets of 1.5.
        val secrets = MemorySecretStore().apply { put("dav_base", "$base/a/"); put("dav_user", "anna"); put("dav_pass", "1") }
        val dav = WebDav(OkHttpClient(), secrets)
        assertEquals(1, dav.locations.value.size)
        assertEquals(listOf("Alien.mkv"), dav.root().map { it.name })          // one folder: opens straight into it
        dav.connect("$base/b/", "ben", "2")
        assertEquals("2 folders", dav.status.value)
        val roots = dav.root()
        assertEquals(2, roots.size); assertTrue(roots.all { it.folder })
        assertEquals(listOf("Brazil.mkv"), dav.children(roots[1]).map { it.name })
        // Each file gets its own folder's login.
        assertEquals(Credentials.basic("anna", "1"), dav.headersFor("$base/a/Alien.mkv")["Authorization"])
        assertEquals(Credentials.basic("ben", "2"), dav.headersFor("$base/b/Brazil.mkv")["Authorization"])
        dav.removeLocation(0)
        assertEquals(listOf("Brazil.mkv"), dav.root().map { it.name })
        assertEquals(Credentials.basic("ben", "2"), dav.headersFor("$base/a/Alien.mkv")["Authorization"]) // same server: falls back
        server.shutdown()
    }
}
