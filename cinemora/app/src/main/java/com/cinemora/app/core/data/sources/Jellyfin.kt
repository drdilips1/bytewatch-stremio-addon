package com.cinemora.app.core.data.sources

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

class JellyfinException(message: String) : IOException(message)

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

/**
 * The user's own Jellyfin (or Emby-compatible) server, through its official REST API. Signs in with
 * the user's name and password once; only the returned access token is kept, encrypted.
 */
class Jellyfin(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val version: String = "1",
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _server = MutableStateFlow(secrets.get(K_SERVER)?.takeIf { secrets.get(K_TOKEN) != null })
    /** Server address when signed in, else null. */
    val server: StateFlow<String?> = _server
    val userName: String? get() = secrets.get(K_USERNAME)

    private val deviceId: String
        get() = secrets.get(K_DEVICE) ?: UUID.randomUUID().toString().also { secrets.put(K_DEVICE, it) }

    private fun authHeader(token: String?) = buildString {
        append("MediaBrowser Client=\"Cinemora\", Device=\"Android\", DeviceId=\"$deviceId\", Version=\"$version\"")
        if (token != null) append(", Token=\"$token\"")
    }

    suspend fun signIn(address: String, user: String, password: String) {
        val base = normalise(address) ?: throw JellyfinException("Enter the server address, e.g. http://192.168.1.10:8096")
        if (user.isBlank()) throw JellyfinException("Enter your user name")
        val body = buildJsonObject { put("Username", user.trim()); put("Pw", password) }.toString()
        val root = call(base, "Users/AuthenticateByName", token = null, post = body)
        val token = (root["AccessToken"] as? JsonPrimitive)?.contentOrNull ?: throw JellyfinException("The server didn't return a session")
        val userId = ((root["User"] as? JsonObject)?.get("Id") as? JsonPrimitive)?.contentOrNull ?: throw JellyfinException("The server didn't return a user")
        secrets.put(K_SERVER, base); secrets.put(K_TOKEN, token); secrets.put(K_USER, userId); secrets.put(K_USERNAME, user.trim())
        _server.value = base
    }

    fun signOut() {
        listOf(K_SERVER, K_TOKEN, K_USER, K_USERNAME).forEach(secrets::remove)
        _server.value = null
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
    fun streamUrl(itemId: String): String? = _server.value?.let { "$it/Videos/$itemId/stream?static=true" }

    /** Headers the player sends for this server's streams. */
    fun headersFor(url: String): Map<String, String> {
        val base = _server.value ?: return emptyMap()
        val token = secrets.get(K_TOKEN) ?: return emptyMap()
        return if (url.startsWith(base)) mapOf("X-Emby-Token" to token, "Authorization" to authHeader(token)) else emptyMap()
    }

    private fun session(): Triple<String, String, String> {
        val base = _server.value ?: throw JellyfinException("Connect your Jellyfin server first")
        val token = secrets.get(K_TOKEN) ?: throw JellyfinException("Connect your Jellyfin server first")
        val user = secrets.get(K_USER) ?: throw JellyfinException("Connect your Jellyfin server first")
        return Triple(base, token, user)
    }

    private suspend fun call(base: String, path: String, token: String?, query: Map<String, String> = emptyMap(), post: String? = null): JsonObject {
        val url = ("$base/$path").toHttpUrlOrNull()?.newBuilder()?.apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }?.build()
            ?: throw JellyfinException("That server address isn't valid")
        val req = Request.Builder().url(url).header("Authorization", authHeader(token)).header("Accept", "application/json")
            .apply { if (post != null) post(post.toRequestBody("application/json".toMediaType())) }.build()
        return withContext(Dispatchers.IO) {
            val (code, body) = try {
                http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                throw JellyfinException("Couldn't reach the server. Check the address, and that your phone is on the same network.")
            }
            when {
                code == 401 -> {
                    if (token != null) signOut()
                    throw JellyfinException(if (token == null) "Wrong user name or password" else "The server ended the session. Sign in again.")
                }
                code !in 200..299 -> throw JellyfinException("The server answered $code")
                else -> runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: throw JellyfinException("The server's answer wasn't readable")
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
            poster = tag?.let { "$base/Items/$id/Images/Primary?maxWidth=400&tag=$it" },
            season = i("ParentIndexNumber"), episode = i("IndexNumber"), seriesName = s("SeriesName"),
            runtimeMs = l("RunTimeTicks")?.let { it / 10_000 }, overview = s("Overview"),
        )
    }

    companion object {
        private const val K_SERVER = "jf_server"
        private const val K_TOKEN = "jf_token"
        private const val K_USER = "jf_user"
        private const val K_USERNAME = "jf_username"
        private const val K_DEVICE = "jf_device"

        fun normalise(address: String): String? {
            var a = address.trim().trimEnd('/')
            if (a.isEmpty()) return null
            if (!a.startsWith("http://", true) && !a.startsWith("https://", true)) a = "http://$a"
            return a.toHttpUrlOrNull()?.toString()?.trimEnd('/')
        }
    }
}

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
