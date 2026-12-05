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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.R
import com.cinemora.app.core.data.sources.BrowsableSource
import com.cinemora.app.core.data.sources.Jellyfin
import com.cinemora.app.core.data.sources.MediaServerKind
import com.cinemora.app.core.data.sources.NodeStyle
import com.cinemora.app.core.data.sources.Plex
import com.cinemora.app.core.data.sources.Smb
import com.cinemora.app.core.data.sources.SourceNode
import com.cinemora.app.core.data.sources.WebDav
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.Artwork
import com.cinemora.app.core.design.components.BackHeader
import com.cinemora.app.core.design.components.EmptyState
import com.cinemora.app.core.design.components.ImageUrls
import com.cinemora.app.core.design.components.SettingsCard
import com.cinemora.app.core.design.components.Shimmer
import com.cinemora.app.core.player.Playable
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async

data class SourceBrowserState(
    /** Signed-in line, or null while not connected (the sign-in form shows). */
    val status: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** Folders opened, deepest last. Empty means the source's top level. */
    val stack: List<SourceNode> = emptyList(),
    val items: List<SourceNode> = emptyList(),
    /** Quick Connect code (Jellyfin) or Plex link code to show while waiting for approval. */
    val pendingCode: String? = null,
    /** Opening a file to play (a spinner on that row). */
    val opening: String? = null,
    /** Adding another folder while already connected (WebDAV, SMB). */
    val adding: Boolean = false,
    /** A computer's shared folders, found for the SMB form; null until asked. */
    val shares: List<String>? = null,
    val findingShares: Boolean = false,
)

sealed interface SourceEvent {
    data class Play(val playable: Playable) : SourceEvent
    data class OpenUrl(val url: String) : SourceEvent
}

class SourceBrowserViewModel(val source: BrowsableSource) : ViewModel() {
    private val _state = MutableStateFlow(SourceBrowserState(status = source.status.value))
    val state: StateFlow<SourceBrowserState> = _state
    private val _events = Channel<SourceEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()
    private var waitJob: Job? = null

    init { if (source.status.value != null) load(null) }

    private fun connected() {
        _state.value = SourceBrowserState(status = source.status.value)
        load(null)
    }

