package com.cinemora.app.feature.streams

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.cinemora.app.core.data.playback.NextUp
import com.cinemora.app.core.model.Episode
import com.cinemora.app.core.model.Title
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.cinemora.app.core.data.addons.Badge
import com.cinemora.app.core.data.addons.BadgeKind
import com.cinemora.app.core.data.addons.StreamInfo
import com.cinemora.app.core.design.components.Artwork
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import com.cinemora.app.core.design.components.Shimmer
import com.cinemora.app.core.design.Cinemora
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.addons.AddonStream
import com.cinemora.app.core.data.addons.AddonStreams
import com.cinemora.app.core.data.debrid.DebridRegistry
import com.cinemora.app.core.data.debrid.DebridService
import com.cinemora.app.core.data.settings.SettingsRepository
import com.cinemora.app.core.data.debrid.ResolveProgress
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.player.Playable
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** What the user wants to watch: a movie, or one episode of a series. */
data class StreamTarget(
    val type: TitleType,
    val videoId: String,
    /** Saved with playback history, e.g. "Show · S1 E2 · Episode name". */
    val title: String,
    val episode: Pair<Int, Int>? = null,
    /** For the stream page header. */
    val showName: String? = null,
    val episodeName: String? = null,
    val backdrop: String? = null,
    /** The show and its episodes, so the player can offer the next one. */
    val series: SeriesContext? = null,
    /** The official age rating, shown at the start of the video. */
    val rating: com.cinemora.app.core.data.metadata.ContentRating? = null,
) {
    /** The following episode in viewing order, or null for films and season finales of the last season. */
    fun next(): StreamTarget? {
        val ctx = series ?: return null
        val (s, e) = episode ?: return null
        val order = NextUp.order(ctx.episodes)
        val i = order.indexOfFirst { it.season == s && it.number == e }
        return if (i < 0) null else order.getOrNull(i + 1)?.let { forEpisode(ctx.title, it, ctx.episodes).copy(rating = rating) }
    }

    companion object {
        fun forMovie(t: Title) = StreamTarget(t.type, t.id, t.name, showName = t.name, backdrop = t.background ?: t.poster)

        /** Cinemeta episode ids are "tt…:season:episode", which is what stream add-ons expect. */
        fun forEpisode(t: Title, e: Episode, episodes: List<Episode>) = StreamTarget(
            TitleType.Series, e.id.ifEmpty { "${t.id}:${e.season}:${e.number}" },
            "${t.name} · S${e.season} E${e.number}" + (e.name.takeIf { it.isNotBlank() && !it.startsWith("Episode ") }?.let { " · $it" } ?: ""),
            e.season to e.number,
            showName = t.name,
            episodeName = e.name.takeIf { it.isNotBlank() },
            backdrop = e.thumbnail ?: t.background ?: t.poster,
            series = SeriesContext(t, episodes),
        )
    }
}

data class SeriesContext(val title: Title, val episodes: List<Episode>)

sealed interface ResolveState {
    data class Working(val message: String, val percent: Int? = null) : ResolveState
    data class Failed(val message: String) : ResolveState
}

data class StreamsState(
    val target: StreamTarget? = null,
    val groups: List<AddonStreams> = emptyList(),
    val hasStreamAddons: Boolean = true,
    /** Name of the debrid service torrents will go through, or null if none is connected. */
    val debridName: String? = null,
    /** Hashes the debrid service says are cached, or null when it can't tell (Real-Debrid). */
    val cached: Set<String>? = null,
    val resolve: ResolveState? = null,
    /** Shown after an action entry (e.g. a library sync) was opened. */
    val notice: String? = null,
    /** Add-on name to show only its streams, or null for all. */
    val filter: String? = null,
    /** An add-on action (e.g. "Comet Sync") running in the background, by label. */
    val syncing: String? = null,
    /** Preferred audio languages, best first; streams are ordered by them within each add-on. */
    val languages: List<String> = emptyList(),
    /** Video id one-tap Play is starting (a spinner shows on the Play button), or null. */
    val starting: String? = null,
) {
    val debridConnected: Boolean get() = debridName != null
}

