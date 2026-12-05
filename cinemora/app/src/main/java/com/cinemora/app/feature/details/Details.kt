package com.cinemora.app.feature.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import com.cinemora.app.core.design.components.AmbientGlow
import com.cinemora.app.core.design.components.TrailerBackdrop
import com.cinemora.app.core.design.components.fadeOutBottom
import com.cinemora.app.core.design.components.rememberArtworkTint
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import com.cinemora.app.core.data.metadata.SeasonInfo
import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.data.metadata.TmdbExtras
import com.cinemora.app.core.data.playback.NextUp
import com.cinemora.app.core.data.playback.PlaybackRepository
import com.cinemora.app.core.design.components.PeopleRow
import com.cinemora.app.core.design.components.PersonItem
import com.cinemora.app.core.design.components.PosterRow
import com.cinemora.app.core.design.components.SectionHeader
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.cinemora.app.R
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.cinemora.app.feature.home.RoundIcon
import com.cinemora.app.core.design.components.sharedArt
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
    /** Cast photos, recommendations, collection and season info: only with a TMDB key. */
    val extras: TmdbExtras? = null,
    /** Episodes (season to number) watched to the end or marked watched. */
    val watched: Set<Pair<Int, Int>> = emptySet(),
    /** What the main button plays: resume, next or first episode. */
    val nextUp: NextUp.Pick? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModel(
    private val metadata: MetadataProvider,
    private val library: LibraryRepository,
    private val type: TitleType,
    private val id: String,
    private val addons: AddonRepository? = null,
    private val tmdb: Tmdb? = null,
    private val playback: PlaybackRepository? = null,
) : ViewModel() {
    private val loaded = MutableStateFlow(DetailsState())
    /** Ids from TMDB ("tmdb:movie:603") become IMDb ids once resolved, so library and playback use one key. */
    private val resolvedId = MutableStateFlow(id)
    private val history = resolvedId.flatMapLatest { rid ->
        if (playback != null && type == TitleType.Series && rid.startsWith("tt")) playback.forShow(rid) else flowOf(emptyList())
    }
    val state: StateFlow<DetailsState> = combine(loaded, resolvedId.flatMapLatest { library.state(it) }, history) { s, e, h ->
        val episodes = s.details?.episodes.orEmpty()
        s.copy(entry = e, watched = NextUp.watched(h), nextUp = if (episodes.isEmpty()) null else NextUp.pick(episodes, h))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailsState())

    init { load() }

    fun load() {
        loaded.value = DetailsState(loading = true)
        viewModelScope.launch {
            val details = try {
                fetch()
            } catch (e: Exception) {
                loaded.value = DetailsState(loading = false, error = e.message ?: "Network error"); return@launch
            }
            loaded.value = DetailsState(loading = false, details = details)
            loadExtras(details)
        }
    }

    /** Cinemeta knows IMDb ids; titles from add-on catalogs (e.g. kitsu:…) get details from the add-on itself. */
    private suspend fun fetch(): TitleDetails {
        Tmdb.parseTitleId(id)?.let { (t, tmdbId) ->
            val api = tmdb ?: throw IllegalStateException("Add your TMDB key in Settings → Metadata to open this title")
            val imdb = runCatching { api.imdbId(t, tmdbId) }.getOrNull()
            if (imdb == null) return api.details(t, tmdbId)
            resolvedId.value = imdb
            return try { metadata.details(type, imdb) } catch (e: Exception) { api.details(t, tmdbId) }
        }
        if (id.startsWith("tt")) {
            return try { metadata.details(type, id) } catch (e: Exception) { addons?.details(type, id) ?: throw e }
        }
        return addons?.details(type, id) ?: throw IllegalStateException("None of your add-ons provides details for this title")
    }

    /** With a TMDB key: cast, recommendations, collection, and episode pictures/descriptions Cinemeta lacks. */
    private suspend fun loadExtras(details: TitleDetails) {
        val api = tmdb?.takeIf { it.isConnected } ?: return
        val rid = resolvedId.value
        val tmdbId = Tmdb.parseTitleId(id)?.second ?: (if (rid.startsWith("tt")) runCatching { api.findByImdb(type, rid) }.getOrNull() else null) ?: return
        val extras = runCatching { api.extras(type, tmdbId) }.getOrNull() ?: return
        loaded.value = loaded.value.copy(extras = extras)
        if (type != TitleType.Series || details.episodes.isEmpty()) return
        val seasons = details.episodes.map { it.season }.distinct().filter { it > 0 }.take(40)
        val fromTmdb = coroutineScope { seasons.map { n -> async { runCatching { api.season(tmdbId, n) }.getOrDefault(emptyList()) } }.awaitAll() }
            .flatten().associateBy { it.season to it.number }
        if (fromTmdb.isEmpty()) return
        val merged = details.episodes.map { e ->
            val t = fromTmdb[e.season to e.number] ?: return@map e
            e.copy(
                name = if (e.name.isBlank() || e.name.startsWith("Episode ")) t.name else e.name,
                overview = e.overview?.takeIf { it.isNotBlank() } ?: t.overview,
                thumbnail = e.thumbnail ?: t.thumbnail,
                released = e.released ?: t.released,
            )
        }
        loaded.value = loaded.value.copy(details = loaded.value.details?.copy(episodes = merged))
    }

    fun toggleWatchlist() { state.value.details?.title?.let { viewModelScope.launch { library.toggleWatchlist(it) } } }
    fun toggleFavourite() { state.value.details?.title?.let { viewModelScope.launch { library.toggleFavourite(it) } } }

    fun toggleWatched(e: Episode) {
        val t = state.value.details?.title ?: return
        val watched = (e.season to e.number) in state.value.watched
        val target = StreamTarget.forEpisode(t, e, emptyList())
        viewModelScope.launch { playback?.setWatched(target.videoId, target.title, !watched) }
    }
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
    onPerson: (Int) -> Unit = {},
    onOpen: (Title) -> Unit = {},
    onToggleWatched: (Episode) -> Unit = {},
    sharedKey: String? = null,
    trailerBackdrop: Boolean = false,
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val d = state.details
    val art = d?.title?.let { it.background ?: it.poster }
    // The trailer starts once the page has settled, muted; it shows only once YouTube says it's playing.
    var armed by remember(d?.trailerYoutubeId) { mutableStateOf(false) }
    var trailerPlaying by remember(d?.trailerYoutubeId) { mutableStateOf(false) }
    var muted by remember { mutableStateOf(true) }
    LaunchedEffect(d?.trailerYoutubeId, trailerBackdrop) {
        armed = false
        if (trailerBackdrop && d?.trailerYoutubeId != null) { kotlinx.coroutines.delay(1200); armed = true }
    }
    Box(Modifier.fillMaxSize()) {
        AmbientGlow(rememberArtworkTint(d?.title?.poster ?: art))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl)) {
            item("backdrop") {
                Backdrop(d?.title, sharedKey, d?.trailerYoutubeId?.takeIf { armed }, muted, trailerPlaying) { trailerPlaying = it }
            }
            when {
                state.error != null -> item { ErrorState(state.error, onRetry) }
                d == null -> item { DetailsPlaceholder() }
                else -> {
                    val t = d.title
                    item("head") {
                        Column(Modifier.padding(horizontal = s.screen)) {
                            HeroLogo(t)
                            Spacer(Modifier.height(14.dp))
                            // Cinemeta's score is IMDb's; TMDB's comes from the extras (or the title itself for TMDB-only ids).
                            val imdb = t.rating?.takeIf { t.id.startsWith("tt") }
                            val tmdbScore = state.extras?.rating ?: t.rating?.takeIf { !t.id.startsWith("tt") }
                            val meta = listOfNotNull(
                                t.year, d.runtime,
                                if (t.type == TitleType.Series && d.seasons.isNotEmpty()) d.seasons.count { it > 0 }.let { "$it season" + if (it == 1) "" else "s" } else null,
                                t.genres.take(2).joinToString(" / ").ifBlank { null },
                            ).joinToString("  ·  ")
                            Text(meta, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (imdb != null || tmdbScore != null) {
                                Spacer(Modifier.height(10.dp))
                                RatingBadges(imdb, tmdbScore)
                            }
                            Spacer(Modifier.height(20.dp))
                            val haptics = LocalHapticFeedback.current
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                val up = state.nextUp
                                val playTarget = when {
                                    t.type == TitleType.Movie -> StreamTarget.forMovie(t)
                                    up != null -> StreamTarget.forEpisode(t, up.episode, d.episodes)
                                    else -> null
                                }
                                if (playTarget != null) {
                                    Button(
                                        onClick = { onPlay(playTarget) },
                                        modifier = Modifier.weight(1f, fill = false).height(46.dp),
                                        contentPadding = PaddingValues(horizontal = 24.dp),
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                                        Text(
                                            when {
                                                t.type == TitleType.Movie || up == null -> "Watch now"
                                                up.resume -> "Resume S${up.episode.season} E${up.episode.number}"
                                                else -> "Play S${up.episode.season} E${up.episode.number}"
                                            },
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                val inList = state.entry?.watchlist == true
                                RoundIcon(
                                    if (inList) Icons.Filled.Check else Icons.Filled.Add,
                                    if (inList) "Remove from Watchlist" else "Add to Watchlist",
                                    tint = if (inList) c.primary else c.onBackground,
                                ) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onToggleWatchlist() }
                                val fav = state.entry?.favourite == true
                                RoundIcon(
                                    if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    if (fav) "Remove from favourites" else "Add to favourites",
                                    tint = if (fav) c.primary else c.onBackground,
                                ) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onToggleFavourite() }
                                d.trailerYoutubeId?.let { yt -> RoundIcon(ImageVector.vectorResource(R.drawable.ic_trailer), "Trailer") { onTrailer(yt) } }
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
                            val ex = state.extras
                            if (ex == null || ex.crew.isEmpty()) {
                                Credits("Director", d.directors)
                                Credits("Writers", d.writers)
                            } else {
                                ex.crew.groupBy { it.role ?: "" }.forEach { (role, people) -> Credits(role, people.map { it.name }) }
                            }
                            if (ex == null || ex.cast.isEmpty()) Credits("Starring", d.cast)
                        }
                    }
                    val ex = state.extras
                    if (ex != null && ex.cast.isNotEmpty()) item("cast") {
                        PeopleRow("Cast", ex.cast.map { PersonItem(it.id, it.name, it.role, it.photo) }, onPerson, Modifier.padding(top = s.section))
                    }
                    if (d.episodes.isNotEmpty()) item("episodes") {
                        Episodes(d, state.watched, ex?.seasons.orEmpty(), { onPlay(StreamTarget.forEpisode(t, it, d.episodes)) }, onToggleWatched)
                    }
                    ex?.collection?.takeIf { it.parts.size > 1 }?.let { col ->
                        item("collection") { TitleRow(col.name, col.parts, onOpen, "${col.parts.size} films") }
                    }
                    if (ex != null && ex.recommendations.isNotEmpty()) item("recs") { TitleRow("Recommendations", ex.recommendations, onOpen) }
                    if (ex != null && ex.similar.isNotEmpty()) item("similar") { TitleRow("More like this", ex.similar, onOpen) }
                }
            }
        }
        // Back button floats over the artwork, clear of the status bar.
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
        // Sound toggle for the background trailer, only while it plays.
        if (trailerPlaying) IconButton(
            onClick = { muted = !muted },
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) {
            Icon(
                ImageVector.vectorResource(if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_on),
                if (muted) "Turn trailer sound on" else "Mute trailer", tint = Color.White,
            )
        }
    }
}

