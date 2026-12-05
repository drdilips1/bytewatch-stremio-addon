package com.cinemora.app.core.data.metadata

import com.cinemora.app.core.model.Episode
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleDetails
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class TmdbException(message: String) : IOException(message)

/** Someone in the cast or crew. `role` is the character for cast, the job for crew. */
data class Person(val id: Int, val name: String, val role: String?, val photo: String?)

data class TitleCollection(val id: Int, val name: String, val backdrop: String?, val parts: List<Title>)

data class SeasonInfo(val number: Int, val name: String, val poster: String?, val overview: String?, val episodeCount: Int, val airDate: String?)

/** What TMDB adds to a title page on top of the basic details. */
data class WatchProvider(val id: Int, val name: String, val logo: String?)

data class TmdbExtras(
    val tmdbId: Int,
    val cast: List<Person> = emptyList(),
    val crew: List<Person> = emptyList(),
    val recommendations: List<Title> = emptyList(),
    val similar: List<Title> = emptyList(),
    val collection: TitleCollection? = null,
    val seasons: List<SeasonInfo> = emptyList(),
    val rating: Double? = null,
    /** The official age rating (India first, then the US, then the UK), with the board's reasons where given. */
    val certification: ContentRating? = null,
)

/** An official age rating: "UA 16+" (IN), "R" (US), "TV-MA", "15" (GB)… with reasons such as "Violence". */
data class ContentRating(val code: String, val country: String, val reasons: List<String> = emptyList()) {
    val reasonLine get() = reasons.joinToString(" · ").ifEmpty { null }
}

/** One credit on a person's page: the title, what they did on it, and when. */
data class PersonCredit(val title: Title, val role: String?, val department: String, val year: String?, val popularity: Double)

data class PersonDetails(
    val id: Int,
    val name: String,
    val photo: String?,
    val department: String?,
    val biography: String?,
    val birthday: String?,
    val placeOfBirth: String?,
    val credits: List<Title>,
    val deathday: String? = null,
    /** Every credit, newest first, for the filmography tabs. */
    val filmography: List<PersonCredit> = emptyList(),
    /** Their most popular titles. */
    val knownFor: List<Title> = emptyList(),
)

data class PersonResult(val id: Int, val name: String, val photo: String?, val department: String?, val knownFor: String?)

/**
 * TMDB API v3 with the user's own key (a v3 API key, or a v4 read access token). The key is stored
 * Keystore-encrypted and sent in a header or query parameter only; it is never logged or shown in errors.
 *
 * Cinemora's titles are keyed by IMDb id, which stream add-ons need. Titles that only TMDB knows (from
 * recommendations, collections, people) use ids like "tmdb:movie:603", resolved to IMDb ids when opened.
 */
