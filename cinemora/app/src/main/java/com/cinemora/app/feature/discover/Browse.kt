package com.cinemora.app.feature.discover

import com.cinemora.app.core.data.metadata.Tmdb

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.addons.AddonCatalog
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.metadata.Feed
import com.cinemora.app.core.data.metadata.MetadataProvider
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.EmptyState
import com.cinemora.app.core.design.components.ErrorState
import com.cinemora.app.core.design.components.PosterCard
import com.cinemora.app.core.design.components.Shimmer
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

/** What a browse page shows. Encoded in the navigation route as kind/value. */
data class BrowseSpec(val type: TitleType, val kind: String, val value: String) {
    val title: String
        get() = when (kind) {
            "popular" -> if (value.isBlank()) "Popular ${type.label}" else "Popular $value ${type.label}"
            "top" -> if (value.isBlank()) "Top Rated ${type.label}" else "Top Rated $value ${type.label}"
            "new" -> "New ${type.label}"
            "decade" -> "${type.label} of the ${value}s"
            "best" -> BestOf.parse(value)?.let { b -> listOfNotNull("Best", b.genre, type.label, "of", b.label.removePrefix("Best of ")).joinToString(" ") } ?: "Best ${type.label}"
            "mood" -> Mood.entries.firstOrNull { it.name == value }?.title ?: value
            "addon" -> AddonCatalog.keyParts(value)?.first() ?: "Add-on"
            "provider" -> value.split('|').let { p -> listOfNotNull(p.getOrNull(3), p.getOrNull(2)?.ifBlank { null }, type.label).joinToString(" ") }
            "language" -> "${Tmdb.LANGUAGES.firstOrNull { it.first == value }?.second ?: value} ${type.label}"
            else -> "$value ${type.label}"
        }

    fun feeds(): List<Feed> = when (kind) {
        "popular" -> listOf(if (value.isBlank()) Feed.Popular(type) else Feed.Genre(type, value))
        "top" -> listOf(Feed.TopRated(type, value.ifBlank { null }))
        "new" -> listOf(Feed.Year(type, LocalDate.now().year))
        "decade" -> value.toIntOrNull()?.let { start -> (start..start + 9).filter { it <= LocalDate.now().year }.map { Feed.Year(type, it) } }.orEmpty()
        "mood" -> Mood.entries.firstOrNull { it.name == value }?.genres?.map { Feed.Genre(type, it) }.orEmpty()
        "best" -> BestOf.parse(value)?.let { b -> (b.from..b.to).reversed().map { Feed.Year(type, it) } }.orEmpty()
        else -> listOf(Feed.Genre(type, value))
    }
}

/**
 * A "Best of" choice: one year ("2025") or a decade ("2010s"), with an optional genre, encoded as "2025|Action".
 */
data class BestOf(val key: String, val from: Int, val to: Int, val genre: String?) {
    val label get() = if (from == to) "Best of $from" else "Best of the ${from}s"
    val encoded get() = "$key|${genre.orEmpty()}"

    companion object {
        /** Without TMDB, a Cinemeta year list is kept to titles rated this high or better. */
        const val FALLBACK_MIN_RATING = 7.0

        fun parse(value: String): BestOf? {
            val key = value.substringBefore('|')
            val genre = value.substringAfter('|', "").ifBlank { null }
            val now = LocalDate.now().year
            return when {
                key.endsWith("s") -> key.dropLast(1).toIntOrNull()?.takeIf { it % 10 == 0 }?.let { BestOf(key, it, minOf(it + 9, now), genre) }
                else -> key.toIntOrNull()?.let { BestOf(key, it, it, genre) }
            }
        }

        /** The Year menu: this year back to 2000 one by one, then decades back to the 1950s. */
        fun choices(now: Int = LocalDate.now().year): List<String> =
            (now downTo 2000).map { it.toString() } + (((now / 10) * 10 - 10) downTo 1950 step 10).map { "${it}s" }
    }
}

data class BrowseState(
    val items: List<Title> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val endReached: Boolean = false,
)