@Composable
private fun Backdrop(title: Title?, sharedKey: String?, trailerId: String?, muted: Boolean, trailerPlaying: Boolean, onTrailerPlaying: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val h = if (maxWidth > 600.dp) (maxWidth * 0.45f).coerceAtMost(520.dp) else (maxWidth * 0.95f).coerceIn(320.dp, 460.dp)
        // The artwork (and trailer) fade out at the bottom into the glowing page behind.
        Box(Modifier.fillMaxWidth().height(h).sharedArt(sharedKey).fadeOutBottom(0.5f)) {
            if (title != null) Artwork(title.background ?: title.poster, title.name, Modifier.fillMaxSize(), showFallbackText = false)
            else Shimmer(Modifier.fillMaxSize())
            if (trailerId != null) {
                val alpha by animateFloatAsState(if (trailerPlaying) 1f else 0f, tween(800), label = "trailer")
                TrailerBackdrop(trailerId, muted, onTrailerPlaying, Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha })
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.25f to Color.Transparent)))
        }
    }
}

/** IMDb and TMDB scores, each in its own colours. Other services need their own keys and aren't shown. */
@Composable
private fun RatingBadges(imdb: Double?, tmdb: Double?) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (imdb != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "IMDb", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = Color.Black,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFF5C518)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("%.1f".format(imdb), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFFF5C518))
        }
        if (tmdb != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "TMDB", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold, brush = Brush.horizontalGradient(listOf(Color(0xFF90CEA1), Color(0xFF01B4E4)))),
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF0D253F)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("${(tmdb * 10).roundToInt()}%", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFF01B4E4))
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
private fun TitleRow(title: String, titles: List<Title>, onOpen: (Title) -> Unit, subtitle: String? = null) {
    Column(Modifier.padding(top = Cinemora.spacing.section)) {
        SectionHeader(title, subtitle = subtitle)
        PosterRow(titles, onOpen)
    }
}

