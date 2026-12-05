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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID

data class JellyfinLibrary(val id: String, val name: String, val kind: String?)

data class JellyfinItem(
    val id: String,
    val name: String,
    val type: String,
    val year: Int?,
    val poster: String?,
    val season: Int?,
    val episode: Int?,
    val seriesName: String?,
    val runtimeMs: Long?,
    val overview: String?,
) {
    val isFolder: Boolean get() = type in setOf("Series", "Season", "Folder", "BoxSet", "CollectionFolder")
}

enum class MediaServerKind(val id: String, val title: String, val prefix: String, val apiRoot: String) {
    Jellyfin("jellyfin", "Jellyfin", "jf", ""),
    // Emby serves its API under /emby.
    Emby("emby", "Emby", "emby", "emby/"),
}

/**
 * The user's own Jellyfin or Emby server, through its official REST API. Signs in with the user's name
 * and password once (or Jellyfin Quick Connect); only the returned access token is kept, encrypted.
 * Playback start, progress and stop are reported back so the server's own "continue watching" stays right.
 */
class Jellyfin(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val version: String = "1",
    val kind: MediaServerKind = MediaServerKind.Jellyfin,
) : BrowsableSource, PlaybackReporter, IntroProvider, MarkerProvider {
    private val K_SERVER = "${kind.prefix}_server"
    private val K_TOKEN = "${kind.prefix}_token"
    private val K_USER = "${kind.prefix}_user"
    private val K_USERNAME = "${kind.prefix}_username"
    private val K_DEVICE = "${kind.prefix}_device"
    override val id = kind.id
    override val title = kind.title
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _server = MutableStateFlow(secrets.get(K_SERVER)?.takeIf { secrets.get(K_TOKEN) != null })
    /** Server address when signed in, else null. */
    val server: StateFlow<String?> = _server
    val userName: String? get() = secrets.get(K_USERNAME)
    private val _status = MutableStateFlow(_server.value?.let { statusLine(it) })
    override val status: StateFlow<String?> = _status
    private fun statusLine(base: String) = "${userName ?: "Signed in"} · ${base.substringAfter("://")}"

    private val deviceId: String
        get() = secrets.get(K_DEVICE) ?: UUID.randomUUID().toString().also { secrets.put(K_DEVICE, it) }

    private fun authHeader(token: String?) = buildString {
        append("MediaBrowser Client=\"Cinemora\", Device=\"Android\", DeviceId=\"$deviceId\", Version=\"$version\"")
        if (token != null) append(", Token=\"$token\"")
    }

    suspend fun signIn(address: String, user: String, password: String) {
        val base = normalise(address) ?: throw SourceException("Enter the server address, e.g. http://192.168.1.10:8096")
        if (user.isBlank()) throw SourceException("Enter your user name")
        val body = buildJsonObject { put("Username", user.trim()); put("Pw", password) }.toString()
        val root = call(base, "Users/AuthenticateByName", token = null, post = body)
        keepSession(base, root, user.trim())
    }

    private fun keepSession(base: String, root: JsonObject, fallbackName: String?) {
        val token = (root["AccessToken"] as? JsonPrimitive)?.contentOrNull ?: throw SourceException("The server didn't return a session")
        val userId = ((root["User"] as? JsonObject)?.get("Id") as? JsonPrimitive)?.contentOrNull ?: throw SourceException("The server didn't return a user")
        val name = ((root["User"] as? JsonObject)?.get("Name") as? JsonPrimitive)?.contentOrNull ?: fallbackName
        secrets.put(K_SERVER, base); secrets.put(K_TOKEN, token); secrets.put(K_USER, userId)
        if (name != null) secrets.put(K_USERNAME, name) else secrets.remove(K_USERNAME)
        _server.value = base
        _status.value = statusLine(base)
    }

    /** A Quick Connect request: show [code] to the user, who approves it in the server's web app. */
    data class QuickConnect(val base: String, val code: String, val secret: String)

    /** Jellyfin only: starts Quick Connect, so the user can approve this phone from a signed-in device. */
    suspend fun quickConnectStart(address: String): QuickConnect {
        val base = normalise(address) ?: throw SourceException("Enter the server address, e.g. http://192.168.1.10:8096")
        val root = try { call(base, "QuickConnect/Initiate", token = null, post = "") }
        catch (e: SourceException) {
            // Older servers start it with GET; a 401 there means Quick Connect is switched off.
            if (e.message?.contains("401") == true || e.message?.contains("Wrong user") == true) throw SourceException("Quick Connect is turned off on this server. Sign in with your password, or ask the server admin to enable it.")
            runCatching { call(base, "QuickConnect/Initiate", token = null) }.getOrElse { throw SourceException("This server doesn't offer Quick Connect. Sign in with your password.") }
        }
        val code = (root["Code"] as? JsonPrimitive)?.contentOrNull ?: throw SourceException("The server didn't give a code")
        val secret = (root["Secret"] as? JsonPrimitive)?.contentOrNull ?: throw SourceException("The server didn't give a code")
        return QuickConnect(base, code, secret)
    }

    /** True once the user approved the code; then the session is kept and the user is signed in. */
    suspend fun quickConnectPoll(q: QuickConnect): Boolean {
        val state = call(q.base, "QuickConnect/Connect", token = null, query = mapOf("Secret" to q.secret))
        if ((state["Authenticated"] as? JsonPrimitive)?.contentOrNull != "true") return false
        val body = buildJsonObject { put("Secret", q.secret) }.toString()
        keepSession(q.base, call(q.base, "Users/AuthenticateWithQuickConnect", token = null, post = body), null)
        return true
    }

    override fun signOut() {
        listOf(K_SERVER, K_TOKEN, K_USER, K_USERNAME).forEach(secrets::remove)
        _server.value = null
        _status.value = null
    }

    // ---- BrowsableSource

    override suspend fun root(): List<SourceNode> = libraries().map {
        SourceNode(it.id, it.name, folder = true, style = NodeStyle.Row, kind = "Library", detail = it.kind?.replaceFirstChar { c -> c.uppercase() })
    }

    override suspend fun children(node: SourceNode): List<SourceNode> {
        val list = if (node.kind == "Series") episodes(node.id) else items(node.id, limit = 300)
        return list.map { it.toNode() }
    }

    private fun JellyfinItem.toNode() = SourceNode(
        id, name, folder = isFolder, kind = type, poster = poster, overview = overview,
        style = if (type == "Episode") NodeStyle.Episode else NodeStyle.Poster,
        detail = listOfNotNull(year?.toString(), type.takeIf { it == "Series" }).joinToString(" · ").ifEmpty { null },
        label = if (type == "Episode") listOfNotNull(season?.let { "S$it" }, episode?.let { "E$it" }).joinToString(" ").ifEmpty { null } else null,
        group = seriesName,
    )

    override suspend fun playable(node: SourceNode): Playable {
        val url = streamUrl(node.id) ?: throw SourceException("Connect your ${kind.title} server first")
        val title = if (node.style == NodeStyle.Episode) listOfNotNull(node.group, node.label, node.name).joinToString(" · ") else node.name
        return Playable(url, title, "${kind.id}:${node.id}", kind.title, headers = headersFor(url))
    }

    // ---- IntroProvider

    override fun ownsIntro(key: String) = owns(key)

    override suspend fun intro(key: String): LongRange? {
        val (base, token, user) = session()
        val item = key.substringAfter(':')
        // Jellyfin 10.10+: media segments (filled by the server's intro detection or a plugin).
        if (kind == MediaServerKind.Jellyfin) {
            runCatching { call(base, "MediaSegments/$item", token, query = mapOf("includeSegmentTypes" to "Intro")) }.getOrNull()?.let { root ->
                root.items().firstOrNull { it.s("Type") == "Intro" }?.let { seg ->
                    val a = seg.l("StartTicks") ?: return@let null
                    val b = seg.l("EndTicks") ?: return@let null
                    if (b > a) return (a / 10_000)..(b / 10_000)
                }
            }
        }
        // Emby (and older Jellyfin plugins): chapters marked IntroStart / IntroEnd.
        val root = call(base, "Users/$user/Items/$item", token, query = mapOf("Fields" to "Chapters"))
        val ch = (root["Chapters"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val start = ch.firstOrNull { it.s("MarkerType") == "IntroStart" }?.l("StartPositionTicks") ?: return null
        val end = ch.firstOrNull { it.s("MarkerType") == "IntroEnd" }?.l("StartPositionTicks") ?: return null
        return if (end > start) (start / 10_000)..(end / 10_000) else null
    }

    // ---- MarkerProvider

    override fun ownsMarkers(key: String) = owns(key)

    override suspend fun markers(key: String): PlaybackMarkers {
        val (base, token, user) = session()
        val item = key.substringAfter(':')
        val segments = if (kind == MediaServerKind.Jellyfin)
            runCatching { MarkerParsing.jellyfinSegments(call(base, "MediaSegments/$item", token)) }.getOrDefault(emptyList()) else emptyList()
        val meta = call(base, "Users/$user/Items/$item", token, query = mapOf("Fields" to "Chapters,Trickplay"))
        val (chapters, chapterSegments) = MarkerParsing.jellyfinChapters(meta)
        val thumbs = MarkerParsing.jellyfinTrickplay(meta)?.let { t ->
            TrickplayThumbnails(http, t, { sheet -> "$base/Videos/$item/Trickplay/${t.width}/$sheet.jpg?MediaSourceId=${t.mediaSourceId}" }, mapOf("Authorization" to authHeader(token)))
        }
        // Media segments win; Emby-style chapter markers fill in what they don't cover.
        val merged = segments + chapterSegments.filter { c -> segments.none { it.kind == c.kind } }
        return PlaybackMarkers(merged.sortedBy { it.startMs }, chapters, thumbs)
    }

    // ---- PlaybackReporter

    override fun owns(key: String) = key.startsWith("${kind.id}:") && _server.value != null

    override suspend fun report(key: String, event: PlaybackEvent, positionMs: Long, durationMs: Long) {
        val (base, token, _) = runCatching { session() }.getOrNull() ?: return
        val item = key.substringAfter(':')
        val body = buildJsonObject {
            put("ItemId", item); put("PositionTicks", positionMs * 10_000); put("CanSeek", true)
            put("PlayMethod", "DirectPlay"); put("IsPaused", event == PlaybackEvent.Pause)
        }.toString()
        val path = when (event) {
            PlaybackEvent.Start -> "Sessions/Playing"
            PlaybackEvent.Progress, PlaybackEvent.Pause -> "Sessions/Playing/Progress"
            PlaybackEvent.Stop -> "Sessions/Playing/Stopped"
        }
        // Best effort: a server that's unreachable mid-film must not interrupt playback.
        runCatching { call(base, path, token, post = body, expectJson = false) }
    }

    override suspend fun resumePoint(key: String): ServerResume? {
        val (base, token, user) = runCatching { session() }.getOrNull() ?: return null
        return ResumeParsing.jellyfin(call(base, "Users/$user/Items/${key.substringAfter(':')}", token))
    }

    suspend fun libraries(): List<JellyfinLibrary> {
        val (base, token, user) = session()
        return call(base, "Users/$user/Views", token).items().mapNotNull { o ->
            JellyfinLibrary(o.s("Id") ?: return@mapNotNull null, o.s("Name") ?: "Library", o.s("CollectionType"))
        }
    }

    /** Films and shows in a library (or seasons/episodes inside a show), sorted by name. */
    suspend fun items(parentId: String, start: Int = 0, limit: Int = 100): List<JellyfinItem> {
        val (base, token, user) = session()
        return call(
            base, "Users/$user/Items", token,
            query = mapOf(
                "ParentId" to parentId, "SortBy" to "SortName", "SortOrder" to "Ascending", "StartIndex" to start.toString(),
                "Limit" to limit.toString(), "Fields" to "Overview,ProductionYear", "EnableImageTypes" to "Primary",
            ),
        ).items().mapNotNull { it.toItem(base) }
    }

    suspend fun episodes(seriesId: String): List<JellyfinItem> {
        val (base, token, user) = session()
        return call(base, "Shows/$seriesId/Episodes", token, query = mapOf("UserId" to user, "Fields" to "Overview"))
            .items().mapNotNull { it.toItem(base) }
    }

    /** Direct-play address for an item; the token travels as a header, never in the address. */
    fun streamUrl(itemId: String): String? = _server.value?.let { "$it/${kind.apiRoot}Videos/$itemId/stream?static=true" }

    /** Headers the player sends for this server's streams. */
    override fun headersFor(url: String): Map<String, String> {
        val base = _server.value ?: return emptyMap()
        val token = secrets.get(K_TOKEN) ?: return emptyMap()
        return if (url.startsWith("$base/")) mapOf("X-Emby-Token" to token, AUTH_HEADER to authHeader(token)) else emptyMap()
    }

    private val AUTH_HEADER get() = if (kind == MediaServerKind.Emby) "X-Emby-Authorization" else "Authorization"

    private fun session(): Triple<String, String, String> {
        val msg = "Connect your ${kind.title} server first"
        val base = _server.value ?: throw SourceException(msg)
        val token = secrets.get(K_TOKEN) ?: throw SourceException(msg)
        val user = secrets.get(K_USER) ?: throw SourceException(msg)
        return Triple(base, token, user)
    }

    private suspend fun call(base: String, path: String, token: String?, query: Map<String, String> = emptyMap(), post: String? = null, expectJson: Boolean = true): JsonObject {
        val url = ("$base/${kind.apiRoot}$path").toHttpUrlOrNull()?.newBuilder()?.apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }?.build()
            ?: throw SourceException("That server address isn't valid")
        val req = Request.Builder().url(url).header(AUTH_HEADER, authHeader(token)).header("Accept", "application/json")
            .apply { if (token != null) header("X-Emby-Token", token) }
            .apply { if (post != null) post(post.toRequestBody("application/json".toMediaType())) }.build()
        return withContext(Dispatchers.IO) {
            val (code, body) = try {
                http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                throw SourceException("Couldn't reach the server. Check the address, and that your phone is on the same network.")
            }
            when {
                code == 401 -> {
                    if (token != null) signOut()
                    throw SourceException(if (token == null) "Wrong user name or password" else "The server ended the session. Sign in again.")
                }
                code !in 200..299 -> throw SourceException("The server answered $code")
                !expectJson -> JsonObject(emptyMap())
                else -> runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: throw SourceException("The server's answer wasn't readable")
            }
        }
    }

    private fun JsonObject.items(): List<JsonObject> = (this["Items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.i(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.l(k: String): Long? = (this[k] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.toItem(base: String): JellyfinItem? {
        val id = s("Id") ?: return null
        val tag = (this["ImageTags"] as? JsonObject)?.let { (it["Primary"] as? JsonPrimitive)?.contentOrNull }
        return JellyfinItem(
            id = id, name = s("Name") ?: "Untitled", type = s("Type") ?: "Video", year = i("ProductionYear"),
            // Image addresses carry no token: Jellyfin serves artwork without one.
            poster = tag?.let { "$base/${kind.apiRoot}Items/$id/Images/Primary?maxWidth=400&tag=$it" },
            season = i("ParentIndexNumber"), episode = i("IndexNumber"), seriesName = s("SeriesName"),
            runtimeMs = l("RunTimeTicks")?.let { it / 10_000 }, overview = s("Overview"),
        )
    }

    companion object {
        fun normalise(address: String): String? {
            var a = address.trim().trimEnd('/')
            if (a.isEmpty()) return null
            if (!a.startsWith("http://", true) && !a.startsWith("https://", true)) a = "http://$a"
            return a.toHttpUrlOrNull()?.toString()?.trimEnd('/')
        }
    }
}

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