sealed interface StreamEvent {
    data class Play(val playable: Playable) : StreamEvent
    data class Open(val url: String) : StreamEvent
    /** One-tap Play found nothing it could start: show the source list. */
    data object ShowList : StreamEvent
}

private const val IDEAL_WAIT_MS = 2_500L

/** Video id one-tap Play is starting, for Play buttons that live deep in a screen (Home's hero). */
val LocalStartingId = androidx.compose.runtime.compositionLocalOf<String?> { null }

class StreamsViewModel(
    private val addons: AddonRepository,
    private val debrid: DebridRegistry,
    private val settings: SettingsRepository,
    private val prefetch: com.cinemora.app.core.data.addons.StreamPrefetch,
) : ViewModel() {
    private val _state = MutableStateFlow(StreamsState())
    val state: StateFlow<StreamsState> = _state
    private val _events = Channel<StreamEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()
    private var loadJob: Job? = null
    private var resolveJob: Job? = null
    private var actionJob: Job? = null

    private suspend fun service(): DebridService? = debrid.active(settings.settings.first().preferredDebrid)

    /** Set by the screen: whether this phone can show Dolby Vision–only files. */
    var deviceSupportsDolbyVision = false
    private var autoJob: Job? = null

    /** Asks the add-ons ahead of time (title page open), so Play can start at once. */
    fun prefetch(target: StreamTarget) { prefetch.get(target.type, target.videoId) }

    /**
     * One-tap Play, built for speed: no list, no waiting for every add-on. The first stream that is
     * instant, 1080p and English plays the moment it arrives. After a short wait, the best instant stream
     * that has arrived plays instead. Only if nothing playable turns up does the source list open.
     */
    fun autoPlay(target: StreamTarget) {
        autoJob?.cancel()
        resolveJob?.cancel()
        attach(target)
        _state.value = _state.value.copy(starting = target.videoId)
        autoJob = viewModelScope.launch {
            val flow = prefetch.get(target.type, target.videoId)
            val dv = deviceSupportsDolbyVision
            fun tag(r: com.cinemora.app.core.data.addons.StreamPrefetch.Result) = when (r.debridName) { "TorBox" -> "TB"; "Real-Debrid" -> "RD"; else -> null }
            fun ideal(r: com.cinemora.app.core.data.addons.StreamPrefetch.Result) = StreamPicker.ideal(r.groups, r.cached, r.debridConnected, dv, tag(r))
            fun best(r: com.cinemora.app.core.data.addons.StreamPrefetch.Result) = StreamPicker.best(r.groups, r.cached, r.debridConnected, dv, tag(r))
            var choice = kotlinx.coroutines.withTimeoutOrNull(IDEAL_WAIT_MS) { flow.first { ideal(it) != null || it.done }.let(::ideal) }
            if (choice == null) choice = best(flow.value)
            if (choice == null) {
                // Nothing yet: take the first playable stream to arrive, up to the add-ons' own timeout.
                choice = kotlinx.coroutines.withTimeoutOrNull(25_000) { flow.first { best(it) != null || it.done }.let(::best) }
            }
            if (choice == null) {
                val r = flow.value
                val why = when {
                    !r.hasStreamAddons -> null
                    r.groups.all { it.streams.isEmpty() } -> "No streams were found for this title."
                    !r.debridConnected && r.groups.any { g -> g.streams.any { it.infoHash != null } } -> "These streams need a debrid account. Connect one in Settings → Streaming."
                    else -> "No TorBox or Real-Debrid stream in 1080p or 720p under 10 GB. Pick one from the list."
                }
                _state.value = _state.value.copy(starting = null, notice = why)
                _events.send(StreamEvent.ShowList)
                return@launch
            }
            pick(choice.stream, quiet = true, note = StreamPicker.describe(choice))
        }
    }

    /** Stops one-tap Play (the user tapped again or left). */
    fun cancelAuto() {
        autoJob?.cancel()
        if (_state.value.starting != null) { resolveJob?.cancel(); _state.value = _state.value.copy(starting = null) }
    }

    /** Opens the source list for manual choice. */
    fun open(target: StreamTarget, notice: String? = null) {
        cancelAuto()
        attach(target, notice = notice)
    }

    /** Mirrors the shared add-on results for this video into the screen state. */
    private fun attach(target: StreamTarget, refresh: Boolean = false, notice: String? = null) {
        val same = _state.value.target?.videoId == target.videoId
        if (same && !refresh && loadJob?.isActive == true) {
            if (notice != null) _state.value = _state.value.copy(notice = notice)
            return
        }
        loadJob?.cancel()
        val prev = _state.value
        _state.value = StreamsState(
            target = target, notice = notice ?: prev.notice.takeIf { same }, languages = prev.languages,
            filter = prev.filter.takeIf { same }, syncing = prev.syncing.takeIf { same },
        )
        val flow = prefetch.get(target.type, target.videoId, refresh)
        loadJob = viewModelScope.launch {
            val langs = settings.settings.first().audioLanguages
            _state.value = _state.value.copy(languages = langs)
            flow.collect { r ->
                _state.value = _state.value.copy(
                    groups = r.groups, cached = r.cached, hasStreamAddons = r.hasStreamAddons, debridName = r.debridName,
                )
            }
        }
    }

    fun setFilter(addon: String?) { _state.value = _state.value.copy(filter = addon) }

    fun refresh() { _state.value.target?.let { attach(it, refresh = true) } }

    fun close() {
        loadJob?.cancel(); resolveJob?.cancel(); actionJob?.cancel(); autoJob?.cancel()
        _state.value = StreamsState()
    }

    fun pick(stream: AddonStream) = pick(stream, quiet = false, note = null)

    /** [quiet]: one-tap Play, where progress shows on the Play button and a failure opens the list. */
    private fun pick(stream: AddonStream, quiet: Boolean, note: String?) {
        val target = _state.value.target ?: return
        when {
            stream.isAction -> runAction(target, stream)
            stream.url != null -> play(target, stream, stream.url, note)
            stream.infoHash != null -> resolveTorrent(target, stream, quiet, note)
            stream.ytId != null -> viewModelScope.launch { _events.send(StreamEvent.Open("https://www.youtube.com/watch?v=${stream.ytId}")) }
            stream.externalUrl != null -> viewModelScope.launch { _events.send(StreamEvent.Open(stream.externalUrl)) }
        }
    }

    fun cancelResolve() {
        resolveJob?.cancel()
        _state.value = _state.value.copy(resolve = null)
    }

    /**
     * Opens an action entry's URL (it performs e.g. a library sync) in the background: the list stays
     * usable, a quiet line says it's running, and the streams reload when it's done.
     */
    private fun runAction(target: StreamTarget, stream: AddonStream) {
        if (actionJob?.isActive == true) return
        val label = stream.description?.lineSequence()?.firstOrNull()?.trim()?.trimEnd('.', '…')?.ifEmpty { null } ?: stream.label.ifEmpty { "Syncing" }
        _state.value = _state.value.copy(syncing = label, notice = null)
        actionJob = viewModelScope.launch {
            try {
                addons.triggerAction(stream.url!!)
                kotlinx.coroutines.delay(4000) // the add-on needs a moment before its list reflects the sync
                _state.value = _state.value.copy(syncing = null)
                if (_state.value.target?.videoId == target.videoId) {
                    _state.value = _state.value.copy(notice = "$label: done. The list has been refreshed.")
                    attach(target, refresh = true)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(syncing = null, notice = "${stream.addonName} didn't respond: ${e.message ?: "network error"}")
            }
        }
    }

    private fun resolveTorrent(target: StreamTarget, stream: AddonStream, quiet: Boolean = false, note: String? = null) {
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            val svc = service()
            if (quiet) {
                try {
                    val url = svc?.resolveTorrent(stream.infoHash!!, stream.fileIdx, stream.filename, target.episode) {} ?: error("No debrid account connected")
                    play(target, stream, url, note)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.value = _state.value.copy(starting = null, notice = "Couldn't start it: ${e.message ?: "the service didn't answer"}. Pick a stream.")
                    _events.send(StreamEvent.ShowList)
                }
                return@launch
            }
            if (svc == null) {
                _state.value = _state.value.copy(resolve = ResolveState.Failed("Torrent streams play through a debrid account. Connect Real-Debrid, TorBox, AllDebrid or Premiumize in Settings → Streaming."))
                return@launch
            }
            val n = svc.name
            _state.value = _state.value.copy(resolve = ResolveState.Working("Sending to $n…"))
            try {
                val url = svc.resolveTorrent(stream.infoHash!!, stream.fileIdx, stream.filename, target.episode) { p ->
                    _state.value = _state.value.copy(
                        resolve = when (p) {
                            ResolveProgress.Adding -> ResolveState.Working("Sending to $n…")
                            is ResolveProgress.Downloading -> ResolveState.Working(
                                if (p.status == "downloading") "$n is fetching this file. It isn't cached yet, so this can take a while."
                                else "$n: ${p.status.replace('_', ' ')}",
                                p.percent.takeIf { p.status == "downloading" },
                            )
                        }
                    )
                }
                _state.value = _state.value.copy(resolve = null)
                play(target, stream, url)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(resolve = ResolveState.Failed(e.message ?: "Couldn't resolve this stream"))
            }
        }
    }

    /** The stream last handed to the player, so an expired link can be fetched again. */
    private var lastPlayed: Pair<String, AddonStream>? = null
    private var lastRelink = 0L
    private var resumeAt: Pair<String, Long>? = null

    /**
     * The player's link stopped working (expired debrid link): ask the same source for a fresh one and
     * resume at [positionMs]. If that happened moments ago too, the source is refusing: show the list.
     */
    fun relink(target: StreamTarget, positionMs: Long, now: Long = System.currentTimeMillis()) {
        val last = lastPlayed?.takeIf { it.first == target.videoId }?.second
        attach(target)
        if (last == null || now - lastRelink < 120_000) {
            viewModelScope.launch {
                _state.value = _state.value.copy(notice = "The link stopped working. Pick a stream to carry on.")
                _events.send(StreamEvent.ShowList)
            }
            return
        }
        lastRelink = now
        resumeAt = target.videoId to positionMs
        _state.value = _state.value.copy(starting = target.videoId)
        pick(last, quiet = true, note = null)
    }

    private fun play(target: StreamTarget, stream: AddonStream, url: String, note: String? = null) {
        _state.value = _state.value.copy(starting = null)
        lastPlayed = target.videoId to stream
        val start = resumeAt?.takeIf { it.first == target.videoId }?.second
        resumeAt = null
        viewModelScope.launch {
            _events.send(
                StreamEvent.Play(
                    Playable(
                        uri = url, title = target.title, key = target.videoId, origin = stream.addonName,
                        headers = stream.headers, subtitles = stream.subtitles.map { it.url to it.lang },
                        nextLabel = target.next()?.episode?.let { (s, e) -> "S$s E$e" },
                        note = note ?: StreamPicker.describe(stream.info(), stream.addonName),
                        canSwitch = true,
                        startMs = start,
                        release = stream.filename ?: stream.description?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim(),
                        ageRating = target.rating?.let { com.cinemora.app.core.player.AgeRating.encode(it.code, it.reasons) },
                    )
                )
            )
        }
    }
}

/**
 * Full stream page: the title's artwork as a header, filter chips per add-on, and a card per stream with a
 * heading and badges read from the add-on's text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreamsContent(
    state: StreamsState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onPick: (AddonStream) -> Unit,
    onFilter: (String?) -> Unit,
    onRefresh: () -> Unit,
    onCancelResolve: () -> Unit,
    onManageAddons: () -> Unit,
    onConnectDebrid: () -> Unit,
    deviceSupportsDolbyVision: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val target = state.target ?: return
    val groups = state.groups.filter { state.filter == null || it.addonName == state.filter }
    val blocked = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<AddonStream?>(null) }
    // Real-Debrid refuses WEB releases: say so before trying one.
    val pick: (AddonStream) -> Unit = { st -> if (st.info().blockedOnRealDebrid) blocked.value = st else onPick(st) }
    blocked.value?.let { st ->
        AlertDialog(
            onDismissRequest = { blocked.value = null },
            title = { Text("Blocked on Real-Debrid") },
            text = { Text("Real-Debrid usually refuses WEB releases, so this one will probably not play. A BluRay file, or the same title on TorBox, will.") },
            confirmButton = { TextButton(onClick = { blocked.value = null; onPick(st) }) { Text("Try anyway") } },
            dismissButton = { TextButton(onClick = { blocked.value = null }) { Text("Cancel") } },
        )
    }
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
    ) {
        item("header") { Header(target, onBack) }
        item("chips") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = false, onClick = onRefresh, label = { Icon(Icons.Filled.Refresh, "Refresh", Modifier.size(18.dp)) })
                }
                item { FilterChip(selected = state.filter == null, onClick = { onFilter(null) }, label = { Text("All") }) }
                items(state.groups.map { it.addonName }.distinct()) { name ->
                    val count = state.groups.firstOrNull { it.addonName == name }?.streams?.count { !it.isAction } ?: 0
                    FilterChip(
                        selected = state.filter == name, onClick = { onFilter(if (state.filter == name) null else name) },
                        label = { Text(if (count > 0) "$name  $count" else name, maxLines = 1) },
                    )
                }
            }
        }
        if (state.notice != null) {
            item { Text(state.notice, style = MaterialTheme.typography.bodySmall, color = c.primary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
        }
        if (!state.hasStreamAddons) {
            item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No stream add-ons installed", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Install a Stremio-compatible add-on that provides streams you're allowed to watch. Cinemora doesn't ship any.",
                        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onManageAddons) { Text("Manage add-ons") }
                }
            }
        }
        val hasTorrents = state.groups.any { g -> g.streams.any { it.url == null && it.infoHash != null } }
        if (hasTorrents && !state.debridConnected) {
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .background(c.primary.copy(alpha = 0.10f)).clickable(onClick = onConnectDebrid).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Torrent streams need a debrid account (Real-Debrid, TorBox, AllDebrid or Premiumize). Tap to connect.", style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }
        groups.forEach { g ->
            item(key = "h-" + g.addonName) {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g.addonName, style = MaterialTheme.typography.titleMedium, color = c.onBackground, modifier = Modifier.weight(1f))
                    when {
                        g.loading -> Text("Searching…", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                        g.error != null -> Text(g.error, style = MaterialTheme.typography.labelSmall, color = c.error, maxLines = 1)
                        g.streams.isEmpty() -> Text("No streams", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                    }
                }
            }
            val ordered = g.streams.filter { !it.isAction }.let { list ->
                if (state.languages.isEmpty()) list
                else list.sortedBy { it.info().languageRank(state.languages) }
            }
            items(ordered) { s -> StreamCard(s, state, deviceSupportsDolbyVision) { pick(s) } }
            if (g.loading && g.streams.isEmpty()) items(2, key = { "sk-" + g.addonName + it }) { StreamSkeleton() }
        }
    }
    ResolveDialogs(state, onCancelResolve, onConnectDebrid)
}

@Composable
private fun Header(target: StreamTarget, onBack: () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(260.dp)) {
        Artwork(target.backdrop, target.showName ?: target.title, Modifier.fillMaxSize(), showFallbackText = false)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.35f to Color.Transparent, 1f to bg)))
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 8.dp)) {
            target.episode?.let { (s, e) ->
                Text("S$s E$e", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
            }
            Text(
                target.episodeName ?: target.showName ?: target.title, style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (target.episode != null && target.showName != null) {
                Text(target.showName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "2160p · TorBox ⚡ Instant", from the stream's own tags plus what Cinemora knows (cached check, connected service). */
private fun heading(s: AddonStream, info: StreamInfo, state: StreamsState): String {
    val via = when {
        s.url != null && info.debrid != null -> StreamInfo.debridName(info.debrid) + if (info.cached) " ⚡ Instant" else ""
        s.infoHash != null && state.debridName != null -> state.debridName + when {
            state.cached == null -> ""
            s.infoHash in state.cached -> " ⚡ Instant"
            else -> " · not cached"
        }
        s.infoHash != null -> "Torrent · needs a debrid account"
        s.ytId != null -> "YouTube"
        s.externalUrl != null -> "Opens in browser"
        else -> null
    }
    return listOfNotNull(info.resolution, via).joinToString(" · ").ifEmpty { s.label }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamCard(s: AddonStream, state: StreamsState, deviceSupportsDolbyVision: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val info = remember(s) { s.info() }
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(c.surface).clickable(onClick = onClick).padding(16.dp),
    ) {
        Text(heading(s, info, state), style = MaterialTheme.typography.titleMedium, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val details = s.description?.trim()?.ifEmpty { null } ?: s.name?.replace('\n', ' ')
        if (details != null) {
            Text(details, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        val badges = info.badges(deviceSupportsDolbyVision)
        if (badges.isNotEmpty()) {
            // One line; it scrolls sideways when a stream has more badges than fit.
            Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                badges.forEach { BadgeChip(it) }
            }
        }
    }
}

@Composable
private fun BadgeChip(b: Badge) {
    val p = Cinemora.palette
    // Calm, tinted chips: the accent marks what matters most, a few soft hues mark picture formats, the rest stay neutral.
    val color = when (b.kind) {
        BadgeKind.Resolution, BadgeKind.Cached -> p.accent
        BadgeKind.Size -> p.text
        BadgeKind.SizeLarge -> p.textSecondary.copy(alpha = 0.6f)
        BadgeKind.DolbyVision -> if (p.dark) Color(0xFFC3A9E8) else Color(0xFF7653A8)
        BadgeKind.Hdr -> if (p.dark) Color(0xFFE2B07A) else Color(0xFF9A6326)
        BadgeKind.Warning -> p.error
        BadgeKind.Service -> p.success
        BadgeKind.Language -> if (p.dark) Color(0xFF8CC7C0) else Color(0xFF2F7069)
        else -> p.textSecondary
    }
    Text(
        if (b.kind == BadgeKind.Resolution) b.text else b.text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = if (p.dark) 0.13f else 0.11f)).padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/** Stand-in cards while an add-on is still answering. */
@Composable
private fun StreamSkeleton() {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface).padding(16.dp),
    ) {
        Shimmer(Modifier.size(180.dp, 16.dp)); Spacer(Modifier.height(10.dp))
        Shimmer(Modifier.fillMaxWidth().height(12.dp)); Spacer(Modifier.height(6.dp))
        Shimmer(Modifier.fillMaxWidth(0.7f).height(12.dp)); Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(4) { Shimmer(Modifier.size(44.dp, 18.dp)) } }
    }
}

@Composable
private fun ResolveDialogs(state: StreamsState, onCancelResolve: () -> Unit, onConnectDebrid: () -> Unit) {
    when (val r = state.resolve) {
        is ResolveState.Working -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Preparing stream") },
            text = {
                Column {
                    Text(r.message, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    if (r.percent != null) {
                        LinearProgressIndicator(progress = { r.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("${r.percent}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                    } else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = onCancelResolve) { Text("Cancel") } },
        )
        is ResolveState.Failed -> AlertDialog(
            onDismissRequest = onCancelResolve,
            title = { Text("Can't play this stream") },
            text = { Text(r.message) },
            confirmButton = { TextButton(onClick = onCancelResolve) { Text("OK") } },
            dismissButton = if (!state.debridConnected) ({ TextButton(onClick = { onCancelResolve(); onConnectDebrid() }) { Text("Connect") } }) else null,
        )
        null -> Unit
    }
}
