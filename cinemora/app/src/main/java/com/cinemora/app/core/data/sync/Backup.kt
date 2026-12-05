package com.cinemora.app.core.data.sync

import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.library.LibraryEntry
import com.cinemora.app.core.data.library.LibraryRepository
import com.cinemora.app.core.data.playback.PlaybackEntry
import com.cinemora.app.core.data.playback.PlaybackRepository
import com.cinemora.app.core.design.Accent
import com.cinemora.app.core.data.settings.SettingsRepository
import com.cinemora.app.core.data.settings.SubtitleColor
import com.cinemora.app.core.data.settings.SubtitleEdge
import com.cinemora.app.core.data.settings.SubtitleSize
import com.cinemora.app.core.data.settings.SubtitleStyle
import com.cinemora.app.core.data.settings.ThemeMode
import com.cinemora.app.core.data.sources.PlaylistRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

/** What a restore changed. */
data class RestoreResult(val library: Int, val history: Int, val addons: Int, val addonsFailed: Int, val playlists: Int, val settings: Boolean) {
    fun summary(): String = buildList {
        add("$library library titles")
        add("$history watch-history entries")
        if (addons + addonsFailed > 0) add("$addons add-ons" + if (addonsFailed > 0) " ($addonsFailed couldn't be reached)" else "")
        if (playlists > 0) add("$playlists playlists")
        if (settings) add("your settings")
    }.joinToString(", ", prefix = "Restored ") + "."
}

/**
 * One file with the user's library, watch history and settings, to keep or move to another device.
 * API keys, tokens and logins are never written. Add-on and playlist addresses are left out unless the user
 * asks, because those addresses can contain their own keys (e.g. a configured debrid add-on).
 * Stream addresses (which expire and can carry tokens) are never written either.
 */
