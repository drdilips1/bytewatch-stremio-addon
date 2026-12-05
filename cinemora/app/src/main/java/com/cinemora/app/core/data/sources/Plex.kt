package com.cinemora.app.core.data.sources

import com.cinemora.app.core.player.Playable
import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * The user's Plex servers, through Plex's official sign-in (a PIN the user approves at plex.tv) and the
 * server's own API. Cinemora never sees the Plex password. The account token and each server's token are
 * kept encrypted and sent only as headers, never in addresses.
 */
class Plex(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val version: String = "1",
    private val account: String = "https://plex.tv",
) : BrowsableSource, PlaybackReporter, IntroProvider, MarkerProvider {
    override val id = "plex"
    override val title = "Plex"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val probe = http.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()

    data class Server(val id: String, val name: String, val token: String, val uris: List<String>)
    data class Pin(val id: Long, val code: String, val authUrl: String)

    private var servers: List<Server> = loadServers()
    /** Working address per server id, found by trying its connections (local first). */
    private val reachable = HashMap<String, String>()
    private var current: Server? = null

    private val _status = MutableStateFlow(secrets.get(K_TOKEN)?.let { secrets.get(K_NAME) ?: "Signed in" })
    override val status: StateFlow<String?> = _status

    private val clientId: String
        get() = secrets.get(K_CLIENT) ?: UUID.randomUUID().toString().also { secrets.put(K_CLIENT, it) }

    private fun Request.Builder.plex(token: String?) = apply {
        header("Accept", "application/json")
        header("X-Plex-Product", "Cinemora")
        header("X-Plex-Version", version)
        header("X-Plex-Platform", "Android")
        header("X-Plex-Device-Name", "Cinemora")
        header("X-Plex-Client-Identifier", clientId)
        if (token != null) header("X-Plex-Token", token)
    }

    // ---- sign-in

    /** Step 1: a PIN; the user opens [Pin.authUrl] and approves Cinemora with their Plex account. */
    suspend fun startSignIn(): Pin {
        val o = callObj(Request.Builder().url("$account/api/v2/pins?strong=true").post(ByteArray(0).toRequestBody()).plex(null))
        val id = o.l("id") ?: throw SourceException("Plex didn't start the sign-in")
        val code = o.s("code") ?: throw SourceException("Plex didn't start the sign-in")
        val url = "https://app.plex.tv/auth#?clientID=${enc(clientId)}&code=${enc(code)}&context%5Bdevice%5D%5Bproduct%5D=Cinemora"
        return Pin(id, code, url)
    }

    /** Step 2, polled: true once approved; then the token and server list are kept. */
    suspend fun checkSignIn(pin: Pin): Boolean {
        val o = callObj(Request.Builder().url("$account/api/v2/pins/${pin.id}").plex(null))
        val token = o.s("authToken")?.takeIf { it.isNotBlank() } ?: return false
        val user = runCatching { callObj(Request.Builder().url("$account/api/v2/user").plex(token)) }.getOrNull()
        secrets.put(K_TOKEN, token)
        val name = user?.s("username") ?: user?.s("title") ?: "Signed in"
        secrets.put(K_NAME, name)
        refreshServers()
        _status.value = name
        return true
    }

    override fun signOut() {
        listOf(K_TOKEN, K_NAME, K_SERVERS).forEach(secrets::remove)
        servers = emptyList(); reachable.clear(); current = null
        _status.value = null
    }

    private suspend fun refreshServers(): List<Server> {
        val token = secrets.get(K_TOKEN) ?: throw SourceException("Sign in to Plex first")
        val arr = call(Request.Builder().url("$account/api/v2/resources?includeHttps=1&includeRelay=1").plex(token)) as? JsonArray ?: JsonArray(emptyList())
        servers = arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            if (o.s("provides")?.split(',')?.contains("server") != true) return@mapNotNull null
            val conns = (o["connections"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                // Local addresses first (fast, at home), then direct remote ones, relay last.
                .sortedBy { c -> when { c.b("local") == true -> 0; c.b("relay") == true -> 2; else -> 1 } }
                .mapNotNull { it.s("uri") }
            Server(o.s("clientIdentifier") ?: return@mapNotNull null, o.s("name") ?: "Plex server", o.s("accessToken") ?: token, conns)
        }
        secrets.put(K_SERVERS, buildJsonArray {
            servers.forEach { s -> add(buildJsonObject { put("id", s.id); put("name", s.name); put("token", s.token); put("uris", buildJsonArray { s.uris.forEach { add(JsonPrimitive(it)) } }) }) }
        }.toString())
        return servers
    }

    private fun loadServers(): List<Server> = secrets.get(K_SERVERS)?.let { raw ->
        runCatching {
            (json.parseToJsonElement(raw) as JsonArray).mapNotNull { e ->
                val o = e as JsonObject
                Server(o.s("id")!!, o.s("name") ?: "Plex server", o.s("token")!!, (o["uris"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull })
            }
        }.getOrNull()
    }.orEmpty()

    /** Tries the server's addresses in order and keeps the first that answers. */
    private suspend fun address(s: Server): String {
        reachable[s.id]?.let { return it }
        for (uri in s.uris) {
            val ok = withContext(Dispatchers.IO) {
                runCatching { probe.newCall(Request.Builder().url("$uri/identity").plex(s.token).build()).execute().use { it.isSuccessful } }.getOrDefault(false)
            }
            if (ok) { reachable[s.id] = uri.trimEnd('/'); return reachable[s.id]!! }
        }
        throw SourceException("Couldn't reach ${s.name}. Check that the server is on and reachable from this network.")
    }

    // ---- browsing

    override suspend fun root(): List<SourceNode> {
        val list = servers.ifEmpty { refreshServers() }
        if (list.isEmpty()) throw SourceException("No Plex servers on this account")
        if (list.size == 1) return sections(list.single())
        return list.map { SourceNode("server:${it.id}", it.name, folder = true, style = NodeStyle.Row, kind = "server", detail = "Plex server") }
    }

    private suspend fun sections(s: Server): List<SourceNode> {
        current = s
        val base = address(s)
        return container(base, "/library/sections", s.token)["Directory"].objects()
            .filter { it.s("type") == "movie" || it.s("type") == "show" }
            .map { SourceNode("section:${it.s("key")}", it.s("title") ?: "Library", folder = true, style = NodeStyle.Row, kind = "section", detail = if (it.s("type") == "show") "TV shows" else "Films") }
    }

    override suspend fun children(node: SourceNode): List<SourceNode> {
        if (node.kind == "server") return sections(servers.first { "server:${it.id}" == node.id })
        val s = current ?: servers.firstOrNull() ?: throw SourceException("Sign in to Plex first")
        val base = address(s)
        val path = when (node.kind) {
            "section" -> "/library/sections/${node.id.removePrefix("section:")}/all"
            else -> "/library/metadata/${node.id}/children"
        }
        return container(base, path, s.token)["Metadata"].objects().mapNotNull { it.toNode(base) }
    }

    private fun JsonObject.toNode(base: String): SourceNode? {
        val rk = s("ratingKey") ?: return null
        val type = s("type") ?: return null
        val poster = (s("thumb") ?: s("parentThumb") ?: s("grandparentThumb"))?.let { "$base/photo/:/transcode?width=400&height=600&minSize=1&upscale=1&url=${enc(it)}" }
        return when (type) {
            "movie" -> SourceNode(rk, s("title") ?: "Untitled", false, NodeStyle.Poster, type, poster, i("year")?.toString(), overview = s("summary"))
            "show" -> SourceNode(rk, s("title") ?: "Untitled", true, NodeStyle.Poster, type, poster, listOfNotNull(i("year")?.toString(), "Series").joinToString(" · "))
            "season" -> SourceNode(rk, s("title") ?: "Season", true, NodeStyle.Poster, type, poster, i("leafCount")?.let { "$it episodes" })
            "episode" -> SourceNode(
                rk, s("title") ?: "Episode", false, NodeStyle.Episode, type, poster,
                label = listOfNotNull(i("parentIndex")?.let { "S$it" }, i("index")?.let { "E$it" }).joinToString(" ").ifEmpty { null },
                overview = s("summary"), group = s("grandparentTitle"),
            )
            else -> null
        }
    }

    override suspend fun playable(node: SourceNode): Playable {
        val s = current ?: servers.firstOrNull() ?: throw SourceException("Sign in to Plex first")
        val base = address(s)
        val meta = container(base, "/library/metadata/${node.id}", s.token)["Metadata"].objects().firstOrNull()
        val part = meta?.get("Media").objects().firstOrNull()?.get("Part").objects()?.firstOrNull()?.s("key")
            ?: throw SourceException("This item has no playable file on the server")
        val url = "$base$part"
        val title = if (node.style == NodeStyle.Episode) listOfNotNull(node.group, node.label, node.name).joinToString(" · ") else node.name
        return Playable(url, title, "plex:${node.id}", "Plex", headers = headersFor(url))
    }

    override fun headersFor(url: String): Map<String, String> {
        if (secrets.get(K_TOKEN) == null) return emptyMap()
        val s = servers.firstOrNull { srv -> (listOfNotNull(reachable[srv.id]) + srv.uris).any { url.startsWith(it.trimEnd('/') + "/") } } ?: return emptyMap()
        return mapOf("X-Plex-Token" to s.token, "X-Plex-Client-Identifier" to clientId, "X-Plex-Product" to "Cinemora")
    }

    // ---- intro markers

    override fun ownsIntro(key: String) = owns(key)

    override suspend fun intro(key: String): LongRange? {
        val s = current ?: servers.firstOrNull() ?: return null
        val base = address(s)
        val meta = container(base, "/library/metadata/${key.removePrefix("plex:")}?includeMarkers=1", s.token)["Metadata"].objects().firstOrNull() ?: return null
        val m = meta["Marker"].objects().firstOrNull { it.s("type") == "intro" } ?: return null
        val a = m.l("startTimeOffset") ?: return null
        val b = m.l("endTimeOffset") ?: return null
        return if (b > a) a..b else null
    }

    // ---- markers, chapters, timeline pictures

    override fun ownsMarkers(key: String) = owns(key)

    override suspend fun markers(key: String): PlaybackMarkers {
        val s = current ?: servers.firstOrNull() ?: return PlaybackMarkers()
        val base = address(s)
        val meta = container(base, "/library/metadata/${key.removePrefix("plex:")}?includeMarkers=1&includeChapters=1", s.token)["Metadata"].objects().firstOrNull()
            ?: return PlaybackMarkers()
        val (chapters, segments) = MarkerParsing.plex(meta)
        val partId = meta["Media"].objects().firstOrNull()?.get("Part").objects().firstOrNull()?.l("id")
        val thumbs = partId?.let { BifThumbnails(http, "$base/library/parts/$it/indexes/sd", mapOf("X-Plex-Token" to s.token)) }
        return PlaybackMarkers(segments.sortedBy { it.startMs }, chapters, thumbs)
    }

    // ---- progress

    override fun owns(key: String) = key.startsWith("plex:") && secrets.get(K_TOKEN) != null

    override suspend fun report(key: String, event: PlaybackEvent, positionMs: Long, durationMs: Long) {
        val s = current ?: servers.firstOrNull() ?: return
        val base = reachable[s.id] ?: return
        val rk = key.removePrefix("plex:")
        val state = when (event) { PlaybackEvent.Pause -> "paused"; PlaybackEvent.Stop -> "stopped"; else -> "playing" }
        val url = "$base/:/timeline?ratingKey=${enc(rk)}&key=${enc("/library/metadata/$rk")}&state=$state&time=$positionMs&duration=$durationMs"
        runCatching { call(Request.Builder().url(url).plex(s.token), expectJson = false) }
    }

    override suspend fun resumePoint(key: String): ServerResume? {
        val s = current ?: servers.firstOrNull() ?: return null
        val base = reachable[s.id] ?: address(s)
        val meta = container(base, "/library/metadata/${enc(key.removePrefix("plex:"))}", s.token)["Metadata"].objects().firstOrNull() ?: return null
        return ResumeParsing.plex(meta)
    }

    // ---- plumbing

    private suspend fun container(base: String, path: String, token: String): JsonObject =
        (callObj(Request.Builder().url(base + path).plex(token))["MediaContainer"] as? JsonObject) ?: throw SourceException("The Plex server's answer wasn't readable")

    private suspend fun callObj(b: Request.Builder): JsonObject = call(b) as? JsonObject ?: throw SourceException("Plex's answer wasn't readable")

    private suspend fun call(b: Request.Builder, expectJson: Boolean = true): JsonElement? = withContext(Dispatchers.IO) {
        val req = b.build()
        if (req.url.toString().toHttpUrlOrNull() == null) throw SourceException("Invalid address")
        val (code, body) = try {
            http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) {
            throw SourceException("Couldn't reach Plex. Check your connection.")
        }
        when {
            code == 401 -> {
                if (req.url.host.endsWith("plex.tv") && req.header("X-Plex-Token") != null) signOut()
                throw SourceException("Plex refused the sign-in. Sign in again.")
            }
            code !in 200..299 -> throw SourceException("Plex answered $code")
            !expectJson -> null
            else -> runCatching { json.parseToJsonElement(body) }.getOrNull() ?: throw SourceException("Plex's answer wasn't readable")
        }
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.i(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull
    private fun JsonElement?.objects(): List<JsonObject> = (this as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

    private companion object {
        const val K_TOKEN = "plex_token"
        const val K_NAME = "plex_name"
        const val K_SERVERS = "plex_servers"
        const val K_CLIENT = "plex_client"
    }
}
