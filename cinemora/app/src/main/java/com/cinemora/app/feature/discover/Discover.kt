package com.cinemora.app.feature.discover

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.metadata.WatchProvider
import com.cinemora.app.core.data.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import com.cinemora.app.core.design.components.ErrorState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import com.cinemora.app.core.data.metadata.PersonResult
import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.design.components.PeopleRow
import com.cinemora.app.core.design.components.PersonItem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.addons.AddonCatalog
import com.cinemora.app.core.data.metadata.MetadataProvider
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.EmptyState
import com.cinemora.app.core.design.components.Pill
import com.cinemora.app.core.design.components.PosterCard
import com.cinemora.app.core.design.components.ScreenTitle
import com.cinemora.app.core.design.components.SectionHeader
import com.cinemora.app.core.design.components.Segmented
import com.cinemora.app.core.design.components.Shimmer
import com.cinemora.app.core.design.components.pressable
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class Mood(val title: String, val line: String, val genres: List<String>, val from: Color, val to: Color) {
    Thrilling("Something thrilling", "Pulse-racing and tense", listOf("Thriller", "Action"), Color(0xFF7A1F1F), Color(0xFF1A0B0B)),
    Peaceful("Something peaceful", "Gentle, warm, unhurried", listOf("Family", "Animation"), Color(0xFF2E5B4A), Color(0xFF0D1A15)),
    Emotional("Something emotional", "Stories that stay with you", listOf("Drama", "Romance"), Color(0xFF5B2E4F), Color(0xFF190D16)),
    Extraordinary("Something extraordinary", "Other worlds, big ideas", listOf("Sci-Fi", "Fantasy"), Color(0xFF243A73), Color(0xFF0A1022)),
    Funny("Something funny", "Pure, easy joy", listOf("Comedy"), Color(0xFF8A6417), Color(0xFF1F1606)),
    Mysterious("Something mysterious", "Secrets and slow reveals", listOf("Mystery", "Crime"), Color(0xFF3B3355), Color(0xFF0F0D17)),
}

data class DiscoverState(
    val type: TitleType = TitleType.Movie,
    val query: String = "",
    val searching: Boolean = false,
    val movieResults: List<Title> = emptyList(),
    val seriesResults: List<Title> = emptyList(),
    val searchError: String? = null,
    /** Actors and directors matching the search (TMDB key only). */
    val people: List<PersonResult> = emptyList(),
    /** Language browsing needs TMDB; hidden without a key. */
    val languagesAvailable: Boolean = false,
    /** What the grid below the filters shows. */
    val catalog: CatalogChoice = CatalogChoice.Popular,
    val genre: String? = null,
    /** Streaming services for [region] (TMDB key only). */
    val providers: List<WatchProvider> = emptyList(),
    val region: String = "US",
    /** "Best of" a year ("2025") or a decade ("2010s"); overrides [catalog] while set. */
    val year: String? = null,
) {
    /** Popular, Top Rated, streaming services and Best of can be narrowed by genre; other catalogs can't. */
    val genreEnabled: Boolean get() = year != null || catalog.kind == "popular" || catalog.kind == "top" || catalog.kind == "provider"
    val yearLabel: String get() = year?.let { BestOf.parse(it)?.label } ?: "Any year"
    val spec: BrowseSpec get() = if (year != null) BrowseSpec(type, "best", BestOf(year, 0, 0, genre).encoded) else when (catalog.kind) {
        "provider" -> BrowseSpec(type, "provider", "${catalog.value}|$region|${genre.orEmpty()}|${catalog.label}")
        else -> BrowseSpec(type, catalog.kind, if (genreEnabled) genre.orEmpty() else catalog.value)
    }
}

/** Countries offered for streaming-service lists. */
val WatchRegions = listOf(
    "IN" to "India", "US" to "United States", "GB" to "United Kingdom", "CA" to "Canada", "AU" to "Australia",
    "AE" to "UAE", "SG" to "Singapore", "DE" to "Germany", "FR" to "France", "ES" to "Spain", "IT" to "Italy",
    "NL" to "Netherlands", "JP" to "Japan", "KR" to "South Korea", "BR" to "Brazil", "MX" to "Mexico",
)

/** One entry of the catalog menu: a Cinemeta list, a mood, a decade, a language or an add-on catalog. */
data class CatalogChoice(val kind: String, val value: String, val label: String) {
    companion object {
        val Popular = CatalogChoice("popular", "", "Popular")
        val TopRated = CatalogChoice("top", "", "Top Rated")
        val New = CatalogChoice("new", "", "New this year")
    }
}