    private fun attempt(block: suspend () -> Unit) {
        _state.value = _state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                _state.value = _state.value.copy(busy = false, pendingCode = null, error = e.message ?: "Something went wrong")
            }
        }
    }

    // ---- sign-in, per kind

    fun signInMediaServer(address: String, user: String, password: String) = attempt {
        (source as Jellyfin).signIn(address, user, password); connected()
    }

    fun quickConnect(address: String) = attempt {
        val jf = source as Jellyfin
        val q = jf.quickConnectStart(address)
        _state.value = _state.value.copy(busy = true, pendingCode = q.code)
        waitJob?.cancel()
        waitJob = viewModelScope.launch {
            try {
                repeat(100) { // about five minutes
                    delay(3000)
                    if (jf.quickConnectPoll(q)) { connected(); return@launch }
                }
                _state.value = _state.value.copy(busy = false, pendingCode = null, error = "The code expired. Try again.")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = _state.value.copy(busy = false, pendingCode = null, error = e.message)
            }
        }
    }

    fun signInPlex() = attempt {
        val plex = source as Plex
        val pin = plex.startSignIn()
        _state.value = _state.value.copy(busy = true, pendingCode = pin.code)
        _events.send(SourceEvent.OpenUrl(pin.authUrl))
        waitJob?.cancel()
        waitJob = viewModelScope.launch {
            try {
                repeat(300) { // about ten minutes
                    delay(2000)
                    if (plex.checkSignIn(pin)) { connected(); return@launch }
                }
                _state.value = _state.value.copy(busy = false, pendingCode = null, error = "The sign-in link expired. Try again.")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = _state.value.copy(busy = false, pendingCode = null, error = e.message)
            }
        }
    }

    fun cancelWaiting() { waitJob?.cancel(); _state.value = _state.value.copy(busy = false, pendingCode = null) }

    fun connectWebDav(address: String, user: String, password: String) = attempt { (source as WebDav).connect(address, user, password); connected() }

    fun connectSmb(host: String, share: String, user: String, password: String, domain: String) =
        attempt { (source as Smb).connect(host, share, user, password, domain); connected() }

    fun signOut() { waitJob?.cancel(); source.signOut(); _state.value = SourceBrowserState() }

    fun addAnother() { _state.value = _state.value.copy(adding = true, error = null, shares = null) }
    fun cancelAdd() { _state.value = _state.value.copy(adding = false, error = null, busy = false) }

    fun removeLocation(index: Int) {
        (source as? com.cinemora.app.core.data.sources.MultiLocation)?.removeLocation(index)
        if (source.status.value == null) _state.value = SourceBrowserState() else connected()
    }

    fun findShares(host: String, user: String, password: String, domain: String) {
        _state.value = _state.value.copy(findingShares = true, error = null)
        viewModelScope.launch {
            _state.value = try {
                _state.value.copy(findingShares = false, shares = (source as Smb).listShares(host, user, password, domain))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value.copy(findingShares = false, shares = null, error = e.message)
            }
        }
    }

    // ---- browsing

    fun open(node: SourceNode) {
        if (node.folder) {
            _state.value = _state.value.copy(stack = _state.value.stack + node, items = emptyList())
            load(node)
            return
        }
        _state.value = _state.value.copy(opening = node.id, error = null)
        viewModelScope.launch {
            try {
                _events.send(SourceEvent.Play(source.playable(node)))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = _state.value.copy(error = e.message)
            } finally {
                _state.value = _state.value.copy(opening = null)
            }
        }
    }

    fun back(): Boolean {
        val stack = _state.value.stack
        if (stack.isEmpty()) return false
        val rest = stack.dropLast(1)
        _state.value = _state.value.copy(stack = rest, items = emptyList(), error = null)
        load(rest.lastOrNull())
        return true
    }

    fun retry() = load(_state.value.stack.lastOrNull())

    /**
     * Folders show at once; meanwhile, a few at a time, each is checked for videos and the ones without any
     * (audiobooks, ebooks) quietly leave the list.
     */
    private fun hideEmptyFolders(node: SourceNode?, items: List<SourceNode>) {
        val probe = source as? com.cinemora.app.core.data.sources.FolderProbe ?: return
        val folders = items.filter { it.folder && it.kind != "location" }
        if (folders.isEmpty()) return
        viewModelScope.launch {
            val gate = kotlinx.coroutines.sync.Semaphore(4)
            folders.map { f ->
                async {
                    gate.acquire()
                    try {
                        val keep = runCatching { probe.hasVideos(f) }.getOrDefault(true)
                        if (!keep && _state.value.stack.lastOrNull() == node) {
                            _state.value = _state.value.copy(items = _state.value.items.filterNot { it.id == f.id })
                        }
                    } finally { gate.release() }
                }
            }.forEach { it.await() }
        }
    }

    private fun load(node: SourceNode?) {
        _state.value = _state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val items = if (node == null) source.root() else source.children(node)
                if (_state.value.stack.lastOrNull() == node) _state.value = _state.value.copy(busy = false, items = items)
                hideEmptyFolders(node, items)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = _state.value.copy(busy = false, error = e.message ?: "Couldn't load this folder", status = source.status.value)
            }
        }
    }
}

@Composable
fun SourceBrowserContent(
    source: BrowsableSource,
    state: SourceBrowserState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    vm: SourceBrowserViewModel,
) {
    if (state.status == null || state.adding) {
        SignIn(source, state, contentPadding, if (state.adding) vm::cancelAdd else onBack, vm)
        return
    }
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val page = state.stack.lastOrNull()
    val posters = state.items.any { it.style == NodeStyle.Poster }
    LazyVerticalGrid(
        columns = if (posters) GridCells.Adaptive(s.poster - 14.dp) else GridCells.Fixed(1),
        modifier = Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        verticalArrangement = Arrangement.spacedBy(if (posters) s.md else 8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                BackHeader(page?.name ?: source.title, onBack)
                if (page == null) Text(state.status, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
        if (state.error != null) item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(state.error, style = MaterialTheme.typography.bodyMedium, color = c.error)
                TextButton(onClick = vm::retry) { Text("Try again") }
            }
        }
        items(state.items, key = { it.id }, span = { n -> if (n.style == NodeStyle.Poster) GridItemSpan(1) else GridItemSpan(maxLineSpan) }) { n ->
            when (n.style) {
                NodeStyle.Poster -> Column(Modifier.clickable { vm.open(n) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                        Artwork(n.poster, n.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
                        if (state.opening == n.id) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(n.name, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    n.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1) }
                }
                NodeStyle.Episode -> Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).clickable { vm.open(n) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(n.label.orEmpty(), style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.width(64.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.name, style = MaterialTheme.typography.titleSmall, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        n.overview?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                    if (state.opening == n.id) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                NodeStyle.Row, NodeStyle.File -> Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).clickable { vm.open(n) }
                        .padding(horizontal = 16.dp, vertical = if (n.style == NodeStyle.Row) 18.dp else 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (n.style == NodeStyle.File) {
                        Icon(
                            if (n.folder) painterResource(R.drawable.ic_folder) else painterResource(R.drawable.ic_movie_file), null,
                            tint = if (n.folder) c.primary else c.onSurfaceVariant, modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(n.name, style = if (n.style == NodeStyle.Row) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, color = c.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        n.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                    }
                    when {
                        state.opening == n.id -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        n.folder -> Text("›", style = MaterialTheme.typography.titleLarge, color = c.onSurfaceVariant)
                        else -> Icon(Icons.Filled.PlayArrow, "Play", tint = c.primary)
                    }
                }
            }
        }
        if (state.busy && state.items.isEmpty()) {
            items(8, key = { "sk$it" }) { Shimmer(Modifier.fillMaxWidth().height(56.dp)) }
        }
        if (!state.busy && state.items.isEmpty() && state.error == null) item(span = { GridItemSpan(maxLineSpan) }) {
            EmptyState(Icons.Filled.Close, "Nothing to play here", if (page == null) "No libraries or videos found." else "This folder has no videos or sub-folders.")
        }
        if (page == null) item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = c.outline.copy(alpha = 0.4f))
                val multi = source as? com.cinemora.app.core.data.sources.MultiLocation
                if (multi != null) {
                    val locations by multi.locations.collectAsState()
                    TextButton(onClick = vm::addAnother) { Text("Add another folder") }
                    if (locations.size <= 1) TextButton(onClick = vm::signOut) { Text("Remove this folder", color = c.error) }
                    else locations.forEachIndexed { i, label ->
                        TextButton(onClick = { vm.removeLocation(i) }) { Text("Remove $label", color = c.error, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                } else TextButton(onClick = vm::signOut) { Text("Sign out", color = c.error) }
            }
        }
    }
}

@Composable
private fun SignIn(source: BrowsableSource, state: SourceBrowserState, contentPadding: PaddingValues, onBack: () -> Unit, vm: SourceBrowserViewModel) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize().background(c.background), contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl)) {
        item { BackHeader(source.title, onBack) }
        item {
            SettingsCard(if (source is WebDav || source is Smb) "Add a folder" else "Your server") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (source) {
                        is Jellyfin -> MediaServerForm(source, state, vm)
                        is Plex -> PlexForm(state, vm)
                        is WebDav -> WebDavForm(state, vm)
                        is Smb -> SmbForm(state, vm)
                    }
                    state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error) }
                }
            }
        }
    }
}

@Composable
private fun Explain(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, placeholder: String? = null, secret: Boolean = false, uri: Boolean = false) =
    OutlinedTextField(
        value, onChange, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = when { secret -> KeyboardType.Password; uri -> KeyboardType.Uri; else -> KeyboardType.Text }, autoCorrectEnabled = false),
    )

