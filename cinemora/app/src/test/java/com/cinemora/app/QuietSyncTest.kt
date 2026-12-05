package com.cinemora.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.addons.AddonDao
import com.cinemora.app.core.data.addons.AddonEntry
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.addons.StreamPrefetch
import com.cinemora.app.core.data.debrid.DebridRegistry
import com.cinemora.app.core.data.settings.SettingsRepository
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/** Comet-style "Sync debrid account library" runs by itself in the background, then the list refreshes quietly. */
@RunWith(AndroidJUnit4::class)
class QuietSyncTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<String>()
    private var synced = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Dao : AddonDao {
        val rows = MutableStateFlow<List<AddonEntry>>(emptyList())
        override fun all() = rows
        override suspend fun get(url: String) = rows.value.firstOrNull { it.manifestUrl == url }
        override suspend fun maxPosition() = rows.value.maxOfOrNull { it.position } ?: -1
        override suspend fun upsert(entry: AddonEntry) { rows.value = rows.value.filter { it.manifestUrl != entry.manifestUrl } + entry }
        override suspend fun upsertAll(entries: List<AddonEntry>) = entries.forEach { upsert(it) }
        override suspend fun delete(url: String) { rows.value = rows.value.filter { it.manifestUrl != url } }
    }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path!!
                requests += p
                fun json(b: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(b)
                return when {
                    p.endsWith("manifest.json") -> json("""{"id":"comet","name":"Comet","version":"1","types":["movie"],"resources":["stream"],"catalogs":[]}""")
                    p.startsWith("/sync") -> { synced = true; MockResponse().setResponseCode(200) }
                    p.startsWith("/stream/movie/tt1") -> {
                        val base = server.url("/").toString().trimEnd('/')
                        val extra = if (synced) """,{"name":"[TB⚡] 1080p","description":"Film.1080p.WEB-DL.mkv","url":"$base/v2.mkv"}""" else ""
                        json("""{"streams":[{"name":"[TB] Comet","description":"Sync debrid account library now","url":"$base/sync"},
                            {"name":"[TB⚡] 720p","description":"Film.720p.mkv","url":"$base/v1.mkv"}$extra]}""")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun stop() { scope.cancel(); server.shutdown() }

    @Test fun syncRunsOnceInTheBackgroundAndRefreshesTheList() = runBlocking {
        val addons = AddonRepository(Dao(), OkHttpClient())
        addons.install(server.url("/").toString())
        val prefetch = StreamPrefetch(addons, DebridRegistry(emptyList()), SettingsRepository(ApplicationProvider.getApplicationContext()), scope)
        val flow = prefetch.get(TitleType.Movie, "tt1")
        withTimeout(20_000) { flow.first { r -> r.groups.flatMap { it.streams }.any { it.description == "Film.1080p.WEB-DL.mkv" } } }
        assertTrue(synced)
        assertEquals(1, requests.count { it.startsWith("/sync") })
        // A second title soon after doesn't sync again (at most every half hour per add-on).
        val again = prefetch.get(TitleType.Movie, "tt1", refresh = true)
        withTimeout(10_000) { again.first { it.done } }
        Thread.sleep(500)
        assertEquals(1, requests.count { it.startsWith("/sync") })
    }
}
