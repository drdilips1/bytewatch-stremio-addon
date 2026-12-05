package com.cinemora.app.core.data.addons

import kotlinx.coroutines.awaitAll

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.cinemora.app.core.data.metadata.CinemetaProvider
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleDetails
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

/** A catalog an add-on offers (e.g. "Popular anime"). Only those needing no required filter are used. */
data class AddonCatalogDef(val type: String, val id: String, val name: String, val supportsSkip: Boolean)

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
    val catalogs: List<AddonCatalogDef> = emptyList(),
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
    /** File size in bytes from behaviorHints.videoSize, when the add-on sends it. */
    val videoSize: Long? = null,
) {
    /** Facts read from the add-on's text, with the exact size from [videoSize] when there is one. */
    fun info(): StreamInfo = StreamInfo.parse(name, description, filename, addonName, videoSize)

    val label: String get() = name?.replace('\n', ' ')?.trim().orEmpty().ifEmpty { addonName }

    /**
     * Some add-ons (e.g. Comet's "Sync debrid account library") list an action as if it were a stream.
     * Recognised by its wording; opening its URL performs the action, there is nothing to watch.
     */
    val isAction: Boolean get() = url != null && ACTION.containsMatchIn("${name.orEmpty()} ${description.orEmpty()}")

    private companion object { val ACTION = Regex("(?i)\\bsync\\b.{0,40}\\b(library|account)\\b|\\b(library|account)\\b.{0,40}\\bsync") }
}

/** A browsable catalog from an installed add-on, for Home rows and Discover. */
data class AddonCatalog(val addonUrl: String, val addonName: String, val type: TitleType, val id: String, val name: String, val supportsSkip: Boolean) {
    /** Encodes this catalog for a navigation route. */
    val key: String get() = listOf(name, id, type.key, addonUrl).joinToString(SEP)
    companion object {
        const val SEP = "\u001F"
        fun keyParts(key: String): List<String>? = key.split(SEP).takeIf { it.size == 4 }
    }
}

/** Streams from one add-on: loading, failed or done. */
data class AddonStreams(val addonName: String, val loading: Boolean, val streams: List<AddonStream> = emptyList(), val error: String? = null)

private const val CINEMETA_ID = "com.linvo.cinemeta"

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

    suspend fun hasSubtitleAddons(): Boolean = addons.first().any { it.entry.enabled && "subtitles" in it.manifest.resourceNames }

    /** Subtitles from enabled add-ons that offer them (e.g. OpenSubtitles v3), each asked in parallel. */
    suspend fun subtitles(type: TitleType, videoId: String): List<com.cinemora.app.core.data.subtitles.SubtitleResult> = coroutineScope {
        addons.first().filter { it.entry.enabled && it.manifest.serves("subtitles", type.key, videoId) }.map { addon ->
            async {
                runCatching {
                    val text = withTimeout(15_000) { http.getText("${addon.base}/subtitles/${type.key}/${enc(videoId)}.json") }
                    parseSubtitles(addon.manifest.name, text)
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()
    }

    fun parseSubtitles(addonName: String, text: String): List<com.cinemora.app.core.data.subtitles.SubtitleResult> =
        (json.parseToJsonElement(text).jsonObject["subtitles"] as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val url = o.str("url")?.takeIf { it.startsWith("http", true) } ?: return@mapNotNull null
            val lang = com.cinemora.app.core.data.subtitles.SubLang.norm(o.str("lang"))
            com.cinemora.app.core.data.subtitles.SubtitleResult(
                label = com.cinemora.app.core.data.subtitles.SubLang.name(lang), lang = lang, source = addonName, url = url,
            )
        }

    /** Browsable movie/series catalogs of enabled add-ons, in add-on order. Cinemeta's are skipped (Home has them). */
    val catalogs: Flow<List<AddonCatalog>> = addons.map { list ->
        list.filter { it.entry.enabled && it.manifest.id != CINEMETA_ID }.flatMap { a ->
            a.manifest.catalogs.mapNotNull { c ->
                val type = when (c.type) { "movie" -> TitleType.Movie; "series" -> TitleType.Series; else -> return@mapNotNull null }
                AddonCatalog(a.url, a.manifest.name, type, c.id, c.name, c.supportsSkip)
            }
        }
    }

    private fun provider(addonUrl: String, name: String) = CinemetaProvider(http, addonUrl.removeSuffix("/manifest.json").trimEnd('/'), name)

    suspend fun catalogPage(c: AddonCatalog, skip: Int): List<Title> {
        if (skip > 0 && !c.supportsSkip) return emptyList()
        return withTimeout(20_000) { provider(c.addonUrl, c.addonName).catalog(c.type, c.id, if (skip > 0) listOf("skip=$skip") else emptyList()) }
    }

    /** Details from the first enabled add-on that serves "meta" for this id (for ids Cinemeta doesn't know). */
    suspend fun details(type: TitleType, id: String): TitleDetails? {
        val addon = addons.first().firstOrNull { it.entry.enabled && it.manifest.serves("meta", type.key, id) } ?: return null
        return withTimeout(20_000) { provider(addon.url, addon.manifest.name).details(type, id) }
    }

    /** Opens an action "stream" (see [AddonStream.isAction]) without downloading anything. */
    suspend fun triggerAction(url: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        http.newCall(okhttp3.Request.Builder().url(url).header("Range", "bytes=0-0").build()).execute().use { it.code }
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
            catalogs = (o["catalogs"] as? JsonArray).orEmpty().mapNotNull { el ->
                val c = el as? JsonObject ?: return@mapNotNull null
                val extras = (c["extra"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                val required = c.strings("extraRequired") + extras.filter { (it["isRequired"] as? JsonPrimitive)?.booleanOrNull == true }.mapNotNull { it.str("name") }
                if (required.isNotEmpty()) return@mapNotNull null // needs a search term or filter: not a browsable row
                val supported = c.strings("extraSupported") + extras.mapNotNull { it.str("name") }
                AddonCatalogDef(c.str("type") ?: return@mapNotNull null, c.str("id") ?: return@mapNotNull null, c.str("name") ?: c.str("id")!!, "skip" in supported)
            },
        )
    }

    fun parseStreams(addonName: String, text: String): List<AddonStream> = parseStreamsForTest(addonName, text)

    companion object {
        private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Parses an add-on's stream response (also used directly by tests). */
        fun parseStreamsForTest(addonName: String, text: String): List<AddonStream> {
        val root = lenient.parseToJsonElement(text).jsonObject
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
                videoSize = (hints?.get("videoSize") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()?.takeIf { it > 0 },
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
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%3A", ":")
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.stringsOrNull(k: String): List<String>? = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
private fun JsonObject.strings(k: String): List<String> = stringsOrNull(k).orEmpty()
