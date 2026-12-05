package com.cinemora.app.feature.details

import com.cinemora.app.core.data.metadata.ExternalRating
import com.cinemora.app.core.data.metadata.MdbList
import com.cinemora.app.core.data.metadata.RatingSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import com.cinemora.app.core.design.components.AmbientGlow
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


import com.cinemora.app.core.design.components.PosterRow
import com.cinemora.app.core.design.components.SectionHeader
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawWithContent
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
    /** Scores from rating sites via MDBList (only with a key). */
    val ratings: List<ExternalRating> = emptyList(),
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
    private val mdbList: MdbList? = null,
    private val traktSync: com.cinemora.app.core.data.sync.TraktSync? = null,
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
            // Ratings don't wait for the details: with an IMDb id they're asked at the same moment.
            var ratings: List<ExternalRating>? = null
            val early = if (resolvedId.value.startsWith("tt")) launch {
                ratings = fetchRatings()
                if (!loaded.value.loading) loaded.value = loaded.value.copy(ratings = ratings.orEmpty())
            } else null
            val details = try {
                fetch()
            } catch (e: Exception) {
                early?.cancel()
                loaded.value = DetailsState(loading = false, error = e.message ?: "Network error"); return@launch
            }
            loaded.value = DetailsState(loading = false, details = details, ratings = ratings.orEmpty())
            coroutineScope {
                if (early == null) launch { loadRatings() }
                loadExtras(details)
            }
        }
    }

    private suspend fun loadRatings() {
        val list = fetchRatings() ?: return
        loaded.value = loaded.value.copy(ratings = list)
    }

    private suspend fun fetchRatings(): List<ExternalRating>? {
        val api = mdbList?.takeIf { it.isConnected } ?: return null
        val rid = resolvedId.value.takeIf { it.startsWith("tt") } ?: return null
        return runCatching { api.ratings(type, rid) }.getOrDefault(emptyList())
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

    fun toggleWatchlist() {
        val t = state.value.details?.title ?: return
        val listed = state.value.entry?.watchlist != true
        viewModelScope.launch {
            library.toggleWatchlist(t)
            traktSync?.watchlistChanged(t.id, t.type, listed)
        }
    }
    fun toggleFavourite() { state.value.details?.title?.let { viewModelScope.launch { library.toggleFavourite(it) } } }

    fun toggleWatched(e: Episode) {
        val t = state.value.details?.title ?: return
        val watched = (e.season to e.number) in state.value.watched
        val target = StreamTarget.forEpisode(t, e, emptyList())
        viewModelScope.launch {
            playback?.setWatched(target.videoId, target.title, !watched)
            traktSync?.watchedChanged(target.videoId, !watched)
        }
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
    /** Opens the full list of sources to choose from by hand. */
    onSources: (StreamTarget) -> Unit = {},
    /** Video id one-tap Play is starting: the button shows a spinner (tap again to stop). */
    startingId: String? = null,
    /** Called once the Play target is known, so streams are fetched before the tap. */
    onPrefetch: (StreamTarget) -> Unit = {},
    onPerson: (Int) -> Unit = {},
    onOpen: (Title) -> Unit = {},
    onToggleWatched: (Episode) -> Unit = {},
    sharedKey: String? = null,
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val d = state.details
    val art = d?.title?.let { it.background ?: it.poster }
    Box(Modifier.fillMaxSize()) {
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        AmbientGlow(rememberArtworkTint(d?.title?.poster ?: art), moving = !list.isScrollInProgress)
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl)) {
            item("backdrop") {
                Backdrop(d?.title, sharedKey)
            }
            when {
                state.error != null -> item { ErrorState(state.error, onRetry) }
                d == null -> item { DetailsPlaceholder() }
                else -> {
                    val t = d.title
                    item("head") {
                        // Wide screens (tablets): the title, buttons and story on the left, the people beside them.
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val split = maxWidth >= SPLIT_MIN_WIDTH
                            val ex = state.extras
                            val crew = if (ex != null && ex.crew.isNotEmpty()) {
                                // One box per person, with all their jobs ("Director · Writer").
                                ex.crew.groupBy { it.id }.values.map { jobs -> CrewItem(jobs.mapNotNull { it.role }.distinct().joinToString(" · "), jobs.first().name, jobs.first().id) }
                            } else {
                                d.directors.map { CrewItem("Director", it, null) } + d.writers.take(4).map { CrewItem("Writer", it, null) }
                            } + if (ex == null || ex.cast.isEmpty()) d.cast.take(6).map { CrewItem("Starring", it, null) } else emptyList()
                        Row(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.section)) {
                        // Phones: the title block is centred under the artwork, like Home; the story below stays left-aligned.
                        val centre = !split
                        Column(if (split) Modifier.weight(1.2f) else Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = if (centre) Alignment.CenterHorizontally else Alignment.Start) {
                            HeroLogo(t, centered = centre)
                            Spacer(Modifier.height(14.dp))
                            // Cinemeta's score is IMDb's; TMDB's comes from the extras (or the title itself for TMDB-only ids).
                            val imdb = t.rating?.takeIf { t.id.startsWith("tt") }
                            val tmdbScore = state.extras?.rating ?: t.rating?.takeIf { !t.id.startsWith("tt") }
                            val meta = listOfNotNull(
                                t.year, d.runtime,
                                if (t.type == TitleType.Series && d.seasons.isNotEmpty()) d.seasons.count { it > 0 }.let { "$it season" + if (it == 1) "" else "s" } else null,
                                t.genres.take(2).joinToString(" / ").ifBlank { null },
                            ).joinToString("  ·  ")
                            Text(meta, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (centre) androidx.compose.ui.text.style.TextAlign.Center else null)
                            state.extras?.certification?.let { cert ->
                                Spacer(Modifier.height(10.dp))
                                AgeBadge(cert, centre)
                            }
                            val scores = state.ratings.ifEmpty {
                                listOfNotNull(
                                    imdb?.let { ExternalRating(RatingSource.Imdb, it, "%.1f".format(it)) },
                                    tmdbScore?.let { ExternalRating(RatingSource.Tmdb, it, "${(it * 10).roundToInt()}%") },
                                )
                            }
                            if (scores.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                RatingBadges(scores, centre)
                            }
                            Spacer(Modifier.height(20.dp))
                            val haptics = LocalHapticFeedback.current
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp, if (centre) Alignment.CenterHorizontally else Alignment.Start), verticalAlignment = Alignment.CenterVertically) {
                                val up = state.nextUp
                                val playTarget = when {
                                    t.type == TitleType.Movie -> StreamTarget.forMovie(t)
                                    up != null -> StreamTarget.forEpisode(t, up.episode, d.episodes)
                                    else -> null
                                }?.copy(rating = state.extras?.certification)
                                if (playTarget != null) {
                                    androidx.compose.runtime.LaunchedEffect(playTarget.videoId) { onPrefetch(playTarget) }
                                    val starting = startingId == playTarget.videoId
                                    Button(
                                        onClick = { onPlay(playTarget) },
                                        modifier = Modifier.weight(1f, fill = false).height(46.dp),
                                        contentPadding = PaddingValues(start = 16.dp, end = 18.dp),
                                    ) {
                                        if (starting) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.onPrimary)
                                        else Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            when {
                                                starting -> "Starting…"
                                                t.type == TitleType.Movie || up == null -> "Watch now"
                                                up.resume -> "Resume S${up.episode.season} E${up.episode.number}"
                                                else -> "Play S${up.episode.season} E${up.episode.number}"
                                            },
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (playTarget != null) RoundIcon(Icons.AutoMirrored.Filled.List, "All sources") { onSources(playTarget) }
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
                            if (crew.isNotEmpty() && !split) {
                                Spacer(Modifier.height(20.dp))
                                CrewGrid(crew, onPerson)
                            }
                        }
                        if (split && crew.isNotEmpty()) Column(Modifier.weight(1f).padding(top = 8.dp)) { CrewGrid(crew, onPerson) }
                        }
                        }
                    }
                    val ex = state.extras
                    if (ex != null && ex.cast.isNotEmpty()) item("cast") {
                        Column(Modifier.padding(top = s.section)) {
                            SectionHeader("Cast")
                            Box(Modifier.padding(horizontal = s.screen)) {
                                CrewGrid(ex.cast.take(12).map { CrewItem(it.role.orEmpty(), it.name, it.id, it.photo, cast = true) }, onPerson)
                            }
                        }
                    }
                    if (d.episodes.isNotEmpty()) item("episodes") {
                        Episodes(
                            d, state.watched, ex?.seasons.orEmpty(),
                            { onPlay(StreamTarget.forEpisode(t, it, d.episodes).copy(rating = ex?.certification)) },
                            onToggleWatched,
                            onFiles = { onSources(StreamTarget.forEpisode(t, it, d.episodes).copy(rating = ex?.certification)) },
                        )
                    }
                    ex?.collection?.takeIf { it.parts.size > 1 }?.let { col ->
                        item("collection") { TitleRow(col.name, col.parts, onOpen, "${col.parts.size} films") }
                    }
                    if (ex != null && ex.recommendations.isNotEmpty()) item("recs") { TitleRow("Recommendations", ex.recommendations, onOpen) }
                    if (ex != null && ex.similar.isNotEmpty()) item("similar") { TitleRow("More like this", ex.similar, onOpen) }
                }
            }
        }
        // Past the artwork, a solid bar keeps the list from running under the clock and the back button.
        val scrolled by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex >= 2 || (list.firstVisibleItemIndex == 1 && list.firstVisibleItemScrollOffset > 160) } }
        androidx.compose.animation.AnimatedVisibility(scrolled, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            Row(
                Modifier.fillMaxWidth().background(c.background).statusBarsPadding().height(56.dp).padding(start = 8.dp, end = s.screen),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.onBackground) }
                Spacer(Modifier.width(4.dp))
                Text(d?.title?.name.orEmpty(), style = MaterialTheme.typography.titleMedium, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // Over the artwork, the back button floats, clear of the status bar.
        if (!scrolled) IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
    }
}

