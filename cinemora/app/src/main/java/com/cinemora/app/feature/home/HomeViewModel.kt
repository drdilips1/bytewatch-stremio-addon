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

/** A row from an installed add-on's catalog. */
data class AddonRow(val catalog: AddonCatalog, val items: List<Title>)

data class HomeUiState(
    val feeds: HomeFeeds = HomeFeeds(),
    val watchlist: List<Title> = emptyList(),
    val continueWatching: List<PlaybackEntry> = emptyList(),
    val addonRows: List<AddonRow> = emptyList(),
) {
    val watchlistIds: Set<String> = watchlist.mapTo(HashSet()) { it.id }
}

class HomeViewModel(
    private val metadata: MetadataProvider,
    private val library: LibraryRepository,
    playback: PlaybackRepository,
    private val addons: AddonRepository? = null,
) : ViewModel() {
    private val feeds = MutableStateFlow(HomeFeeds())
    private val addonRows = MutableStateFlow<List<AddonRow>>(emptyList())

    val state: StateFlow<HomeUiState> = combine(feeds, library.watchlist, playback.continueWatching, addonRows) { f, w, c, a -> HomeUiState(f, w, c, a) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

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
                // Hero: the most popular titles that have proper backdrop artwork, mixing films and series.
                val featured = (movies.orEmpty().take(4) + series.orEmpty().take(2))
                    .filter { it.background != null }
                    .sortedByDescending { it.rating ?: 0.0 }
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

    fun toggleWatchlist(title: Title) { viewModelScope.launch { library.toggleWatchlist(title) } }

    private companion object { const val MAX_ADDON_ROWS = 12 }

    private suspend fun load(feed: Feed): List<Title>? = runCatching { metadata.feed(feed) }.getOrNull()
}
