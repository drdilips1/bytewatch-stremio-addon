package com.cinemora.app.core.data.metadata

import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class MdbListException(message: String) : IOException(message)

/** One aggregator's score, already formatted the way that site shows it ("7.8", "92%", "3.9/5"). */
data class ExternalRating(val source: RatingSource, val value: Double, val display: String)

enum class RatingSource(val key: String, val label: String) {
    Imdb("imdb", "IMDb"), Tmdb("tmdb", "TMDB"), Tomatoes("tomatoes", "Rotten Tomatoes"), Audience("popcorn", "Audience"),
    Metacritic("metacritic", "Metacritic"), Letterboxd("letterboxd", "Letterboxd"), Trakt("trakt", "Trakt"), Mal("myanimelist", "MyAnimeList");
    companion object { fun from(key: String?) = entries.firstOrNull { it.key == key } }
}

/**
 * MDBList, with the user's own key: one call gives the scores from IMDb, TMDB, Rotten Tomatoes,
 * Metacritic, Letterboxd, Trakt and MyAnimeList. The key is stored encrypted and never logged.
 */
class MdbList(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val base: String = "https://api.mdblist.com",
    /** Where scores are kept between launches (one small file per title), or null for memory only. */
    private val dir: java.io.File? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _connected = MutableStateFlow(secrets.get(K_KEY) != null)
    val connected: StateFlow<Boolean> = _connected
    val isConnected: Boolean get() = _connected.value
    private val cache = object : LinkedHashMap<String, List<ExternalRating>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ExternalRating>>?) = size > 200
    }

    /** Checks the key with MDBList before saving it. */
    suspend fun connect(key: String) {
        val clean = key.trim()
        if (clean.length < 10 || clean.any { it.isWhitespace() }) throw MdbListException("That doesn't look like an MDBList API key")
        get("user", clean)
        secrets.put(K_KEY, clean)
        _connected.value = true
    }

    fun signOut() { secrets.remove(K_KEY); _connected.value = false; synchronized(cache) { cache.clear() } }

    /** Scores for an IMDb id, in a fixed order; empty when MDBList has none. */
    suspend fun ratings(type: TitleType, imdbId: String): List<ExternalRating> {
        val k = "$type:$imdbId"
        synchronized(cache) { cache[k] }?.let { return it }
        // Scores change slowly: a copy from the last 7 days shows instantly, with no request.
        val file = dir?.let { java.io.File(it, "${type.key}_$imdbId.json") }
        if (file != null) withContext(Dispatchers.IO) {
            if (file.exists() && clock() - file.lastModified() < STORE_MS) runCatching { parse(json.parseToJsonElement(file.readText()).jsonObject) }.getOrNull() else null
        }?.takeIf { it.isNotEmpty() }?.let { list -> synchronized(cache) { cache[k] = list }; return list }
        val root = get("imdb/${if (type == TitleType.Movie) "movie" else "show"}/$imdbId")
        val list = parse(root)
        synchronized(cache) { cache[k] = list }
        if (file != null && list.isNotEmpty()) withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                // Only the scores are kept, never the request (which carries the key).
                file.writeText(kotlinx.serialization.json.buildJsonObject { put("ratings", root["ratings"] ?: kotlinx.serialization.json.JsonArray(emptyList())) }.toString())
                file.setLastModified(clock())
            }
        }
        return list
    }

    private suspend fun get(path: String, key: String? = secrets.get(K_KEY)): JsonObject {
        val k = key ?: throw MdbListException("Add your MDBList key in Settings → Metadata")
        val url = "$base/$path".toHttpUrl().newBuilder().addQueryParameter("apikey", k).build()
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        return withContext(Dispatchers.IO) {
            val (code, body) = try {
                http.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                // Never pass e.message on: it can contain the URL, and with it the key.
                throw MdbListException("Couldn't reach MDBList. Check your connection.")
            }
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            when {
                code == 401 || code == 403 -> throw MdbListException("MDBList didn't accept this key")
                code == 404 -> throw MdbListException("Not found on MDBList")
                code == 429 -> throw MdbListException("MDBList's daily limit is used up. Ratings return tomorrow.")
                code !in 200..299 || root == null -> throw MdbListException("MDBList error ($code)")
                (root["error"] as? JsonPrimitive)?.contentOrNull != null -> throw MdbListException("MDBList didn't accept this key")
                else -> root
            }
        }
    }

    companion object {
        private const val K_KEY = "mdblist_key"
        private const val STORE_MS = 7 * 24 * 3_600_000L

        fun parse(root: JsonObject): List<ExternalRating> {
            val arr = root["ratings"] as? JsonArray ?: return emptyList()
            return arr.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val src = RatingSource.from((o["source"] as? JsonPrimitive)?.contentOrNull) ?: return@mapNotNull null
                val v = (o["value"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
                ExternalRating(src, v, format(src, v))
            }.distinctBy { it.source }.sortedBy { it.source.ordinal }
        }

        private fun format(src: RatingSource, v: Double): String = when (src) {
            RatingSource.Imdb, RatingSource.Mal -> "%.1f".format(v)
            RatingSource.Letterboxd -> "%.1f".format(v)
            // Some sources come as 0-10, others as 0-100; show all of these as a percentage.
            RatingSource.Tmdb, RatingSource.Trakt, RatingSource.Tomatoes, RatingSource.Audience -> "${(if (v <= 10) v * 10 else v).toInt()}%"
            RatingSource.Metacritic -> v.toInt().toString()
        }
    }
}