/** Content width from which the title page puts the cast and crew beside the story. */
private val SPLIT_MIN_WIDTH = 760.dp

@Composable
private fun Backdrop(title: Title?, sharedKey: String?) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val h = if (maxWidth > 600.dp) (maxWidth * 0.45f).coerceAtMost(520.dp) else (maxWidth * 0.95f).coerceIn(320.dp, 460.dp)
        // The artwork fades out at the bottom into the glowing page behind.
        Box(Modifier.fillMaxWidth().height(h).sharedArt(sharedKey)) {
            Box(Modifier.fillMaxSize().fadeOutBottom(0.5f)) {
                if (title != null) Artwork(title.background ?: title.poster, title.name, Modifier.fillMaxSize(), showFallbackText = false)
                else Shimmer(Modifier.fillMaxSize())
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.25f to Color.Transparent)))
        }
    }
}

/** Each rating site's score in that site's own colours. */
@OptIn(ExperimentalLayoutApi::class)
/** The official age rating as an outlined plate, with the board's reasons beside it ("Violence · Language"). */
@Composable
private fun AgeBadge(r: com.cinemora.app.core.data.metadata.ContentRating, centre: Boolean) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(
            r.code, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = c.onBackground,
            modifier = Modifier.border(1.dp, c.onBackground.copy(alpha = 0.55f), RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
        )
        r.reasonLine?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = if (centre) androidx.compose.ui.text.style.TextAlign.Center else null, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
private fun RatingBadges(scores: List<ExternalRating>, centre: Boolean = false) {
    // One line, centred when it fits; when a title has more scores than fit it scrolls sideways, and the edges fade so a
    // badge is never simply cut off.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    val fade = Modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val w = 28.dp.toPx()
        if (scroll.value > 0) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = w), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        if (scroll.value < scroll.maxValue) drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - w, endX = size.width), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }
    // Shrink everything together just enough to fit the line (down to 72%); only past that does it scroll.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold)
    val valueStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val k = androidx.compose.runtime.remember(scores, maxWidth, labelStyle, valueStyle) {
        with(density) {
            val natural = scores.sumOf { r ->
                (measurer.measure(ratingStyle(r).label, labelStyle).size.width + measurer.measure(r.display, valueStyle).size.width).toDouble() + (10 + 6).dp.toPx()
            } + 12.dp.toPx() * (scores.size - 1).coerceAtLeast(0)
            RatingFit.scale(natural.toFloat(), maxWidth.toPx())
        }
    }
    Row(fade.horizontalScroll(scroll).widthIn(min = maxWidth), horizontalArrangement = Arrangement.spacedBy(12.dp * k, if (centre) Alignment.CenterHorizontally else Alignment.Start), verticalAlignment = Alignment.CenterVertically) {
        scores.forEach { r ->
            val (label, labelBg, labelInk, valueInk) = ratingStyle(r)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label, style = labelStyle.copy(fontSize = labelStyle.fontSize * k), color = labelInk, maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(labelBg).padding(horizontal = 5.dp * k, vertical = 1.dp),
                )
                Spacer(Modifier.width(6.dp * k))
                Text(r.display, style = valueStyle.copy(fontSize = valueStyle.fontSize * k), color = valueInk, maxLines = 1, softWrap = false)
            }
        }
    }
    }
}

