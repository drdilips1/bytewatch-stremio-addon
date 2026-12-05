package com.cinemora.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.library.LibraryRepository
import com.cinemora.app.core.data.metadata.Feed
import com.cinemora.app.core.data.metadata.MetadataProvider
import com.cinemora.app.core.data.playback.PlaybackEntry
import com.cinemora.app.core.data.playback.PlaybackRepository
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.cinemora.app.core.data.addons.AddonCatalog
import com.cinemora.app.core.data.addons.AddonRepository
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalDate
import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.data.playback.NextUp
import com.cinemora.app.core.model.Episode
import com.cinemora.app.core.model.TitleDetails
import com.cinemora.app.feature.streams.StreamTarget
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class HomeFeeds(
    val loading: Boolean = true,
    val error: String? = null,
    val featured: List<Title> = emptyList(),
    val tonightsPick: Title? = null,
    val trendingMovies: List<Title> = emptyList(),
    val trendingSeries: List<Title> = emptyList(),
    val newReleases: List<Title> = emptyList(),
    val topRated: List<Title> = emptyList(),
)

/** The next episode of a show the user is watching. */
data class UpNext(val show: Title, val episode: Episode, val target: StreamTarget)

/** "Because you watched …" row from TMDB recommendations. */
data class BecauseRow(val seed: String, val items: List<Title>, val heading: String = "Because you watched $seed")

/** A row from an installed add-on's catalog. */
data class AddonRow(val catalog: AddonCatalog, val items: List<Title>)

data class HomeUiState(
    val feeds: HomeFeeds = HomeFeeds(),
    val watchlist: List<Title> = emptyList(),
    val continueWatching: List<PlaybackEntry> = emptyList(),
    val addonRows: List<AddonRow> = emptyList(),
    val upNext: List<UpNext> = emptyList(),
    val because: List<BecauseRow> = emptyList(),
    /** Poster artwork for played titles, by IMDb id, taken from their metadata. */
    val posters: Map<String, String> = emptyMap(),
) {
    val watchlistIds: Set<String> = watchlist.mapTo(HashSet()) { it.id }
}

