package com.cinemora.app.core.data.addons

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.network.getText
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import java.io.IOException

/** An add-on the user installed, by the URL of its manifest. */
@Entity(tableName = "addons")
data class AddonEntry(
    @PrimaryKey val manifestUrl: String,
    val manifestJson: String,
    val position: Int,
    val enabled: Boolean,
    val installedAt: Long,
)

@Dao
interface AddonDao {
    @Query("SELECT * FROM addons ORDER BY position, installedAt")
    fun all(): Flow<List<AddonEntry>>

    @Query("SELECT * FROM addons WHERE manifestUrl = :url")
    suspend fun get(url: String): AddonEntry?

    @Query("SELECT COALESCE(MAX(position), -1) FROM addons")
    suspend fun maxPosition(): Int

    @Upsert
    suspend fun upsert(entry: AddonEntry)

    @Upsert
    suspend fun upsertAll(entries: List<AddonEntry>)

    @Query("DELETE FROM addons WHERE manifestUrl = :url")
    suspend fun delete(url: String)
}

data class AddonResource(val name: String, val types: List<String>?, val idPrefixes: List<String>?)

data class AddonManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String?,
    val logo: String?,
    val types: List<String>,
    val idPrefixes: List<String>?,
    val resources: List<AddonResource>,
    val configurable: Boolean,
) {
    /** Whether this add-on offers [resource] (e.g. "stream") for this type and id, per the Stremio protocol. */
    fun serves(resource: String, type: String, id: String): Boolean {
        val r = resources.firstOrNull { it.name == resource } ?: return false
        val types = r.types ?: this.types
        val prefixes = r.idPrefixes ?: idPrefixes
        return type in types && (prefixes.isNullOrEmpty() || prefixes.any { id.startsWith(it) })
    }
    val resourceNames get() = resources.map { it.name }
}

data class Addon(val entry: AddonEntry, val manifest: AddonManifest) {
    val url get() = entry.manifestUrl
    /** Base for resource requests: the manifest URL without "/manifest.json". */
    val base get() = url.removeSuffix("/manifest.json").trimEnd('/')
}

data class StreamSubtitle(val url: String, val lang: String?)

/** One playable option from an add-on. Exactly one of url / infoHash / externalUrl / ytId is usually set. */
data class AddonStream(
    val addonName: String,
    val name: String?,
    val description: String?,
    val url: String?,
    val infoHash: String?,
    val fileIdx: Int?,
    val filename: String?,
    val externalUrl: String?,
    val ytId: String?,
    val headers: Map<String, String>,
    val subtitles: List<StreamSubtitle>,
) {
    val label: String get() = name?.replace('\n', ' ')?.trim().orEmpty().ifEmpty { addonName }
}

/** Streams from one add-on: loading, failed or done. */
data class AddonStreams(val addonName: String, val loading: Boolean, val streams: List<AddonStream> = emptyList(), val error: String? = null)