/** How much the rating badges shrink to fit one line: never below [MIN], never above 1. */
object RatingFit {
    const val MIN = 0.72f
    /** A few percent spare, for rounding and font hinting. */
    fun scale(natural: Float, available: Float): Float =
        if (natural <= 0f || natural * 1.03f <= available) 1f else (available / (natural * 1.03f)).coerceIn(MIN, 1f)
}

private data class RatingStyle(val label: String, val labelBg: Color, val labelInk: Color, val valueInk: Color)

private fun ratingStyle(r: ExternalRating): RatingStyle = when (r.source) {
    RatingSource.Imdb -> RatingStyle("IMDb", Color(0xFFF5C518), Color.Black, Color(0xFFF5C518))
    RatingSource.Tmdb -> RatingStyle("TMDB", Color(0xFF0D253F), Color(0xFF01B4E4), Color(0xFF01B4E4))
    RatingSource.Tomatoes -> {
        val fresh = (if (r.value <= 10) r.value * 10 else r.value) >= 60
        RatingStyle(if (fresh) "Fresh" else "Rotten", Color(0xFFFA320A), Color.White, if (fresh) Color(0xFFFA5A3C) else Color(0xFF7FB800))
    }
    RatingSource.Audience -> RatingStyle("Audience", Color(0xFFFFB400), Color.Black, Color(0xFFFFB400))
    RatingSource.Metacritic -> {
        val c = when { r.value >= 61 -> Color(0xFF66CC33); r.value >= 40 -> Color(0xFFFFCC33); else -> Color(0xFFFF4C4C) }
        RatingStyle("Metacritic", c, Color.Black, c)
    }
    RatingSource.Letterboxd -> RatingStyle("Letterboxd", Color(0xFF14181C), Color(0xFF00E054), Color(0xFF40BCF4))
    RatingSource.Trakt -> RatingStyle("Trakt", Color(0xFFED1C24), Color.White, Color(0xFFFF5A5F))
    RatingSource.Mal -> RatingStyle("MAL", Color(0xFF2E51A2), Color.White, Color(0xFF6E8FD8))
}

