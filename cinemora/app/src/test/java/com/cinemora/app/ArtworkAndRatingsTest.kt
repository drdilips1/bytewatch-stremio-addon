package com.cinemora.app

import com.cinemora.app.core.data.metadata.MdbList
import com.cinemora.app.core.data.metadata.RatingSource
import com.cinemora.app.core.design.components.ArtworkFallback
import com.cinemora.app.core.design.components.ArtworkPrefetch
import com.cinemora.app.core.model.Title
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** v1.0.2: gentle cover prefetch, retries and fallback; ratings kept between launches. */
class ArtworkAndRatingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private var hits = 0

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                hits++
                return MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""{"title":"Heat","ratings":[{"source":"imdb","value":8.3},{"source":"tomatoes","value":88}]}""")
            }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    @Test fun prefetchOnlyTheNextCoversSizedLikeTheCards() {
        val items = (0 until 40).map { Title("tt$it", TitleType.Movie, "T$it", poster = "https://image.tmdb.org/t/p/original/p$it.jpg") }
        val next = ArtworkPrefetch.nextPosters(items, lastVisible = 9)
        assertEquals(ArtworkPrefetch.AHEAD, next.size)
        assertEquals("https://image.tmdb.org/t/p/w500/p10.jpg", next.first()) // same sized address as the cards
        assertEquals(6, ArtworkPrefetch.nextPosters(items, -1, ahead = 6).size)
        assertEquals(0, ArtworkPrefetch.nextPosters(items, 39).size)
    }

    @Test fun retriesBackOffAndCinemetaCoversCanFallBack() {
        assertEquals(listOf(1500L, 3000L, 6000L, 12000L, 15000L, 15000L), (0..5).map { ArtworkFallback.backoffMs(it) })
        assertEquals("tt0111161" to "poster", ArtworkFallback.parse("https://images.metahub.space/poster/medium/tt0111161/img"))
        assertEquals("tt1" to "background", ArtworkFallback.parse("https://images.metahub.space/background/medium/tt1/img"))
        assertNull(ArtworkFallback.parse("https://image.tmdb.org/t/p/w500/x.jpg"))
    }

    @Test fun ratingsAreKeptForSevenDaysWithoutTheKey() = runBlocking {
        val dir = tmp.newFolder("ratings")
        val secrets = MemorySecretStore().apply { put("mdblist_key", "secretkey123") }
        var now = 1_000_000_000_000L
        val base = server.url("/").toString().trimEnd('/')
        val first = MdbList(OkHttpClient(), secrets, base, dir) { now }.ratings(TitleType.Movie, "tt0113277")
        assertEquals(RatingSource.Imdb, first.first().source)
        assertEquals(1, hits)
        // A fresh launch (new instance) reads the stored copy: no request.
        val again = MdbList(OkHttpClient(), secrets, base, dir) { now + 3_600_000 }.ratings(TitleType.Movie, "tt0113277")
        assertEquals(first, again)
        assertEquals(1, hits)
        assertFalse(dir.listFiles()!!.single().readText().contains("secretkey123"))
        // After a week it asks again.
        now += 8 * 24 * 3_600_000L
        MdbList(OkHttpClient(), secrets, base, dir) { now }.ratings(TitleType.Movie, "tt0113277")
        assertEquals(2, hits)
    }
}
