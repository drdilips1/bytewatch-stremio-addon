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
import com.cinemora.app.core.data.debrid.RealDebrid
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
    val debridConnected: Boolean = false,
    val resolve: ResolveState? = null,
)

sealed interface StreamEvent {
    data class Play(val playable: Playable) : StreamEvent
    data class Open(val url: String) : StreamEvent
}

class StreamsViewModel(private val addons: AddonRepository, private val debrid: RealDebrid) : ViewModel() {
    private val _state = MutableStateFlow(StreamsState())
    val state: StateFlow<StreamsState> = _state
    private val _events = Channel<StreamEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()
    private var loadJob: Job? = null
    private var resolveJob: Job? = null

    fun open(target: StreamTarget) {
        loadJob?.cancel()
        _state.value = StreamsState(target = target, debridConnected = debrid.isConnected)
        loadJob = viewModelScope.launch {
            val any = addons.addons.first().any { it.entry.enabled && "stream" in it.manifest.resourceNames }
            if (!any) { _state.value = _state.value.copy(hasStreamAddons = false); return@launch }
            addons.streams(target.type, target.videoId).collect { groups -> _state.value = _state.value.copy(groups = groups) }
        }
    }

    fun close() {
        loadJob?.cancel(); resolveJob?.cancel()
        _state.value = StreamsState()
    }

    fun pick(stream: AddonStream) {
        val target = _state.value.target ?: return
        when {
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

    private fun resolveTorrent(target: StreamTarget, stream: AddonStream) {
        if (!debrid.isConnected) {
            _state.value = _state.value.copy(resolve = ResolveState.Failed("Torrent streams play through Real-Debrid. Connect your account in Settings → Real-Debrid."))
            return
        }
        resolveJob?.cancel()
        _state.value = _state.value.copy(resolve = ResolveState.Working("Sending to Real-Debrid…"))
        resolveJob = viewModelScope.launch {
            try {
                val url = debrid.resolveTorrent(stream.infoHash!!, stream.fileIdx, stream.filename, target.episode) { p ->
                    _state.value = _state.value.copy(
                        resolve = when (p) {
                            ResolveProgress.Adding -> ResolveState.Working("Sending to Real-Debrid…")
                            is ResolveProgress.Downloading -> ResolveState.Working(
                                if (p.status == "downloading") "Real-Debrid is fetching this file. It isn't cached yet, so this can take a while."
                                else "Real-Debrid: ${p.status.replace('_', ' ')}",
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
        val hasTorrents = state.groups.any { g -> g.streams.any { it.url == null && it.infoHash != null } }
        if (hasTorrents && !state.debridConnected) {
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .background(c.primary.copy(alpha = 0.10f)).clickable(onClick = onConnectDebrid).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Torrent streams need Real-Debrid. Tap to connect.", style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.weight(1f))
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
            items(g.streams) { s -> StreamRow(s, state.debridConnected) { onPick(s) } }
        }
    }
}

@Composable
private fun StreamRow(s: AddonStream, debridConnected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val kind = when {
        s.url != null -> null
        s.infoHash != null -> if (debridConnected) "Torrent · via Real-Debrid" else "Torrent · needs Real-Debrid"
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

