package com.cinemora.app.core.data.metadata

import com.cinemora.app.core.model.Episode
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleDetails
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.network.getText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import java.net.URLEncoder

/**
 * Keyless metadata from Cinemeta (IMDb-based catalogue used by Stremio). Used until the TMDB adapter
 * (Phase 3), which needs the user's own API key. Responses are parsed leniently because field types vary.
 */
class CinemetaProvider(
    private val http: OkHttpClient,
    /** Any Stremio add-on base URL works here: add-on catalogs and meta use the same format. */
    private val base: String = "https://v3-cinemeta.strem.io",
    override val name: String = "Cinemeta",
) : MetadataProvider {
    override val genres = listOf(
        "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime", "Documentary", "Drama", "Family",
        "Fantasy", "History", "Horror", "Mystery", "Romance", "Sci-Fi", "Sport", "Thriller", "War", "Western",
    )
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun feed(feed: Feed, skip: Int): List<Title> {
        val extras = buildList {
            when (feed) {
                is Feed.Genre -> add("genre=" + enc(feed.genre))
                is Feed.Year -> add("genre=" + feed.year)
                is Feed.TopRated -> feed.genre?.let { add("genre=" + enc(it)) }
                else -> Unit
            }
            if (skip > 0) add("skip=$skip")
        }
        val catalog = when (feed) {
            is Feed.Popular, is Feed.Genre -> "top"
            is Feed.TopRated -> "imdbRating"
            is Feed.Year -> "year"
        }
        return catalog(feed.type, catalog, extras)
    }

    override suspend fun search(type: TitleType, query: String): List<Title> =
        catalog(type, "top", listOf("search=" + enc(query)))

    override suspend fun details(type: TitleType, id: String): TitleDetails {
        val root = json.parseToJsonElement(http.getText("$base/meta/${type.key}/${enc(id)}.json")).jsonObject
        val meta = root["meta"] as? JsonObject ?: throw IllegalStateException("Title not found")
        val title = meta.toTitle(type) ?: throw IllegalStateException("Title not found")
        val episodes = (meta["videos"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.toEpisode() }
            .sortedWith(compareBy({ it.season == 0 }, { it.season }, { it.number }))
        return TitleDetails(
            title = title,
            runtime = meta.str("runtime"),
            cast = meta.strings("cast"),
            directors = meta.strings("director"),
            writers = meta.strings("writer"),
            episodes = episodes,
            trailerYoutubeId = (meta["trailers"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonObject)?.str("source") },
        )
    }

    suspend fun catalog(type: TitleType, id: String, extras: List<String>): List<Title> {
        val path = "$base/catalog/${type.key}/$id" + (if (extras.isEmpty()) "" else "/" + extras.joinToString("&")) + ".json"
        val root = json.parseToJsonElement(http.getText(path)).jsonObject
        return (root["metas"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.toTitle(type) }
    }

    private fun JsonObject.toTitle(fallbackType: TitleType): Title? {
        val id = str("imdb_id") ?: str("id") ?: return null
        val name = str("name") ?: return null
        val isImdb = id.startsWith("tt")
        return Title(
            id = id,
            type = str("type")?.let(TitleType::from) ?: fallbackType,
            name = name,
            poster = str("poster") ?: if (isImdb) "https://images.metahub.space/poster/medium/$id/img" else null,
            background = str("background") ?: if (isImdb) "https://images.metahub.space/background/medium/$id/img" else null,
            logo = str("logo") ?: if (isImdb) "https://images.metahub.space/logo/medium/$id/img" else null,
            year = str("releaseInfo") ?: str("year"),
            rating = str("imdbRating")?.toDoubleOrNull()?.takeIf { it > 0 },
            genres = strings("genres").ifEmpty { strings("genre") },
            overview = str("description"),
        )
    }

    private fun JsonObject.toEpisode(): Episode? {
        val id = str("id") ?: return null
        return Episode(
            id = id,
            season = str("season")?.toIntOrNull() ?: 0,
            number = (str("episode") ?: str("number"))?.toIntOrNull() ?: 0,
            name = str("name") ?: str("title") ?: "Episode",
            overview = str("overview") ?: str("description"),
            thumbnail = str("thumbnail"),
            released = str("released")?.take(10),
        )
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    private fun JsonObject.strings(key: String): List<String> = when (val v: JsonElement? = this[key]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        is JsonPrimitive -> v.contentOrNull?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        else -> emptyList()
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%3A", ":")
}