class Backup(
    private val library: LibraryRepository,
    private val playback: PlaybackRepository,
    private val settings: SettingsRepository?,
    private val addons: AddonRepository?,
    private val playlists: PlaylistRepository?,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Library and watch history only (no settings, no addresses): what Continuity sync exchanges. */
    suspend fun exportSync(): String = export(includeAddresses = false, includeSettings = false)

    suspend fun export(includeAddresses: Boolean, includeSettings: Boolean = true): String {
        val libraryRows = library.all()
        val historyRows = playback.portable()
        val prefs = if (includeSettings) settings?.settings?.first() else null
        val addonRows = if (includeAddresses) addons?.addons?.first() else null
        val playlistRows = if (includeAddresses) playlists?.playlists?.value else null
        return buildJsonObject {
        put("app", "Cinemora"); put("format", FORMAT); put("exportedAt", clock())
        putJsonArray("library") {
            libraryRows.forEach { e ->
                add(buildJsonObject {
                    put("id", e.id); put("type", e.type); put("name", e.name); put("poster", e.poster); put("background", e.background)
                    put("year", e.year); put("rating", e.rating); put("watchlist", e.watchlist); put("favourite", e.favourite); put("updatedAt", e.updatedAt)
                })
            }
        }
        putJsonArray("history") {
            historyRows.forEach { e ->
                add(buildJsonObject {
                    put("key", e.key); put("title", e.title); put("positionMs", e.positionMs); put("durationMs", e.durationMs)
                    put("finished", e.finished); put("updatedAt", e.updatedAt)
                })
            }
        }
        prefs?.let { s ->
            putJsonObject("settings") {
                put("theme", s.themeMode.name); put("accent", s.accent.name)
                put("subSize", s.subtitles.size.name); put("subColor", s.subtitles.color.name); put("subEdge", s.subtitles.edge.name)
                put("debrid", s.preferredDebrid); put("region", s.watchRegion); put("languages", s.audioLanguages.joinToString(","))
                put("autoSubtitles", s.autoSubtitles)
            }
        }
        if (includeAddresses) {
            addonRows?.let { list ->
                putJsonArray("addons") { list.forEach { a -> add(buildJsonObject { put("url", a.entry.manifestUrl); put("enabled", a.entry.enabled) }) } }
            }
            playlistRows?.let { list ->
                putJsonArray("playlists") { list.forEach { p -> add(buildJsonObject { put("name", p.name); put("url", p.url) }) } }
            }
        }
        }.toString()
    }

    suspend fun restore(text: String): RestoreResult {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        if (root == null || root.s("app") != "Cinemora") throw IOException("That file isn't a Cinemora backup")
        val format = (root["format"] as? JsonPrimitive)?.longOrNull ?: 0
        if (format > FORMAT) throw IOException("This backup is from a newer Cinemora. Update the app first.")

        var lib = 0
        root.arr("library").forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val id = o.s("id") ?: return@forEach
            library.import(
                LibraryEntry(id, o.s("type") ?: "movie", o.s("name") ?: id, o.s("poster"), o.s("background"), o.s("year"),
                    (o["rating"] as? JsonPrimitive)?.doubleOrNull, o.b("watchlist"), o.b("favourite"), o.l("updatedAt"))
            ); lib++
        }
        var hist = 0
        root.arr("history").forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val key = o.s("key")?.takeIf { it.startsWith("tt") } ?: return@forEach
            playback.import(PlaybackEntry(key, "", o.s("title") ?: key, "Backup", o.l("positionMs"), o.l("durationMs"), o.b("finished"), o.l("updatedAt"))); hist++
        }
        var restoredSettings = false
        (root["settings"] as? JsonObject)?.let { s -> settings?.let { repo ->
            s.s("theme")?.let { repo.setThemeMode(ThemeMode.parse(it)) }
            s.s("accent")?.let { repo.setAccent(Accent.parse(it)) }
            repo.setSubtitleStyle(SubtitleStyle(
                SubtitleSize.entries.firstOrNull { it.name == s.s("subSize") } ?: SubtitleSize.Medium,
                SubtitleColor.entries.firstOrNull { it.name == s.s("subColor") } ?: SubtitleColor.White,
                SubtitleEdge.entries.firstOrNull { it.name == s.s("subEdge") } ?: SubtitleEdge.Shadow,
            ))
            s.s("debrid")?.let { repo.setPreferredDebrid(it) }
            s.s("region")?.let { repo.setWatchRegion(it) }
            s.s("languages")?.split(',')?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { repo.setAudioLanguages(it) }
            (s["autoSubtitles"] as? JsonPrimitive)?.booleanOrNull?.let { repo.setAutoSubtitles(it) }
            restoredSettings = true
        } }
        var ok = 0; var failed = 0
        root.arr("addons").forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val url = o.s("url") ?: return@forEach
            val repo = addons ?: return@forEach
            try {
                repo.install(url)
                if ((o["enabled"] as? JsonPrimitive)?.booleanOrNull == false) repo.setEnabled(repo.normalise(url), false)
                ok++
            } catch (e: Exception) { failed++ }
        }
        var pls = 0
        root.arr("playlists").forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val url = o.s("url") ?: return@forEach
            if (runCatching { playlists?.add(o.s("name").orEmpty(), url) }.isSuccess && playlists != null) pls++
        }
        return RestoreResult(lib, hist, ok, failed, pls, restoredSettings)
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull ?: false
    private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull ?: 0L
    private fun JsonObject.arr(k: String): List<kotlinx.serialization.json.JsonElement> = (this[k] as? JsonArray) ?: emptyList()

    companion object { const val FORMAT = 1L }
}

/** Brings Trakt's watched history and watchlist into Cinemora, and passes Cinemora's changes back. */
class TraktSync(
    private val trakt: Trakt,
    private val library: LibraryRepository,
    private val playback: PlaybackRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var lastImport = 0L

    data class ImportResult(val watched: Int, val watchlist: Int) {
        fun summary() = "Imported $watched watched and $watchlist watchlist titles from Trakt."
    }

    suspend fun importAll(): ImportResult {
        var w = 0
        trakt.watched().forEach { item ->
            if (playback.get(item.key)?.finished != true) { playback.setWatched(item.key, item.title, true); w++ }
        }
        var l = 0
        trakt.watchlist().forEach { t ->
            val title = com.cinemora.app.core.model.Title(
                t.imdbId, t.type, t.title,
                poster = "https://images.metahub.space/poster/medium/${t.imdbId}/img",
                background = "https://images.metahub.space/background/medium/${t.imdbId}/img",
                year = t.year,
            )
            if (library.addToWatchlist(title)) l++
        }
        lastImport = clock()
        return ImportResult(w, l)
    }

    /** At most every six hours, when the app opens. */
    suspend fun importIfDue() {
        if (!trakt.isConnected || clock() - lastImport < 6 * 3_600_000L) return
        runCatching { importAll() }
    }

    suspend fun watchedChanged(key: String, watched: Boolean) {
        if (trakt.isConnected) runCatching { trakt.setWatched(listOf(key), watched) }
    }

    suspend fun watchlistChanged(id: String, type: com.cinemora.app.core.model.TitleType, listed: Boolean) {
        if (trakt.isConnected && id.startsWith("tt")) runCatching { trakt.setWatchlisted(id, type, listed) }
    }
}
