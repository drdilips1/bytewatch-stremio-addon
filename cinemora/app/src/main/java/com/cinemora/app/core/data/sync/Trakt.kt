package com.cinemora.app.core.data.sync

import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class TraktException(message: String) : IOException(message)

/** What a playback key ("tt0133093" or "tt0944947:1:2") means to Trakt. */
data class TraktItem(val imdbId: String, val season: Int? = null, val episode: Int? = null) {
    val isEpisode get() = season != null && episode != null
    companion object {
        fun fromKey(key: String): TraktItem? {
            val p = key.split(':')
            val imdb = p[0].takeIf { Regex("tt\\d{5,10}").matches(it) } ?: return null
            if (p.size == 1) return TraktItem(imdb)
            if (p.size != 3) return null
            return TraktItem(imdb, p[1].toIntOrNull() ?: return null, p[2].toIntOrNull() ?: return null)
        }
    }
}

data class TraktDeviceCode(val deviceCode: String, val userCode: String, val verificationUrl: String, val intervalSec: Int, val expiresAt: Long)
data class TraktWatched(val key: String, val title: String, val type: TitleType)
data class TraktListed(val imdbId: String, val type: TitleType, val title: String, val year: String?)

/**
 * Trakt, with the user's own API app (client id and secret from trakt.tv/oauth/applications). Sign-in uses
 * Trakt's device code: the user enters a short code on trakt.tv/activate. The app credentials and tokens are
 * stored Keystore-encrypted, sent only in headers and request bodies, and never logged.
 */
