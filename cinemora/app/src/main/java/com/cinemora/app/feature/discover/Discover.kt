package com.cinemora.app.feature.discover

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
)

@OptIn(FlowPreview::class)
class DiscoverViewModel(private val metadata: MetadataProvider, private val tmdb: Tmdb? = null) : ViewModel() {
    private val _state = MutableStateFlow(DiscoverState(languagesAvailable = tmdb?.isConnected == true))
    val state: StateFlow<DiscoverState> = _state
    val genres: List<String> get() = metadata.genres

    init {
        tmdb?.let { t -> viewModelScope.launch { t.connected.collect { c -> _state.value = _state.value.copy(languagesAvailable = c) } } }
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
    fun setType(t: TitleType) { _state.value = _state.value.copy(type = t) }
}

private val Decades = listOf(2020, 2010, 2000, 1990, 1980, 1970, 1960)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverContent(
    state: DiscoverState,
    genres: List<String>,
    contentPadding: PaddingValues,
    onQuery: (String) -> Unit,
    onType: (TitleType) -> Unit,
    onBrowse: (BrowseSpec) -> Unit,
    onOpen: (Title) -> Unit,
    addonCatalogs: List<AddonCatalog> = emptyList(),
    onPerson: (Int) -> Unit = {},
) {
    val s = Cinemora.spacing
    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
    ) {
        item { ScreenTitle("Discover") }
        item { SearchField(state.query, onQuery, Modifier.padding(horizontal = s.screen)) }

        if (state.query.trim().length >= 2) {
            item { Spacer(Modifier.height(s.xl)) }
            when {
                state.searching -> item { ResultGridPlaceholder() }
                state.searchError != null -> item { EmptyState(Icons.Filled.Search, "Search unavailable", state.searchError) }
                state.movieResults.isEmpty() && state.seriesResults.isEmpty() && state.people.isEmpty() ->
                    item { EmptyState(Icons.Filled.Search, "No matches", "Try a different title or spelling.") }
                else -> {
                    if (state.people.isNotEmpty()) item {
                        PeopleRow("People", state.people.map { PersonItem(it.id, it.name, it.knownFor ?: it.department, it.photo) }, onPerson, Modifier.padding(bottom = s.xl))
                    }
                    if (state.movieResults.isNotEmpty()) item { ResultGrid("Movies", state.movieResults, onOpen) }
                    if (state.seriesResults.isNotEmpty()) item { ResultGrid("Series", state.seriesResults, onOpen) }
                }
            }
            return@LazyColumn
        }

        item {
            Segmented(
                options = TitleType.entries, selected = state.type, label = { it.label }, onSelect = onType,
                modifier = Modifier.padding(horizontal = s.screen, vertical = s.lg).fillMaxWidth(),
            )
        }
        item {
            SectionHeader("Mood Cinema", subtitle = "Start with how you feel")
            LazyRow(contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                items(Mood.entries) { mood -> MoodCard(mood) { onBrowse(BrowseSpec(state.type, "mood", mood.name)) } }
            }
        }
        item {
            Spacer(Modifier.height(s.section))
            SectionHeader("Explore")
            Row(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                listOf("Popular" to "popular", "Top Rated" to "top", "New" to "new").forEach { (label, kind) ->
                    ExploreTile(label, Modifier.weight(1f)) { onBrowse(BrowseSpec(state.type, kind, "")) }
                }
            }
        }
        val fromAddons = addonCatalogs.filter { it.type == state.type }
        if (fromAddons.isNotEmpty()) item {
            Spacer(Modifier.height(s.section))
            SectionHeader("From your add-ons")
            FlowRow(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fromAddons.forEach { c -> Pill("${c.name} · ${c.addonName}", onClick = { onBrowse(BrowseSpec(c.type, "addon", c.key)) }) }
            }
        }
        item {
            Spacer(Modifier.height(s.section))
            SectionHeader("Genres")
            FlowRow(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                genres.forEach { g -> Pill(g, onClick = { onBrowse(BrowseSpec(state.type, "genre", g)) }) }
            }
        }
        if (state.languagesAvailable) item {
            Spacer(Modifier.height(s.section))
            SectionHeader("Languages", subtitle = "Originally made in")
            FlowRow(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tmdb.LANGUAGES.forEach { (code, name) -> Pill(name, onClick = { onBrowse(BrowseSpec(state.type, "language", code)) }) }
            }
        }
        item {
            Spacer(Modifier.height(s.section))
            SectionHeader("Decades")
            FlowRow(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Decades.forEach { d -> Pill("${d}s", onClick = { onBrowse(BrowseSpec(state.type, "decade", d.toString())) }) }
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
private fun MoodCard(mood: Mood, onClick: () -> Unit) {
    Box(
        Modifier.size(200.dp, 116.dp).clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(mood.from, mood.to)))
            .pressable(onClick).padding(16.dp),
    ) {
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(mood.title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(mood.line, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun ExploreTile(label: String, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.height(64.dp).clip(MaterialTheme.shapes.medium).background(c.surface).pressable(onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.titleSmall, color = c.onSurface) }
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