@OptIn(FlowPreview::class)
class DiscoverViewModel(
    private val metadata: MetadataProvider,
    private val tmdb: Tmdb? = null,
    private val addons: AddonRepository? = null,
    private val settings: SettingsRepository? = null,
    private val seen: (suspend () -> Set<String>)? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(DiscoverState(
        languagesAvailable = tmdb?.isConnected == true,
        region = java.util.Locale.getDefault().country.takeIf { it.length == 2 } ?: "US",
    ))
    val state: StateFlow<DiscoverState> = _state
    val genres: List<String> get() = metadata.genres
    private val pager = MutableStateFlow(newPager(_state.value.spec))
    /** The filtered grid. A new pager starts whenever the filters change. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val results: StateFlow<BrowseState> = pager.flatMapLatest { it.state }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowseState(loading = true))

    private fun newPager(spec: BrowseSpec) = BrowsePager(viewModelScope, metadata, spec, addons, tmdb, seen).also { it.loadMore() }

    private fun update(f: (DiscoverState) -> DiscoverState) {
        val before = _state.value.spec
        _state.value = f(_state.value)
        if (_state.value.spec != before) pager.value = newPager(_state.value.spec)
    }

    fun setCatalog(c: CatalogChoice) = update { it.copy(catalog = c, year = null) }
    /** Picking a year shows the best of it; "Any year" goes back to the catalog. */
    fun setYear(y: String?) = update { it.copy(year = y) }
    fun setRegion(code: String) {
        update { it.copy(region = code) }
        viewModelScope.launch { settings?.setWatchRegion(code) }
    }

    private fun loadProviders() {
        val api = tmdb?.takeIf { it.isConnected } ?: return
        val st = _state.value
        viewModelScope.launch {
            val list = runCatching { api.providers(st.type, st.region) }.getOrDefault(emptyList())
            if (_state.value.type == st.type && _state.value.region == st.region) _state.value = _state.value.copy(providers = list)
        }
    }
    fun setGenre(g: String?) = update { it.copy(genre = g) }
    fun loadMore() = pager.value.loadMore()

    init {
        tmdb?.let { t -> viewModelScope.launch { t.connected.collect { c -> _state.value = _state.value.copy(languagesAvailable = c); loadProviders() } } }
        settings?.let { st -> viewModelScope.launch { st.settings.first().watchRegion?.let { if (it != _state.value.region) { update { s -> s.copy(region = it) } } } } }
        viewModelScope.launch { _state.map { it.type to it.region }.distinctUntilChanged().collect { loadProviders() } }
        viewModelScope.launch {
            _state.map { it.query.trim() }.distinctUntilChanged().debounce(350).collectLatest { q ->
                if (q.length < 2) {
                    _state.value = _state.value.copy(searching = false, movieResults = emptyList(), seriesResults = emptyList(), people = emptyList(), searchError = null)
                    return@collectLatest
                }
                _state.value = _state.value.copy(searching = true, searchError = null)
                try {
                    val (m, s, p) = coroutineScope {
                        val m = async { runCatching { metadata.search(TitleType.Movie, q) } }
                        val s = async { runCatching { metadata.search(TitleType.Series, q) } }
                        val p = async { if (tmdb?.isConnected == true) runCatching { tmdb.searchPeople(q) }.getOrDefault(emptyList()) else emptyList() }
                        Triple(m.await(), s.await(), p.await())
                    }
                    val error = if (m.isFailure && s.isFailure && p.isEmpty()) "Search is unavailable right now." else null
                    _state.value = _state.value.copy(
                        searching = false, movieResults = m.getOrDefault(emptyList()), seriesResults = s.getOrDefault(emptyList()),
                        people = p.filter { it.photo != null || it.knownFor != null }.take(20), searchError = error,
                    )
                } catch (e: Exception) {
                    _state.value = _state.value.copy(searching = false, searchError = e.message)
                }
            }
        }
    }

    fun setQuery(q: String) { _state.value = _state.value.copy(query = q) }
    fun setType(t: TitleType) = update { st ->
        // An add-on catalog belongs to one type; switching type goes back to Popular.
        st.copy(type = t, catalog = if (st.catalog.kind == "addon") CatalogChoice.Popular else st.catalog, providers = if (t == st.type) st.providers else emptyList())
    }
}

private val Decades = listOf(2020, 2010, 2000, 1990, 1980, 1970, 1960)

