package com.cinemora.app

import com.cinemora.app.core.data.debrid.AllDebrid
import com.cinemora.app.core.data.debrid.DebridAccount
import com.cinemora.app.core.data.debrid.Premiumize
import com.cinemora.app.core.data.sources.Epg
import com.cinemora.app.core.data.sources.Jellyfin
import com.cinemora.app.core.data.sources.M3u
import com.cinemora.app.core.data.sources.MediaServerKind
import com.cinemora.app.core.data.sources.NodeStyle
import com.cinemora.app.core.data.sources.PlaybackEvent
import com.cinemora.app.core.data.sources.Plex
import com.cinemora.app.core.data.sources.SourceException
import com.cinemora.app.core.data.sources.WebDav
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
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.zip.GZIPOutputStream

/** Phase 4 (Emby, Quick Connect, progress, Plex, WebDAV, TV guide) and Phase 5 (AllDebrid, Premiumize). */
class MoreSourcesTest {
    private val server = MockWebServer()
    private var routes: (RecordedRequest, String) -> MockResponse = { _, _ -> MockResponse().setResponseCode(404) }
    private val seen = Collections.synchronizedList(mutableListOf<Pair<RecordedRequest, String>>())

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

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
    private val base get() = server.url("/").toString().trimEnd('/')
    private fun path(r: RecordedRequest) = r.requestUrl!!.encodedPath

