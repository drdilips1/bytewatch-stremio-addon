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
import com.cinemora.app.core.data.sources.Jellyfin
import com.cinemora.app.core.data.sources.JellyfinItem
import com.cinemora.app.core.data.sources.JellyfinLibrary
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

// ---------------------------------------------------------------- Jellyfin

/** Where the user is inside their server: the library list, a library, or a show's episodes. */
data class JellyfinPage(val title: String, val parentId: String?, val episodesOf: String? = null)

data class JellyfinState(
    val server: String? = null,
    val userName: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val libraries: List<JellyfinLibrary> = emptyList(),
    val stack: List<JellyfinPage> = emptyList(),
    val items: List<JellyfinItem> = emptyList(),
)

class JellyfinViewModel(private val jf: Jellyfin) : ViewModel() {
    private val _state = MutableStateFlow(JellyfinState(server = jf.server.value, userName = jf.userName))
    val state: StateFlow<JellyfinState> = _state

    init { if (jf.server.value != null) loadLibraries() }

    fun signIn(address: String, user: String, password: String) {
        _state.value = _state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                jf.signIn(address, user, password)
                _state.value = JellyfinState(server = jf.server.value, userName = jf.userName)
                loadLibraries()
            } catch (e: Exception) {
                _state.value = _state.value.copy(busy = false, error = e.message ?: "Couldn't sign in")
            }
        }
    }

    fun signOut() { jf.signOut(); _state.value = JellyfinState() }

    private fun loadLibraries() {
        _state.value = _state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            _state.value = try {
                _state.value.copy(busy = false, libraries = jf.libraries())
            } catch (e: Exception) {
                JellyfinState(server = jf.server.value, userName = jf.userName, error = e.message)
            }
        }
    }

    fun openLibrary(l: JellyfinLibrary) = push(JellyfinPage(l.name, l.id))

    /** Folders and shows open as a page; films and episodes come back as something to play. */
    fun openItem(item: JellyfinItem): Playable? = when {
        item.type == "Series" -> { push(JellyfinPage(item.name, null, episodesOf = item.id)); null }
        item.isFolder -> { push(JellyfinPage(item.name, item.id)); null }
        else -> playable(item)
    }

    fun playable(item: JellyfinItem): Playable? {
        val url = jf.streamUrl(item.id) ?: return null
        val title = if (item.type == "Episode" && item.seriesName != null) {
            listOfNotNull(item.seriesName, if (item.season != null && item.episode != null) "S${item.season} E${item.episode}" else null, item.name).joinToString(" · ")
        } else item.name
        return Playable(url, title, "jellyfin:${item.id}", "Jellyfin", headers = jf.headersFor(url))
    }

    fun back(): Boolean {
        val stack = _state.value.stack
        if (stack.isEmpty()) return false
        val rest = stack.dropLast(1)
        _state.value = _state.value.copy(stack = rest, items = emptyList())
        rest.lastOrNull()?.let { load(it) }
        return true
    }

    private fun push(page: JellyfinPage) {
        _state.value = _state.value.copy(stack = _state.value.stack + page, items = emptyList())
        load(page)
    }

    private fun load(page: JellyfinPage) {
        _state.value = _state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val items = if (page.episodesOf != null) jf.episodes(page.episodesOf) else jf.items(page.parentId!!, limit = 300)
                if (_state.value.stack.lastOrNull() == page) _state.value = _state.value.copy(busy = false, items = items)
            } catch (e: Exception) {
                _state.value = _state.value.copy(busy = false, error = e.message, server = jf.server.value)
            }
        }
    }
}