@Composable
fun DiscoverContent(
    state: DiscoverState,
    results: BrowseState,
    genres: List<String>,
    contentPadding: PaddingValues,
    onQuery: (String) -> Unit,
    onType: (TitleType) -> Unit,
    onCatalog: (CatalogChoice) -> Unit,
    onGenre: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (Title) -> Unit,
    addonCatalogs: List<AddonCatalog> = emptyList(),
    onPerson: (Int) -> Unit = {},
    onRegion: (String) -> Unit = {},
    onYear: (String?) -> Unit = {},
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val searching = state.query.trim().length >= 2
    val grid = rememberLazyGridState()
    val nearEnd by remember { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 9 } }
    LaunchedEffect(nearEnd, results.items.size, searching) { if (!searching && nearEnd && results.items.isNotEmpty()) onLoadMore() }
    PrefetchPosters(results.items) { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(s.poster - 14.dp),
        state = grid,
        modifier = Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        item(span = full) {
            Column {
                ScreenTitle("Discover", inset = false)
                SearchField(state.query, onQuery)
            }
        }
        if (searching) {
            item(span = full) {
                Column(Modifier.bleed(s.screen)) {
                    Spacer(Modifier.height(s.md))
                    when {
                        state.searching -> ResultGridPlaceholder()
                        state.searchError != null -> EmptyState(Icons.Filled.Search, "Search unavailable", state.searchError)
                        state.movieResults.isEmpty() && state.seriesResults.isEmpty() && state.people.isEmpty() ->
                            EmptyState(Icons.Filled.Search, "No matches", "Try a different title or spelling.")
                        else -> {
                            if (state.people.isNotEmpty()) {
                                PeopleRow("People", state.people.map { PersonItem(it.id, it.name, it.knownFor ?: it.department, it.photo) }, onPerson, Modifier.padding(bottom = s.xl))
                            }
                            if (state.movieResults.isNotEmpty()) ResultGrid("Movies", state.movieResults, onOpen)
                            if (state.seriesResults.isNotEmpty()) ResultGrid("Series", state.seriesResults, onOpen)
                        }
                    }
                }
            }
            return@LazyVerticalGrid
        }
        item(span = full) {
            Column {
                // Four dropdowns sharing the row evenly: type, catalog, genre, year.
                Row(Modifier.fillMaxWidth().padding(top = s.lg), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // The catalog names are the longest, so its pill gets the most room.
                    FilterMenu(state.type.label, TitleType.entries.map { MenuEntry(it.label, it == state.type) { onType(it) } }, modifier = Modifier.weight(0.9f))
                    FilterMenu(
                        if (state.year != null) "Catalog" else state.catalog.label, catalogEntries(state, addonCatalogs, onCatalog, onRegion),
                        modifier = Modifier.weight(1.35f), active = state.year == null,
                    )
                    FilterMenu(
                        state.genre?.takeIf { state.genreEnabled } ?: "Genre",
                        listOf(MenuEntry("All genres", state.genre == null) { onGenre(null) }) + genres.map { g -> MenuEntry(g, g == state.genre) { onGenre(g) } },
                        enabled = state.genreEnabled, modifier = Modifier.weight(1f),
                    )
                    FilterMenu(
                        state.year ?: "Year",
                        listOf(MenuEntry("Any year", state.year == null) { onYear(null) }, MenuEntry("Best of the year", false, header = true)) +
                            BestOf.choices().map { y -> MenuEntry(BestOf.parse(y)!!.label, y == state.year) { onYear(y) } }
                                .let { all -> val split = all.indexOfFirst { it.label.startsWith("Best of the ") }; if (split < 0) all else all.take(split) + MenuEntry("Best of the decade", false, header = true) + all.drop(split) },
                        modifier = Modifier.weight(0.85f), active = state.year != null,
                    )
                }
                Text(
                    if (state.genreEnabled) state.spec.title else "${state.catalog.label} · ${state.type.label}", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant,
                    modifier = Modifier.padding(top = s.md),
                )
            }
        }
        items(results.items, key = { it.id }) { PosterCard(it, onClick = { onOpen(it) }) }
        if (results.loading && results.items.isEmpty()) items(12) { Shimmer(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
        if (results.loading && results.items.isNotEmpty()) item(span = full) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
        }
        if (results.error != null) item(span = full) { ErrorState(results.error, onLoadMore) }
        if (!results.loading && results.error == null && results.items.isEmpty()) item(span = full) {
            EmptyState(Icons.Filled.Search, "Nothing here", "Try another catalog or genre.")
        }
    }
}