/** Pages through one or more feeds, interleaving them and dropping duplicates. */
class BrowsePager(
    private val scope: CoroutineScope,
    private val metadata: MetadataProvider,
    val spec: BrowseSpec,
    private val addons: AddonRepository? = null,
    private val tmdb: Tmdb? = null,
    /** IMDb ids of titles the user has finished, left out of mood pages. */
    private val seen: (suspend () -> Set<String>)? = null,
) {
    private val _state = MutableStateFlow(BrowseState())
    private val mood = if (spec.kind == "mood") Mood.entries.firstOrNull { it.name == spec.value } else null
    /** Mood Cinema 2.0 with a TMDB key: one quality-filtered discover query across the mood's genres. */
    private val tmdbMood get() = mood != null && tmdb?.connected?.value == true
    private val best = if (spec.kind == "best") BestOf.parse(spec.value) else null
    /** Best of a year with a TMDB key: one discover query sorted by rating. */
    private val tmdbBest get() = best != null && tmdb?.connected?.value == true
    val state: StateFlow<BrowseState> = _state
    /** For an add-on catalog page: the catalog, rebuilt from the route. */
    private val addonCatalog: AddonCatalog? = if (spec.kind == "addon") AddonCatalog.keyParts(spec.value)?.let { (name, id, type, url) ->
        AddonCatalog(url, "", TitleType.from(type), id, name, supportsSkip = true)
    } else null
    private val feeds = if (addonCatalog != null || spec.kind == "language" || spec.kind == "provider") listOf(Feed.Popular(spec.type)) else spec.feeds()
    private var tmdbPage = 0
    private val skips = IntArray(feeds.size)
    private val exhausted = BooleanArray(feeds.size)


    fun loadMore() {
        val s = _state.value
        if (s.loading || s.endReached) return
        _state.value = s.copy(loading = true, error = null)
        scope.launch {
            try {
                val pages = coroutineScope {
                    feeds.indices.map { i ->
                        async {
                            when {
                                exhausted[i] -> emptyList()
                                addonCatalog != null && addons != null -> addons.catalogPage(addonCatalog, skips[i])
                                spec.kind == "provider" -> {
                                    val p = spec.value.split('|')
                                    (tmdb ?: throw IllegalStateException("Add your TMDB key in Settings → Metadata"))
                                        .byProvider(spec.type, p[0].toInt(), p[1], tmdbPage + 1, p.getOrNull(2)?.ifBlank { null }).also { tmdbPage++ }
                                }
                                spec.kind == "language" -> (tmdb ?: throw IllegalStateException("Add your TMDB key in Settings → Metadata"))
                                    .byLanguage(spec.type, spec.value, tmdbPage + 1).also { tmdbPage++ }
                                tmdbBest -> if (i == 0) tmdb!!.bestOf(spec.type, best!!.from, best.to, tmdbPage + 1, best.genre).also { tmdbPage++ } else emptyList<Title>().also { exhausted[i] = true }
                                tmdbMood -> if (i == 0) tmdb!!.byMood(spec.type, mood!!.genres, tmdbPage + 1).also { tmdbPage++ } else emptyList<Title>().also { exhausted[i] = true }
                                else -> metadata.feed(feeds[i], skips[i])
                            }
                        }
                    }.awaitAll()
                }
                pages.forEachIndexed { i, p -> skips[i] += p.size; if (p.isEmpty()) exhausted[i] = true }
                val merged = interleave(pages)
                val seen = _state.value.items.mapTo(HashSet()) { it.id }
                // Moods: good films only (rated 6.5+ where a rating is known), and nothing already watched.
                val skip = if (mood != null) runCatching { this@BrowsePager.seen?.invoke() }.getOrNull().orEmpty() else emptySet()
                val unique = merged.filter { seen.add(it.id) }
                val fresh = unique.filter { mood == null || ((it.rating ?: 10.0) >= 6.5 && it.id !in skip) }
                    .filter { t -> best == null || tmdbBest || ((t.rating ?: 0.0) >= BestOf.FALLBACK_MIN_RATING && (best.genre == null || best.genre in t.genres)) }
                _state.value = BrowseState(
                    items = _state.value.items + fresh,
                    endReached = exhausted.all { it } || unique.isEmpty(),
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: "Network error")
            }
        }
    }

    private fun interleave(lists: List<List<Title>>): List<Title> {
        val out = ArrayList<Title>()
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) lists.forEach { l -> l.getOrNull(i)?.let(out::add) }
        return out
    }
}


class BrowseViewModel(
    metadata: MetadataProvider,
    val spec: BrowseSpec,
    addons: AddonRepository? = null,
    tmdb: Tmdb? = null,
    seen: (suspend () -> Set<String>)? = null,
) : ViewModel() {
    private val pager = BrowsePager(viewModelScope, metadata, spec, addons, tmdb, seen)
    val state: StateFlow<BrowseState> = pager.state
    init { pager.loadMore() }
    fun loadMore() = pager.loadMore()
}

@Composable
fun BrowseContent(
    title: String,
    state: BrowseState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (Title) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val s = Cinemora.spacing
    val grid = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 9 }
    }
    LaunchedEffect(nearEnd, state.items.size) { if (nearEnd && state.items.isNotEmpty()) onLoadMore() }
    PrefetchPosters(state.items) { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(s.poster - 14.dp),
        state = grid,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.statusBarsPadding().padding(top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground) }
                Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            }
        }
        items(state.items, key = { it.id }) { PosterCard(it, onClick = { onOpen(it) }) }
        if (state.loading && state.items.isEmpty()) {
            items(12) { Shimmer(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
        }
        if (state.loading && state.items.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.padding(4.dp)) }
            }
        }
        if (state.error != null) item(span = { GridItemSpan(maxLineSpan) }) { ErrorState(state.error, onRetry) }
        if (!state.loading && state.error == null && state.items.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Filled.Search, "Nothing here yet", "Try another genre or decade.") }
        }
    }
}

/**
 * Starts downloading covers as soon as a page of results arrives, at the size the grid shows them,
 * so they're usually ready by the time they scroll into view.
 */
@Composable
fun PrefetchPosters(items: List<Title>, lastVisible: () -> Int) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Follows the scroll: only the dozen covers after the last one on screen, three at a time.
    val upTo by remember { derivedStateOf { lastVisible() / 6 } }
    LaunchedEffect(items.size, upTo) {
        kotlinx.coroutines.delay(300) // let the covers on screen start first
        com.cinemora.app.core.design.components.ArtworkPrefetch.fetch(
            context, com.cinemora.app.core.design.components.ArtworkPrefetch.nextPosters(items, lastVisible()),
        )
    }
}