@Composable
fun JellyfinContent(
    state: JellyfinState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onSignIn: (String, String, String) -> Unit,
    onSignOut: () -> Unit,
    onLibrary: (JellyfinLibrary) -> Unit,
    onItem: (JellyfinItem) -> Unit,
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    if (state.server == null) {
        LazyColumn(Modifier.fillMaxSize().background(c.background), contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl)) {
            item { BackHeader("Jellyfin", onBack) }
            item {
                var address by remember { mutableStateOf("") }
                var user by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                SettingsCard("Your server") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Sign in to your own Jellyfin server to browse and play your films and shows. Only the session it returns is kept, encrypted on this device; your password isn't stored.",
                            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                        )
                        OutlinedTextField(address, { address = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("http://192.168.1.10:8096") }, label = { Text("Server address") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
                        OutlinedTextField(user, { user = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("User name") },
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
                        OutlinedTextField(password, { password = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
                        if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
                        else Button(onClick = { onSignIn(address, user, password); password = "" }, enabled = address.isNotBlank() && user.isNotBlank()) { Text("Sign in") }
                        state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error) }
                    }
                }
            }
        }
        return
    }
    val page = state.stack.lastOrNull()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (page?.episodesOf != null) 320.dp else s.poster - 14.dp),
        modifier = Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        verticalArrangement = Arrangement.spacedBy(s.md),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = -0.dp)) {
                BackHeader(page?.title ?: "Jellyfin", onBack, Modifier.padding(start = 0.dp))
                if (page == null) Text(
                    "${state.userName ?: "Signed in"} · ${state.server}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }
        if (state.error != null) item(span = { GridItemSpan(maxLineSpan) }) {
            Text(state.error, style = MaterialTheme.typography.bodyMedium, color = c.error, modifier = Modifier.padding(vertical = 8.dp))
        }
        if (page == null) {
            items(state.libraries, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { l ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).clickable { onLibrary(l) }.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name, style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                        l.kind?.let { Text(it.replaceFirstChar { ch -> ch.uppercase() }, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                    }
                    Text("›", style = MaterialTheme.typography.titleLarge, color = c.onSurfaceVariant)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                TextButton(onClick = onSignOut) { Text("Sign out of this server", color = c.error) }
            }
        } else if (page.episodesOf != null) {
            items(state.items, key = { it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).clickable { onItem(e) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(listOfNotNull(e.season?.let { "S$it" }, e.episode?.let { "E$it" }).joinToString(" "), style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.width(64.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.name, style = MaterialTheme.typography.titleSmall, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        e.overview?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        } else {
            items(state.items, key = { it.id }) { item ->
                Column(Modifier.clickable { onItem(item) }) {
                    Artwork(item.poster, item.name, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
                    Spacer(Modifier.height(6.dp))
                    Text(item.name, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(item.year?.toString(), item.type.takeIf { it == "Series" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }
        }
        if (state.busy && state.items.isEmpty()) {
            items(9) { Shimmer(Modifier.fillMaxWidth().aspectRatio(if (page == null) 5f else 2f / 3f)) }
        }
        if (!state.busy && page != null && state.items.isEmpty() && state.error == null) item(span = { GridItemSpan(maxLineSpan) }) {
            EmptyState(Icons.Filled.Close, "Nothing here", "This folder is empty on the server.")
        }
    }
}

// ---------------------------------------------------------------- M3U playlists

data class PlaylistsState(
    val playlists: List<SavedPlaylist> = emptyList(),
    val open: SavedPlaylist? = null,
    val entries: List<PlaylistEntry> = emptyList(),
    val query: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
) {
    val visible: List<PlaylistEntry> get() = if (query.isBlank()) entries else entries.filter { it.name.contains(query.trim(), ignoreCase = true) || it.group?.contains(query.trim(), true) == true }
}

class PlaylistsViewModel(private val repo: PlaylistRepository) : ViewModel() {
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
            _state.value = try { _state.value.copy(busy = false, entries = repo.fetch(p.url)) }
            catch (e: Exception) { _state.value.copy(busy = false, error = e.message) }
        }
    }

    fun setQuery(q: String) { _state.value = _state.value.copy(query = q) }

    fun back(): Boolean {
        if (_state.value.open == null) return false
        _state.value = _state.value.copy(open = null, entries = emptyList(), query = "", error = null)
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
                        Text(e.name, style = MaterialTheme.typography.bodyLarge, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (state.visible.size > shown.size) item {
                Text("Showing the first ${shown.size}. Search to narrow it down.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen))
            }
        }
    }
}
