package com.cinemora.app

import com.cinemora.app.core.data.metadata.MdbList
import com.cinemora.app.core.data.metadata.RatingSource
import com.cinemora.app.core.data.sources.Jellyfin
import com.cinemora.app.core.data.sources.JellyfinException
import com.cinemora.app.core.data.sources.M3u
import com.cinemora.app.core.design.components.ImageUrls
import com.cinemora.app.core.security.MemorySecretStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Phase 4 sources (M3U, Jellyfin), MDBList parsing and image sizing. */
class SourcesTest {
    private val server = MockWebServer()
    private var routes: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = routes(request) }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @Test fun m3uReadsNamesGroupsAndLogos() {
        val list = M3u.parse(
            """
            #EXTM3U
            #EXTINF:-1 tvg-logo="https://x/logo.png" group-title="News",World News HD
            https://stream.example/news.m3u8
            #EXTINF:-1,Plain Entry
            #EXTGRP:Films
            http://example.com/film.mp4
            https://example.com/bare/clip.mkv
            """.trimIndent()
        )
        assertEquals(3, list.size)
        assertEquals("World News HD", list[0].name)
        assertEquals("News", list[0].group)
        assertEquals("https://x/logo.png", list[0].logo)
        assertEquals("Films", list[1].group)
        assertEquals("clip", list[2].name)
    }

    @Test fun jellyfinSignsInBrowsesAndKeepsTokenOutOfUrls() = runBlocking {
        routes = { r ->
            val p = r.requestUrl!!.encodedPath
            when {
                p.endsWith("/Users/AuthenticateByName") ->
                    if (r.body.readUtf8().contains("\"Pw\":\"secret\"")) json("""{"AccessToken":"tok123","User":{"Id":"u1"}}""")
                    else MockResponse().setResponseCode(401)
                p.endsWith("/Users/u1/Views") && r.getHeader("Authorization")!!.contains("Token=\"tok123\"") ->
                    json("""{"Items":[{"Id":"lib1","Name":"Films","CollectionType":"movies"}]}""")
                p.endsWith("/Users/u1/Items") && r.requestUrl!!.queryParameter("ParentId") == "lib1" ->
                    json("""{"Items":[{"Id":"m1","Name":"Heat","Type":"Movie","ProductionYear":1995,"ImageTags":{"Primary":"abc"}},{"Id":"s1","Name":"Dark","Type":"Series"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val secrets = MemorySecretStore()
        val jf = Jellyfin(OkHttpClient(), secrets)
        val base = server.url("/").toString().trimEnd('/')
        try { jf.signIn(base, "me", "wrong"); fail() } catch (e: JellyfinException) { assertEquals("Wrong user name or password", e.message) }
        assertNull(jf.server.value)
        jf.signIn(base, "me", "secret")
        assertEquals(base, jf.server.value)
        assertNull("password must not be stored", secrets.get("jf_pw"))
        assertEquals("Films", jf.libraries().single().name)
        val items = jf.items("lib1")
        assertEquals(listOf("Heat", "Dark"), items.map { it.name })
        assertTrue(items[1].isFolder)
        assertFalse(items[0].poster!!.contains("tok123"))
        val url = jf.streamUrl("m1")!!
        assertFalse(url.contains("tok123"))
        assertEquals("tok123", jf.headersFor(url)["X-Emby-Token"])
        assertTrue(jf.headersFor("https://elsewhere.example/v.mp4").isEmpty())
    }

    @Test fun jellyfinAddressGetsScheme() {
        assertEquals("http://192.168.1.10:8096", Jellyfin.normalise("192.168.1.10:8096/"))
        assertNull(Jellyfin.normalise("  "))
    }

    @Test fun mdbListParsesAndFormatsScores() {
        val root = Json.parseToJsonElement(
            """{"ratings":[{"source":"imdb","value":8.4},{"source":"tomatoes","value":92},{"source":"metacritic","value":81},
               {"source":"letterboxd","value":4.1},{"source":"tmdb","value":80},{"source":"trakt","value":null},{"source":"rogerebert","value":3.5}]}"""
        ).jsonObject
        val r = MdbList.parse(root)
        assertEquals(listOf(RatingSource.Imdb, RatingSource.Tmdb, RatingSource.Tomatoes, RatingSource.Metacritic, RatingSource.Letterboxd), r.map { it.source })
        assertEquals("92%", r.first { it.source == RatingSource.Tomatoes }.display)
        assertEquals("80%", r.first { it.source == RatingSource.Tmdb }.display)
    }

    @Test fun imageUrlsAskForSmallerCopies() {
        assertEquals(
            "https://m.media-amazon.com/images/M/MV5Babc@._V1_SX400.jpg",
            ImageUrls.sized("https://m.media-amazon.com/images/M/MV5Babc@._V1_.jpg", 400),
        )
        assertEquals("https://image.tmdb.org/t/p/w500/x.jpg", ImageUrls.sized("https://image.tmdb.org/t/p/original/x.jpg", 400))
        assertEquals("https://image.tmdb.org/t/p/w342/x.jpg", ImageUrls.sized("https://image.tmdb.org/t/p/w342/x.jpg", 400))
        assertEquals("https://images.metahub.space/poster/medium/tt1/img", ImageUrls.sized("https://images.metahub.space/poster/medium/tt1/img", 400))
    }
}
