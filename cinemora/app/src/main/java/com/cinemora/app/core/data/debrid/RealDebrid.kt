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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class DebridException(message: String, val code: Int = 0) : IOException(message)

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSeconds: Int,
    val expiresAtMs: Long,
)

data class DebridUser(val username: String, val premium: Boolean, val expiration: String?, val points: Int?)

sealed interface DebridAccount {
    data object Disconnected : DebridAccount
    data class Connected(val user: DebridUser?, val viaApiToken: Boolean) : DebridAccount
}

data class RdFile(val id: Int, val path: String, val bytes: Long, val selected: Boolean)
data class RdTorrent(
    val id: String,
    val filename: String,
    val status: String,
    val progress: Int,
    val files: List<RdFile>,
    val links: List<String>,
)

/** How a torrent resolution is going, shown to the user while they wait. */
sealed interface ResolveProgress {
    data object Adding : ResolveProgress
    data class Downloading(val status: String, val percent: Int) : ResolveProgress
}

/**
 * Real-Debrid REST API (https://api.real-debrid.com). Sign-in uses the documented device-code flow with
 * Real-Debrid's public client id for open-source apps, so the user's password never touches this app.
 * Tokens are kept in [SecretStore] (Keystore-encrypted) and never logged.
 */
class RealDebrid(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    host: String = "https://api.real-debrid.com",
    private val pollMs: Long = 3000,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val oauth = "$host/oauth/v2"
    private val api = "$host/rest/1.0"

    private val _account = MutableStateFlow<DebridAccount>(
        if (secrets.get(K_ACCESS) != null) DebridAccount.Connected(null, secrets.get(K_REFRESH) == null) else DebridAccount.Disconnected
    )
    val account: StateFlow<DebridAccount> = _account
    val isConnected get() = _account.value is DebridAccount.Connected

    // ---------- sign-in ----------

    suspend fun startDeviceLogin(): DeviceCode {
        val o = getJson("$oauth/device/code?client_id=$OPEN_SOURCE_CLIENT_ID&new_credentials=yes", auth = false)
        return DeviceCode(
            deviceCode = o.str("device_code") ?: throw DebridException("Real-Debrid didn't return a code"),
            userCode = o.str("user_code") ?: throw DebridException("Real-Debrid didn't return a code"),
            verificationUrl = o.str("verification_url") ?: "https://real-debrid.com/device",
            intervalSeconds = (o.int("interval") ?: 5).coerceIn(2, 30),
            expiresAtMs = System.currentTimeMillis() + (o.int("expires_in") ?: 600) * 1000L,
        )
    }

    /** Waits until the user approves the code on real-debrid.com/device. Cancel the coroutine to stop. */
    suspend fun completeDeviceLogin(code: DeviceCode) {
        var creds: JsonObject? = null
        while (creds == null) {
            if (System.currentTimeMillis() > code.expiresAtMs) throw DebridException("The code expired. Start again.")
            delay(minOf(code.intervalSeconds * 1000L, pollMs))
            creds = try {
                getJson("$oauth/device/credentials?client_id=$OPEN_SOURCE_CLIENT_ID&code=${code.deviceCode}", auth = false)
                    .takeIf { it.str("client_secret") != null }
            } catch (e: DebridException) {
                if (e.code in 400..499) null else throw e // 403 until the user approves
            }
        }
        val clientId = creds.str("client_id")!!
        val clientSecret = creds.str("client_secret")!!
        val token = postForm("$oauth/token", mapOf(
            "client_id" to clientId, "client_secret" to clientSecret,
            "code" to code.deviceCode, "grant_type" to DEVICE_GRANT,
        ), auth = false)
        secrets.put(K_CLIENT_ID, clientId)
        secrets.put(K_CLIENT_SECRET, clientSecret)
        storeToken(token)
        _account.value = DebridAccount.Connected(null, viaApiToken = false)
        refreshUser()
    }

    /** Alternative sign-in: the private token from real-debrid.com/apitoken. Verified before it is saved. */
    suspend fun useApiToken(token: String) {
        val clean = token.trim()
        if (clean.length < 20 || clean.any { it.isWhitespace() }) throw DebridException("That doesn't look like a Real-Debrid API token")
        val user = parseUser(getJson("$api/user", bearer = clean))
        secrets.put(K_ACCESS, clean)
        listOf(K_REFRESH, K_CLIENT_ID, K_CLIENT_SECRET, K_EXPIRES).forEach(secrets::remove)
        _account.value = DebridAccount.Connected(user, viaApiToken = true)
    }

    fun signOut() {
        listOf(K_ACCESS, K_REFRESH, K_CLIENT_ID, K_CLIENT_SECRET, K_EXPIRES).forEach(secrets::remove)
        _account.value = DebridAccount.Disconnected
    }

    suspend fun refreshUser(): DebridUser {
        val user = parseUser(getJson("$api/user"))
        _account.value = DebridAccount.Connected(user, viaApiToken = secrets.get(K_REFRESH) == null)
        return user
    }

    // ---------- links & torrents ----------

    /** Turns a hoster link or a Real-Debrid file link into a direct, streamable URL. */
    suspend fun unrestrict(link: String): String =
        postForm("$api/unrestrict/link", mapOf("link" to link)).str("download") ?: throw DebridException("Real-Debrid didn't return a link")

    suspend fun torrents(): List<RdTorrent> =
        (parse(request(Request.Builder().url("$api/torrents?limit=100"))) as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.let(::parseTorrent) }

    suspend fun torrentInfo(id: String): RdTorrent = parseTorrent(getJson("$api/torrents/info/$id"))

    suspend fun deleteTorrent(id: String) { request(Request.Builder().url("$api/torrents/delete/$id").delete()) }

    /**
     * Adds a torrent (by info hash) to the user's Real-Debrid account, selects the wanted file, waits while
     * Real-Debrid fetches it and returns a direct link. Nothing is downloaded to the phone.
     * [fileIdx] is the add-on's 0-based index into the torrent's files; [episode] helps when it is missing.
     */
    suspend fun resolveTorrent(
        infoHash: String,
        fileIdx: Int?,
        filename: String?,
        episode: Pair<Int, Int>?,
        onProgress: (ResolveProgress) -> Unit,
    ): String {
        onProgress(ResolveProgress.Adding)
        val magnet = "magnet:?xt=urn:btih:$infoHash"
        val id = postForm("$api/torrents/addMagnet", mapOf("magnet" to magnet)).str("id") ?: throw DebridException("Real-Debrid didn't accept the torrent")
        var info = torrentInfo(id)
        var waited = 0
        while (info.status == "magnet_conversion" && waited < 60) { delay(pollMs); waited += 2; info = torrentInfo(id) }
        if (info.status in FAILED) throw DebridException("Real-Debrid couldn't fetch this torrent (${info.status})")

        val wanted = pickFile(info.files, fileIdx, filename, episode) ?: throw DebridException("No video file found in this torrent")
        if (info.status == "waiting_files_selection" || info.files.none { it.selected }) {
            postForm("$api/torrents/selectFiles/$id", mapOf("files" to wanted.id.toString()), expectEmpty = true)
            info = torrentInfo(id)
        }
        while (info.status != "downloaded") {
            if (info.status in FAILED) throw DebridException("Real-Debrid couldn't fetch this torrent (${info.status})")
            onProgress(ResolveProgress.Downloading(info.status, info.progress))
            delay(pollMs)
            info = torrentInfo(id)
        }
        // Real-Debrid returns one link per selected file, in file order.
        val selected = info.files.filter { it.selected }
        val index = selected.indexOfFirst { it.id == wanted.id }.takeIf { it >= 0 } ?: 0
        val link = info.links.getOrNull(index) ?: info.links.firstOrNull() ?: throw DebridException("Real-Debrid has no link for this file")
        return unrestrict(link)
    }

    // ---------- plumbing ----------

    private fun storeToken(o: JsonObject) {
        secrets.put(K_ACCESS, o.str("access_token") ?: throw DebridException("Sign-in failed"))
        o.str("refresh_token")?.let { secrets.put(K_REFRESH, it) }
        secrets.put(K_EXPIRES, (System.currentTimeMillis() + (o.int("expires_in") ?: 3600) * 1000L).toString())
    }

    /** OAuth tokens last about an hour; refresh with the stored client credentials when needed. */
    private suspend fun accessToken(forceRefresh: Boolean = false): String {
        val access = secrets.get(K_ACCESS) ?: throw DebridException("Not signed in to Real-Debrid", 401)
        val refresh = secrets.get(K_REFRESH) ?: return access // API token: doesn't expire
        val expires = secrets.get(K_EXPIRES)?.toLongOrNull() ?: 0
        if (!forceRefresh && System.currentTimeMillis() < expires - 60_000) return access
        val token = postForm("$oauth/token", mapOf(
            "client_id" to (secrets.get(K_CLIENT_ID) ?: ""), "client_secret" to (secrets.get(K_CLIENT_SECRET) ?: ""),
            "code" to refresh, "grant_type" to DEVICE_GRANT,
        ), auth = false)
        storeToken(token)
        return secrets.get(K_ACCESS)!!
    }

    private suspend fun getJson(url: String, auth: Boolean = true, bearer: String? = null): JsonObject =
        parse(request(Request.Builder().url(url), auth, bearer)) as? JsonObject ?: throw DebridException("Unexpected response from Real-Debrid")

    private suspend fun postForm(url: String, fields: Map<String, String>, auth: Boolean = true, expectEmpty: Boolean = false): JsonObject {
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val text = request(Request.Builder().url(url).post(body), auth)
        if (expectEmpty || text.isBlank()) return JsonObject(emptyMap())
        return parse(text) as? JsonObject ?: throw DebridException("Unexpected response from Real-Debrid")
    }

    private suspend fun request(builder: Request.Builder, auth: Boolean = true, bearer: String? = null, retried: Boolean = false): String {
        val token = bearer ?: if (auth) accessToken() else null
        val req = builder.apply { if (token != null) header("Authorization", "Bearer $token") }.build()
        val (code, text) = withContext(Dispatchers.IO) {
            http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") }
        }
        if (code == 401 && auth && bearer == null && !retried && secrets.get(K_REFRESH) != null) {
            accessToken(forceRefresh = true)
            return request(builder, auth, null, retried = true)
        }
        if (code !in 200..299) {
            val err = runCatching { (parse(text) as? JsonObject)?.str("error") }.getOrNull()
            if (code == 401 && auth && bearer == null) signOut()
            throw DebridException(friendly(code, err), code)
        }
        return text
    }

    private fun friendly(code: Int, err: String?) = when {
        code == 401 -> "Real-Debrid sign-in expired. Sign in again in Settings."
        code == 403 && err == "permission_denied" -> "Real-Debrid refused this: a premium account is needed."
        code == 503 || err == "hoster_unavailable" -> "Real-Debrid can't reach that host right now."
        err == "infringing_file" -> "Real-Debrid has blocked this file."
        err == "too_many_active_downloads" -> "Too many active Real-Debrid downloads. Remove some in your account."
        err != null -> "Real-Debrid: ${err.replace('_', ' ')}"
        else -> "Real-Debrid error (HTTP $code)"
    }

    private fun parse(text: String): JsonElement = json.parseToJsonElement(text)

    private fun parseUser(o: JsonObject) = DebridUser(
        username = o.str("username") ?: "Real-Debrid user",
        premium = o.str("type") == "premium",
        expiration = o.str("expiration")?.take(10),
        points = o.int("points"),
    )

    private fun parseTorrent(o: JsonObject) = RdTorrent(
        id = o.str("id").orEmpty(),
        filename = o.str("filename").orEmpty(),
        status = o.str("status").orEmpty(),
        progress = (o["progress"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0,
        files = (o["files"] as? JsonArray).orEmpty().mapNotNull { f ->
            (f as? JsonObject)?.let {
                RdFile(it.int("id") ?: return@mapNotNull null, it.str("path").orEmpty(), (it["bytes"] as? JsonPrimitive)?.longOrNull ?: 0, it.int("selected") == 1)
            }
        },
        links = (o["links"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
    )

    companion object {
        /** Real-Debrid's published client id for open-source apps (not a secret). */
        const val OPEN_SOURCE_CLIENT_ID = "X3UL5NL4I3OLA"
        private const val DEVICE_GRANT = "http://oauth.net/grant_type/device/1.0"
        private val FAILED = setOf("magnet_error", "error", "virus", "dead")
        private const val K_ACCESS = "rd_access"
        private const val K_REFRESH = "rd_refresh"
        private const val K_CLIENT_ID = "rd_client_id"
        private const val K_CLIENT_SECRET = "rd_client_secret"
        private const val K_EXPIRES = "rd_expires"
        private val VIDEO = Regex("\\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv|mpg|mpeg)$", RegexOption.IGNORE_CASE)

        /** Picks the file to stream: the add-on's index, then a filename or SxxEyy match, then the largest video. */
        fun pickFile(files: List<RdFile>, fileIdx: Int?, filename: String?, episode: Pair<Int, Int>?): RdFile? {
            val videos = files.filter { VIDEO.containsMatchIn(it.path) }.ifEmpty { files }
            if (filename != null) videos.firstOrNull { it.path.substringAfterLast('/').equals(filename, ignoreCase = true) }?.let { return it }
            if (fileIdx != null) files.firstOrNull { it.id == fileIdx + 1 }?.takeIf { VIDEO.containsMatchIn(it.path) }?.let { return it }
            if (episode != null) {
                val (s, e) = episode
                val re = Regex("(?i)(s0*${s}[ ._-]*e0*${e}(?!\\d))|(\\b0*${s}x0*${e}(?!\\d))")
                videos.filter { re.containsMatchIn(it.path) }.maxByOrNull { it.bytes }?.let { return it }
            }
            return videos.maxByOrNull { it.bytes }
        }
    }
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