class Trakt(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val base: String = "https://api.trakt.tv",
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val refreshLock = Mutex()
    private val _user = MutableStateFlow(secrets.get(K_USER).takeIf { secrets.get(K_ACCESS) != null })
    /** The signed-in Trakt username, or null. */
    val user: StateFlow<String?> = _user
    val isConnected get() = _user.value != null && secrets.get(K_ACCESS) != null
    val hasApp get() = secrets.get(K_ID) != null && secrets.get(K_SECRET) != null

    /** Keeps the user's Trakt app credentials. */
    fun saveApp(clientId: String, clientSecret: String) {
        val id = clientId.trim(); val sec = clientSecret.trim()
        if (id.length < 32 || id.any { it.isWhitespace() }) throw TraktException("That doesn't look like a Trakt Client ID")
        if (sec.length < 32 || sec.any { it.isWhitespace() }) throw TraktException("That doesn't look like a Trakt Client Secret")
        secrets.put(K_ID, id); secrets.put(K_SECRET, sec)
    }

    suspend fun startSignIn(): TraktDeviceCode {
        val id = secrets.get(K_ID) ?: throw TraktException("Add your Trakt app's Client ID and Secret first")
        val o = call(post("/oauth/device/code", buildJsonObject { put("client_id", id) }), auth = false).second as? JsonObject
            ?: throw TraktException("Trakt didn't give a code")
        return TraktDeviceCode(
            o.s("device_code") ?: throw TraktException("Trakt didn't give a code"),
            o.s("user_code") ?: throw TraktException("Trakt didn't give a code"),
            o.s("verification_url") ?: "https://trakt.tv/activate",
            (o["interval"] as? JsonPrimitive)?.intOrNull ?: 5,
            clock() + ((o["expires_in"] as? JsonPrimitive)?.longOrNull ?: 600) * 1000,
        )
    }

    /** True once the user has approved; false while waiting. Throws when the code is denied, used or expired. */
    suspend fun checkSignIn(code: TraktDeviceCode): Boolean {
        if (clock() > code.expiresAt) throw TraktException("The code expired. Start again.")
        val body = buildJsonObject { put("code", code.deviceCode); put("client_id", secrets.get(K_ID)); put("client_secret", secrets.get(K_SECRET)) }
        val (status, root) = call(post("/oauth/device/token", body), auth = false, allow = setOf(400, 404, 409, 410, 418, 429))
        when (status) {
            400, 429 -> return false
            404 -> throw TraktException("Trakt didn't recognise the code. Start again.")
            409 -> throw TraktException("That code was already used. Start again.")
            410 -> throw TraktException("The code expired. Start again.")
            418 -> throw TraktException("Sign-in was declined on Trakt")
        }
        keepTokens(root as? JsonObject ?: throw TraktException("Trakt's answer wasn't readable"))
        val me = runCatching { (get("/users/settings") as? JsonObject)?.obj("user")?.s("username") }.getOrNull()
        secrets.put(K_USER, me ?: "Trakt")
        _user.value = me ?: "Trakt"
        return true
    }

    fun signOut() {
        listOf(K_ACCESS, K_REFRESH, K_EXPIRES, K_USER).forEach { secrets.remove(it) }
        _user.value = null
    }

    /** Removes the app credentials too. */
    fun forgetApp() { signOut(); secrets.remove(K_ID); secrets.remove(K_SECRET) }

    // ---- scrobbling and history

    enum class Scrobble(val path: String) { Start("start"), Pause("pause"), Stop("stop") }

    /** Tells Trakt what is playing. Trakt marks it watched itself when a Stop comes at 80% or more. */
    suspend fun scrobble(key: String, action: Scrobble, progressPercent: Double) {
        val item = TraktItem.fromKey(key) ?: return
        val body = buildJsonObject {
            itemFields(item)
            put("progress", "%.2f".format(java.util.Locale.US, progressPercent.coerceIn(0.0, 100.0)).toDouble())
        }
        call(post("/scrobble/${action.path}", body), allow = setOf(409)) // 409: the same scrobble was just sent
    }

    suspend fun setWatched(keys: List<String>, watched: Boolean) {
        val items = keys.mapNotNull { TraktItem.fromKey(it) }
        if (items.isEmpty()) return
        call(post(if (watched) "/sync/history" else "/sync/history/remove", batch(items)))
    }

    suspend fun setWatchlisted(imdbId: String, type: TitleType, listed: Boolean) {
        val body = buildJsonObject {
            putJsonArray(if (type == TitleType.Movie) "movies" else "shows") { add(buildJsonObject { putJsonObject("ids") { put("imdb", imdbId) } }) }
        }
        call(post(if (listed) "/sync/watchlist" else "/sync/watchlist/remove", body))
    }

    /** Everything marked watched on Trakt, as playback keys. */
    suspend fun watched(limit: Int = 5000): List<TraktWatched> {
        val out = mutableListOf<TraktWatched>()
        (get("/sync/watched/movies") as? JsonArray).orEmpty().forEach { e ->
            val m = (e as? JsonObject)?.obj("movie") ?: return@forEach
            val id = m.obj("ids")?.s("imdb") ?: return@forEach
            out += TraktWatched(id, m.s("title") ?: id, TitleType.Movie)
        }
        (get("/sync/watched/shows") as? JsonArray).orEmpty().forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val show = o.obj("show") ?: return@forEach
            val id = show.obj("ids")?.s("imdb") ?: return@forEach
            val name = show.s("title") ?: id
            (o["seasons"] as? JsonArray).orEmpty().forEach { s ->
                val so = s as? JsonObject ?: return@forEach
                val sn = (so["number"] as? JsonPrimitive)?.intOrNull ?: return@forEach
                (so["episodes"] as? JsonArray).orEmpty().forEach { ep ->
                    val en = ((ep as? JsonObject)?.get("number") as? JsonPrimitive)?.intOrNull ?: return@forEach
                    if (out.size < limit) out += TraktWatched("$id:$sn:$en", "$name · S$sn E$en", TitleType.Series)
                }
            }
        }
        return out.take(limit)
    }

    suspend fun watchlist(): List<TraktListed> =
        listOf("movies" to TitleType.Movie, "shows" to TitleType.Series).flatMap { (path, type) ->
            (get("/sync/watchlist/$path") as? JsonArray).orEmpty().mapNotNull { e ->
                val m = (e as? JsonObject)?.obj(if (type == TitleType.Movie) "movie" else "show") ?: return@mapNotNull null
                val id = m.obj("ids")?.s("imdb") ?: return@mapNotNull null
                TraktListed(id, type, m.s("title") ?: id, (m["year"] as? JsonPrimitive)?.contentOrNull)
            }
        }

    // ---- plumbing

    private fun JsonObjectBuilder.itemFields(item: TraktItem) {
        if (item.isEpisode) {
            putJsonObject("show") { putJsonObject("ids") { put("imdb", item.imdbId) } }
            putJsonObject("episode") { put("season", item.season); put("number", item.episode) }
        } else putJsonObject("movie") { putJsonObject("ids") { put("imdb", item.imdbId) } }
    }

    private fun batch(items: List<TraktItem>) = buildJsonObject {
        val movies = items.filter { !it.isEpisode }
        val shows = items.filter { it.isEpisode }.groupBy { it.imdbId }
        if (movies.isNotEmpty()) putJsonArray("movies") { movies.forEach { m -> add(buildJsonObject { putJsonObject("ids") { put("imdb", m.imdbId) } }) } }
        if (shows.isNotEmpty()) putJsonArray("shows") {
            shows.forEach { (imdb, eps) ->
                add(buildJsonObject {
                    putJsonObject("ids") { put("imdb", imdb) }
                    putJsonArray("seasons") {
                        eps.groupBy { it.season!! }.forEach { (sn, list) ->
                            add(buildJsonObject {
                                put("number", sn)
                                putJsonArray("episodes") { list.forEach { add(buildJsonObject { put("number", it.episode) }) } }
                            })
                        }
                    }
                })
            }
        }
    }

    private fun keepTokens(o: JsonObject) {
        val access = o.s("access_token") ?: throw TraktException("Trakt didn't give a token")
        secrets.put(K_ACCESS, access)
        o.s("refresh_token")?.let { secrets.put(K_REFRESH, it) }
        val created = (o["created_at"] as? JsonPrimitive)?.longOrNull?.times(1000) ?: clock()
        val life = ((o["expires_in"] as? JsonPrimitive)?.longOrNull ?: 7776000L) * 1000
        secrets.put(K_EXPIRES, (created + life).toString())
    }

    /** Refreshes the access token a day before it runs out (Trakt's last for three months). */
    private suspend fun freshToken(force: Boolean = false): String = refreshLock.withLock {
        val access = secrets.get(K_ACCESS) ?: throw TraktException("Sign in to Trakt in Settings → Sync & backup")
        val expires = secrets.get(K_EXPIRES)?.toLongOrNull() ?: Long.MAX_VALUE
        if (!force && clock() < expires - DAY_MS) return access
        val refresh = secrets.get(K_REFRESH) ?: return access
        val body = buildJsonObject {
            put("refresh_token", refresh); put("client_id", secrets.get(K_ID)); put("client_secret", secrets.get(K_SECRET))
            put("redirect_uri", "urn:ietf:wg:oauth:2.0:oob"); put("grant_type", "refresh_token")
        }
        val (status, root) = call(post("/oauth/token", body), auth = false, allow = setOf(400, 401))
        if (status != 200) { signOut(); throw TraktException("Trakt signed you out. Sign in again in Settings.") }
        keepTokens(root as JsonObject)
        secrets.get(K_ACCESS)!!
    }

    private fun post(path: String, body: JsonObject) =
        Request.Builder().url(base + path).post(body.toString().toRequestBody("application/json".toMediaType()))

    private suspend fun get(path: String): JsonElement? = call(Request.Builder().url(base + path).get()).second

    private suspend fun call(b: Request.Builder, auth: Boolean = true, allow: Set<Int> = emptySet(), retried: Boolean = false): Pair<Int, JsonElement?> {
        val id = secrets.get(K_ID) ?: throw TraktException("Add your Trakt app's Client ID and Secret first")
        b.header("Content-Type", "application/json").header("trakt-api-version", "2").header("trakt-api-key", id)
        if (auth) b.header("Authorization", "Bearer ${freshToken()}")
        val req = b.build()
        val (code, text) = withContext(Dispatchers.IO) {
            try { http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") } }
            catch (e: IOException) { throw TraktException("Couldn't reach Trakt") }
        }
        if (code == 401 && auth && !retried) { freshToken(force = true); return call(b, auth, allow, retried = true) }
        if (code !in 200..299 && code !in allow) throw TraktException(
            when (code) {
                401, 403 -> "Trakt didn't accept the app's credentials or sign-in"
                420 -> "Your Trakt account's list limit is reached"
                423 -> "Your Trakt account is locked"
                429 -> "Trakt asked to slow down. Try again in a minute."
                in 500..599 -> "Trakt is having problems ($code). Try again later."
                else -> "Trakt answered $code"
            }
        )
        return code to (if (text.isBlank()) null else runCatching { json.parseToJsonElement(text) }.getOrNull())
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.obj(k: String) = this[k] as? JsonObject
    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()

    private companion object {
        const val K_ID = "trakt_client_id"; const val K_SECRET = "trakt_client_secret"
        const val K_ACCESS = "trakt_access"; const val K_REFRESH = "trakt_refresh"; const val K_EXPIRES = "trakt_expires"; const val K_USER = "trakt_user"
        const val DAY_MS = 86_400_000L
    }
}
