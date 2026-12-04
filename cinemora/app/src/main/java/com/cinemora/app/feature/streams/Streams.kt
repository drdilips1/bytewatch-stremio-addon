package com.cinemora.app.feature.streams

import androidx.compose.foundation.background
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
data class StreamTarget(val type: TitleType, val videoId: String, val title: String, val episode: Pair<Int, Int>? = null)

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
) {
    val debridConnected: Boolean get() = debridName != null
}

sealed interface StreamEvent {
    data class Play(val playable: Playable) : StreamEvent
    data class Open(val url: String) : StreamEvent
}

class StreamsViewModel(
    private val addons: AddonRepository,
    private val debrid: DebridRegistry,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(StreamsState())
    val state: StateFlow<StreamsState> = _state
    private val _events = Channel<StreamEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()
    private var loadJob: Job? = null
    private var resolveJob: Job? = null

    private suspend fun service(): DebridService? = debrid.active(settings.settings.first().preferredDebrid)

    fun open(target: StreamTarget, notice: String? = null) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val svc = service()
            _state.value = StreamsState(target = target, debridName = svc?.name, notice = notice)
            val any = addons.addons.first().any { it.entry.enabled && "stream" in it.manifest.resourceNames }
            if (!any) { _state.value = _state.value.copy(hasStreamAddons = false); return@launch }
            var groups = emptyList<AddonStreams>()
            addons.streams(target.type, target.videoId).collect { g -> groups = g; _state.value = _state.value.copy(groups = g) }
            // Once every add-on has answered, ask the debrid service which torrents are cached (TorBox can say).
            val hashes = groups.flatMap { it.streams }.filter { it.url == null }.mapNotNull { it.infoHash }
            if (svc != null && hashes.isNotEmpty()) {
                val cached = runCatching { svc.cachedHashes(hashes) }.getOrNull()
                _state.value = _state.value.copy(cached = cached)
            }
        }
    }

    fun close() {
        loadJob?.cancel(); resolveJob?.cancel()
        _state.value = StreamsState()
    }

    fun pick(stream: AddonStream) {
        val target = _state.value.target ?: return
        when {
            stream.isAction -> runAction(target, stream)
            stream.url != null -> play(target, stream, stream.url)
            stream.infoHash != null -> resolveTorrent(target, stream)
            stream.ytId != null -> viewModelScope.launch { _events.send(StreamEvent.Open("https://www.youtube.com/watch?v=${stream.ytId}")) }
            stream.externalUrl != null -> viewModelScope.launch { _events.send(StreamEvent.Open(stream.externalUrl)) }
        }
    }

    fun cancelResolve() {
        resolveJob?.cancel()
        _state.value = _state.value.copy(resolve = null)
    }

    /** Opens an action entry's URL (it performs e.g. a library sync), then reloads the list. */
    private fun runAction(target: StreamTarget, stream: AddonStream) {
        resolveJob?.cancel()
        _state.value = _state.value.copy(resolve = ResolveState.Working("${stream.label.ifEmpty { "Running" }}…"))
        resolveJob = viewModelScope.launch {
            try {
                addons.triggerAction(stream.url!!)
                kotlinx.coroutines.delay(4000) // the add-on needs a moment before its list reflects the sync
                _state.value = _state.value.copy(resolve = null)
                open(target, notice = "Synced. The list has been refreshed.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(resolve = ResolveState.Failed("${stream.addonName} didn't respond: ${e.message ?: "network error"}"))
            }
        }
    }

    private fun resolveTorrent(target: StreamTarget, stream: AddonStream) {
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            val svc = service()
            if (svc == null) {
                _state.value = _state.value.copy(resolve = ResolveState.Failed("Torrent streams play through a debrid account. Connect Real-Debrid or TorBox in Settings → Streaming."))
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

    private fun play(target: StreamTarget, stream: AddonStream, url: String) {
        viewModelScope.launch {
            _events.send(
                StreamEvent.Play(
                    Playable(
                        uri = url, title = target.title, key = target.videoId, origin = stream.addonName,
                        headers = stream.headers, subtitles = stream.subtitles.map { it.url to it.lang },
                    )
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamsSheet(
    state: StreamsState,
    onPick: (AddonStream) -> Unit,
    onDismiss: () -> Unit,
    onCancelResolve: () -> Unit,
    onManageAddons: () -> Unit,
    onConnectDebrid: () -> Unit,
) {
    if (state.target == null) return
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        StreamsList(state, onPick, onManageAddons, onConnectDebrid)
    }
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

/** The sheet's content; separate so screenshot tests can render it without a bottom sheet. */
@Composable
fun StreamsList(state: StreamsState, onPick: (AddonStream) -> Unit, onManageAddons: () -> Unit, onConnectDebrid: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val target = state.target ?: return
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 640.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(target.title, style = MaterialTheme.typography.titleLarge, color = c.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Streams from your add-ons", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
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
        if (state.notice != null) {
            item { Text(state.notice, style = MaterialTheme.typography.bodySmall, color = c.primary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
        }
        val hasTorrents = state.groups.any { g -> g.streams.any { it.url == null && it.infoHash != null } }
        if (hasTorrents && !state.debridConnected) {
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .background(c.primary.copy(alpha = 0.10f)).clickable(onClick = onConnectDebrid).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Torrent streams need Real-Debrid or TorBox. Tap to connect.", style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }
        state.groups.forEach { g ->
            item(key = "h-" + g.addonName) {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g.addonName.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.weight(1f))
                    when {
                        g.loading -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        g.error != null -> Text(g.error, style = MaterialTheme.typography.labelSmall, color = c.error, maxLines = 1)
                        g.streams.isEmpty() -> Text("No streams", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                        else -> Text("${g.streams.size}", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                    }
                }
            }
            val actions = g.streams.filter { it.isAction }
            if (actions.isNotEmpty()) item(key = "a-" + g.addonName) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { a ->
                        androidx.compose.material3.AssistChip(
                            onClick = { onPick(a) },
                            label = { Text(a.description?.lineSequence()?.firstOrNull()?.trim()?.trimEnd('.')?.ifEmpty { null } ?: a.label, maxLines = 1) },
                            leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Refresh, null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }
            items(g.streams.filter { !it.isAction }) { s -> StreamRow(s, state) { onPick(s) } }
        }
    }
}

@Composable
private fun StreamRow(s: AddonStream, state: StreamsState, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val kind = when {
        s.url != null -> null
        s.infoHash != null -> when {
            state.debridName == null -> "Torrent · needs Real-Debrid or TorBox"
            state.cached == null -> "Torrent · via ${state.debridName}"
            s.infoHash in state.cached -> "⚡ Cached on ${state.debridName}"
            else -> "Not cached · ${state.debridName} will fetch it first"
        }
        s.ytId != null -> "YouTube"
        else -> "Opens in browser"
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            s.label, style = MaterialTheme.typography.labelLarge, color = c.primary, maxLines = 3,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.width(96.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (!s.description.isNullOrBlank()) {
                Text(s.description.trim(), style = MaterialTheme.typography.bodySmall, color = c.onSurface, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
            if (kind != null) {
                Box(Modifier.padding(top = 4.dp)) {
                    Text(kind, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                }
            }
        }
    }
}

