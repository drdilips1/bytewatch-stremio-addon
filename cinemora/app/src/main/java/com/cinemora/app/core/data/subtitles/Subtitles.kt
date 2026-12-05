package com.cinemora.app.core.data.subtitles

import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class SubtitleException(message: String) : IOException(message)

/** A subtitle found online. Either [url] is ready, or [fileId] must be exchanged for one (OpenSubtitles). */
data class SubtitleResult(
    val label: String,
    /** Two-letter language code when known ("en", "hi"). */
    val lang: String?,
    val source: String,
    val url: String? = null,
    val fileId: Long? = null,
    val downloads: Int = 0,
)

object SubLang {
    private val three = mapOf(
        "eng" to "en", "hin" to "hi", "tam" to "ta", "tel" to "te", "mal" to "ml", "kan" to "kn", "ben" to "bn", "mar" to "mr",
        "guj" to "gu", "pan" to "pa", "urd" to "ur", "spa" to "es", "fre" to "fr", "fra" to "fr", "ger" to "de", "deu" to "de",
        "ita" to "it", "por" to "pt", "pob" to "pt", "rus" to "ru", "jpn" to "ja", "kor" to "ko", "chi" to "zh", "zho" to "zh",
        "ara" to "ar", "tur" to "tr", "dut" to "nl", "nld" to "nl", "pol" to "pl", "swe" to "sv", "ind" to "id", "tha" to "th", "vie" to "vi",
    )
    private val names = mapOf(
        "en" to "English", "hi" to "Hindi", "ta" to "Tamil", "te" to "Telugu", "ml" to "Malayalam", "kn" to "Kannada", "bn" to "Bengali",
        "mr" to "Marathi", "gu" to "Gujarati", "pa" to "Punjabi", "ur" to "Urdu", "es" to "Spanish", "fr" to "French", "de" to "German",
        "it" to "Italian", "pt" to "Portuguese", "ru" to "Russian", "ja" to "Japanese", "ko" to "Korean", "zh" to "Chinese", "ar" to "Arabic",
        "tr" to "Turkish", "nl" to "Dutch", "pl" to "Polish", "sv" to "Swedish", "id" to "Indonesian", "th" to "Thai", "vi" to "Vietnamese",
    )

    /** "eng", "en", "en-US", "pt-BR" → "en", "pt". */
    fun norm(code: String?): String? {
        val c = code?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val base = c.substringBefore('-').substringBefore('_')
        return when {
            base.length == 2 -> base
            base in three -> three[base]
            else -> names.entries.firstOrNull { it.value.equals(c, true) }?.key ?: base
        }
    }

    fun name(code: String?): String = norm(code)?.let { names[it] ?: it.uppercase() } ?: "Unknown language"
}

/** What a playback key ("tt0133093" or "tt0944947:1:2") means for subtitle searches. */
data class SubtitleQuery(val type: TitleType, val videoId: String, val imdbId: String, val season: Int?, val episode: Int?) {
    companion object {
        fun fromKey(key: String): SubtitleQuery? {
            val parts = key.split(':')
            val imdb = parts[0].takeIf { Regex("tt\\d{5,10}").matches(it) } ?: return null
            return if (parts.size == 3) {
                val s = parts[1].toIntOrNull() ?: return null
                val e = parts[2].toIntOrNull() ?: return null
                SubtitleQuery(TitleType.Series, key, imdb, s, e)
            } else SubtitleQuery(TitleType.Movie, imdb, imdb, null, null)
        }
    }
}

/**
 * OpenSubtitles.com REST API, with the user's own API key (free at opensubtitles.com → API consumers).
 * The key is stored Keystore-encrypted and sent as a header. Without an account the site allows a few
 * downloads a day.
 */
