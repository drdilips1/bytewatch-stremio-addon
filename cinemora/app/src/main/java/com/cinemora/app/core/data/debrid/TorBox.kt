package com.cinemora.app.core.data.debrid

import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * TorBox API v1 (https://api.torbox.app/v1/api), signed in with the user's API key from TorBox settings.
 * The key is stored Keystore-encrypted and never logged. Unlike Real-Debrid, TorBox can report whether a
 * torrent is already cached, so streams can be marked before the user picks one.
 */
class TorBox(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    host: String = "https://api.torbox.app",
    private val pollMs: Long = 3000,
) : DebridService {
    override val id = "tb"
    override val name = "TorBox"
    private val api = "$host/v1/api"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _account = MutableStateFlow<DebridAccount>(
        if (secrets.get(K_KEY) != null) DebridAccount.Connected(null, viaApiToken = true) else DebridAccount.Disconnected
    )
    override val account: StateFlow<DebridAccount> = _account

    /** Verifies the key with TorBox before saving it. */
    suspend fun connect(key: String) {
        val clean = key.trim()
        if (clean.length < 16 || clean.any { it.isWhitespace() }) throw DebridException("That doesn't look like a TorBox API key")
        val user = parseUser(call(Request.Builder().url("$api/user/me"), clean))
        secrets.put(K_KEY, clean)
        _account.value = DebridAccount.Connected(user, viaApiToken = true)
    }

    fun signOut() { secrets.remove(K_KEY); _account.value = DebridAccount.Disconnected }

    suspend fun refreshUser(): DebridUser {
        val user = parseUser(call(Request.Builder().url("$api/user/me")))
        _account.value = DebridAccount.Connected(user, viaApiToken = true)
        return user
    }

    override suspend fun cachedHashes(hashes: List<String>): Set<String> {
        val out = HashSet<String>()
        for (chunk in hashes.map { it.lowercase() }.distinct().chunked(90)) {
            val data = call(Request.Builder().url("$api/torrents/checkcached?hash=${chunk.joinToString(",")}&format=list&list_files=false"))
            // format=list gives [{hash, name, size}]; tolerate the object form ({hash: {...}}) too.
            when (data) {
                is JsonArray -> data.forEach { (it as? JsonObject)?.str("hash")?.let { h -> out += h.lowercase() } }
                is JsonObject -> data.keys.forEach { out += it.lowercase() }
                else -> Unit
            }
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
        onProgress(ResolveProgress.Adding)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("magnet", "magnet:?xt=urn:btih:$infoHash")
            .addFormDataPart("seed", "3")          // don't seed from the user's account
            .addFormDataPart("allow_zip", "false")
            .build()
        val created = call(Request.Builder().url("$api/torrents/createtorrent").post(body)) as? JsonObject
        val torrentId = created?.int("torrent_id") ?: throw DebridException("TorBox didn't accept the torrent")
        try {
            var t = info(torrentId)
            while (!t.ready) {
                if (t.failed) throw DebridException("TorBox couldn't fetch this torrent (${t.state})")
                onProgress(ResolveProgress.Downloading(if (t.state.startsWith("download", true)) "downloading" else t.state, t.percent))
                delay(pollMs)
                t = info(torrentId)
            }
            val file = DebridFiles.pick(t.files, fileIdx, filename, episode) { it } // TorBox file ids follow torrent order from 0
                ?: throw DebridException("No video file found in this torrent")
            val key = secrets.get(K_KEY) ?: throw DebridException("Not signed in to TorBox", 401)
            val link = call(Request.Builder().url("$api/torrents/requestdl?token=$key&torrent_id=$torrentId&file_id=${file.id}&redirect=false"))
            return (link as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("http") }
                ?: throw DebridException("TorBox didn't return a link")
        } catch (e: DebridException) {
            runCatching { delete(torrentId) } // don't leave failed torrents in the user's account
            throw e
        }
    }

    private class Info(val state: String, val percent: Int, val ready: Boolean, val failed: Boolean, val files: List<DebridFile>)

    private suspend fun info(torrentId: Int): Info {
        val data = call(Request.Builder().url("$api/torrents/mylist?id=$torrentId&bypass_cache=true"))
        val o = (data as? JsonObject) ?: (data as? JsonArray)?.firstOrNull() as? JsonObject ?: throw DebridException("TorBox lost track of the torrent")
        val state = o.str("download_state").orEmpty()
        val progress = (o["progress"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
        val files = (o["files"] as? JsonArray).orEmpty().mapNotNull { f ->
            (f as? JsonObject)?.let { DebridFile(it.int("id") ?: return@mapNotNull null, it.str("name") ?: it.str("short_name").orEmpty(), it.long("size") ?: 0) }
        }
        val ready = (o.bool("download_present") == true || o.bool("download_finished") == true ||
            state.lowercase() in setOf("cached", "completed", "uploading", "seeding")) && files.isNotEmpty()
        val failed = state.lowercase().let { it == "error" || it.startsWith("failed") || "stalled" in it && o.bool("active") == false }
        return Info(state, (if (progress <= 1.0) progress * 100 else progress).toInt().coerceIn(0, 100), ready, failed, files)
    }

    private suspend fun delete(torrentId: Int) {
        val body = """{"torrent_id":$torrentId,"operation":"delete","all":false}""".toRequestBody(JSON_TYPE)
        call(Request.Builder().url("$api/torrents/controltorrent").post(body))
    }

    /** Calls the API and returns the envelope's `data`, or throws with TorBox's own explanation. */
    private suspend fun call(builder: Request.Builder, key: String? = null): JsonElement? {
        val token = key ?: secrets.get(K_KEY) ?: throw DebridException("Not signed in to TorBox", 401)
        val req = builder.header("Authorization", "Bearer $token").build()
        val (code, text) = withContext(Dispatchers.IO) { http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") } }
        val env = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        if (code !in 200..299 || env?.bool("success") == false) {
            val err = env?.str("error")
            if (code == 401 || err == "AUTH_ERROR" || err == "BAD_TOKEN") {
                if (key == null) signOut()
                throw DebridException("TorBox rejected the API key. Check it in Settings → TorBox.", 401)
            }
            throw DebridException(env?.str("detail")?.let { "TorBox: $it" } ?: "TorBox error (HTTP $code)", code)
        }
        return env?.get("data")
    }

    private fun parseUser(data: JsonElement?): DebridUser {
        val o = data as? JsonObject ?: throw DebridException("Unexpected response from TorBox")
        val plan = o.int("plan") ?: 0
        return DebridUser(
            username = o.str("email") ?: "TorBox user",
            premium = plan > 0,
            expiration = if (plan > 0) o.str("premium_expires_at")?.take(10) else null,
            points = null,
            plan = PLANS[plan] ?: "Plan $plan",
        )
    }

    companion object {
        private const val K_KEY = "tb_key"
        private val JSON_TYPE = "application/json".toMediaType()
        private val PLANS = mapOf(0 to "Free", 1 to "Essential", 2 to "Pro", 3 to "Standard")
    }
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull
