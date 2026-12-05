package com.cinemora.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.sp
import com.cinemora.app.core.design.components.ProgressPosterCard
import com.cinemora.app.core.design.components.rememberArtworkTint
import com.cinemora.app.core.design.components.AmbientGlow
import com.cinemora.app.core.design.components.fadeOutBottom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import com.cinemora.app.core.design.components.pressable
import com.cinemora.app.core.data.playback.PlaybackEntry
import com.cinemora.app.core.design.components.ContinueCard
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import coil3.request.allowHardware
import coil3.toBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import coil3.SingletonImageLoader
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.Artwork
import com.cinemora.app.core.design.components.BackdropCard
import com.cinemora.app.core.design.components.ErrorState
import com.cinemora.app.core.design.components.PosterRow
import com.cinemora.app.core.design.components.PosterRowPlaceholder
import com.cinemora.app.core.design.components.SectionHeader
import com.cinemora.app.core.design.components.Shimmer
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.delay

@Composable
fun HomeContent(
    state: HomeUiState,
    contentPadding: PaddingValues,
    onOpen: (Title) -> Unit,
    onToggleWatchlist: (Title) -> Unit,
    onRetry: () -> Unit,
    onPlay: (PlaybackEntry) -> Unit = {},
    onUpNext: (UpNext) -> Unit = {},
    /** Films: open the stream page straight away. */
    onWatch: (Title) -> Unit = onOpen,
) {
    val s = Cinemora.spacing
    val f = state.feeds
    val c = MaterialTheme.colorScheme
    PrefetchArtwork(f)
    // Soft glow in the colour of the banner artwork, fading into the page.
    var heroArt by remember { mutableStateOf<String?>(null) }
    val tint = rememberArtworkTint(heroArt)
    val glow by animateColorAsState(tint?.let { lerp(c.background, it, if (Cinemora.palette.dark) 0.16f else 0.10f) } ?: c.background, tween(700), label = "glow")
    Box(Modifier.fillMaxSize()) {
    // Slowly drifting light in the banner's colour behind the whole page.
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    AmbientGlow(tint, moving = !list.isScrollInProgress)
    LazyColumn(
        Modifier.fillMaxSize(), state = list,
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
    ) {
        item("hero") {
            when {
                f.featured.isNotEmpty() -> Hero(f.featured, state.watchlistIds, glow, onOpen, onWatch, onToggleWatchlist) { heroArt = it }
                f.loading -> HeroPlaceholder()
                else -> Spacer(Modifier.statusBarsPadding().height(s.xl))
            }
        }
        if (f.error != null) {
            item("error") { ErrorState(f.error, onRetry) }
            return@LazyColumn
        }
        if (state.continueWatching.isNotEmpty()) {
            item("continue") {
                Column(Modifier.padding(top = s.xl)) {
                    SectionHeader("Continue Watching")
                    LazyRow(contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                        items(state.continueWatching, key = { it.key }) { e -> ContinueCard(e, { onPlay(e) }, poster = e.imdbId?.let { state.posters[it] } ?: e.poster) }
                    }
                }
            }
        }
        if (state.upNext.isNotEmpty()) {
            item("upnext") {
                Column(Modifier.padding(top = s.section)) {
                    SectionHeader("Continue Series")
                    LazyRow(contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                        items(state.upNext, key = { it.target.videoId }) { u ->
                            ProgressPosterCard(
                                u.show.poster, u.show.name, "Next · S${u.episode.season} E${u.episode.number}", null,
                                u.episode.name, { onUpNext(u) },
                            )
                        }
                    }
                }
            }
        }
        f.tonightsPick?.let { pick ->
            item("pick") {
                Column(Modifier.padding(top = s.section)) {
                    BackdropCard(pick, label = "Tonight’s pick", onClick = { onOpen(pick) }, modifier = Modifier.padding(horizontal = s.screen))
                }
            }
        }
        state.because.forEach { b -> row("because-" + b.heading, b.heading, b.items, onOpen, s.section) }
        if (state.watchlist.isNotEmpty()) row("watchlist", "Your Watchlist", state.watchlist, onOpen, s.section)
        if (f.loading) {
            repeat(3) { i -> item("ph$i") { Column(Modifier.padding(top = s.section)) { Shimmer(Modifier.padding(horizontal = s.screen).size(160.dp, 20.dp)); Spacer(Modifier.height(s.md)); PosterRowPlaceholder() } } }
        }
        if (f.trendingMovies.isNotEmpty()) row("movies", "Trending Movies", f.trendingMovies, onOpen, s.section)
        if (f.trendingSeries.isNotEmpty()) row("series", "Trending Series", f.trendingSeries, onOpen, s.section)
        if (f.newReleases.isNotEmpty()) row("new", "New This Year", f.newReleases, onOpen, s.section)
        if (f.topRated.isNotEmpty()) row("top", "All-Time Greats", f.topRated, onOpen, s.section, "The highest rated films")
        state.addonRows.forEach { r ->
            row("addon-" + r.catalog.key, r.catalog.name, r.items, onOpen, s.section, "From ${r.catalog.addonName}")
        }
    }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.row(
    key: String, title: String, titles: List<Title>, onOpen: (Title) -> Unit, top: androidx.compose.ui.unit.Dp, subtitle: String? = null,
) {
    item(key) {
        Column(Modifier.padding(top = top)) {
            SectionHeader(title, subtitle = subtitle)
            PosterRow(titles, onOpen)
        }
    }
}

/**
 * Starts downloading the banner backdrops and the first covers of every row as soon as the feeds arrive,
 * so they are already in Coil's cache when the user swipes or scrolls to them.
 */
@Composable
private fun PrefetchArtwork(f: HomeFeeds) {
    val context = LocalContext.current
    LaunchedEffect(f.featured, f.trendingMovies, f.trendingSeries, f.newReleases, f.topRated) {
        // After a short pause, so what's on screen loads first; a few at a time, sized exactly as shown.
        kotlinx.coroutines.delay(400)
        val backdrops = f.featured.drop(1).take(4).mapNotNull { com.cinemora.app.core.design.components.ImageUrls.sized(it.background, com.cinemora.app.core.design.components.ImageUrls.BACKDROP) }
        val posters = listOf(f.trendingMovies, f.trendingSeries, f.newReleases, f.topRated)
            .flatMap { row -> com.cinemora.app.core.design.components.ArtworkPrefetch.nextPosters(row, -1, ahead = 6) }
        com.cinemora.app.core.design.components.ArtworkPrefetch.fetch(context, (backdrops + posters).distinct())
    }
}

@Composable
private fun Hero(
    featured: List<Title>,
    watchlistIds: Set<String>,
    fadeTo: Color,
    onOpen: (Title) -> Unit,
    onWatch: (Title) -> Unit,
    onToggleWatchlist: (Title) -> Unit,
    onArtwork: (String?) -> Unit,
) {
    val pager = rememberPagerState { featured.size }
    // Auto-advance only from a settled page, and never while a finger is on the pager: restarting the
    // animation mid-drag is what left the carousel stuck between two slides.
    val dragging by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(pager.settledPage, featured.size, dragging) {
        if (featured.size > 1 && !dragging) {
            delay(8000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.settledPage + 1) % featured.size)
        }
    }
    LaunchedEffect(pager.settledPage, featured) { onArtwork(featured.getOrNull(pager.settledPage)?.background) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth > 600.dp
        val height = if (wide) (maxWidth * 0.5f).coerceIn(380.dp, 560.dp) else (maxWidth * 1.28f).coerceIn(440.dp, 600.dp)
        Box(Modifier.fillMaxWidth().height(height)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { featured[it].id }) { page ->
                HeroPage(featured[page], featured[page].id in watchlistIds, wide, fadeTo, onOpen, onWatch, onToggleWatchlist)
            }
            // Brand mark, kept clear of the status bar.
            Text(
                "CINEMORA",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 4.sp),
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.statusBarsPadding().padding(start = Cinemora.spacing.screen, top = 12.dp),
            )
            if (featured.size > 1) {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(featured.size) { i ->
                        val active = i == pager.currentPage
                        val w by animateDpAsState(if (active) 16.dp else 5.dp, tween(250), label = "dot")
                        Box(
                            Modifier.size(w, 3.dp).clip(CircleShape)
                                .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroPage(
    title: Title, inWatchlist: Boolean, wide: Boolean, fadeTo: Color,
    onOpen: (Title) -> Unit, onWatch: (Title) -> Unit, onToggleWatchlist: (Title) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val s = Cinemora.spacing
    val haptics = LocalHapticFeedback.current
    Box(Modifier.fillMaxSize()) {
        // The artwork melts at the bottom into the glowing page; a light veil keeps the text legible.
        Box(Modifier.fillMaxSize().fadeOutBottom(0.45f)) {
            Artwork(title.background, title.name, Modifier.fillMaxSize(), showFallbackText = false, requestWidth = com.cinemora.app.core.design.components.ImageUrls.BACKDROP)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.2f to Color.Transparent)))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to fadeTo.copy(alpha = 0.55f))))
        // Title, details and buttons sit centred under the artwork.
        Column(
            Modifier.align(Alignment.BottomCenter).padding(start = s.screen, end = s.screen, bottom = 26.dp)
                .then(if (wide) Modifier.widthIn(max = 560.dp) else Modifier.fillMaxWidth()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HeroLogo(title, centered = true)
            Spacer(Modifier.height(12.dp))
            val meta = listOfNotNull(
                title.year,
                title.genres.take(2).joinToString(" · ").ifEmpty { null },
                if (title.type == TitleType.Series) "Series" else null,
                title.rating?.let { "★ %.1f".format(it) },
            ).joinToString("   ·   ")
            Text(meta, style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (wide && title.overview != null) {
                Spacer(Modifier.height(8.dp))
                Text(title.overview, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.85f), maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val movie = title.type == TitleType.Movie
                Button(
                    onClick = { if (movie) onWatch(title) else onOpen(title) },
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 13.dp),
                ) {
                    val starting = movie && com.cinemora.app.feature.streams.LocalStartingId.current == title.id
                    if (starting) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.onPrimary)
                    else Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(if (starting) "Starting…" else if (movie) "Watch now" else "Episodes", style = MaterialTheme.typography.labelLarge)
                }
                RoundIcon(if (inWatchlist) Icons.Filled.Check else Icons.Filled.Add, if (inWatchlist) "Remove from watchlist" else "Add to watchlist") {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress); onToggleWatchlist(title)
                }
                RoundIcon(Icons.Outlined.Info, "Details") { onOpen(title) }
            }
        }
    }
}

