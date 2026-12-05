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
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * AllDebrid API v4 (https://api.alldebrid.com), signed in with AllDebrid's PIN flow: the user approves
 * Cinemora on alldebrid.com and the app receives an API key, stored Keystore-encrypted and sent only as a
 * header. AllDebrid no longer reports which torrents are cached, so streams aren't marked ⚡ for it.
 */
class AllDebrid(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val host: String = "https://api.alldebrid.com",
    private val pollMs: Long = 3000,
) : DebridService {
    override val id = "ad"
    override val name = "AllDebrid"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _account = MutableStateFlow<DebridAccount>(
        if (secrets.get(K_KEY) != null) DebridAccount.Connected(null, viaApiToken = true) else DebridAccount.Disconnected
    )
    override val account: StateFlow<DebridAccount> = _account

    data class Pin(val pin: String, val check: String, val userUrl: String, val expiresIn: Int)

    suspend fun startPin(): Pin {
        val d = call(Request.Builder().url("$host/v4/pin/get?agent=$AGENT"), key = null) as? JsonObject ?: throw DebridException("AllDebrid didn't start the sign-in")
        return Pin(d.str("pin") ?: throw DebridException("AllDebrid didn't give a code"), d.str("check") ?: "", d.str("user_url") ?: "https://alldebrid.com/pin/", d.int("expires_in") ?: 600)
    }

    /** True once the user approved the PIN; the key is then verified and kept. */
    suspend fun checkPin(p: Pin): Boolean {
        val form = FormBody.Builder().add("pin", p.pin).add("check", p.check).add("agent", AGENT).build()
        val d = call(Request.Builder().url("$host/v4/pin/check").post(form), key = null) as? JsonObject ?: return false
        if (d.bool("activated") != true) return false
        connect(d.str("apikey") ?: return false)
        return true
    }

    /** Uses an API key made at alldebrid.com → API keys. */
    suspend fun connect(key: String) {
        val clean = key.trim()
        if (clean.length < 10 || clean.any { it.isWhitespace() }) throw DebridException("That doesn't look like an AllDebrid API key")
        val user = parseUser(call(Request.Builder().url("$host/v4/user?agent=$AGENT"), clean))
        secrets.put(K_KEY, clean)
        _account.value = DebridAccount.Connected(user, viaApiToken = true)
    }

    fun signOut() { secrets.remove(K_KEY); _account.value = DebridAccount.Disconnected }

    suspend fun refreshUser(): DebridUser {
        val user = parseUser(call(Request.Builder().url("$host/v4/user?agent=$AGENT")))
        _account.value = DebridAccount.Connected(user, viaApiToken = true)
        return user
    }

    override suspend fun resolveTorrent(
        infoHash: String,
        fileIdx: Int?,
        filename: String?,
        episode: Pair<Int, Int>?,
        onProgress: (ResolveProgress) -> Unit,
    ): String {
        onProgress(ResolveProgress.Adding)
        val up = call(Request.Builder().url("$host/v4/magnet/upload?agent=$AGENT").post(FormBody.Builder().add("magnets[]", "magnet:?xt=urn:btih:$infoHash").build())) as? JsonObject
        val m = (up?.get("magnets") as? JsonArray)?.firstOrNull() as? JsonObject ?: throw DebridException("AllDebrid didn't accept the torrent")
        (m["error"] as? JsonObject)?.str("message")?.let { throw DebridException("AllDebrid: $it") }
        val magnetId = m.long("id") ?: throw DebridException("AllDebrid didn't accept the torrent")
        try {
            while (true) {
                val st = call(Request.Builder().url("$host/v4.1/magnet/status?agent=$AGENT&id=$magnetId")) as? JsonObject
                val mm = (st?.get("magnets") as? JsonObject) ?: ((st?.get("magnets") as? JsonArray)?.firstOrNull() as? JsonObject) ?: throw DebridException("AllDebrid lost track of the torrent")
                val code = mm.int("statusCode") ?: 0
                if (code == 4) break
                if (code > 4) throw DebridException("AllDebrid couldn't fetch this torrent (${mm.str("status") ?: "error"})")
                val size = mm.long("size") ?: 0
                val pct = if (size > 0) ((mm.long("downloaded") ?: 0) * 100 / size).toInt() else 0
                onProgress(ResolveProgress.Downloading(if (code == 1) "downloading" else (mm.str("status") ?: "queued").lowercase(), pct))
                delay(pollMs)
            }
            val filesData = call(Request.Builder().url("$host/v4/magnet/files?agent=$AGENT").post(FormBody.Builder().add("id[]", magnetId.toString()).build())) as? JsonObject
            val entry = (filesData?.get("magnets") as? JsonArray)?.firstOrNull() as? JsonObject
            val flat = flatten((entry?.get("files") as? JsonArray).orEmpty(), "")
            if (flat.isEmpty()) throw DebridException("No video file found in this torrent")
            val files = flat.mapIndexed { i, (path, size, _) -> DebridFile(i, path, size) }
            val pick = DebridFiles.pick(files, fileIdx, filename, episode) { it } ?: throw DebridException("No video file found in this torrent")
            val link = flat[pick.id].third
            val un = call(Request.Builder().url("$host/v4/link/unlock?agent=$AGENT&link=${URLEncoder.encode(link, "UTF-8")}")) as? JsonObject
            return un?.str("link")?.takeIf { it.startsWith("http") } ?: throw DebridException("AllDebrid didn't return a link")
        } catch (e: DebridException) {
            runCatching { call(Request.Builder().url("$host/v4/magnet/delete?agent=$AGENT&id=$magnetId")) }
            throw e
        }
    }

    /** AllDebrid's file tree ({n, s, l, e}) as (path, size, link), files only. */
    private fun flatten(nodes: List<JsonElement>, prefix: String): List<Triple<String, Long, String>> = nodes.flatMap { e ->
        val o = e as? JsonObject ?: return@flatMap emptyList()
        val n = o.str("n").orEmpty()
        val children = o["e"] as? JsonArray
        if (children != null) flatten(children, "$prefix$n/")
        else o.str("l")?.let { listOf(Triple("$prefix$n", o.long("s") ?: 0, it)) }.orEmpty()
    }

    private suspend fun call(builder: Request.Builder, key: String? = secrets.get(K_KEY) ?: ""): JsonElement? {
        val req = builder.apply { if (!key.isNullOrEmpty()) header("Authorization", "Bearer $key") }.build()
        val (code, text) = withContext(Dispatchers.IO) {
            try { http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") } }
            catch (e: IOException) { throw DebridException("Couldn't reach AllDebrid. Check your connection.") }
        }
        val env = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        if (env?.str("status") != "success") {
            val err = env?.get("error") as? JsonObject
            val ec = err?.str("code").orEmpty()
            if (code == 401 || ec.startsWith("AUTH_")) {
                if (key == secrets.get(K_KEY) && key != null) signOut()
                throw DebridException("AllDebrid rejected the sign-in. Connect it again in Settings → AllDebrid.", 401)
            }
            throw DebridException(err?.str("message")?.let { "AllDebrid: $it" } ?: "AllDebrid error (HTTP $code)", code)
        }
        return env["data"]
    }

    private fun parseUser(data: JsonElement?): DebridUser {
        val u = (data as? JsonObject)?.get("user") as? JsonObject ?: throw DebridException("Unexpected response from AllDebrid")
        val premium = u.bool("isPremium") == true
        val until = u.long("premiumUntil")?.takeIf { it > 0 }?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it * 1000)) }
        return DebridUser(u.str("username") ?: "AllDebrid user", premium, until, u.int("fidelityPoints"), if (premium) "Premium" else "Free")
    }

    private companion object {
        const val K_KEY = "ad_key"
        /** AllDebrid asks every app to name itself; this is not a secret. */
        const val AGENT = "cinemora"
    }
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull
private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
