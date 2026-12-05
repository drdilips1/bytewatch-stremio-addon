package com.cinemora.app.feature.watch

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.playback.PlaybackEntry
import com.cinemora.app.core.data.playback.PlaybackRepository
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.EmptyState
import com.cinemora.app.core.design.components.PlaybackRow
import com.cinemora.app.core.design.components.ScreenTitle
import com.cinemora.app.core.design.components.SectionHeader
import com.cinemora.app.core.design.components.pressable
import com.cinemora.app.core.player.Playable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WatchState(val continueWatching: List<PlaybackEntry> = emptyList(), val recent: List<PlaybackEntry> = emptyList())

class WatchViewModel(private val playback: PlaybackRepository) : ViewModel() {
    val state: StateFlow<WatchState> = combine(playback.continueWatching, playback.recent) { c, r ->
        WatchState(c, r.filter { e -> c.none { it.key == e.key } })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WatchState())

    fun remove(key: String) { viewModelScope.launch { playback.remove(key) } }
}

fun PlaybackEntry.toPlayable() = Playable(uri, title, key, origin)

/** Turns a picked document into something playable, keeping read access so it can be resumed later. */
fun playableFromDocument(context: Context, uri: Uri): Playable {
    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment ?: "Video"
    return Playable(uri.toString(), name.substringBeforeLast('.'), uri.toString(), "Local file")
}

fun playableFromLink(link: String): Playable? {
    val url = link.trim()
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
    val name = Uri.parse(url).lastPathSegment?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: Uri.parse(url).host ?: "Link"
    return Playable(url, Uri.decode(name), url, "Link")
}

@Composable
fun WatchContent(
    state: WatchState,
    contentPadding: PaddingValues,
    onPlay: (Playable) -> Unit,
    onRemove: (String) -> Unit,
    onDiscover: () -> Unit,
    /** The user's own sources: id, title, signed-in line (null when not connected). */
    sources: List<Triple<String, String, String?>> = emptyList(),
    playlistCount: Int = 0,
    onSource: (String) -> Unit = {},
    onPlaylists: () -> Unit = {},
) {
    val s = Cinemora.spacing
    val context = LocalContext.current
    var linkDialog by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPlay(playableFromDocument(context, uri))
    }
    val columns = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 130).coerceIn(3, 8)
    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { ScreenTitle("Watch") }
        item {
            Row(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                ActionTile(Icons.Filled.PlayArrow, "Open a video", "From this device", Modifier.weight(1f)) { picker.launch(arrayOf("video/*")) }
                ActionTile(Icons.Filled.Add, "Play a link", "MP4, MKV, HLS…", Modifier.weight(1f)) { linkDialog = true }
            }
        }
        item { Spacer(Modifier.height(s.sm)); SectionHeader("Your sources") }
        val tiles = sources.map { (id, title, status) ->
            Triple(title, status?.let { "Connected" } ?: when (id) {
                "smb" -> "Home network share"; "webdav" -> "NAS or cloud folder"; else -> "Your own server"
            }) { onSource(id) }
        } + Triple("Playlists", if (playlistCount == 0) "M3U / M3U8" else "$playlistCount saved", onPlaylists)
        tiles.chunked(2).forEachIndexed { i, row ->
            item(key = "src$i") {
                Row(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                    row.forEach { (title, sub, click) ->
                        ActionTile(if (title == "Playlists") Icons.AutoMirrored.Filled.List else Icons.Filled.Home, title, sub, Modifier.weight(1f), click)
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        // Covers, three to a row on phones (more on wide screens); long-press a cover to remove it.
        fun grid(prefix: String, list: List<PlaybackEntry>) {
            list.chunked(columns).forEachIndexed { i, row ->
                item(key = prefix + i + row.first().key) {
                    Row(Modifier.padding(horizontal = s.screen).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                        row.forEach { e -> com.cinemora.app.core.design.components.PlaybackCover(e, { onPlay(e.toPlayable()) }, { onRemove(e.key) }, Modifier.weight(1f)) }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (state.continueWatching.isNotEmpty()) {
            item { Spacer(Modifier.height(s.lg)); SectionHeader("Continue Watching") }
            grid("c", state.continueWatching)
        }
        if (state.recent.isNotEmpty()) {
            item { Spacer(Modifier.height(s.lg)); SectionHeader("Recently Played") }
            grid("r", state.recent)
        }
        if (state.continueWatching.isEmpty() && state.recent.isEmpty()) {
            item {
                EmptyState(
                    Icons.Filled.PlayArrow, "Nothing played yet",
                    "Open a video from your phone or paste a link. Cinemora remembers where you stopped.",
                    actionLabel = "Browse titles", onAction = onDiscover,
                )
            }
        }
    }
    if (linkDialog) LinkDialog(onDismiss = { linkDialog = false }, onPlay = { linkDialog = false; onPlay(it) })
}

@Composable
private fun ActionTile(icon: ImageVector, title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(modifier.clip(MaterialTheme.shapes.large).background(c.surface).pressable(onClick).padding(16.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.primary), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.onPrimary)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.onSurface)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    }
}

@Composable
private fun LinkDialog(onDismiss: () -> Unit, onPlay: (Playable) -> Unit) {
    var text by remember { mutableStateOf("") }
    val playable = playableFromLink(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Play a link") },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    placeholder = { Text("https://…/video.mp4") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (text.isNotBlank() && playable == null) {
                    Text("Enter a link starting with http:// or https://", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = { TextButton(enabled = playable != null, onClick = { playable?.let(onPlay) }) { Text("Play") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