    @Test fun embyUsesItsApiRootAndHeader() = runBlocking {
        routes = { r, _ ->
            when (path(r)) {
                "/emby/Users/AuthenticateByName" ->
                    if (r.getHeader("X-Emby-Authorization")?.startsWith("MediaBrowser Client=\"Cinemora\"") == true) json("""{"AccessToken":"t9","User":{"Id":"u9","Name":"Dad"}}""")
                    else MockResponse().setResponseCode(400)
                "/emby/Users/u9/Views" -> json("""{"Items":[{"Id":"l1","Name":"Films","CollectionType":"movies"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val emby = Jellyfin(OkHttpClient(), MemorySecretStore(), kind = MediaServerKind.Emby)
        emby.signIn(base, "dad", "pw")
        assertEquals("Dad · ${base.substringAfter("://")}", emby.status.value)
        assertEquals("Films", emby.root().single().name)
        assertEquals("$base/emby/Videos/m1/stream?static=true", emby.streamUrl("m1"))
        assertEquals("t9", emby.headersFor("$base/emby/Videos/m1/stream?static=true")["X-Emby-Token"])
    }

    @Test fun jellyfinQuickConnectAndProgress() = runBlocking {
        var approved = false
        routes = { r, _ ->
            when (path(r)) {
                "/QuickConnect/Initiate" -> json("""{"Code":"123456","Secret":"s3cr3t"}""")
                "/QuickConnect/Connect" -> json("""{"Authenticated":$approved}""")
                "/Users/AuthenticateWithQuickConnect" -> json("""{"AccessToken":"qt","User":{"Id":"u1","Name":"Me"}}""")
                "/Sessions/Playing", "/Sessions/Playing/Progress", "/Sessions/Playing/Stopped" -> MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(404)
            }
        }
        val jf = Jellyfin(OkHttpClient(), MemorySecretStore())
        val q = jf.quickConnectStart(base)
        assertEquals("123456", q.code)
        assertFalse(jf.quickConnectPoll(q))
        approved = true
        assertTrue(jf.quickConnectPoll(q))
        assertEquals(base, jf.server.value)
        assertTrue(jf.owns("jellyfin:abc"))
        assertFalse(jf.owns("plex:abc"))
        jf.report("jellyfin:abc", PlaybackEvent.Progress, 61_000, 7_200_000)
        val (req, body) = seen.last { path(it.first) == "/Sessions/Playing/Progress" }
        assertTrue(body.contains("\"ItemId\":\"abc\"") && body.contains("\"PositionTicks\":610000000"))
        assertEquals("qt", req.getHeader("X-Emby-Token"))
    }

    @Test fun plexPinServersAndPlayback() = runBlocking {
        var approved = false
        routes = { r, _ ->
            val p = path(r)
            when {
                p == "/api/v2/pins" -> json("""{"id":42,"code":"ABCD"}""")
                p == "/api/v2/pins/42" -> json(if (approved) """{"id":42,"authToken":"acct"}""" else """{"id":42,"authToken":null}""")
                p == "/api/v2/user" -> json("""{"username":"moviefan"}""")
                p == "/api/v2/resources" -> json("""[{"name":"Home","provides":"server","clientIdentifier":"srv1","accessToken":"srvtok",
                    "connections":[{"uri":"$base","local":true}]},{"name":"Player","provides":"player","clientIdentifier":"p"}]""")
                p == "/identity" -> json("{}")
                p == "/library/sections" -> json("""{"MediaContainer":{"Directory":[{"key":"1","title":"Films","type":"movie"},{"key":"9","title":"Music","type":"artist"}]}}""")
                p == "/library/sections/1/all" -> json("""{"MediaContainer":{"Metadata":[{"ratingKey":"77","title":"Heat","type":"movie","year":1995,"thumb":"/library/metadata/77/thumb/1"}]}}""")
                p == "/library/metadata/77" -> json("""{"MediaContainer":{"Metadata":[{"ratingKey":"77","Media":[{"Part":[{"key":"/library/parts/5/file.mkv"}]}]}]}}""")
                else -> MockResponse().setResponseCode(404)
            }.let { if (r.getHeader("X-Plex-Client-Identifier") == null) MockResponse().setResponseCode(400) else it }
        }
        val plex = Plex(OkHttpClient(), MemorySecretStore(), account = base)
        val pin = plex.startSignIn()
        assertTrue(pin.authUrl.startsWith("https://app.plex.tv/auth#?clientID="))
        assertFalse(plex.checkSignIn(pin))
        approved = true
        assertTrue(plex.checkSignIn(pin))
        assertEquals("moviefan", plex.status.value)
        val sections = plex.root()
        assertEquals(listOf("Films"), sections.map { it.name }) // music left out; one server, so straight to its libraries
        val films = plex.children(sections.single())
        assertEquals(NodeStyle.Poster, films.single().style)
        assertFalse(films.single().poster!!.contains("srvtok"))
        val playable = plex.playable(films.single())
        assertEquals("$base/library/parts/5/file.mkv", playable.uri)
        assertFalse(playable.uri.contains("srvtok"))
        assertEquals("srvtok", plex.headersFor(playable.uri)["X-Plex-Token"])
        assertTrue(plex.headersFor("https://elsewhere.example/x").isEmpty())
    }

    @Test fun webDavListsFoldersAndVideosWithLogin() = runBlocking {
        routes = { r, _ ->
            if (r.method != "PROPFIND" || r.getHeader("Depth") != "1") MockResponse().setResponseCode(400)
            else if (r.getHeader("Authorization") != okhttp3.Credentials.basic("me", "pw")) MockResponse().setResponseCode(401)
            else MockResponse().setResponseCode(207).setBody(
                """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">
                <d:response><d:href>/dav/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                <d:response><d:href>/dav/Classic%20Films/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                <d:response><d:href>/dav/Heat.mkv</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>2147483648</d:getcontentlength></d:prop></d:propstat></d:response>
                <d:response><d:href>/dav/notes.txt</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>12</d:getcontentlength></d:prop></d:propstat></d:response>
                </d:multistatus>"""
            )
        }
        val dav = WebDav(OkHttpClient(), MemorySecretStore())
        try { dav.connect("$base/dav/", "me", "wrong"); fail() } catch (e: SourceException) { assertEquals("Wrong user name or password", e.message) }
        dav.connect("$base/dav", "me", "pw")
        val items = dav.root()
        assertEquals(listOf("Classic Films", "Heat.mkv"), items.map { it.name })
        assertTrue(items[0].folder)
        assertEquals("2.0 GB", items[1].detail)
        val p = dav.playable(items[1])
        assertEquals("$base/dav/Heat.mkv", p.uri)
        assertEquals(okhttp3.Credentials.basic("me", "pw"), dav.headersFor(p.uri)["Authorization"])
        assertTrue(dav.headersFor("https://other.example/Heat.mkv").isEmpty())
    }

    @Test fun tvGuideNowAndNext() {
        val pl = M3u.parsePlaylist(
            """#EXTM3U url-tvg="https://guide.example/epg.xml.gz"
            #EXTINF:-1 tvg-id="news.in" tvg-logo="https://x/l.png" group-title="News",News 24
            https://s.example/news.m3u8""".trimIndent()
        )
        assertEquals("https://guide.example/epg.xml.gz", pl.guideUrl)
        assertEquals("news.in", pl.entries.single().tvgId)
        val xml = """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE tv SYSTEM "xmltv.dtd"><tv>
            <programme start="20261205100000 +0000" stop="20261205110000 +0000" channel="news.in"><title lang="en">Morning Brief</title></programme>
            <programme start="20261205110000 +0000" stop="20261205120000 +0000" channel="news.in"><title>Midday</title></programme>
            <programme start="20261205110000 +0000" stop="20261205120000 +0000" channel="other"><title>Ignored</title></programme>
            </tv>"""
        val now = Epg.time("20261205103000 +0000")
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(xml.toByteArray()) } }.toByteArray()
        for (bytes in listOf(xml.toByteArray(), gz)) {
            val g = Epg.parse(bytes.inputStream(), setOf("news.in"), now)
            assertEquals(setOf("news.in"), g.keys)
            val nn = Epg.nowNext(g["news.in"], now)
            assertEquals("Morning Brief", nn.now!!.title)
            assertEquals("Midday", nn.next!!.title)
        }
    }

