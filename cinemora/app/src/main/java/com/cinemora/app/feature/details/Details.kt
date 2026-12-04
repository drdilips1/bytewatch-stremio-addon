package com.cinemora.app.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.library.LibraryEntry
import com.cinemora.app.core.data.library.LibraryRepository
import com.cinemora.app.core.data.metadata.MetadataProvider
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.Artwork
import com.cinemora.app.core.design.components.ErrorState
import com.cinemora.app.core.design.components.Pill
import com.cinemora.app.core.design.components.Shimmer
import com.cinemora.app.core.model.Episode
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleDetails
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.feature.home.HeroLogo
import com.cinemora.app.feature.streams.StreamTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailsState(
    val loading: Boolean = true,
    val error: String? = null,
    val details: TitleDetails? = null,
    val entry: LibraryEntry? = null,
)

class DetailsViewModel(
    private val metadata: MetadataProvider,
    private val library: LibraryRepository,
    private val type: TitleType,
    private val id: String,
    private val addons: AddonRepository? = null,
) : ViewModel() {
    private val loaded = MutableStateFlow(DetailsState())
    val state: StateFlow<DetailsState> = combine(loaded, library.state(id)) { s, e -> s.copy(entry = e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailsState())

    init { load() }

    fun load() {
        loaded.value = DetailsState(loading = true)
        viewModelScope.launch {
            loaded.value = try {
                DetailsState(loading = false, details = fetch())
            } catch (e: Exception) {
                DetailsState(loading = false, error = e.message ?: "Network error")
            }
        }
    }

    /** Cinemeta knows IMDb ids; titles from add-on catalogs (e.g. kitsu:…) get details from the add-on itself. */
    private suspend fun fetch(): TitleDetails {
        if (id.startsWith("tt")) {
            return try { metadata.details(type, id) } catch (e: Exception) { addons?.details(type, id) ?: throw e }
        }
        return addons?.details(type, id) ?: throw IllegalStateException("None of your add-ons provides details for this title")
    }

    fun toggleWatchlist() { state.value.details?.title?.let { viewModelScope.launch { library.toggleWatchlist(it) } } }
    fun toggleFavourite() { state.value.details?.title?.let { viewModelScope.launch { library.toggleFavourite(it) } } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailsContent(
    state: DetailsState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleFavourite: () -> Unit,
    onGenre: (TitleType, String) -> Unit,
    onTrailer: (String) -> Unit,
    onPlay: (StreamTarget) -> Unit = {},
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val d = state.details
    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl)) {
            item("backdrop") { Backdrop(d?.title) }
            when {
                state.error != null -> item { ErrorState(state.error, onRetry) }
                d == null -> item { DetailsPlaceholder() }
                else -> {
                    val t = d.title
                    item("head") {
                        Column(Modifier.padding(horizontal = s.screen)) {
                            HeroLogo(t)
                            Spacer(Modifier.height(12.dp))
                            val meta = listOfNotNull(
                                if (t.type == TitleType.Series) "Series" else "Film", t.year, d.runtime,
                                t.rating?.let { "★ %.1f".format(it) },
                                if (t.type == TitleType.Series && d.seasons.isNotEmpty()) d.seasons.count { it > 0 }.let { "$it season" + if (it == 1) "" else "s" } else null,
                            ).joinToString("  ·  ")
                            Text(meta, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                            Spacer(Modifier.height(18.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                val firstEpisode = d.episodes.firstOrNull { it.season > 0 } ?: d.episodes.firstOrNull()
                                val playTarget = when {
                                    t.type == TitleType.Movie -> StreamTarget(t.type, t.id, t.name, showName = t.name, backdrop = t.background ?: t.poster)
                                    firstEpisode != null -> firstEpisode.target(t)
                                    else -> null
                                }
                                if (playTarget != null) {
                                    Button(onClick = { onPlay(playTarget) }, contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)) {
                                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                                        Text(if (t.type == TitleType.Movie || firstEpisode == null) "Play" else "Play S${firstEpisode.season} E${firstEpisode.number}")
                                    }
                                }
                                val inList = state.entry?.watchlist == true
                                Button(
                                    onClick = onToggleWatchlist,
                                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.surfaceVariant, contentColor = c.onSurface),
                                ) {
                                    Icon(if (inList) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp)); Text(if (inList) "In Watchlist" else "Add to Watchlist")
                                }
                                val fav = state.entry?.favourite == true
                                FilledTonalIconButton(
                                    onClick = onToggleFavourite,
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = c.surfaceVariant),
                                ) {
                                    Icon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (fav) "Remove from favourites" else "Add to favourites", tint = if (fav) c.primary else c.onSurface)
                                }
                                d.trailerYoutubeId?.let { yt ->
                                    OutlinedButton(onClick = { onTrailer(yt) }, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Trailer")
                                    }
                                }
                            }
                            if (!t.overview.isNullOrBlank()) {
                                Spacer(Modifier.height(18.dp))
                                Text(t.overview, style = MaterialTheme.typography.bodyLarge, color = c.onBackground.copy(alpha = 0.9f))
                            }
                            if (t.genres.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    t.genres.forEach { g -> Pill(g, onClick = { onGenre(t.type, g) }) }
                                }
                            }
                            Credits("Director", d.directors)
                            Credits("Writers", d.writers)
                            Credits("Starring", d.cast)
                        }
                    }
                    if (d.episodes.isNotEmpty()) item("episodes") { Episodes(d) { onPlay(it.target(t)) } }
                }
            }
        }
        // Back button floats over the artwork, clear of the status bar.
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
    }
}