/** A code the user types elsewhere, shown large, with a spinner while waiting. */
@Composable
private fun PendingCode(code: String, hint: String, onCancel: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(code, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 4.sp), color = c.primary)
        Spacer(Modifier.height(6.dp))
        Text(hint, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("Waiting for approval…", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun MediaServerForm(source: Jellyfin, state: SourceBrowserState, vm: SourceBrowserViewModel) {
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val name = source.kind.title
    Explain("Sign in to your own $name server to browse and play your films and shows. Only the session it returns is kept, encrypted on this device; your password isn't stored. What you watch is reported back to the server, so it knows where you stopped.")
    Field(address, { address = it }, "Server address", "http://192.168.1.10:8096", uri = true)
    if (state.pendingCode != null) {
        PendingCode(state.pendingCode, "In $name on a signed-in device, open Quick Connect and enter this code.", vm::cancelWaiting)
        return
    }
    Field(user, { user = it }, "User name")
    Field(password, { password = it }, "Password", secret = true)
    if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
    else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = { vm.signInMediaServer(address, user, password); password = "" }, enabled = address.isNotBlank() && user.isNotBlank()) { Text("Sign in") }
        if (source.kind == MediaServerKind.Jellyfin) OutlinedButton(onClick = { vm.quickConnect(address) }, enabled = address.isNotBlank()) { Text("Quick Connect") }
    }
}

@Composable
private fun PlexForm(state: SourceBrowserState, vm: SourceBrowserViewModel) {
    Explain("Sign in with your Plex account on Plex's own page; Cinemora never sees your password. Your servers then appear here, and what you watch is reported back to Plex.")
    if (state.pendingCode != null) {
        PendingCode(state.pendingCode, "Approve Cinemora on the Plex page that opened (or at plex.tv/link with this code).", vm::cancelWaiting)
        return
    }
    if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
    else Button(onClick = vm::signInPlex) { Text("Sign in with Plex") }
}

@Composable
private fun WebDavForm(state: SourceBrowserState, vm: SourceBrowserViewModel) {
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Explain("A WebDAV folder on your NAS, Nextcloud or another server. The login is stored encrypted on this phone and only sent to that server.")
    Field(address, { address = it }, "Folder address", "https://nas.local/webdav/Movies/", uri = true)
    Field(user, { user = it }, "User name (optional)")
    Field(password, { password = it }, "Password", secret = true)
    if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
    else Button(onClick = { vm.connectWebDav(address, user, password) }, enabled = address.isNotBlank()) { Text("Connect") }
}

@Composable
private fun SmbForm(state: SourceBrowserState, vm: SourceBrowserViewModel) {
    var host by remember { mutableStateOf("") }
    var share by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    Explain("A shared folder on your home network (Windows, Mac, NAS or Samba). Leave the user name empty for a guest share. The login is stored encrypted on this phone.")
    Field(host, { host = it }, "Computer or NAS", "192.168.1.20 or nas.local", uri = true)
    Field(user, { user = it }, "User name (optional)")
    Field(password, { password = it }, "Password", secret = true)
    Field(domain, { domain = it }, "Workgroup or domain (optional)")
    Field(share, { share = it }, "Shared folder", "Movies")
    // Lists the computer's folders with the login above, so nobody has to know the share's exact name.
    if (state.findingShares) Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text("Looking for shared folders…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else OutlinedButton(onClick = { vm.findShares(host, user, password, domain) }, enabled = host.isNotBlank()) { Text("Find shared folders") }
    state.shares?.let { found ->
        if (found.isEmpty()) Text("No shared folders found with this login.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        found.forEach { name ->
            val chosen = name.equals(share, ignoreCase = true)
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .background(if (chosen) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .clickable { share = name }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_folder), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                if (chosen) Text("Chosen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
    else Button(onClick = { vm.connectSmb(host, share, user, password, domain) }, enabled = host.isNotBlank() && share.isNotBlank()) { Text("Connect") }
}