    @Test fun allDebridPinAndResolve() = runBlocking {
        var activated = false
        routes = { r, body ->
            val p = path(r)
            val authed = r.getHeader("Authorization") == "Bearer adkey0123456789"
            when {
                r.requestUrl!!.queryParameter("agent") == null && "agent=" !in body -> MockResponse().setResponseCode(400)
                p == "/v4/pin/get" -> json("""{"status":"success","data":{"pin":"PIN1","check":"chk","user_url":"https://alldebrid.com/pin/?pin=PIN1","expires_in":600}}""")
                p == "/v4/pin/check" -> json(if (activated) """{"status":"success","data":{"activated":true,"apikey":"adkey0123456789"}}""" else """{"status":"success","data":{"activated":false}}""")
                !authed -> json("""{"status":"error","error":{"code":"AUTH_BAD_APIKEY","message":"bad"}}""")
                p == "/v4/user" -> json("""{"status":"success","data":{"user":{"username":"ad_user","isPremium":true,"premiumUntil":1893456000}}}""")
                p == "/v4/magnet/upload" -> json("""{"status":"success","data":{"magnets":[{"id":5,"ready":true}]}}""")
                p == "/v4.1/magnet/status" -> json("""{"status":"success","data":{"magnets":{"id":5,"status":"Ready","statusCode":4}}}""")
                p == "/v4/magnet/files" -> json("""{"status":"success","data":{"magnets":[{"id":"5","files":[{"n":"Show","e":[{"n":"Show.S01E01.mkv","s":100,"l":"https://alldebrid.com/f/e1"},{"n":"Show.S01E02.mkv","s":120,"l":"https://alldebrid.com/f/e2"}]}]}]}}""")
                p == "/v4/link/unlock" -> json("""{"status":"success","data":{"link":"https://cdn.example/${r.requestUrl!!.queryParameter("link")!!.substringAfterLast('/')}.mkv"}}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val ad = AllDebrid(OkHttpClient(), MemorySecretStore(), host = base, pollMs = 1)
        val pin = ad.startPin()
        assertEquals("PIN1", pin.pin)
        assertFalse(ad.checkPin(pin))
        activated = true
        assertTrue(ad.checkPin(pin))
        assertEquals("ad_user", ((ad.account.value as DebridAccount.Connected).user!!).username)
        val url = ad.resolveTorrent("a".repeat(40), null, null, 1 to 2) {}
        assertEquals("https://cdn.example/e2.mkv", url)
        assertNull(ad.cachedHashes(listOf("a".repeat(40))))
    }

    @Test fun premiumizeCacheAndDirectLinkKeepKeyOutOfAddresses() = runBlocking {
        routes = { r, body ->
            val p = path(r)
            val key = r.requestUrl!!.queryParameter("apikey") ?: Regex("apikey=([^&]+)").find(body)?.groupValues?.get(1)
            when {
                key != "pmkey0123456789" -> json("""{"status":"error","message":"Not logged in. auth failed"}""")
                p == "/api/account/info" -> json("""{"status":"success","customer_id":"123","premium_until":1893456000}""")
                p == "/api/cache/check" -> json("""{"status":"success","response":[true,false]}""")
                p == "/api/transfer/directdl" -> json("""{"status":"success","content":[{"path":"Film/sample.mkv","size":10,"link":"https://pm.example/s"},{"path":"Film/Film.1080p.mkv","size":9000,"link":"https://pm.example/f"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val pm = Premiumize(OkHttpClient(), MemorySecretStore(), host = base, pollMs = 1)
        try { pm.connect("wrongkey123"); fail() } catch (e: Exception) { assertTrue(e.message!!.contains("rejected")) }
        pm.connect("pmkey0123456789")
        assertEquals(setOf("a".repeat(40)), pm.cachedHashes(listOf("A".repeat(40), "b".repeat(40))))
        assertEquals("https://pm.example/f", pm.resolveTorrent("a".repeat(40), null, null, null) {})
        // Only the account check (a GET) carries the key in its address; everything else sends it in the body.
        assertTrue(seen.filter { it.first.method == "POST" }.none { it.first.requestUrl!!.queryParameter("apikey") != null })
    }
}