@Composable
private fun Backdrop(title: Title?) {
    val bg = MaterialTheme.colorScheme.background
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val h = if (maxWidth > 600.dp) (maxWidth * 0.45f).coerceAtMost(520.dp) else (maxWidth * 0.95f).coerceIn(320.dp, 460.dp)
        Box(Modifier.fillMaxWidth().height(h)) {
            if (title != null) Artwork(title.background ?: title.poster, title.name, Modifier.fillMaxSize(), showFallbackText = false)
            else Shimmer(Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.25f to Color.Transparent, 0.7f to bg.copy(alpha = 0.6f), 1f to bg)))
        }
    }
}

@Composable
private fun Credits(label: String, names: List<String>) {
    if (names.isEmpty()) return
    Spacer(Modifier.height(14.dp))
    Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(3.dp))
    Text(names.take(8).joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
}

@Composable
private fun Episodes(d: TitleDetails, onEpisode: (Episode) -> Unit) {
    val s = Cinemora.spacing
    val seasons = d.seasons
    var season by rememberSaveable(d.title.id) { mutableStateOf(seasons.firstOrNull() ?: 1) }
    Column(Modifier.padding(top = s.section)) {
        Text("Episodes", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(horizontal = s.screen))
        Spacer(Modifier.height(s.md))
        LazyRow(contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(seasons) { n -> Pill(if (n == 0) "Specials" else "Season $n", selected = n == season, onClick = { season = n }) }
        }
        Spacer(Modifier.height(s.lg))
        d.episodes.filter { it.season == season }.forEach { e -> EpisodeRow(e) { onEpisode(e) } }
    }
}

@Composable
private fun EpisodeRow(e: Episode, onClick: () -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = s.screen, vertical = 8.dp)) {
        Artwork(e.thumbnail, "E${e.number}", Modifier.width(132.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("${e.number}. ${e.name}", style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (e.released != null) Text(e.released, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            if (!e.overview.isNullOrBlank()) Text(e.overview, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Cinemeta episode ids are "tt…:season:episode", which is what stream add-ons expect. */
private fun Episode.target(t: Title) = StreamTarget(
    TitleType.Series, id.ifEmpty { "${t.id}:$season:$number" },
    "${t.name} · S$season E$number" + (name.takeIf { it.isNotBlank() && !it.startsWith("Episode ") }?.let { " · $it" } ?: ""),
    season to number,
    showName = t.name,
    episodeName = name.takeIf { it.isNotBlank() },
    backdrop = thumbnail ?: t.background ?: t.poster,
)

@Composable
private fun DetailsPlaceholder() {
    val s = Cinemora.spacing
    Column(Modifier.padding(horizontal = s.screen)) {
        Shimmer(Modifier.size(240.dp, 56.dp)); Spacer(Modifier.height(14.dp))
        Shimmer(Modifier.size(200.dp, 14.dp)); Spacer(Modifier.height(20.dp))
        Shimmer(Modifier.size(260.dp, 46.dp)); Spacer(Modifier.height(20.dp))
        repeat(4) { Shimmer(Modifier.fillMaxWidth().height(14.dp)); Spacer(Modifier.height(8.dp)) }
    }
}