class AddonRepository(private val dao: AddonDao, private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val addons: Flow<List<Addon>> = dao.all().map { list -> list.mapNotNull { e -> runCatching { Addon(e, parseManifest(e.manifestJson)) }.getOrNull() } }

    /** Accepts stremio:// links, base URLs and full manifest URLs. Returns the manifest URL. */
    fun normalise(input: String): String {
        var u = input.trim()
        if (u.isEmpty()) throw IOException("Paste the add-on's URL")
        if (u.startsWith("stremio://", ignoreCase = true)) u = "https://" + u.substring("stremio://".length)
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) u = "https://$u"
        u = u.substringBefore('#')
        if (!u.substringBefore('?').endsWith("/manifest.json")) u = u.trimEnd('/') + "/manifest.json"
        return u
    }

    /** Fetches and validates the manifest, then installs (or updates) the add-on. */
    suspend fun install(input: String): AddonManifest {
        val url = normalise(input)
        val text = try { http.getText(url) } catch (e: IOException) { throw IOException("Couldn't reach the add-on (${e.message})") }
        val manifest = try { parseManifest(text) } catch (e: Exception) { throw IOException("That URL isn't a Stremio add-on manifest") }
        val existing = dao.get(url)
        dao.upsert(AddonEntry(url, text, existing?.position ?: (dao.maxPosition() + 1), existing?.enabled ?: true, existing?.installedAt ?: System.currentTimeMillis()))
        return manifest
    }

    suspend fun remove(url: String) = dao.delete(url)

    suspend fun setEnabled(url: String, enabled: Boolean) { dao.get(url)?.let { dao.upsert(it.copy(enabled = enabled)) } }

    /** Moves an add-on up (-1) or down (+1); streams are listed in this order. */
    suspend fun move(url: String, by: Int) {
        val list = addons.first().map { it.entry }.toMutableList()
        val i = list.indexOfFirst { it.manifestUrl == url }
        val j = i + by
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        dao.upsertAll(list.mapIndexed { n, e -> e.copy(position = n) })
    }

    /**
     * Asks every enabled add-on that serves streams for this title, in parallel. Each add-on's result is
     * emitted as it arrives, so fast add-ons show up without waiting for slow ones.
     */
    fun streams(type: TitleType, videoId: String): Flow<List<AddonStreams>> = channelFlow {
        val targets = addons.first().filter { it.entry.enabled && it.manifest.serves("stream", type.key, videoId) }
        val results = linkedMapOf<String, AddonStreams>()
        targets.forEach { results[it.url] = AddonStreams(it.manifest.name, loading = true) }
        send(results.values.toList())
        coroutineScope {
            targets.forEach { addon ->
                launch {
                    val r = try {
                        val text = withTimeout(20_000) { http.getText("${addon.base}/stream/${type.key}/${enc(videoId)}.json") }
                        AddonStreams(addon.manifest.name, false, parseStreams(addon.manifest.name, text))
                    } catch (e: Exception) {
                        AddonStreams(addon.manifest.name, false, error = if (e is kotlinx.coroutines.TimeoutCancellationException) "Timed out" else e.message ?: "Failed")
                    }
                    synchronized(results) { results[addon.url] = r }
                    send(synchronized(results) { results.values.toList() })
                }
            }
        }
    }

    fun parseManifest(text: String): AddonManifest {
        val o = json.parseToJsonElement(text).jsonObject
        val types = o.strings("types")
        val resources = (o["resources"] as? JsonArray).orEmpty().mapNotNull { r ->
            when (r) {
                is JsonPrimitive -> r.contentOrNull?.let { AddonResource(it, null, null) }
                is JsonObject -> r.str("name")?.let { AddonResource(it, r.stringsOrNull("types"), r.stringsOrNull("idPrefixes")) }
                else -> null
            }
        }
        return AddonManifest(
            id = o.str("id") ?: throw IllegalArgumentException("no id"),
            name = o.str("name") ?: throw IllegalArgumentException("no name"),
            version = o.str("version").orEmpty(),
            description = o.str("description"),
            logo = o.str("logo"),
            types = types,
            idPrefixes = o.stringsOrNull("idPrefixes"),
            resources = resources,
            configurable = ((o["behaviorHints"] as? JsonObject)?.get("configurable") as? JsonPrimitive)?.booleanOrNull == true,
        )
    }

    fun parseStreams(addonName: String, text: String): List<AddonStream> {
        val root = json.parseToJsonElement(text).jsonObject
        return (root["streams"] as? JsonArray).orEmpty().mapNotNull { el ->
            val s = el as? JsonObject ?: return@mapNotNull null
            val hints = s["behaviorHints"] as? JsonObject
            val headers = ((hints?.get("proxyHeaders") as? JsonObject)?.get("request") as? JsonObject)
                ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty()
            val stream = AddonStream(
                addonName = addonName,
                name = s.str("name"),
                description = s.str("description") ?: s.str("title"),
                url = s.str("url")?.takeIf { it.startsWith("http", ignoreCase = true) },
                infoHash = s.str("infoHash")?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{40}")) },
                fileIdx = (s["fileIdx"] as? JsonPrimitive)?.intOrNull,
                filename = hints?.str("filename"),
                externalUrl = s.str("externalUrl"),
                ytId = s.str("ytId"),
                headers = headers,
                subtitles = (s["subtitles"] as? JsonArray).orEmpty().mapNotNull { sub ->
                    (sub as? JsonObject)?.let { o -> o.str("url")?.let { StreamSubtitle(it, o.str("lang")) } }
                },
            )
            stream.takeIf { it.url != null || it.infoHash != null || it.externalUrl != null || it.ytId != null }
        }
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%3A", ":")
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.stringsOrNull(k: String): List<String>? = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
private fun JsonObject.strings(k: String): List<String> = stringsOrNull(k).orEmpty()
