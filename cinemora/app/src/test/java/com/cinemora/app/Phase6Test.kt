package com.cinemora.app

import com.cinemora.app.core.data.sources.Jellyfin
import com.cinemora.app.core.data.sources.MediaServerKind
import com.cinemora.app.core.data.sources.Plex
import com.cinemora.app.core.data.sources.SourceRegistry
import com.cinemora.app.core.data.subtitles.OpenSubtitles
import com.cinemora.app.core.data.subtitles.SubLang
import com.cinemora.app.core.data.subtitles.SubtitleException
import com.cinemora.app.core.data.subtitles.SubtitleFinder
import com.cinemora.app.core.data.subtitles.SubtitleQuery
import com.cinemora.app.core.data.subtitles.SubtitleResult
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.security.MemorySecretStore
import com.cinemora.app.feature.home.BecauseRow
import com.cinemora.app.feature.home.HomeViewModel
import kotlinx.coroutines.runBlocking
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
import java.util.Collections

/** Phase 6: subtitle search, intro markers and recommendations. */
class Phase6Test {
    private val server = MockWebServer()
    private var routes: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }
    private val seen = Collections.synchronizedList(mutableListOf<Pair<RecordedRequest, String>>())

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request to request.body.readUtf8()
                return routes(request)
            }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
    private val base get() = server.url("/").toString().trimEnd('/')
    private fun path(r: RecordedRequest) = r.requestUrl!!.encodedPath

    @Test fun subtitleQueriesFromPlaybackKeys() {
        assertEquals(SubtitleQuery(TitleType.Movie, "tt0133093", "tt0133093", null, null), SubtitleQuery.fromKey("tt0133093"))
        assertEquals(SubtitleQuery(TitleType.Series, "tt0944947:1:2", "tt0944947", 1, 2), SubtitleQuery.fromKey("tt0944947:1:2"))
        assertNull(SubtitleQuery.fromKey("jellyfin:abc"))
        assertNull(SubtitleQuery.fromKey("https://example.com/a.mkv"))
        assertNull(SubtitleQuery.fromKey("tt0944947:x:2"))
    }

    @Test fun languageCodesNormalise() {
        assertEquals("en", SubLang.norm("eng"))
        assertEquals("pt", SubLang.norm("pt-BR"))
        assertEquals("hi", SubLang.norm("Hindi"))
        assertNull(SubLang.norm(" "))
        assertEquals("English", SubLang.name("en-US"))
        assertEquals("Unknown language", SubLang.name(null))
    }

    @Test fun preferredLanguagesFirstThenMostDownloaded() {
        val list = listOf(
            SubtitleResult("a", "fr", "X", downloads = 900),
            SubtitleResult("b", "en", "X", downloads = 10),
            SubtitleResult("c", "hi", "X", downloads = 50),
            SubtitleResult("d", "en", "X", downloads = 500),
        )
        assertEquals(listOf("d", "b", "c", "a"), SubtitleFinder.rank(list, listOf("en", "hi")).map { it.label })
    }

    @Test fun openSubtitlesSearchAndLinkKeepKeyInHeader() = runBlocking {
        routes = { r ->
            if (r.getHeader("Api-Key") != "osk0123456789abcdef") MockResponse().setResponseCode(401)
            else when (path(r)) {
                "/infos/formats" -> json("""{"data":{"output_formats":["srt"]}}""")
                "/subtitles" -> json("""{"data":[{"attributes":{"language":"en","release":"Show.S01E02.1080p","download_count":1200,"files":[{"file_id":555,"file_name":"x.srt"}]}},
                    {"attributes":{"language":"hi","release":"","download_count":30,"files":[{"file_id":556,"file_name":"y.srt"}]}}]}""")
                "/download" -> json("""{"link":"https://dl.example/x.srt","remaining":19}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val secrets = MemorySecretStore()
        val os = OpenSubtitles(OkHttpClient(), secrets, "0.12.0", base)
        try { os.connect("short"); fail() } catch (e: SubtitleException) { }
        try { os.connect("wrong0123456789abcdef"); fail() } catch (e: SubtitleException) { assertEquals("OpenSubtitles rejected the API key", e.message) }
        assertFalse(os.isConnected)
        os.connect("osk0123456789abcdef")
        assertTrue(os.isConnected)
        assertEquals("osk0123456789abcdef", secrets.get("os_key"))

        val found = os.search(SubtitleQuery.fromKey("tt0944947:1:2")!!, listOf("hi", "en"))
        val req = seen.last { path(it.first) == "/subtitles" }.first
        assertEquals("944947", req.requestUrl!!.queryParameter("parent_imdb_id"))
        assertEquals("1", req.requestUrl!!.queryParameter("season_number"))
        assertEquals("en,hi", req.requestUrl!!.queryParameter("languages"))
        assertFalse(req.requestUrl.toString().contains("osk0"))
        assertEquals("Cinemora v0.12.0", req.getHeader("User-Agent"))
        assertEquals(listOf("Show.S01E02.1080p", "y.srt"), found.map { it.label })
        assertEquals(555L, found.first().fileId)

        assertEquals("https://dl.example/x.srt", os.link(555))
        assertTrue(seen.last { path(it.first) == "/download" }.second.contains("\"file_id\":555"))
        os.signOut()
        assertFalse(os.isConnected)
        assertNull(secrets.get("os_key"))
    }

    @Test fun jellyfinIntroFromMediaSegments() = runBlocking {
        routes = { r ->
            when (path(r)) {
                "/Users/AuthenticateByName" -> json("""{"AccessToken":"t1","User":{"Id":"u1","Name":"Me"}}""")
                "/MediaSegments/ep1" -> json("""{"Items":[{"Type":"Outro","StartTicks":1,"EndTicks":2},{"Type":"Intro","StartTicks":300000000,"EndTicks":1200000000}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val jf = Jellyfin(OkHttpClient(), MemorySecretStore())
        jf.signIn(base, "me", "pw")
        val reg = SourceRegistry(listOf(jf))
        assertEquals(30_000L..120_000L, reg.intro("jellyfin:ep1"))
        assertNull(reg.intro("tt0133093"))
    }

    @Test fun embyIntroFromChapters() = runBlocking {
        routes = { r ->
            when (path(r)) {
                "/emby/Users/AuthenticateByName" -> json("""{"AccessToken":"t9","User":{"Id":"u9","Name":"Dad"}}""")
                "/emby/Users/u9/Items/ep7" -> json("""{"Chapters":[{"StartPositionTicks":0,"Name":"Start"},
                    {"StartPositionTicks":50000000,"MarkerType":"IntroStart"},{"StartPositionTicks":950000000,"MarkerType":"IntroEnd"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val emby = Jellyfin(OkHttpClient(), MemorySecretStore(), kind = MediaServerKind.Emby)
        emby.signIn(base, "dad", "pw")
        assertEquals(5_000L..95_000L, emby.intro("emby:ep7"))
    }

    @Test fun plexIntroFromMarkers() = runBlocking {
        routes = { r ->
            val p = path(r)
            when {
                p == "/api/v2/pins" -> json("""{"id":42,"code":"ABCD"}""")
                p == "/api/v2/pins/42" -> json("""{"id":42,"authToken":"acct"}""")
                p == "/api/v2/user" -> json("""{"username":"moviefan"}""")
                p == "/api/v2/resources" -> json("""[{"name":"Home","provides":"server","clientIdentifier":"srv1","accessToken":"srvtok","connections":[{"uri":"$base","local":true}]}]""")
                p == "/identity" -> json("{}")
                p == "/library/sections" -> json("""{"MediaContainer":{"Directory":[{"key":"2","title":"Shows","type":"show"}]}}""")
                p == "/library/metadata/88" && r.requestUrl!!.queryParameter("includeMarkers") == "1" ->
                    json("""{"MediaContainer":{"Metadata":[{"ratingKey":"88","Marker":[{"type":"credits","startTimeOffset":2500000,"endTimeOffset":2600000},{"type":"intro","startTimeOffset":12000,"endTimeOffset":71000}]}]}}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val plex = Plex(OkHttpClient(), MemorySecretStore(), account = base)
        assertTrue(plex.checkSignIn(plex.startSignIn()))
        plex.root()
        assertEquals(12_000L..71_000L, plex.intro("plex:88"))
    }

    @Test fun pickedForYouNeedsTwoRowsAgreeing() {
        fun t(id: String) = Title(id, TitleType.Movie, "Film $id")
        val rows = listOf(
            BecauseRow("Heat", listOf(t("a"), t("b"), t("c"))),
            BecauseRow("Ronin", listOf(t("c"), t("d"), t("a"))),
            BecauseRow("Collateral", listOf(t("c"), t("e"))),
        )
        val picks = HomeViewModel.picksFor(rows)
        assertEquals(listOf("c", "a"), picks.map { it.id })
        assertTrue(HomeViewModel.picksFor(rows.take(1)).isEmpty())
    }
}
