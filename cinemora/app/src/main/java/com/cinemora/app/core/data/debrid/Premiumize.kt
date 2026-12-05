package com.cinemora.app.core.data.debrid

import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Premiumize.me API (https://www.premiumize.me/api), signed in with the user's API key from their account
 * page. The key is stored Keystore-encrypted and never logged. Premiumize reports which torrents are cached,
 * so cached streams are marked ⚡ and one-tap Play can choose them.
 */
class Premiumize(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    host: String = "https://www.premiumize.me",
    private val pollMs: Long = 3000,
) : DebridService {
    override val id = "pm"
    override val name = "Premiumize"
    private val api = "$host/api"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _account = MutableStateFlow<DebridAccount>(
        if (secrets.get(K_KEY) != null) DebridAccount.Connected(null, viaApiToken = true) else DebridAccount.Disconnected
    )
    override val account: StateFlow<DebridAccount> = _account

    suspend fun connect(key: String) {
        val clean = key.trim()
        if (clean.length < 10 || clean.any { it.isWhitespace() }) throw DebridException("That doesn't look like a Premiumize API key")
        val user = parseUser(get("account/info", emptyList(), clean))
        secrets.put(K_KEY, clean)
        _account.value = DebridAccount.Connected(user, viaApiToken = true)
    }

    fun signOut() { secrets.remove(K_KEY); _account.value = DebridAccount.Disconnected }

    suspend fun refreshUser(): DebridUser {
        val user = parseUser(get("account/info", emptyList()))
        _account.value = DebridAccount.Connected(user, viaApiToken = true)
        return user
    }

    override suspend fun cachedHashes(hashes: List<String>): Set<String> {
        val out = HashSet<String>()
        for (chunk in hashes.map { it.lowercase() }.distinct().chunked(80)) {
            val r = post("cache/check", chunk.map { "items[]" to it })
            val flags = (r["response"] as? JsonArray).orEmpty()
            chunk.forEachIndexed { i, h -> if ((flags.getOrNull(i) as? JsonPrimitive)?.booleanOrNull == true) out += h }
        }
        return out
    }

    override suspend fun resolveTorrent(
        infoHash: String,
        fileIdx: Int?,
        filename: String?,
        episode: Pair<Int, Int>?,
        onProgress: (ResolveProgress) -> Unit,
    ): String {
        val magnet = "magnet:?xt=urn:btih:$infoHash"
        onProgress(ResolveProgress.Adding)
        directLink(magnet, fileIdx, filename, episode)?.let { return it }
        // Not cached: have Premiumize fetch it, then ask again.
        val created = post("transfer/create", listOf("src" to magnet))
        val transferId = created.str("id") ?: throw DebridException("Premiumize didn't accept the torrent")
        try {
            while (true) {
                val t = (post("transfer/list", emptyList())["transfers"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.firstOrNull { it.str("id") == transferId }
                    ?: throw DebridException("Premiumize lost track of the torrent")
                when (t.str("status")) {
                    "finished", "seeding" -> break
                    "error", "deleted", "banned", "timeout" -> throw DebridException("Premiumize couldn't fetch this torrent (${t.str("message") ?: t.str("status")})")
                }
                val pct = (((t["progress"] as? JsonPrimitive)?.doubleOrNull ?: 0.0) * 100).toInt().coerceIn(0, 100)
                onProgress(ResolveProgress.Downloading(if (t.str("status") == "running") "downloading" else t.str("status") ?: "queued", pct))
                delay(pollMs)
            }
            return directLink(magnet, fileIdx, filename, episode) ?: throw DebridException("Premiumize finished but gave no link")
        } catch (e: DebridException) {
            runCatching { post("transfer/delete", listOf("id" to transferId)) }
            throw e
        }
    }

    /** The file's link if Premiumize has the torrent cached, else null. */
    private suspend fun directLink(magnet: String, fileIdx: Int?, filename: String?, episode: Pair<Int, Int>?): String? {
        val r = runCatching { post("transfer/directdl", listOf("src" to magnet)) }.getOrElse { e ->
            if (e is DebridException && e.code == 401) throw e else return null
        }
        val content = (r["content"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        if (content.isEmpty()) return null
        val files = content.mapIndexed { i, o -> DebridFile(i, o.str("path").orEmpty(), (o["size"] as? JsonPrimitive)?.longOrNull ?: 0) }
        val pick = DebridFiles.pick(files, fileIdx, filename, episode) { it } ?: return null
        return content[pick.id].str("link")?.takeIf { it.startsWith("http") }
    }

    private suspend fun get(path: String, params: List<Pair<String, String>>, key: String? = null): JsonObject {
        val url = "$api/$path".toHttpUrl().newBuilder().apply {
            addQueryParameter("apikey", key ?: secrets.get(K_KEY) ?: throw DebridException("Not signed in to Premiumize", 401))
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        return send(Request.Builder().url(url), key == null)
    }

    /** POST with the key in the form body, so it never appears in an address. */
    private suspend fun post(path: String, params: List<Pair<String, String>>): JsonObject {
        val key = secrets.get(K_KEY) ?: throw DebridException("Not signed in to Premiumize", 401)
        val form = FormBody.Builder().add("apikey", key).apply { params.forEach { (k, v) -> add(k, v) } }.build()
        return send(Request.Builder().url("$api/$path").post(form), true)
    }

    private suspend fun send(b: Request.Builder, saved: Boolean): JsonObject {
        val (code, text) = withContext(Dispatchers.IO) {
            try { http.newCall(b.build()).execute().use { it.code to (it.body?.string() ?: "") } }
            catch (e: IOException) { throw DebridException("Couldn't reach Premiumize. Check your connection.") }
        }
        val o = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        if (code == 401 || o?.str("message")?.contains("auth", ignoreCase = true) == true && o.str("status") == "error") {
            if (saved) signOut()
            throw DebridException("Premiumize rejected the API key. Check it in Settings → Premiumize.", 401)
        }
        if (o == null || o.str("status") != "success") throw DebridException(o?.str("message")?.let { "Premiumize: $it" } ?: "Premiumize error (HTTP $code)", code)
        return o
    }

    private fun parseUser(o: JsonObject): DebridUser {
        val until = (o["premium_until"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }
        return DebridUser(
            username = o.str("customer_id")?.let { "Customer $it" } ?: "Premiumize user",
            premium = until != null && until * 1000 > System.currentTimeMillis(),
            expiration = until?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it * 1000)) },
            points = null,
            plan = if (until != null) "Premium" else "Free",
        )
    }

    private companion object { const val K_KEY = "pm_key" }
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