@Composable
private fun Episodes(d: TitleDetails, watched: Set<Pair<Int, Int>>, seasonInfo: List<SeasonInfo>, onEpisode: (Episode) -> Unit, onToggleWatched: (Episode) -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val seasons = d.seasons
    var season by rememberSaveable(d.title.id) { mutableStateOf(seasons.firstOrNull() ?: 1) }
    Column(Modifier.padding(top = s.section)) {
        Text("Episodes", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(horizontal = s.screen))
        Spacer(Modifier.height(s.md))
        LazyRow(contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(seasons) { n -> Pill(if (n == 0) "Specials" else "Season $n", selected = n == season, onClick = { season = n }) }
        }
        val episodes = d.episodes.filter { it.season == season }
        val info = seasonInfo.firstOrNull { it.number == season }
        if (info != null && (info.poster != null || !info.overview.isNullOrBlank())) {
            Row(Modifier.padding(start = s.screen, end = s.screen, top = s.lg)) {
                if (info.poster != null) {
                    Artwork(info.poster, info.name, Modifier.width(72.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(info.name, style = MaterialTheme.typography.titleSmall, color = c.onBackground)
                    val seen = episodes.count { (it.season to it.number) in watched }
                    Text(
                        listOfNotNull(info.airDate?.take(4), "${episodes.size} episodes", if (seen > 0) "$seen watched" else null).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant,
                    )
                    if (!info.overview.isNullOrBlank()) {
                        Text(info.overview, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(s.lg))
        Text(
            "Long-press an episode to mark it watched or unwatched.", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = s.screen, vertical = 2.dp),
        )
        episodes.forEach { e -> EpisodeRow(e, (e.season to e.number) in watched, { onEpisode(e) }, { onToggleWatched(e) }) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeRow(e: Episode, watched: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = s.screen, vertical = 8.dp)) {
        Box(Modifier.width(132.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small)) {
            Artwork(e.thumbnail, "E${e.number}", Modifier.fillMaxSize())
            if (watched) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                Icon(
                    Icons.Filled.Check, "Watched", tint = Color.Black,
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp).clip(CircleShape).background(c.primary).padding(2.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("${e.number}. ${e.name}", style = MaterialTheme.typography.titleSmall, color = if (watched) c.onSurfaceVariant else c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val line = listOfNotNull(e.released, if (watched) "Watched" else null).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = if (watched) c.primary else c.onSurfaceVariant)
            if (!e.overview.isNullOrBlank()) Text(e.overview, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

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
