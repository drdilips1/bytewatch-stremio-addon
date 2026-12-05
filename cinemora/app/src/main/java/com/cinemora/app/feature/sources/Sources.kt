package com.cinemora.app.feature.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.sources.PlaylistEntry
import com.cinemora.app.core.data.sources.PlaylistRepository
import com.cinemora.app.core.data.sources.SavedPlaylist
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.Artwork
import com.cinemora.app.core.design.components.BackHeader
import com.cinemora.app.core.design.components.EmptyState
import com.cinemora.app.core.design.components.SettingsCard
import com.cinemora.app.core.design.components.Shimmer
import com.cinemora.app.core.player.Playable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- M3U playlists

data class PlaylistsState(
    val playlists: List<SavedPlaylist> = emptyList(),
    val open: SavedPlaylist? = null,
    val entries: List<PlaylistEntry> = emptyList(),
    val query: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    /** TV guide address from the playlist header, if it names one. */
    val guideUrl: String? = null,
    /** Programmes by channel id, once the user loads the guide. */
    val guide: Map<String, List<com.cinemora.app.core.data.sources.Programme>> = emptyMap(),
    val guideBusy: Boolean = false,
) {
    val visible: List<PlaylistEntry> get() = if (query.isBlank()) entries else entries.filter { it.name.contains(query.trim(), ignoreCase = true) || it.group?.contains(query.trim(), true) == true }
}

class PlaylistsViewModel(private val repo: PlaylistRepository, private val epg: com.cinemora.app.core.data.sources.Epg) : ViewModel() {
    private val _state = MutableStateFlow(PlaylistsState(playlists = repo.playlists.value))
    val state: StateFlow<PlaylistsState> = _state

    fun add(name: String, url: String) {
        _state.value = _state.value.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            _state.value = try {
                val n = repo.add(name, url)
                _state.value.copy(busy = false, playlists = repo.playlists.value, message = "Added: $n entries")
            } catch (e: Exception) {
                _state.value.copy(busy = false, error = e.message ?: "Couldn't add the playlist")
            }
        }
    }

    fun remove(p: SavedPlaylist) { repo.remove(p.url); _state.value = _state.value.copy(playlists = repo.playlists.value) }

    fun open(p: SavedPlaylist) {
        _state.value = _state.value.copy(open = p, entries = emptyList(), query = "", busy = true, error = null, message = null)
        viewModelScope.launch {
            _state.value = try { repo.fetchPlaylist(p.url).let { pl -> _state.value.copy(busy = false, entries = pl.entries, guideUrl = pl.guideUrl) } }
            catch (e: Exception) { _state.value.copy(busy = false, error = e.message) }
        }
    }

    /** Loads now/next for the playlist's channels (only on request: guides can be large downloads). */
    fun loadGuide() {
        val url = _state.value.guideUrl ?: return
        val ids = _state.value.entries.mapNotNull { it.tvgId }.toSet()
        if (ids.isEmpty()) { _state.value = _state.value.copy(error = "This playlist's channels have no guide ids"); return }
        _state.value = _state.value.copy(guideBusy = true, error = null)
        viewModelScope.launch {
            _state.value = try {
                val g = epg.load(url, ids)
                _state.value.copy(guideBusy = false, guide = g, message = if (g.isEmpty()) "The guide has nothing for these channels right now" else null)
            } catch (e: Exception) {
                _state.value.copy(guideBusy = false, error = e.message)
            }
        }
    }

    fun setQuery(q: String) { _state.value = _state.value.copy(query = q) }

    fun back(): Boolean {
        if (_state.value.open == null) return false
        _state.value = _state.value.copy(open = null, entries = emptyList(), query = "", error = null, guideUrl = null, guide = emptyMap(), message = null)
        return true
    }

    fun playable(e: PlaylistEntry): Playable = Playable(e.url, e.name, e.url, _state.value.open?.name ?: "Playlist")
}

@Composable
fun PlaylistsContent(
    state: PlaylistsState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onAdd: (String, String) -> Unit,
    onRemove: (SavedPlaylist) -> Unit,
    onOpen: (SavedPlaylist) -> Unit,
    onQuery: (String) -> Unit,
    onPlay: (PlaylistEntry) -> Unit,
    onGuide: () -> Unit = {},
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { BackHeader(state.open?.name ?: "Playlists", onBack) }
        val open = state.open
        if (open == null) {
            items(state.playlists, key = { it.url }) { p ->
                Row(
                    Modifier.padding(horizontal = s.screen).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface)
                        .clickable { onOpen(p) }.padding(start = 18.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = c.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { onRemove(p) }) { Icon(Icons.Filled.Close, "Remove ${p.name}", tint = c.onSurfaceVariant) }
                }
            }
            item {
                var name by remember { mutableStateOf("") }
                var url by remember { mutableStateOf("") }
                SettingsCard("Add a playlist", Modifier.padding(top = 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Paste the address of an M3U or M3U8 playlist you're allowed to use. It's saved encrypted, since addresses can include a login.",
                            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                        )
                        OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Name (optional)") })
                        OutlinedTextField(url, { url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Playlist address") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
                        if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
                        else Button(onClick = { onAdd(name, url); name = ""; url = "" }, enabled = url.isNotBlank()) { Text("Add playlist") }
                        state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error) }
                        state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.primary) }
                    }
                }
            }
        } else {
            item {
                OutlinedTextField(
                    state.query, onQuery, singleLine = true, modifier = Modifier.padding(horizontal = s.screen).fillMaxWidth(),
                    placeholder = { Text("Search ${state.entries.size} entries") },
                )
            }
            if (state.guideUrl != null && state.guide.isEmpty()) item {
                Row(Modifier.padding(horizontal = s.screen), verticalAlignment = Alignment.CenterVertically) {
                    if (state.guideBusy) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Loading the TV guide…", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                    else TextButton(onClick = onGuide) { Text("Show what's on now (TV guide)") }
                }
            }
            state.message?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen)) } }
            if (state.busy) items(8) { Shimmer(Modifier.padding(horizontal = s.screen).fillMaxWidth().height(56.dp)) }
            state.error?.let { err -> item { Text(err, color = c.error, modifier = Modifier.padding(horizontal = s.screen)) } }
            val shown = state.visible.take(2000)
            var lastGroup: String? = null
            shown.forEachIndexed { i, e ->
                if (e.group != lastGroup && e.group != null) {
                    val g = e.group
                    item(key = "g$i") { Text(g.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = s.screen, top = 10.dp)) }
                }
                lastGroup = e.group
                item(key = "e$i") {
                    Row(
                        Modifier.padding(horizontal = s.screen).fillMaxWidth().clip(MaterialTheme.shapes.small).background(c.surface)
                            .clickable { onPlay(e) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (e.logo != null) {
                            Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.extraSmall)) { Artwork(e.logo, e.name, Modifier.fillMaxSize(), showFallbackText = false) }
                            Spacer(Modifier.width(12.dp))
                        }
                        val nn = if (state.guide.isEmpty()) null else com.cinemora.app.core.data.sources.Epg.nowNext(state.guide[e.tvgId], System.currentTimeMillis())
                        Column {
                            Text(e.name, style = MaterialTheme.typography.bodyLarge, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (nn?.now != null || nn?.next != null) Text(
                                listOfNotNull(nn.now?.let { "Now: ${it.title}" }, nn.next?.let { "Next ${clock(it.start)}: ${it.title}" }).joinToString("  ·  "),
                                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (state.visible.size > shown.size) item {
                Text("Showing the first ${shown.size}. Search to narrow it down.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen))
            }
        }
    }
}

private fun clock(ms: Long): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))