/** Quiet circular button on artwork: translucent, no border. */
@Composable
fun RoundIcon(icon: ImageVector, description: String, tint: Color = MaterialTheme.colorScheme.onBackground, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)).clickable(onClickLabel = description, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(icon, label = "icon") { Icon(it, description, tint = tint, modifier = Modifier.size(20.dp)) }
    }
}

/** The title's logo artwork when there is one, otherwise its name in display type. */
@Composable
fun HeroLogo(title: Title, modifier: Modifier = Modifier, centered: Boolean = false) {
    var failed by remember(title.logo) { mutableStateOf(title.logo == null) }
    var loaded by remember(title.logo) { mutableStateOf(false) }
    // Logos are usually drawn for dark backgrounds; if one has too little contrast with the page, draw it in the text colour.
    var logoLuminance by remember(title.logo) { mutableStateOf<Float?>(null) }
    val bg = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current
    val request = remember(title.logo) { ImageRequest.Builder(context).data(title.logo).allowHardware(false).build() }
    Box(modifier, contentAlignment = if (centered) Alignment.BottomCenter else Alignment.BottomStart) {
        if (!loaded) {
            Text(title.name, style = MaterialTheme.typography.displaySmall, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else null)
        }
        if (!failed) {
            val tint = logoLuminance?.let { if (LogoContrast.needsTint(it, bg.luminance())) ColorFilter.tint(ink) else null }
            AsyncImage(
                model = request, contentDescription = title.name, contentScale = ContentScale.Fit,
                alignment = if (centered) Alignment.BottomCenter else Alignment.BottomStart,
                colorFilter = tint,
                onSuccess = { s ->
                    loaded = s.result.image.width > 4 && s.result.image.height > 4
                    logoLuminance = runCatching { LogoContrast.luminance(s.result.image.toBitmap()) }.getOrNull()
                },
                onError = { failed = true },
                modifier = Modifier.heightIn(max = 84.dp).widthIn(max = 280.dp).fillMaxWidth(),
            )
        }
    }
}

