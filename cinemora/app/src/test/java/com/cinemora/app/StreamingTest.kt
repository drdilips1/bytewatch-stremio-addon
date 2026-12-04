package com.cinemora.app

import com.cinemora.app.core.data.addons.AddonDao
import com.cinemora.app.core.data.addons.AddonEntry
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.debrid.DebridAccount
import com.cinemora.app.core.data.debrid.RdFile
import com.cinemora.app.core.data.debrid.RealDebrid
import com.cinemora.app.core.data.debrid.ResolveProgress
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.security.MemorySecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** Add-on protocol and Real-Debrid flows against a local mock server (no network, no Android). */
class StreamingTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val http = OkHttpClient()
    private var routes: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse { requests += request; return routes(request) }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    // ---------- add-ons ----------

    private class MemoryAddonDao : AddonDao {
        val rows = MutableStateFlow<List<AddonEntry>>(emptyList())
        override fun all() = rows
        override suspend fun get(url: String) = rows.value.firstOrNull { it.manifestUrl == url }
        override suspend fun maxPosition() = rows.value.maxOfOrNull { it.position } ?: -1
        override suspend fun upsert(entry: AddonEntry) { rows.value = rows.value.filter { it.manifestUrl != entry.manifestUrl } + entry }
        override suspend fun upsertAll(entries: List<AddonEntry>) = entries.forEach { upsert(it) }
        override suspend fun delete(url: String) { rows.value = rows.value.filter { it.manifestUrl != url } }
    }

    private val manifest = """{"id":"org.test","name":"Test Streams","version":"1.2.0","types":["movie","series"],
        "resources":["catalog",{"name":"stream","types":["movie","series"],"idPrefixes":["tt"]}],"catalogs":[]}"""

    @Test fun normalisesAddonUrls() {
        val repo = AddonRepository(MemoryAddonDao(), http)
        assertEquals("https://a.example/manifest.json", repo.normalise("stremio://a.example/manifest.json"))
        assertEquals("https://a.example/cfg/manifest.json", repo.normalise("https://a.example/cfg/"))
        assertEquals("https://a.example/manifest.json", repo.normalise("a.example"))
    }

    @Test fun installsAddonAndCollectsStreams() = runBlocking {
        routes = { r ->
            when {
                r.path == "/cfg/manifest.json" -> json(manifest)
                r.path == "/cfg/stream/series/tt1:2:3.json" -> json(
                    """{"streams":[
                      {"name":"Test\n1080p","title":"Show.S02E03.1080p.mkv\n2.1 GB","url":"https://cdn.example/v.mkv",
                       "behaviorHints":{"proxyHeaders":{"request":{"Referer":"https://x.example"}}},
                       "subtitles":[{"url":"https://s.example/en.srt","lang":"eng"}]},
                      {"name":"Test\n4K","title":"Show.S02E03.2160p","infoHash":"ABCDEF0123456789ABCDEF0123456789ABCDEF01","fileIdx":4},
                      {"name":"junk"}
                    ]}"""
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
        val dao = MemoryAddonDao()
        val repo = AddonRepository(dao, http)
        val m = repo.install(server.url("/cfg/").toString())
        assertEquals("Test Streams", m.name)
        assertTrue(m.serves("stream", "series", "tt1:2:3"))
        assertTrue(!m.serves("stream", "series", "kitsu:1"))

        val groups = repo.streams(TitleType.Series, "tt1:2:3").last()
        val streams = groups.single().streams
        assertEquals(2, streams.size) // the stream with nothing playable is dropped
        assertEquals("https://cdn.example/v.mkv", streams[0].url)
        assertEquals(mapOf("Referer" to "https://x.example"), streams[0].headers)
        assertEquals("eng", streams[0].subtitles.single().lang)
        assertEquals("abcdef0123456789abcdef0123456789abcdef01", streams[1].infoHash)
        assertEquals(4, streams[1].fileIdx)
    }

    @Test fun failingAddonReportsErrorWithoutBreakingOthers() = runBlocking {
        routes = { r -> if (r.path!!.endsWith("manifest.json")) json(manifest) else MockResponse().setResponseCode(500) }
        val repo = AddonRepository(MemoryAddonDao(), http)
        repo.install(server.url("/a/manifest.json").toString())
        val g = repo.streams(TitleType.Movie, "tt9").last().single()
        assertTrue(!g.loading)
        assertTrue(g.error!!.contains("500"))
    }

    @Test fun rejectsNonManifest() = runBlocking {
        routes = { json("""{"hello":"world"}""") }
        val repo = AddonRepository(MemoryAddonDao(), http)
        val e = runCatching { repo.install(server.url("/x").toString()) }.exceptionOrNull()
        assertTrue(e!!.message!!.contains("isn't a Stremio add-on"))
    }

    // ---------- Real-Debrid ----------

    private fun rd(secrets: MemorySecretStore = MemorySecretStore()) =
        RealDebrid(http, secrets, server.url("").toString().trimEnd('/'), pollMs = 10)

    @Test fun deviceLoginStoresTokensAndLoadsUser() = runBlocking {
        var credentialCalls = 0
        routes = { r ->
            val p = r.path!!
            when {
                p.startsWith("/oauth/v2/device/code") -> json("""{"device_code":"DEV","user_code":"ABCD1234","interval":1,"expires_in":600,"verification_url":"https://real-debrid.com/device"}""")
                p.startsWith("/oauth/v2/device/credentials") -> if (++credentialCalls < 2) MockResponse().setResponseCode(403).setBody("""{"error":"authorization_pending"}""")
                    else json("""{"client_id":"CID","client_secret":"CSECRET"}""")
                p == "/oauth/v2/token" -> json("""{"access_token":"ACCESS","refresh_token":"REFRESH","expires_in":3600,"token_type":"Bearer"}""")
                p == "/rest/1.0/user" -> json("""{"username":"viewer","type":"premium","expiration":"2027-01-31T00:00:00.000Z","points":120}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val secrets = MemorySecretStore()
        val api = rd(secrets)
        val code = api.startDeviceLogin()
        assertEquals("ABCD1234", code.userCode)
        assertTrue(requests.last().path!!.contains("client_id=${RealDebrid.OPEN_SOURCE_CLIENT_ID}"))
        api.completeDeviceLogin(code)

        assertEquals("ACCESS", secrets.get("rd_access"))
        assertEquals("REFRESH", secrets.get("rd_refresh"))
        val token = requests.first { it.path == "/oauth/v2/token" }.body.readUtf8()
        assertTrue(token.contains("code=DEV") && token.contains("client_secret=CSECRET"))
        assertEquals("Bearer ACCESS", requests.last { it.path == "/rest/1.0/user" }.getHeader("Authorization"))
        val acc = api.account.value as DebridAccount.Connected
        assertEquals("viewer", acc.user!!.username)
        assertEquals("2027-01-31", acc.user!!.expiration)
        api.signOut()
        assertNull(secrets.get("rd_access"))
    }

    @Test fun badApiTokenIsNotSaved() = runBlocking {
        routes = { MockResponse().setResponseCode(401).setBody("""{"error":"bad_token","error_code":8}""") }
        val secrets = MemorySecretStore()
        val e = runCatching { rd(secrets).useApiToken("x".repeat(52)) }.exceptionOrNull()
        assertTrue(e != null)
        assertNull(secrets.get("rd_access"))
    }

    @Test fun resolvesTorrentPickingTheEpisodeFile() = runBlocking {
        var infoCalls = 0
        routes = { r ->
            val p = r.path!!
            val files = """[{"id":1,"path":"/Show/Sample.mkv","bytes":10,"selected":%s},{"id":2,"path":"/Show/Show.S02E03.mkv","bytes":900,"selected":%s},{"id":3,"path":"/Show/Show.S02E04.mkv","bytes":950,"selected":0}]"""
            when {
                p == "/rest/1.0/torrents/addMagnet" -> json("""{"id":"T1","uri":"x"}""")
                p == "/rest/1.0/torrents/info/T1" -> when (++infoCalls) {
                    1 -> json("""{"id":"T1","filename":"Show","status":"waiting_files_selection","progress":0,"files":${files.format(0, 0)},"links":[]}""")
                    2 -> json("""{"id":"T1","filename":"Show","status":"downloading","progress":40,"files":${files.format(0, 1)},"links":[]}""")
                    else -> json("""{"id":"T1","filename":"Show","status":"downloaded","progress":100,"files":${files.format(0, 1)},"links":["https://real-debrid.com/d/LINK2"]}""")
                }
                p == "/rest/1.0/torrents/selectFiles/T1" -> MockResponse().setResponseCode(204)
                p == "/rest/1.0/unrestrict/link" -> json("""{"download":"https://dl.real-debrid.com/abc/Show.S02E03.mkv"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val secrets = MemorySecretStore().apply { put("rd_access", "TOKEN") }
        val progress = mutableListOf<ResolveProgress>()
        val url = rd(secrets).resolveTorrent("abcdef0123456789abcdef0123456789abcdef01", null, null, 2 to 3) { progress += it }

        assertEquals("https://dl.real-debrid.com/abc/Show.S02E03.mkv", url)
        assertTrue(requests.first { it.path!!.endsWith("addMagnet") }.body.readUtf8().contains("urn%3Abtih%3Aabcdef01"))
        assertEquals("files=2", requests.first { it.path!!.contains("selectFiles") }.body.readUtf8())
        assertTrue(requests.first { it.path!!.contains("unrestrict") }.body.readUtf8().contains("LINK2"))
        assertTrue(progress.any { it is ResolveProgress.Downloading && it.percent == 40 })
        assertTrue(requests.all { it.getHeader("Authorization") == "Bearer TOKEN" })
    }

    @Test fun picksFiles() {
        val files = listOf(
            RdFile(1, "/a/readme.txt", 1, false), RdFile(2, "/a/Movie.2160p.mkv", 5000, false),
            RdFile(3, "/a/sample.mkv", 20, false), RdFile(4, "/a/Show 1x05.mp4", 700, false),
        )
        assertEquals(2, RealDebrid.pickFile(files, null, null, null)!!.id)
        assertEquals(3, RealDebrid.pickFile(files, 2, null, null)!!.id) // add-on index is 0-based
        assertEquals(2, RealDebrid.pickFile(files, 0, null, null)!!.id) // index points at a non-video: fall back
        assertEquals(4, RealDebrid.pickFile(files, null, null, 1 to 5)!!.id)
        assertEquals(3, RealDebrid.pickFile(files, null, "sample.mkv", null)!!.id)
    }


    // ---------- v0.5: TorBox, catalogs, actions, cleanup ----------

    private fun tb(secrets: MemorySecretStore = MemorySecretStore()) =
        com.cinemora.app.core.data.debrid.TorBox(http, secrets, server.url("").toString().trimEnd('/'), pollMs = 10)

    private fun env(data: String) = json("""{"success":true,"error":null,"detail":"ok","data":$data}""")

    @Test fun torBoxConnectsWithVerifiedKey() = runBlocking {
        routes = { r -> if (r.path == "/v1/api/user/me") env("""{"email":"viewer@example.com","plan":2,"premium_expires_at":"2027-02-01T00:00:00Z"}""") else MockResponse().setResponseCode(404) }
        val secrets = MemorySecretStore()
        val t = tb(secrets)
        t.connect("  abcdef0123456789abcdef  ")
        assertEquals("abcdef0123456789abcdef", secrets.get("tb_key"))
        assertEquals("Bearer abcdef0123456789abcdef", requests.last().getHeader("Authorization"))
        val u = (t.account.value as DebridAccount.Connected).user!!
        assertEquals("Pro", u.plan); assertEquals("2027-02-01", u.expiration)
    }

    @Test fun torBoxRejectedKeyIsNotSaved() = runBlocking {
        routes = { MockResponse().setResponseCode(401).setBody("""{"success":false,"error":"BAD_TOKEN","detail":"Invalid token","data":null}""") }
        val secrets = MemorySecretStore()
        assertTrue(runCatching { tb(secrets).connect("x".repeat(36)) }.isFailure)
        assertNull(secrets.get("tb_key"))
    }

    @Test fun torBoxReportsCachedHashes() = runBlocking {
        routes = { env("""[{"name":"A","size":1,"hash":"AAAA"},{"name":"B","size":2,"hash":"bbbb"}]""") }
        val t = tb(MemorySecretStore().apply { put("tb_key", "KEY") })
        assertEquals(setOf("aaaa", "bbbb"), t.cachedHashes(listOf("AAAA", "bbbb", "cccc")))
        assertTrue(requests.last().path!!.startsWith("/v1/api/torrents/checkcached?hash=aaaa,bbbb,cccc&format=list"))
    }

    @Test fun torBoxResolvesTorrent() = runBlocking {
        var polls = 0
        routes = { r ->
            val p = r.path!!
            when {
                p == "/v1/api/torrents/createtorrent" -> env("""{"torrent_id":77,"hash":"h","auth_id":"a"}""")
                p.startsWith("/v1/api/torrents/mylist?id=77") -> if (++polls < 2)
                    env("""{"id":77,"download_state":"downloading","progress":0.5,"download_finished":false,"download_present":false,"files":[]}""")
                    else env("""{"id":77,"download_state":"cached","progress":1,"download_finished":true,"download_present":true,
                        "files":[{"id":0,"name":"Show/Show.S01E01.mkv","size":800},{"id":1,"name":"Show/Show.S01E02.mkv","size":900},{"id":2,"name":"Show/sample.mkv","size":5}]}""")
                p.startsWith("/v1/api/torrents/requestdl") -> env("\"https://store.torbox.app/dl/xyz\"")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val progress = mutableListOf<ResolveProgress>()
        val url = tb(MemorySecretStore().apply { put("tb_key", "KEY") }).resolveTorrent("a".repeat(40), null, null, 1 to 2) { progress += it }
        assertEquals("https://store.torbox.app/dl/xyz", url)
        val create = requests.first { it.path == "/v1/api/torrents/createtorrent" }
        assertTrue(create.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        assertTrue(create.body.readUtf8().contains("magnet:?xt=urn:btih:" + "a".repeat(40)))
        assertTrue(requests.last().path!!.contains("torrent_id=77&file_id=1"))
        assertTrue(progress.any { it is ResolveProgress.Downloading && it.percent == 50 })
    }

    @Test fun torBoxDeletesFailedTorrent() = runBlocking {
        routes = { r ->
            when {
                r.path == "/v1/api/torrents/createtorrent" -> env("""{"torrent_id":5}""")
                r.path!!.startsWith("/v1/api/torrents/mylist") -> env("""{"id":5,"download_state":"error","progress":0,"files":[]}""")
                r.path == "/v1/api/torrents/controltorrent" -> env("null")
                else -> MockResponse().setResponseCode(404)
            }
        }
        assertTrue(runCatching { tb(MemorySecretStore().apply { put("tb_key", "KEY") }).resolveTorrent("b".repeat(40), null, null, null) {} }.isFailure)
        val del = requests.first { it.path == "/v1/api/torrents/controltorrent" }.body.readUtf8()
        assertEquals("""{"torrent_id":5,"operation":"delete","all":false}""", del)
    }

    @Test fun realDebridDeletesFailedTorrentAndExplainsBlocks() = runBlocking {
        routes = { r ->
            when {
                r.path == "/rest/1.0/torrents/addMagnet" -> json("""{"id":"T9"}""")
                r.path == "/rest/1.0/torrents/info/T9" -> json("""{"id":"T9","status":"downloaded","progress":100,"files":[{"id":1,"path":"/a.mkv","bytes":9,"selected":1}],"links":["https://real-debrid.com/d/X"]}""")
                r.path == "/rest/1.0/unrestrict/link" -> MockResponse().setResponseCode(451).setBody("""{"error":"infringing_file","error_code":35}""")
                r.path == "/rest/1.0/torrents/delete/T9" -> MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(404)
            }
        }
        val e = runCatching { rd(MemorySecretStore().apply { put("rd_access", "TOKEN") }).resolveTorrent("c".repeat(40), null, null, null) {} }.exceptionOrNull()!!
        assertTrue(e.message!!.contains("Try another stream"))
        assertTrue(requests.any { it.path == "/rest/1.0/torrents/delete/T9" && it.method == "DELETE" })
    }

    @Test fun addonCatalogsAndDetails() = runBlocking {
        routes = { r ->
            val p = r.path!!
            when {
                p == "/an/manifest.json" -> json("""{"id":"org.anime","name":"Anime Hub","version":"1","types":["series","movie"],
                    "resources":["catalog","meta","stream"],"idPrefixes":["kitsu:"],
                    "catalogs":[{"type":"series","id":"top","name":"Top Anime","extra":[{"name":"skip"},{"name":"genre"}]},
                                {"type":"series","id":"search","name":"Search","extra":[{"name":"search","isRequired":true}]},
                                {"type":"channel","id":"tv","name":"TV"}]}""")
                p == "/an/catalog/series/top.json" -> json("""{"metas":[{"id":"kitsu:1","type":"series","name":"Cowboy","poster":"https://p/1.jpg"}]}""")
                p == "/an/catalog/series/top/skip=1.json" -> json("""{"metas":[{"id":"kitsu:2","type":"series","name":"Bebop"}]}""")
                p == "/an/meta/series/kitsu:1.json" -> json("""{"meta":{"id":"kitsu:1","type":"series","name":"Cowboy","description":"Space","videos":[{"id":"kitsu:1:1:1","season":1,"episode":1,"name":"Asteroid"}]}}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val repo = AddonRepository(MemoryAddonDao(), http)
        repo.install(server.url("/an/manifest.json").toString())
        val cats = repo.catalogs.first()
        assertEquals(listOf("Top Anime"), cats.map { it.name }) // required-search and non-film types are skipped
        assertEquals("Cowboy", repo.catalogPage(cats[0], 0).single().name)
        assertEquals("Bebop", repo.catalogPage(cats[0], 1).single().name)
        val d = repo.details(TitleType.Series, "kitsu:1")!!
        assertEquals("Space", d.title.overview)
        assertEquals("kitsu:1:1:1", d.episodes.single().id)
        assertNull(repo.details(TitleType.Series, "tt123")) // add-on only serves kitsu ids
        assertEquals(cats[0], com.cinemora.app.core.data.addons.AddonCatalog.keyParts(cats[0].key)!!.let { (n, id, t, u) ->
            cats[0].copy(name = n, id = id, type = TitleType.from(t), addonUrl = u) })
    }

    @Test fun recognisesActionEntries() {
        val repo = AddonRepository(MemoryAddonDao(), http)
        val streams = repo.parseStreams("Comet", """{"streams":[
            {"name":"[TB🔄] Comet\nSync","description":"Sync debrid account library now.\nSelect this stream, then retry this title in a few seconds.","url":"https://comet.example/sync"},
            {"name":"[TB⚡] Comet 2160p","description":"Film.2160p.mkv","url":"https://comet.example/play/1"}]}""")
        assertTrue(streams[0].isAction)
        assertTrue(!streams[1].isAction)
    }
}
