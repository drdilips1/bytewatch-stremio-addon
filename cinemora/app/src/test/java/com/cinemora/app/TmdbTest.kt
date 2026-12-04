package com.cinemora.app

import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.data.metadata.TmdbException
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.security.MemorySecretStore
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
import java.util.concurrent.CopyOnWriteArrayList

/** TMDB client against a local mock server: auth styles, parsing, and that the key never leaks into errors. */
class TmdbTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private var routes: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }
    private val v3Key = "0123456789abcdef0123456789abcdef"
    private val v4Token = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiJ4In0.signature-part"

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse { requests += request; return routes(request) }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
    private fun tmdb(secrets: MemorySecretStore = MemorySecretStore()) = Tmdb(OkHttpClient(), secrets, server.url("/3").toString().trimEnd('/'))
    private fun path(r: RecordedRequest) = r.requestUrl!!.encodedPath

    @Test fun v3KeyGoesInQueryAndIsSavedOnlyWhenAccepted() = runBlocking {
        routes = { r -> if (r.requestUrl?.queryParameter("api_key") == v3Key) json("""{"images":{}}""") else MockResponse().setResponseCode(401).setBody("""{"status_message":"Invalid API key"}""") }
        val secrets = MemorySecretStore()
        val t = tmdb(secrets)
        try { t.connect("ffffffffffffffffffffffffffffffff"); fail() } catch (e: TmdbException) { assertTrue(e.message!!.contains("didn't accept")) }
        assertFalse(t.isConnected); assertNull(secrets.get("tmdb_key"))
        t.connect(v3Key)
        assertTrue(t.isConnected); assertEquals(v3Key, secrets.get("tmdb_key"))
        assertNull(requests.last().getHeader("Authorization"))
    }

    @Test fun v4TokenGoesInBearerHeader() = runBlocking {
        routes = { json("""{"images":{}}""") }
        tmdb().connect(v4Token)
        val r = requests.single()
        assertEquals("Bearer $v4Token", r.getHeader("Authorization"))
        assertNull(r.requestUrl!!.queryParameter("api_key"))
    }

    @Test fun networkErrorsDoNotRevealTheKey() = runBlocking {
        val secrets = MemorySecretStore().apply { put("tmdb_key", v3Key) }
        val t = tmdb(secrets)
        server.shutdown()
        try { t.findByImdb(TitleType.Movie, "tt0133093"); fail() } catch (e: TmdbException) {
            assertFalse(e.message!!.contains(v3Key)); assertFalse(e.message!!.contains("api_key"))
        }
    }

    @Test fun extrasParseCastCrewCollectionAndRecommendations() = runBlocking {
        routes = { r ->
            when (path(r)) {
                "/3/find/tt0120737" -> json("""{"movie_results":[{"id":120,"title":"The Fellowship of the Ring"}],"tv_results":[]}""")
                "/3/movie/120" -> json("""{"id":120,"title":"The Fellowship of the Ring","belongs_to_collection":{"id":119,"name":"The Lord of the Rings Collection"},
                    "credits":{"cast":[{"id":109,"name":"Elijah Wood","character":"Frodo","profile_path":"/e.jpg"},{"id":1327,"name":"Ian McKellen","character":"Gandalf","profile_path":null}],
                      "crew":[{"id":108,"name":"Peter Jackson","job":"Director"},{"id":5,"name":"Grip Person","job":"Grip"},{"id":126,"name":"Fran Walsh","job":"Screenplay"}]},
                    "recommendations":{"results":[{"id":121,"title":"The Two Towers","poster_path":"/tt.jpg","release_date":"2002-12-18","vote_average":8.4,"vote_count":20000}]},
                    "similar":{"results":[{"id":671,"title":"Harry Potter","release_date":"2001-11-16"}]}}""")
                "/3/collection/119" -> json("""{"id":119,"name":"The Lord of the Rings Collection","parts":[
                    {"id":122,"title":"The Return of the King","release_date":"2003-12-01"},{"id":120,"title":"The Fellowship of the Ring","release_date":"2001-12-18"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val t = tmdb(MemorySecretStore().apply { put("tmdb_key", v3Key) })
        val id = t.findByImdb(TitleType.Movie, "tt0120737")!!
        val ex = t.extras(TitleType.Movie, id)
        assertEquals(listOf("Elijah Wood", "Ian McKellen"), ex.cast.map { it.name })
        assertEquals("Frodo", ex.cast[0].role)
        assertEquals("https://image.tmdb.org/t/p/w185/e.jpg", ex.cast[0].photo)
        assertNull(ex.cast[1].photo)
        assertEquals(listOf("Director" to "Peter Jackson", "Screenplay" to "Fran Walsh"), ex.crew.map { it.role to it.name })
        assertEquals("tmdb:movie:121", ex.recommendations.single().id)
        assertEquals("2002", ex.recommendations.single().year)
        assertEquals(listOf("The Fellowship of the Ring", "The Return of the King"), ex.collection!!.parts.map { it.name }) // sorted by year
        // The second lookup of the same IMDb id is cached.
        t.findByImdb(TitleType.Movie, "tt0120737")
        assertEquals(1, requests.count { path(it) == "/3/find/tt0120737" })
    }

    @Test fun seriesExtrasIncludeCreatorsAndSeasons() = runBlocking {
        routes = { json("""{"id":1399,"name":"Show","created_by":[{"id":9813,"name":"David Benioff"}],
            "seasons":[{"season_number":1,"name":"Season 1","poster_path":"/s1.jpg","episode_count":10,"air_date":"2011-04-17","overview":"Winter is coming."}],
            "credits":{"cast":[],"crew":[]}}""") }
        val ex = tmdb(MemorySecretStore().apply { put("tmdb_key", v3Key) }).extras(TitleType.Series, 1399)
        assertEquals("Creator" to "David Benioff", ex.crew.single().let { it.role to it.name })
        assertEquals(10, ex.seasons.single().episodeCount)
        assertEquals("https://image.tmdb.org/t/p/w342/s1.jpg", ex.seasons.single().poster)
        assertTrue(requests.single().requestUrl!!.encodedPath.endsWith("/tv/1399"))
    }

    @Test fun seasonEpisodesAndPersonCredits() = runBlocking {
        routes = { r ->
            when (path(r)) {
                "/3/tv/1/season/2" -> json("""{"episodes":[{"season_number":2,"episode_number":1,"name":"Return","overview":"Back.","still_path":"/st.jpg","air_date":"2020-01-01"}]}""")
                "/3/person/109" -> json("""{"id":109,"name":"Elijah Wood","known_for_department":"Acting","combined_credits":{
                    "cast":[{"id":120,"media_type":"movie","title":"Fellowship","popularity":50,"vote_count":20000},
                            {"id":5,"media_type":"tv","name":"Award Show 2004","popularity":90,"vote_count":3},
                            {"id":6,"media_type":"tv","name":"Wilfred","popularity":20,"vote_count":300}],
                    "crew":[{"id":120,"media_type":"movie","title":"Fellowship","job":"Thanks","popularity":50,"vote_count":20000}]}}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val t = tmdb(MemorySecretStore().apply { put("tmdb_key", v3Key) })
        val ep = t.season(1, 2).single()
        assertEquals(2 to 1, ep.season to ep.number)
        assertEquals("https://image.tmdb.org/t/p/w300/st.jpg", ep.thumbnail)
        val p = t.person(109)
        assertEquals(listOf("tmdb:movie:120", "tmdb:series:6"), p.credits.map { it.id }) // award show dropped, duplicates merged
        assertEquals(TitleType.Series, p.credits[1].type)
    }

    @Test fun languageBrowseSendsFilters() = runBlocking {
        routes = { json("""{"results":[{"id":1,"title":"Film","original_language":"hi"}]}""") }
        val list = tmdb(MemorySecretStore().apply { put("tmdb_key", v3Key) }).byLanguage(TitleType.Movie, "hi", 2)
        assertEquals(1, list.size)
        val u = requests.single().requestUrl!!
        assertEquals("/3/discover/movie", u.encodedPath)
        assertEquals("hi", u.queryParameter("with_original_language"))
        assertEquals("2", u.queryParameter("page"))
    }

    @Test fun parsesTmdbTitleIds() {
        assertEquals(TitleType.Series to 1399, Tmdb.parseTitleId("tmdb:series:1399"))
        assertNull(Tmdb.parseTitleId("tt0133093"))
        assertNull(Tmdb.parseTitleId("tmdb:movie:x"))
    }

    @Test fun withoutKeyCallsFailClearly() = runBlocking {
        try { tmdb().findByImdb(TitleType.Movie, "tt1"); fail() } catch (e: TmdbException) { assertTrue(e.message!!.contains("Settings")) }
        assertTrue(requests.isEmpty())
    }
}