/** Lets a full-width grid item reach the screen edges, for rows that bring their own side padding. */
private fun Modifier.bleed(side: Dp) = layout { m, cons ->
    val extra = (side * 2).roundToPx()
    val w = cons.maxWidth + extra
    val p = m.measure(cons.copy(minWidth = w, maxWidth = w))
    layout(cons.maxWidth, p.height) { p.place(-extra / 2, 0) }
}

private class MenuEntry(val label: String, val selected: Boolean, val header: Boolean = false, val onClick: () -> Unit = {})

private fun catalogEntries(state: DiscoverState, addonCatalogs: List<AddonCatalog>, onCatalog: (CatalogChoice) -> Unit, onRegion: (String) -> Unit): List<MenuEntry> {
    fun e(choice: CatalogChoice) = MenuEntry(choice.label, state.year == null && choice == state.catalog) { onCatalog(choice) }
    val out = ArrayList<MenuEntry>()
    out += listOf(CatalogChoice.Popular, CatalogChoice.TopRated, CatalogChoice.New).map(::e)
    if (state.providers.isNotEmpty()) {
        val regionName = WatchRegions.firstOrNull { it.first == state.region }?.second ?: state.region
        out += MenuEntry("Streaming services · $regionName", false, header = true)
        out += state.providers.map { e(CatalogChoice("provider", it.id.toString(), it.name)) }
    }
    val fromAddons = addonCatalogs.filter { it.type == state.type }
    if (fromAddons.isNotEmpty()) {
        out += MenuEntry("Your add-ons", false, header = true)
        out += fromAddons.map { e(CatalogChoice("addon", it.key, "${it.name} · ${it.addonName}")) }
    }
    out += MenuEntry("Moods", false, header = true)
    out += Mood.entries.map { e(CatalogChoice("mood", it.name, it.title)) }
    out += MenuEntry("Decades", false, header = true)
    out += Decades.map { e(CatalogChoice("decade", it.toString(), "${it}s")) }
    if (state.languagesAvailable) {
        out += MenuEntry("Languages", false, header = true)
        out += Tmdb.LANGUAGES.map { (code, name) -> e(CatalogChoice("language", code, name)) }
        out += MenuEntry("Streaming region", false, header = true)
        out += WatchRegions.map { (code, name) -> MenuEntry(name, code == state.region) { onRegion(code) } }
    }
    return out
}

/** A pill that opens a menu of choices, like a compact dropdown. */
@Composable
private fun FilterMenu(label: String, entries: List<MenuEntry>, enabled: Boolean = true, modifier: Modifier = Modifier, active: Boolean = true) {
    val c = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceVariant).alpha(if (enabled) 1f else 0.45f)
                .clickable(enabled = enabled) { open = true }.padding(start = 10.dp, end = 0.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                label, style = MaterialTheme.typography.labelLarge, color = if (active) c.onSurface else c.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Icon(Icons.Filled.ArrowDropDown, null, tint = c.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 420.dp), shape = MaterialTheme.shapes.medium, containerColor = c.surfaceContainerHighest,
        ) {
            entries.forEach { e ->
                if (e.header) {
                    Text(e.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
                } else DropdownMenuItem(
                    text = { Text(e.label, color = if (e.selected) c.primary else c.onSurface) },
                    trailingIcon = if (e.selected) ({ Icon(Icons.Filled.Check, null, tint = c.primary) }) else null,
                    onClick = { open = false; e.onClick() },
                )
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceVariant).padding(start = 18.dp, end = 4.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Movies, series, people…", style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface),
                cursorBrush = SolidColor(c.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Clear, "Clear search", tint = c.onSurfaceVariant) }
    }
}

@Composable
private fun ResultGrid(title: String, items: List<Title>, onOpen: (Title) -> Unit) {
    val s = Cinemora.spacing
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth - s.screen * 2 + s.md) / (s.poster - 14.dp + s.md)).toInt().coerceAtLeast(3)
        Column(Modifier.padding(bottom = s.xl)) {
            SectionHeader(title)
            items.chunked(columns).forEach { row ->
                Row(Modifier.padding(horizontal = s.screen, vertical = s.sm), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                    row.forEach { PosterCard(it, onClick = { onOpen(it) }, modifier = Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ResultGridPlaceholder() {
    val s = Cinemora.spacing
    Row(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
        repeat(3) { Shimmer(Modifier.weight(1f).aspectRatio(2f / 3f)) }
    }
}