private data class CrewItem(val role: String, val name: String, val personId: Int?, val photo: String? = null, val cast: Boolean = false)

/** Crew in neat outlined boxes, two (or more on wide screens) to a row; with TMDB, each opens the person's page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CrewGrid(items: List<CrewItem>, onPerson: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 10.dp
        // At least two boxes a row on a phone, up to four on a tablet.
        val columns = (maxWidth / 160.dp).toInt().coerceIn(2, 4)
        // Fixed rows with equal weights: pixel rounding can never push a box onto its own line.
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
          items.chunked(columns).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            rowItems.forEach { item ->
                val id = item.personId
                Row(
                    Modifier.weight(1f).height(if (item.cast) 60.dp else 56.dp).clip(MaterialTheme.shapes.small)
                        .border(1.dp, c.outline.copy(alpha = 0.7f), MaterialTheme.shapes.small)
                        .then(if (id != null) Modifier.clickable { onPerson(id) } else Modifier)
                        .padding(horizontal = if (item.cast) 8.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.cast) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(c.surfaceVariant), contentAlignment = Alignment.Center) {
                            if (item.photo != null) Artwork(item.photo, item.name, Modifier.fillMaxSize(), showFallbackText = false)
                            else Text(item.name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        if (item.cast) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (item.role.isNotBlank()) Text(item.role, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Text(item.role.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(3.dp))
                            Text(item.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
          }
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
private fun Episodes(d: TitleDetails, watched: Set<Pair<Int, Int>>, seasonInfo: List<SeasonInfo>, onEpisode: (Episode) -> Unit, onToggleWatched: (Episode) -> Unit, onFiles: (Episode) -> Unit) {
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
            "Tap to play · list button for all files · hold to mark watched.", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = s.screen, vertical = 2.dp),
        )
        episodes.forEach { e -> EpisodeRow(e, (e.season to e.number) in watched, { onEpisode(e) }, { onToggleWatched(e) }, { onFiles(e) }) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeRow(e: Episode, watched: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, onFiles: () -> Unit) {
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
        // Every file for this episode, with sizes, instead of the one-tap pick.
        Box(
            Modifier.padding(start = 6.dp).align(Alignment.CenterVertically).size(40.dp).clip(CircleShape)
                .background(c.surfaceVariant.copy(alpha = 0.7f)).clickable(onClickLabel = "Choose a file", onClick = onFiles),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.List, "Files for episode ${e.number}", Modifier.size(20.dp), tint = c.onBackground) }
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
