package com.cinemora.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.library.CinemoraDatabase
import com.cinemora.app.core.data.library.LibraryRepository
import com.cinemora.app.core.data.playback.PlaybackRepository
import com.cinemora.app.core.data.sources.PlaylistRepository
import com.cinemora.app.core.data.sync.Backup
import com.cinemora.app.core.data.sync.Trakt
import com.cinemora.app.core.data.sync.TraktException
import com.cinemora.app.core.data.sync.TraktItem
import com.cinemora.app.core.data.sync.TraktSync
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.security.MemorySecretStore
import kotlinx.coroutines.flow.first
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
import org.junit.runner.RunWith
import java.util.Collections

/** Phase 8: Trakt sync and backup & restore. */
@RunWith(AndroidJUnit4::class)
class Phase8Test {
    private val server = MockWebServer()
    private var routes: (RecordedRequest, String) -> MockResponse = { _, _ -> MockResponse().setResponseCode(404) }
    private val seen = Collections.synchronizedList(mutableListOf<Pair<RecordedRequest, String>>())
    private val id = "c".repeat(64)
    private val secret = "s".repeat(64)

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                seen += request to body
                return routes(request, body)
            }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun json(b: String, code: Int = 200) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(b)
    private val base get() = server.url("/").toString().trimEnd('/')
    private fun path(r: RecordedRequest) = r.requestUrl!!.encodedPath

    private fun signedIn(now: () -> Long = { 1_700_000_000_000L }): Pair<Trakt, MemorySecretStore> {
        val secrets = MemorySecretStore()
        val t = Trakt(OkHttpClient(), secrets, base, now)
        t.saveApp(id, secret)
        secrets.put("trakt_access", "acc1"); secrets.put("trakt_refresh", "ref1")
        secrets.put("trakt_expires", (now() + 30L * 86_400_000).toString()); secrets.put("trakt_user", "me")
        return Trakt(OkHttpClient(), secrets, base, now) to secrets
    }

    @Test fun keysMapToTraktItems() {
        assertEquals(TraktItem("tt0133093"), TraktItem.fromKey("tt0133093"))
        assertEquals(TraktItem("tt0944947", 1, 2), TraktItem.fromKey("tt0944947:1:2"))
        assertNull(TraktItem.fromKey("jellyfin:abc"))
        assertNull(TraktItem.fromKey("content://x"))
    }

    @Test fun deviceCodeSignInWaitsThenKeepsTokens() = runBlocking {
        var approved = false
        routes = { r, _ ->
            when (path(r)) {
                "/oauth/device/code" -> json("""{"device_code":"dev1","user_code":"ABCD1234","verification_url":"https://trakt.tv/activate","expires_in":600,"interval":5}""")
                "/oauth/device/token" -> if (approved) json("""{"access_token":"acc","refresh_token":"ref","expires_in":7776000,"created_at":1700000000}""") else json("{}", 400)
                "/users/settings" -> if (r.getHeader("Authorization") == "Bearer acc") json("""{"user":{"username":"moviefan"}}""") else json("{}", 401)
                else -> json("{}", 404)
            }
        }
        val secrets = MemorySecretStore()
        val t = Trakt(OkHttpClient(), secrets, base) { 1_700_000_000_000L }
        try { t.startSignIn(); fail() } catch (e: TraktException) { }
        try { t.saveApp("short", secret); fail() } catch (e: TraktException) { }
        t.saveApp(id, secret)
        val code = t.startSignIn()
        assertEquals("ABCD1234", code.userCode)
        assertFalse(t.checkSignIn(code))
        approved = true
        assertTrue(t.checkSignIn(code))
        assertEquals("moviefan", t.user.value)
        assertEquals("acc", secrets.get("trakt_access"))
        val tokenReq = seen.last { path(it.first) == "/oauth/device/token" }
        assertTrue(tokenReq.second.contains("\"client_secret\":\"$secret\""))
        assertEquals(id, tokenReq.first.getHeader("trakt-api-key"))
        assertFalse(tokenReq.first.requestUrl.toString().contains(secret))
        t.signOut()
        assertNull(t.user.value)
        assertNull(secrets.get("trakt_access"))
    }

    @Test fun scrobbleHistoryAndWatchlistBodies() = runBlocking {
        routes = { _, _ -> json("{}", 201) }
        val (t, _) = signedIn()
        t.scrobble("tt0944947:1:2", Trakt.Scrobble.Stop, 93.456)
        val s = seen.last()
        assertEquals("/scrobble/stop", path(s.first))
        assertEquals("Bearer acc1", s.first.getHeader("Authorization"))
        assertEquals("2", s.first.getHeader("trakt-api-version"))
        assertEquals("""{"show":{"ids":{"imdb":"tt0944947"}},"episode":{"season":1,"number":2},"progress":93.46}""", s.second)
        t.setWatched(listOf("tt0133093", "tt0944947:1:1", "tt0944947:1:2", "local:file"), true)
        assertEquals("""{"movies":[{"ids":{"imdb":"tt0133093"}}],"shows":[{"ids":{"imdb":"tt0944947"},"seasons":[{"number":1,"episodes":[{"number":1},{"number":2}]}]}]}""", seen.last().second)
        t.setWatchlisted("tt0133093", TitleType.Movie, false)
        assertEquals("/sync/watchlist/remove", path(seen.last().first))
    }

    @Test fun expiredTokenIsRefreshedOnce() = runBlocking {
        routes = { r, _ ->
            when (path(r)) {
                "/oauth/token" -> json("""{"access_token":"acc2","refresh_token":"ref2","expires_in":7776000,"created_at":1700000000}""")
                "/sync/watchlist/movies", "/sync/watchlist/shows" -> if (r.getHeader("Authorization") == "Bearer acc2") json("[]") else json("{}", 401)
                else -> json("{}", 404)
            }
        }
        val (t, secrets) = signedIn()
        assertTrue(t.watchlist().isEmpty())
        assertEquals("acc2", secrets.get("trakt_access"))
        assertTrue(seen.single { path(it.first) == "/oauth/token" }.second.contains("\"grant_type\":\"refresh_token\""))
    }

    @Test fun importBringsWatchedAndWatchlistIn() = runBlocking {
        routes = { r, _ ->
            when (path(r)) {
                "/sync/watched/movies" -> json("""[{"plays":1,"movie":{"title":"Heat","year":1995,"ids":{"imdb":"tt0113277"}}},{"plays":1,"movie":{"title":"No id","ids":{}}}]""")
                "/sync/watched/shows" -> json("""[{"show":{"title":"Dark","ids":{"imdb":"tt5753856"}},"seasons":[{"number":1,"episodes":[{"number":1},{"number":2}]}]}]""")
                "/sync/watchlist/movies" -> json("""[{"type":"movie","movie":{"title":"Ronin","year":1998,"ids":{"imdb":"tt0122690"}}}]""")
                "/sync/watchlist/shows" -> json("[]")
                else -> json("{}", 404)
            }
        }
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CinemoraDatabase::class.java).allowMainThreadQueries().build()
        val library = LibraryRepository(db.library()); val playback = PlaybackRepository(db.playback())
        val (t, _) = signedIn()
        val r = TraktSync(t, library, playback).importAll()
        assertEquals(3, r.watched); assertEquals(1, r.watchlist)
        assertTrue(playback.get("tt5753856:1:2")!!.finished)
        assertEquals("Dark · S1 E2", playback.get("tt5753856:1:2")!!.title)
        assertEquals("Ronin", library.watchlist.first().single().name)
        // A second import adds nothing new.
        assertEquals(TraktSync.ImportResult(0, 0), TraktSync(t, library, playback).importAll())
        db.close()
    }

    @Test fun backupRoundTripLeavesSecretsOut() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, CinemoraDatabase::class.java).allowMainThreadQueries().build()
        val library = LibraryRepository(db.library()); val playback = PlaybackRepository(db.playback())
        val addons = AddonRepository(db.addons(), OkHttpClient())
        val playlists = PlaylistRepository(OkHttpClient(), MemorySecretStore())
        library.toggleWatchlist(Title("tt0113277", TitleType.Movie, "Heat"))
        playback.save("tt0113277", "https://debrid.example/dl/TOKEN123/heat.mkv", "Heat", "Comet", 600_000, 6_000_000, false)
        playback.save("content://local/file.mkv", "content://local/file.mkv", "Home video", "Local file", 10_000, 60_000, false)
        val backup = Backup(library, playback, null, addons, playlists)
        val text = backup.export(includeAddresses = false)
        assertFalse(text.contains("TOKEN123"))     // stream addresses never leave
        assertFalse(text.contains("content://"))   // local files don't travel
        assertFalse(text.contains("\"addons\""))   // add-on addresses only when asked
        assertTrue(backup.export(includeAddresses = true).contains("\"addons\""))

        val db2 = Room.inMemoryDatabaseBuilder(ctx, CinemoraDatabase::class.java).allowMainThreadQueries().build()
        val lib2 = LibraryRepository(db2.library()); val pb2 = PlaybackRepository(db2.playback())
        val result = Backup(lib2, pb2, null, null, null).restore(text)
        assertEquals(1, result.library); assertEquals(1, result.history)
        assertEquals("Heat", lib2.watchlist.first().single().name)
        assertEquals(600_000L, pb2.get("tt0113277")!!.positionMs)
        assertEquals("", pb2.get("tt0113277")!!.uri)
        try { Backup(lib2, pb2, null, null, null).restore("{\"app\":\"Other\"}"); fail() } catch (e: java.io.IOException) { }
        db.close(); db2.close()
    }
}