class OpenSubtitles(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val version: String = "1",
    private val base: String = "https://api.opensubtitles.com/api/v1",
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _connected = MutableStateFlow(secrets.get(K_KEY) != null)
    val connected: StateFlow<Boolean> = _connected
    val isConnected get() = _connected.value

    suspend fun connect(key: String) {
        val clean = key.trim()
        if (clean.length < 16 || clean.any { it.isWhitespace() }) throw SubtitleException("That doesn't look like an OpenSubtitles API key")
        call(Request.Builder().url("$base/infos/formats"), clean)
        secrets.put(K_KEY, clean)
        _connected.value = true
    }

    fun signOut() { secrets.remove(K_KEY); _connected.value = false }

    suspend fun search(q: SubtitleQuery, languages: List<String>): List<SubtitleResult> {
        val url = "$base/subtitles".toHttpUrl().newBuilder().apply {
            if (q.season != null) {
                addQueryParameter("parent_imdb_id", q.imdbId.removePrefix("tt").trimStart('0'))
                addQueryParameter("season_number", q.season.toString())
                addQueryParameter("episode_number", q.episode.toString())
            } else addQueryParameter("imdb_id", q.imdbId.removePrefix("tt").trimStart('0'))
            if (languages.isNotEmpty()) addQueryParameter("languages", languages.map { it.lowercase() }.distinct().sorted().joinToString(","))
            addQueryParameter("order_by", "download_count")
        }.build()
        val root = call(Request.Builder().url(url))
        return (root["data"] as? JsonArray).orEmpty().mapNotNull { e ->
            val a = (e as? JsonObject)?.get("attributes") as? JsonObject ?: return@mapNotNull null
            val file = (a["files"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@mapNotNull null
            SubtitleResult(
                label = a.s("release")?.takeIf { it.isNotBlank() } ?: file.s("file_name") ?: "Subtitle",
                lang = SubLang.norm(a.s("language")), source = "OpenSubtitles",
                fileId = (file["file_id"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null,
                downloads = (a["download_count"] as? JsonPrimitive)?.intOrNull ?: 0,
            )
        }
    }

    /** Exchanges a file id for a temporary download address. */
    suspend fun link(fileId: Long): String {
        val body = buildJsonObject { put("file_id", fileId) }.toString().toRequestBody("application/json".toMediaType())
        val root = call(Request.Builder().url("$base/download").post(body))
        return root.s("link") ?: throw SubtitleException(root.s("message") ?: "OpenSubtitles didn't give a download")
    }

    private suspend fun call(b: Request.Builder, key: String? = secrets.get(K_KEY)): JsonObject {
        val k = key ?: throw SubtitleException("Add your OpenSubtitles API key in Settings → Subtitles")
        val req = b.header("Api-Key", k).header("User-Agent", "Cinemora v$version").header("Accept", "application/json").build()
        val (code, text) = withContext(Dispatchers.IO) {
            try { http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") } }
            catch (e: IOException) { throw SubtitleException("Couldn't reach OpenSubtitles") }
        }
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        when {
            code == 401 || code == 403 -> throw SubtitleException("OpenSubtitles rejected the API key")
            code == 406 || code == 429 -> throw SubtitleException(o?.s("message") ?: "OpenSubtitles' daily download limit is reached. Try again tomorrow.")
            code !in 200..299 -> throw SubtitleException(o?.s("message") ?: "OpenSubtitles answered $code")
        }
        return o ?: throw SubtitleException("OpenSubtitles' answer wasn't readable")
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()

    private companion object { const val K_KEY = "os_key" }
}

/** Looks for subtitles in the user's subtitle add-ons and, with a key, on OpenSubtitles. */
class SubtitleFinder(private val addons: AddonRepository, private val os: OpenSubtitles) {
    /** Whether any source can be asked. */
    suspend fun available(): Boolean = os.isConnected || addons.hasSubtitleAddons()

    /** Results in the preferred languages first (in that order), then the rest; most downloaded first within a language. */
    suspend fun find(q: SubtitleQuery, languages: List<String>, release: String? = null): List<SubtitleResult> = coroutineScope {
        val fromAddons = async { runCatching { addons.subtitles(q.type, q.videoId) }.getOrDefault(emptyList()) }
        val fromOs = async { if (os.isConnected) runCatching { os.search(q, languages) }.getOrDefault(emptyList()) else emptyList() }
        rank(fromAddons.await() + fromOs.await(), languages, release)
    }

    suspend fun resolve(r: SubtitleResult): String = r.url ?: r.fileId?.let { os.link(it) } ?: throw SubtitleException("No download for this subtitle")

    companion object {
        /**
         * Preferred languages first; within a language, subtitles made for the same release as the playing file
         * (same group, source and resolution: these are usually in sync), then the most downloaded.
         */
        fun rank(list: List<SubtitleResult>, languages: List<String>, release: String? = null): List<SubtitleResult> {
            val pref = languages.map { SubLang.norm(it) }
            return list.sortedWith(compareBy<SubtitleResult>(
                { pref.indexOf(it.lang).let { i -> if (i < 0) pref.size else i } },
                { -releaseMatch(it.label, release) },
                { -it.downloads },
            ))
        }

        private val SOURCES = listOf("remux", "bluray|blu-ray|bdrip|brrip", "web-dl|webdl", "webrip|web-rip", "hdtv", "dvdrip")
        private val RES = listOf("2160p", "1080p", "720p", "480p")

        /** How closely a subtitle's name matches the playing release: group 3, source 2, resolution 1. */
        fun releaseMatch(label: String, release: String?): Int {
            if (release.isNullOrBlank()) return 0
            val a = label.lowercase(); val b = release.lowercase()
            var score = 0
            val group = Regex("-([a-z0-9]{2,12})(?:\\.[a-z0-9]{2,4})?$").find(b.substringBefore('\n').trim())?.groupValues?.get(1)
            if (group != null && Regex("(?<![a-z0-9])$group(?![a-z0-9])").containsMatchIn(a)) score += 3
            SOURCES.firstOrNull { Regex(it).containsMatchIn(b) }?.let { if (Regex(it).containsMatchIn(a)) score += 2 }
            RES.firstOrNull { it in b }?.let { if (it in a) score += 1 }
            return score
        }
    }
}