object LogoContrast {
    /** Average relative luminance of the visible (non-transparent) pixels, or null if there are none. */
    fun luminance(bitmap: android.graphics.Bitmap): Float? {
        val small = android.graphics.Bitmap.createScaledBitmap(bitmap, 48, (48f * bitmap.height / bitmap.width).toInt().coerceIn(1, 48), true)
        var sum = 0.0; var weight = 0.0
        for (y in 0 until small.height) for (x in 0 until small.width) {
            val p = small.getPixel(x, y)
            val a = (p ushr 24 and 0xFF) / 255.0
            if (a < 0.2) continue
            sum += Color(p).luminance() * a; weight += a
        }
        return if (weight > 0) (sum / weight).toFloat() else null
    }

    /** WCAG contrast below 2.5:1 between logo and background. */
    fun needsTint(logo: Float, background: Float): Boolean {
        val hi = maxOf(logo, background) + 0.05f; val lo = minOf(logo, background) + 0.05f
        return hi / lo < 2.5f
    }
}

@Composable
private fun HeroPlaceholder() {
    val s = Cinemora.spacing
    Column(Modifier.fillMaxWidth().height(480.dp).statusBarsPadding().padding(s.screen), verticalArrangement = Arrangement.Bottom) {
        Shimmer(Modifier.size(220.dp, 56.dp)); Spacer(Modifier.height(12.dp))
        Shimmer(Modifier.size(180.dp, 14.dp)); Spacer(Modifier.height(18.dp))
        Shimmer(Modifier.size(240.dp, 44.dp))
    }
}