class HomeViewModel(
    private val metadata: MetadataProvider,
    private val library: LibraryRepository,
    private val playback: PlaybackRepository,
    private val addons: AddonRepository? = null,
    private val tmdb: Tmdb? = null,
) : ViewModel() {
    private val feeds = MutableStateFlow(HomeFeeds())
    private val addonRows = MutableStateFlow<List<AddonRow>>(emptyList())
    private val upNext = MutableStateFlow<List<UpNext>>(emptyList())
    private val because = MutableStateFlow<List<BecauseRow>>(emptyList())
    private val showCache = HashMap<String, TitleDetails>()
    /** TMDB scores for titles Cinemeta left unrated (only with a TMDB key). */
    private val ratings = MutableStateFlow<Map<String, Double>>(emptyMap())
    private val posters = MutableStateFlow<Map<String, String>>(emptyMap())

    val state: StateFlow<HomeUiState> = combine(
        combine(feeds, library.watchlist, playback.continueWatching, addonRows) { f, w, c, a -> HomeUiState(f, w, c, a) },
        upNext, because, ratings, posters,
    ) { s, u, b, r, p -> s.copy(upNext = u, because = b, posters = p).withRatings(r) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        // Covers for Continue Watching come from each title's metadata, the same source as every other row.
        viewModelScope.launch {
            playback.continueWatching.map { list -> list.mapNotNull { e -> e.imdbId?.let { it to (e.episode != null) } }.distinct() }
                .distinctUntilChanged()
                .collectLatest { ids ->
                    val missing = ids.filter { it.first !in posters.value }
                    val found = coroutineScope {
                        missing.map { (id, series) ->
                            async {
                                runCatching {
                                    if (series) showDetails(id).title.poster else metadata.details(TitleType.Movie, id).title.poster
                                }.getOrNull()?.let { id to it }
                            }
                        }.awaitAll()
                    }.filterNotNull()
                    if (found.isNotEmpty()) posters.value = posters.value + found
                }
        }
        // Fill in missing ratings whenever rows change (and once a TMDB key is added).
        viewModelScope.launch {
            combine(feeds, library.watchlist, addonRows, tmdb?.connected ?: kotlinx.coroutines.flow.flowOf(false)) { f, w, a, c ->
                if (!c) emptyList() else f.featured + listOfNotNull(f.tonightsPick) + f.trendingMovies + f.trendingSeries + f.newReleases + f.topRated + w + a.flatMap { it.items }
            }.collect { fillRatings(it) }
        }
        // Continue Series: for each show with history, the next unwatched episode (part-watched ones are in Continue Watching).
        viewModelScope.launch {
            playback.episodes.distinctUntilChanged().collectLatest { entries ->
                val byShow = entries.groupBy { it.imdbId }.filterKeys { it != null }.entries.take(MAX_SHOWS)
                val picks = coroutineScope {
                    byShow.map { (imdb, list) ->
                        async {
                            val d = runCatching { showDetails(imdb!!) }.getOrNull() ?: return@async null
                            val pick = NextUp.pick(d.episodes, list, requireStarted = true) ?: return@async null
                            if (pick.resume) null else UpNext(d.title, pick.episode, StreamTarget.forEpisode(d.title, pick.episode, d.episodes))
                        }
                    }.awaitAll()
                }
                upNext.value = picks.filterNotNull()
            }
        }
        // Because you watched: TMDB recommendations for the latest titles watched or saved (only with a key).
        tmdb?.let { api ->
            viewModelScope.launch {
                combine(api.connected, playback.recent, library.watchlist) { c, r, w -> Triple(c, r, w) }
                    .map { (c, r, w) -> if (!c) emptyList() else seeds(r, w) }
                    .distinctUntilChanged()
                    .collectLatest { seeds ->
                        val rows = coroutineScope {
                            seeds.map { (type, id, name) -> async { runCatching { BecauseRow(name, api.recommendationsFor(type, id)) }.getOrNull() } }.awaitAll()
                        }
                        val found = rows.filterNotNull()
                        val picks = picksFor(found)
                        val seen = picks.mapTo(HashSet()) { it.id }
                        val rest = found.map { r -> r.copy(items = r.items.filter { seen.add(it.id) }) }.filter { it.items.size >= 4 }
                        because.value = (if (picks.size >= 4) listOf(BecauseRow("", picks, heading = "Picked for you")) else emptyList()) + rest
                    }
            }
        }
    }

    private fun HomeUiState.withRatings(r: Map<String, Double>): HomeUiState {
        if (r.isEmpty()) return this
        fun List<Title>.fill() = map { t -> if (t.rating == null) r[t.id]?.let { t.copy(rating = it) } ?: t else t }
        val f = feeds
        return copy(
            feeds = f.copy(
                featured = f.featured.fill(), tonightsPick = f.tonightsPick?.let { listOf(it).fill().first() },
                trendingMovies = f.trendingMovies.fill(), trendingSeries = f.trendingSeries.fill(),
                newReleases = f.newReleases.fill(), topRated = f.topRated.fill(),
            ),
            watchlist = watchlist.fill(),
            addonRows = addonRows.map { it.copy(items = it.items.fill()) },
        )
    }

    /** Looks up TMDB scores for unrated IMDb titles on screen, a few at a time. */
    private fun fillRatings(titles: List<Title>) {
        val api = tmdb?.takeIf { it.isConnected } ?: return
        val missing = titles.filter { it.rating == null && it.id.startsWith("tt") && it.id !in ratings.value }.distinctBy { it.id }.take(80)
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val gate = Semaphore(6)
            val found = coroutineScope {
                missing.map { t -> async { gate.withPermit { runCatching { api.rating(t.type, t.id) }.getOrNull()?.let { t.id to it } } } }.awaitAll()
            }.filterNotNull()
            if (found.isNotEmpty()) ratings.value = ratings.value + found
        }
    }

    private suspend fun showDetails(imdb: String): TitleDetails =
        synchronized(showCache) { showCache[imdb] } ?: metadata.details(TitleType.Series, imdb).also { synchronized(showCache) { showCache[imdb] = it } }

    /** Up to three distinct titles: the two most recently played, then the newest watchlist entry. */
    private fun seeds(recent: List<PlaybackEntry>, watchlist: List<Title>): List<Triple<TitleType, String, String>> {
        val out = LinkedHashMap<String, Triple<TitleType, String, String>>()
        recent.forEach { e ->
            val id = e.imdbId ?: return@forEach
            if (out.size < 3 && id !in out) out[id] = Triple(if (e.episode != null) TitleType.Series else TitleType.Movie, id, e.displayName)
        }
        watchlist.filter { it.id.startsWith("tt") && it.id !in out }.take(2).forEach { out[it.id] = Triple(it.type, it.id, it.name) }
        return out.values.toList()
    }

    companion object {
        private const val MAX_ADDON_ROWS = 12
        private const val MAX_SHOWS = 10

        /**
         * "Picked for you": titles recommended for more than one of the things you watched or saved, the most
         * shared first, then by how high they ranked. Titles you've seeded from are left out.
         */
        fun picksFor(rows: List<BecauseRow>): List<Title> {
            if (rows.size < 2) return emptyList()
            val score = LinkedHashMap<String, Pair<Title, Double>>()
            rows.forEach { r ->
                r.items.forEachIndexed { rank, t ->
                    val (title, sc) = score[t.id] ?: (t to 0.0)
                    score[t.id] = title to (sc + 1.0 + (20 - rank).coerceAtLeast(0) / 40.0)
                }
            }
            val seedNames = rows.map { it.seed }.toSet()
            return score.values.filter { it.second >= 2.0 && it.first.name !in seedNames }.sortedByDescending { it.second }.map { it.first }.take(20)
        }
    }

    init {
        // Add-on rows follow the installed/enabled add-ons; each row loads on its own and empty ones are hidden.
        addons?.let { repo ->
            viewModelScope.launch {
                repo.catalogs.distinctUntilChanged().collectLatest { catalogs ->
                    val loaded = coroutineScope {
                        catalogs.take(MAX_ADDON_ROWS).map { c -> async { runCatching { AddonRow(c, repo.catalogPage(c, 0)) }.getOrNull() } }.awaitAll()
                    }
                    addonRows.value = loaded.filterNotNull().filter { it.items.isNotEmpty() }
                }
            }
        }
    }

    init { refresh() }

    fun refresh() {
        feeds.value = feeds.value.copy(loading = true, error = null)
        viewModelScope.launch {
            coroutineScope {
                val popularMovies = async { load(Feed.Popular(TitleType.Movie)) }
                val popularSeries = async { load(Feed.Popular(TitleType.Series)) }
                val newMovies = async { load(Feed.Year(TitleType.Movie, LocalDate.now().year)) }
                val topMovies = async { load(Feed.TopRated(TitleType.Movie)) }
                val topSeries = async { load(Feed.TopRated(TitleType.Series)) }

                val movies = popularMovies.await()
                val series = popularSeries.await()
                val top = topMovies.await()
                val topS = topSeries.await()
                val all = listOf(movies, series, newMovies.await(), top, topS)
                if (all.all { it == null }) {
                    feeds.value = HomeFeeds(loading = false, error = "Check your internet connection and try again.")
                    return@coroutineScope
                }
                // Hero: a fresh mix every day from what's trending (TMDB, with a key) and popular, minus films you've finished.
                val featured = featured(movies.orEmpty(), series.orEmpty(), newMovies.await().orEmpty())
                val featuredIds = featured.map { it.id }.toSet()
                // Tonight's pick: a highly rated title, changing once a day.
                val pickPool = (top.orEmpty().take(40) + topS.orEmpty().take(20)).filter { it.id !in featuredIds }
                val pick = pickPool.getOrNull(LocalDate.now().dayOfYear % pickPool.size.coerceAtLeast(1))
                feeds.value = HomeFeeds(
                    loading = false,
                    featured = featured,
                    tonightsPick = pick,
                    trendingMovies = movies.orEmpty().filter { it.id !in featuredIds },
                    trendingSeries = series.orEmpty().filter { it.id !in featuredIds },
                    newReleases = newMovies.await().orEmpty(),
                    topRated = top.orEmpty(),
                )
            }
        }
    }

    /** Changes the carousel's order each time the app opens; which titles it holds changes once a day. */
    private val openSeed = System.nanoTime()

    private suspend fun featured(movies: List<Title>, series: List<Title>, fresh: List<Title>): List<Title> = coroutineScope {
        val api = tmdb?.takeIf { it.isConnected }
        val trendM = async { api?.let { runCatching { it.trending(TitleType.Movie) }.getOrNull() }.orEmpty() }
        val trendS = async { api?.let { runCatching { it.trending(TitleType.Series) }.getOrNull() }.orEmpty() }
        val finished = runCatching { playback.portable() }.getOrDefault(emptyList()).filter { it.finished && ':' !in it.key }.map { it.key }.toSet()
        val picks = HeroPicker.pick(
            movies = trendM.await() + movies + fresh.take(10), series = trendS.await() + series,
            exclude = finished, day = LocalDate.now().toEpochDay(), seed = openSeed, count = HeroPicker.COUNT + 3,
        )
        // Trending titles come with TMDB ids: find their IMDb ids, so streams, logos and the page all work.
        val resolved = picks.map { t ->
            async {
                val (type, id) = Tmdb.parseTitleId(t.id) ?: return@async t
                val imdb = runCatching { api?.imdbId(type, id) }.getOrNull() ?: return@async null
                t.copy(id = imdb, logo = "https://images.metahub.space/logo/medium/$imdb/img")
            }
        }.awaitAll().filterNotNull()
        resolved.filter { it.id !in finished }.distinctBy { it.id }.take(HeroPicker.COUNT)
    }

    fun toggleWatchlist(title: Title) { viewModelScope.launch { library.toggleWatchlist(title) } }


    private suspend fun load(feed: Feed): List<Title>? = runCatching { metadata.feed(feed) }.getOrNull()
}

/**
 * Chooses the home carousel: films and series that have wide artwork, from the top of each list, a different set every
 * day ([day] seeds the pick) and in a new order every time the app opens ([seed]). Pure, so it is tested directly.
 */
object HeroPicker {
    const val COUNT = 7
    private const val SERIES = 2

    fun pick(movies: List<Title>, series: List<Title>, exclude: Set<String>, day: Long, seed: Long, count: Int = COUNT): List<Title> {
        fun List<Title>.eligible(top: Int) = filter { it.background != null && it.id !in exclude }.distinctBy { it.id }.take(top)
        val m = movies.eligible(30).shuffled(kotlin.random.Random(day))
        val s = series.eligible(15).shuffled(kotlin.random.Random(day * 31 + 7))
        val wantSeries = minOf(SERIES, s.size)
        val chosen = (s.take(wantSeries) + m.take(count - wantSeries)).let { c ->
            // Not enough films: fill from series (and the other way round).
            c + (s.drop(wantSeries) + m.drop(count - wantSeries)).take((count - c.size).coerceAtLeast(0))
        }.distinctBy { it.id }
        return chosen.shuffled(kotlin.random.Random(seed))
    }
}