class Tmdb(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val base: String = "https://api.themoviedb.org/3",
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _connected = MutableStateFlow(secrets.get(K_KEY) != null)
    val connected: StateFlow<Boolean> = _connected
    val isConnected: Boolean get() = _connected.value
    private val imdbCache = HashMap<String, Int>()
    private val ratingCache = HashMap<String, Double?>()
    private val artCache = HashMap<String, Pair<String?, String?>>()

    /** Checks the key with TMDB before saving it. */
    suspend fun connect(key: String) {
        val clean = key.trim()
        if (clean.length < 20 || clean.any { it.isWhitespace() }) throw TmdbException("That doesn't look like a TMDB API key or read access token")
        get("configuration", key = clean)
        secrets.put(K_KEY, clean)
        _connected.value = true
    }

    fun signOut() { secrets.remove(K_KEY); _connected.value = false; synchronized(imdbCache) { imdbCache.clear() } }

    /** TMDB id for an IMDb id, or null if TMDB doesn't know it. */
    suspend fun findByImdb(type: TitleType, imdbId: String): Int? {
        synchronized(imdbCache) { imdbCache["$type:$imdbId"] }?.let { return it }
        val root = get("find/$imdbId", "external_source" to "imdb_id")
        val list = root.arr(if (type == TitleType.Movie) "movie_results" else "tv_results")
        val first = list.firstOrNull() as? JsonObject
        synchronized(imdbCache) {
            ratingCache["$type:$imdbId"] = first?.ratingOrNull()
            artCache["$type:$imdbId"] = img(first?.str("poster_path"), "w500") to img(first?.str("backdrop_path"), "w1280")
        }
        val id = first?.int("id") ?: return null
        synchronized(imdbCache) { imdbCache["$type:$imdbId"] = id }
        return id
    }

    /** TMDB's poster or backdrop for an IMDb id (movie first, then series), for covers Cinemeta has none of. */
    suspend fun artworkFor(imdbId: String, kind: String): String? {
        if (!isConnected) return null
        for (t in listOf(TitleType.Movie, TitleType.Series)) {
            synchronized(imdbCache) { artCache["$t:$imdbId"] } ?: runCatching { findByImdb(t, imdbId) }
            val art = synchronized(imdbCache) { artCache["$t:$imdbId"] } ?: continue
            (if (kind == "background") art.second else art.first)?.let { return it }
        }
        return null
    }

    /** TMDB's audience score (0–10) for an IMDb id, for cards Cinemeta left without a rating. */
    suspend fun rating(type: TitleType, imdbId: String): Double? {
        synchronized(imdbCache) { if (ratingCache.containsKey("$type:$imdbId")) return ratingCache["$type:$imdbId"] }
        findByImdb(type, imdbId)
        return synchronized(imdbCache) { ratingCache["$type:$imdbId"] }
    }

    /** Ignore scores based on a handful of votes. */
    private fun JsonObject.ratingOrNull(): Double? = dbl("vote_average")?.takeIf { it > 0 && (int("vote_count") ?: 0) >= 10 }

    /** The IMDb id for a TMDB title, or null when TMDB has none. */
    suspend fun imdbId(type: TitleType, tmdbId: Int): String? =
        get("${path(type)}/$tmdbId/external_ids").str("imdb_id")?.takeIf { it.startsWith("tt") }

    suspend fun extras(type: TitleType, tmdbId: Int): TmdbExtras {
        val ratings = if (type == TitleType.Movie) "release_dates" else "content_ratings"
        val root = get("${path(type)}/$tmdbId", "append_to_response" to "credits,recommendations,similar,$ratings")
        val credits = root.obj("credits")
        val cast = credits?.arr("cast").orEmpty().mapNotNull { (it as? JsonObject)?.toPerson("character") }.take(20)
        val creators = root.arr("created_by").mapNotNull { (it as? JsonObject)?.toPerson(null)?.copy(role = "Creator") }
        val crew = creators + credits?.arr("crew").orEmpty().mapNotNull { it as? JsonObject }
            .filter { it.str("job") in KEY_JOBS }
            .sortedBy { KEY_JOBS.indexOf(it.str("job")) }
            .mapNotNull { it.toPerson("job") }
        val collection = root.obj("belongs_to_collection")?.int("id")?.let { id -> runCatching { collection(id) }.getOrNull() }
        return TmdbExtras(
            tmdbId = tmdbId,
            cast = cast,
            crew = crew.distinctBy { it.id to it.role }.take(12),
            recommendations = root.obj("recommendations")?.arr("results").orEmpty().mapNotNull { (it as? JsonObject)?.toTitle(type) },
            similar = root.obj("similar")?.arr("results").orEmpty().mapNotNull { (it as? JsonObject)?.toTitle(type) },
            collection = collection,
            rating = root.ratingOrNull(),
            certification = contentRating(root),
            seasons = root.arr("seasons").mapNotNull { it as? JsonObject }.map { s ->
                SeasonInfo(
                    number = s.int("season_number") ?: 0, name = s.str("name") ?: "Season", poster = img(s.str("poster_path"), "w342"),
                    overview = s.str("overview"), episodeCount = s.int("episode_count") ?: 0, airDate = s.str("air_date"),
                )
            },
        )
    }

    /** What's trending on TMDB this week (films or series), for the home carousel. Ids are TMDB ids until resolved. */
    suspend fun trending(type: TitleType): List<Title> =
        get("trending/${path(type)}/week").arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }

    /** Just the age rating for an IMDb id, for a player started without one (Watch tab, Continue watching, handoff). */
    suspend fun certificationFor(type: TitleType, imdbId: String): ContentRating? {
        if (!isConnected) return null
        val id = findByImdb(type, imdbId) ?: return null
        val ratings = if (type == TitleType.Movie) "release_dates" else "content_ratings"
        return contentRating(get("${path(type)}/$id", "append_to_response" to ratings))
    }

    suspend fun collection(id: Int): TitleCollection {
        val root = get("collection/$id")
        val parts = root.arr("parts").mapNotNull { (it as? JsonObject)?.toTitle(TitleType.Movie) }.sortedBy { it.year ?: "9999" }
        return TitleCollection(id, root.str("name") ?: "Collection", img(root.str("backdrop_path"), "w780"), parts)
    }

    /** Episode details for one season, used to fill in pictures, descriptions and air dates. */
    suspend fun season(tvId: Int, number: Int): List<Episode> =
        get("tv/$tvId/season/$number").arr("episodes").mapNotNull { it as? JsonObject }.map { e ->
            val s = e.int("season_number") ?: number
            val n = e.int("episode_number") ?: 0
            Episode(
                id = "", season = s, number = n, name = e.str("name") ?: "Episode $n", overview = e.str("overview"),
                thumbnail = img(e.str("still_path"), "w300"), released = e.str("air_date"),
            )
        }

    /** Basic details for a title only TMDB knows (no IMDb id): enough for the page, though streams can't be found. */
    suspend fun details(type: TitleType, tmdbId: Int): TitleDetails {
        val root = get("${path(type)}/$tmdbId", "append_to_response" to "videos")
        val title = root.toTitle(type) ?: throw TmdbException("Title not found")
        val runtime = (root.int("runtime") ?: root.arr("episode_run_time").firstOrNull()?.let { (it as? JsonPrimitive)?.intOrNull })?.takeIf { it > 0 }?.let { "$it min" }
        val trailer = root.obj("videos")?.arr("results").orEmpty().mapNotNull { it as? JsonObject }
            .firstOrNull { it.str("site") == "YouTube" && it.str("type") == "Trailer" }?.str("key")
        return TitleDetails(title, runtime, emptyList(), emptyList(), emptyList(), emptyList(), trailer)
    }

    suspend fun person(id: Int): PersonDetails {
        val root = get("person/$id", "append_to_response" to "combined_credits")
        val credits = root.obj("combined_credits")
        val cast = credits?.arr("cast").orEmpty().mapNotNull { it as? JsonObject }.map { it to "Acting" }
        val crew = credits?.arr("crew").orEmpty().mapNotNull { it as? JsonObject }.map { it to (it.str("department") ?: "Crew") }
        // Every real credit. Older films (Hindi classics especially) often have few TMDB votes, so votes don't decide;
        // talk shows, news, reality, award shows and appearances as themselves are what's left out.
        val real = (cast + crew).filter { (o, _) -> PersonFilter.keep(o.str("media_type"), o.ints("genre_ids"), o.str("character")) }
        val credited = real.mapNotNull { (o, dept) ->
            val t = o.toTitle(if (o.str("media_type") == "tv") TitleType.Series else TitleType.Movie) ?: return@mapNotNull null
            PersonCredit(t, o.str("character") ?: o.str("job"), dept, t.year, o.dbl("popularity") ?: 0.0)
        }
        val filmography = PersonFilter.merge(credited)
        val all = filmography.map { it.title }.distinctBy { it.id }
        return PersonDetails(
            id = id, name = root.str("name") ?: "Unknown", photo = img(root.str("profile_path"), "h632"),
            department = root.str("known_for_department"), biography = root.str("biography"),
            birthday = root.str("birthday"), placeOfBirth = root.str("place_of_birth"), credits = all,
            deathday = root.str("deathday"), filmography = filmography,
            knownFor = credited.sortedByDescending { it.popularity }.map { it.title }.distinctBy { it.id }.take(12),
        )
    }

    suspend fun searchPeople(query: String): List<PersonResult> =
        get("search/person", "query" to query, "include_adult" to "false").arr("results").mapNotNull { it as? JsonObject }.mapNotNull { p ->
            val id = p.int("id") ?: return@mapNotNull null
            PersonResult(
                id, p.str("name") ?: return@mapNotNull null, img(p.str("profile_path"), "w185"), p.str("known_for_department"),
                p.arr("known_for").mapNotNull { (it as? JsonObject)?.let { k -> k.str("title") ?: k.str("name") } }.take(2).joinToString(", ").ifEmpty { null },
            )
        }

    /** Popular titles originally in a language (ISO 639-1, e.g. "hi"). `page` starts at 1. */
    suspend fun byLanguage(type: TitleType, language: String, page: Int): List<Title> =
        get(
            "discover/${path(type)}", "with_original_language" to language, "sort_by" to "popularity.desc",
            "vote_count.gte" to "10", "include_adult" to "false", "page" to page.toString(),
        ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }

    private val providerCache = HashMap<String, List<WatchProvider>>()

    /** Streaming services TMDB (via JustWatch) knows for a region, most prominent first. */
    suspend fun providers(type: TitleType, region: String): List<WatchProvider> {
        val key = "$type:$region"
        synchronized(providerCache) { providerCache[key] }?.let { return it }
        val list = get("watch/providers/${path(type)}", "watch_region" to region).arr("results").mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.int("provider_id") ?: return@mapNotNull null
            val priority = o.obj("display_priorities")?.int(region) ?: o.int("display_priority") ?: 999
            priority to WatchProvider(id, o.str("provider_name") ?: return@mapNotNull null, img(o.str("logo_path"), "w92"))
        }.sortedBy { it.first }.map { it.second }.distinctBy { it.name }.take(24)
        synchronized(providerCache) { providerCache[key] = list }
        return list
    }

    /** Popular titles available on a streaming service in a region, optionally narrowed by genre. */
    suspend fun byProvider(type: TitleType, providerId: Int, region: String, page: Int, genre: String? = null): List<Title> {
        val genreId = genre?.let { GENRES[type]?.get(it) }
        return get(
            "discover/${path(type)}", "with_watch_providers" to providerId.toString(), "watch_region" to region,
            "with_watch_monetization_types" to "flatrate|free|ads", "sort_by" to "popularity.desc",
            "include_adult" to "false", "page" to page.toString(),
            *(if (genreId != null) arrayOf("with_genres" to genreId.toString()) else emptyArray()),
        ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }
    }

    /**
     * "Best of" a year or a decade: the highest-rated titles released in [fromYear]..[toYear], counting only titles
     * enough people rated (so one five-star vote doesn't top the list), optionally in one genre.
     */
    suspend fun bestOf(type: TitleType, fromYear: Int, toYear: Int, page: Int, genre: String? = null): List<Title> {
        val genreId = genre?.let { GENRES[type]?.get(it) }
        val date = if (type == TitleType.Movie) "primary_release_date" else "first_air_date"
        return get(
            "discover/${path(type)}", "sort_by" to "vote_average.desc",
            "vote_count.gte" to if (type == TitleType.Movie) "${BEST_MIN_VOTES}" else "${BEST_MIN_VOTES / 2}",
            "$date.gte" to "$fromYear-01-01", "$date.lte" to "$toYear-12-31",
            "include_adult" to "false", "page" to page.toString(),
            *(if (genreId != null) arrayOf("with_genres" to genreId.toString()) else emptyArray()),
        ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }
    }

    /**
     * Mood Cinema 2.0: well-liked titles in any of the mood's genres (rated 6.8+ by enough people),
     * most popular first, so a mood page is a short list of good picks rather than everything in a genre.
     */
    suspend fun byMood(type: TitleType, genres: List<String>, page: Int): List<Title> {
        val ids = genres.mapNotNull { GENRES[type]?.get(it) }.distinct()
        return get(
            "discover/${path(type)}", "with_genres" to ids.joinToString("|"), "sort_by" to "popularity.desc",
            "vote_average.gte" to "6.8", "vote_count.gte" to if (type == TitleType.Movie) "300" else "150",
            "include_adult" to "false", "page" to page.toString(),
        ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }
    }

    /** Recommendations for an IMDb-keyed title, for "Because you watched" rows. */
    suspend fun recommendationsFor(type: TitleType, imdbId: String): List<Title> {
        val id = findByImdb(type, imdbId) ?: return emptyList()
        return get("${path(type)}/$id/recommendations").arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }
    }

    // ---------- plumbing ----------

    private suspend fun get(endpoint: String, vararg query: Pair<String, String>, key: String? = secrets.get(K_KEY)): JsonObject {
        val k = key ?: throw TmdbException("Add your TMDB key in Settings → Metadata")
        val url: HttpUrl = "$base/$endpoint".toHttpUrl().newBuilder().apply {
            query.forEach { (n, v) -> addQueryParameter(n, v) }
            if (!k.isBearer()) addQueryParameter("api_key", k)
        }.build()
        val request = Request.Builder().url(url).apply { if (k.isBearer()) header("Authorization", "Bearer $k") }.header("Accept", "application/json").build()
        return withContext(Dispatchers.IO) {
            val (code, body) = try {
                http.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                // Don't pass e.message through: some network errors include the request URL, which can hold the key.
                throw TmdbException("Couldn't reach TMDB. Check your connection.")
            }
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            when {
                code == 401 -> throw TmdbException("TMDB didn't accept this key. Check it in Settings → Metadata.")
                code == 404 -> throw TmdbException("Not found on TMDB")
                code == 429 -> throw TmdbException("TMDB is limiting requests. Try again in a moment.")
                code !in 200..299 || root == null -> throw TmdbException(root?.str("status_message") ?: "TMDB error ($code)")
                else -> root
            }
        }
    }

    private fun String.isBearer() = startsWith("eyJ")
    private fun path(type: TitleType) = if (type == TitleType.Movie) "movie" else "tv"

    private fun JsonObject.toTitle(type: TitleType): Title? {
        val id = int("id") ?: return null
        val name = str("title") ?: str("name") ?: return null
        val actualType = when (str("media_type")) { "tv" -> TitleType.Series; "movie" -> TitleType.Movie; else -> type }
        val imdb = str("imdb_id")?.takeIf { it.startsWith("tt") }
        return Title(
            id = imdb ?: tmdbTitleId(actualType, id),
            type = actualType,
            name = name,
            poster = img(str("poster_path"), "w342"),
            background = img(str("backdrop_path"), "w1280"),
            year = (str("release_date") ?: str("first_air_date"))?.take(4),
            rating = dbl("vote_average")?.takeIf { it > 0 && (int("vote_count") ?: 1) > 0 },
            genres = arr("genres").mapNotNull { (it as? JsonObject)?.str("name") },
            overview = str("overview"),
        )
    }

    private fun JsonObject.toPerson(roleKey: String?): Person? {
        val id = int("id") ?: return null
        return Person(id, str("name") ?: return null, roleKey?.let { str(it) }, img(str("profile_path"), "w185"))
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.dbl(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.obj(k: String) = this[k] as? JsonObject
    private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray).orEmpty()
    private fun JsonObject.ints(k: String): List<Int> = arr(k).mapNotNull { (it as? JsonPrimitive)?.intOrNull }

    companion object {
        /** Cinemeta's genre names mapped to TMDB genre ids (series use TMDB's combined TV genres). */
        /** Votes a film needs to count for "Best of" lists (series need half). */
        const val BEST_MIN_VOTES = 200

        val GENRES: Map<TitleType, Map<String, Int>> = mapOf(
            TitleType.Movie to mapOf(
                "Action" to 28, "Adventure" to 12, "Animation" to 16, "Comedy" to 35, "Crime" to 80, "Documentary" to 99,
                "Drama" to 18, "Family" to 10751, "Fantasy" to 14, "History" to 36, "Horror" to 27, "Mystery" to 9648,
                "Romance" to 10749, "Sci-Fi" to 878, "Thriller" to 53, "War" to 10752, "Western" to 37,
            ),
            TitleType.Series to mapOf(
                "Action" to 10759, "Adventure" to 10759, "Animation" to 16, "Comedy" to 35, "Crime" to 80, "Documentary" to 99,
                "Drama" to 18, "Family" to 10751, "Fantasy" to 10765, "Sci-Fi" to 10765, "Mystery" to 9648, "War" to 10768,
                "Western" to 37,
            ),
        )
        private const val K_KEY = "tmdb_key"
        private val KEY_JOBS = listOf("Director", "Screenplay", "Writer", "Novel", "Original Music Composer", "Director of Photography")

        /** Countries whose rating is shown, in order of preference. */
        val RATING_COUNTRIES = listOf("IN", "US", "GB")

        /**
         * The age rating from a movie's `release_dates` or a series' `content_ratings` (appended to the details call).
         * For films, theatrical and digital releases are preferred over premieres, which often have no rating.
         */
        fun contentRating(root: JsonObject): ContentRating? {
            fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            fun JsonObject.reasons() = (this["descriptors"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { d -> d.isNotEmpty() } }
            val candidates = mutableListOf<ContentRating>()
            (root["release_dates"] as? JsonObject)?.let { rd ->
                (rd["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.forEach { c ->
                    val country = c.s("iso_3166_1") ?: return@forEach
                    val dates = (c["release_dates"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { it.s("certification") != null }
                    // 3 theatrical, 4 digital, 5 physical, 6 TV, 2 limited, 1 premiere.
                    val best = dates.minByOrNull { listOf(3, 4, 5, 6, 2, 1).indexOf((it["type"] as? JsonPrimitive)?.intOrNull ?: 1).let { i -> if (i < 0) 9 else i } } ?: return@forEach
                    candidates += ContentRating(best.s("certification")!!, country, best.reasons())
                }
            }
            (root["content_ratings"] as? JsonObject)?.let { cr ->
                (cr["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.forEach { c ->
                    val code = c.s("rating") ?: return@forEach
                    candidates += ContentRating(code, c.s("iso_3166_1") ?: return@forEach, c.reasons())
                }
            }
            val chosen = RATING_COUNTRIES.firstNotNullOfOrNull { country -> candidates.firstOrNull { it.country == country } } ?: return null
            // Many boards (US TV ratings especially) list no reasons on TMDB: borrow the content warnings another country gives.
            if (chosen.reasons.isNotEmpty()) return chosen
            val borrowed = (RATING_COUNTRIES.mapNotNull { c -> candidates.firstOrNull { it.country == c } } + candidates).firstOrNull { it.reasons.isNotEmpty() }
            return borrowed?.let { chosen.copy(reasons = it.reasons) } ?: chosen
        }

        fun img(path: String?, size: String): String? = path?.let { "https://image.tmdb.org/t/p/$size$it" }

        fun tmdbTitleId(type: TitleType, id: Int) = "tmdb:${type.key}:$id"

        /** (type, TMDB id) from a "tmdb:movie:603" id, or null for other ids. */
        fun parseTitleId(id: String): Pair<TitleType, Int>? {
            val p = id.split(':')
            if (p.size != 3 || p[0] != "tmdb") return null
            return p[2].toIntOrNull()?.let { TitleType.from(p[1]) to it }
        }

        val LANGUAGES = listOf(
            "hi" to "Hindi", "ta" to "Tamil", "te" to "Telugu", "ml" to "Malayalam", "bn" to "Bengali", "mr" to "Marathi",
            "ko" to "Korean", "ja" to "Japanese", "zh" to "Chinese", "es" to "Spanish", "fr" to "French", "de" to "German",
            "it" to "Italian", "tr" to "Turkish", "en" to "English",
        )
    }
}
