package com.cinemora.app.feature.addons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.addons.Addon
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.Artwork
import com.cinemora.app.core.design.components.BackHeader
import com.cinemora.app.core.design.components.SettingsCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AddonsState(
    val addons: List<Addon> = emptyList(),
    val installing: Boolean = false,
    val message: String? = null,
    val error: Boolean = false,
)

class AddonsViewModel(private val repo: AddonRepository) : ViewModel() {
    private val status = MutableStateFlow(AddonsState())
    val state: StateFlow<AddonsState> = combine(repo.addons, status) { list, s -> s.copy(addons = list) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AddonsState())

    fun install(url: String, onDone: () -> Unit) {
        status.value = AddonsState(installing = true)
        viewModelScope.launch {
            status.value = try {
                val m = repo.install(url)
                onDone()
                AddonsState(message = "Installed ${m.name}")
            } catch (e: Exception) {
                AddonsState(message = e.message ?: "Couldn't install", error = true)
            }
        }
    }
    fun remove(a: Addon) { viewModelScope.launch { repo.remove(a.url); status.value = AddonsState(message = "Removed ${a.manifest.name}") } }
    fun setEnabled(a: Addon, on: Boolean) { viewModelScope.launch { repo.setEnabled(a.url, on) } }
    fun move(a: Addon, by: Int) { viewModelScope.launch { repo.move(a.url, by) } }
}

private val ResourceLabels = mapOf("stream" to "Streams", "catalog" to "Catalogs", "meta" to "Details", "subtitles" to "Subtitles")

@Composable
fun AddonsContent(
    state: AddonsState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onInstall: (String, () -> Unit) -> Unit,
    onRemove: (Addon) -> Unit,
    onToggle: (Addon, Boolean) -> Unit,
    onMove: (Addon, Int) -> Unit,
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    var url by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<Addon?>(null) }
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item { BackHeader("Add-ons", onBack) }
        item {
            SettingsCard("Install an add-on") {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "Paste the manifest URL of any Stremio-compatible add-on (the same ones Stremio and Nuvio use). stremio:// links work too.",
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = url, onValueChange = { url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://…/manifest.json") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onDone = { if (url.isNotBlank()) onInstall(url) { url = "" } }),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { onInstall(url) { url = "" } }, enabled = url.isNotBlank() && !state.installing) { Text("Install") }
                        Spacer(Modifier.width(12.dp))
                        if (state.installing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else if (state.message != null) Text(state.message, style = MaterialTheme.typography.bodySmall, color = if (state.error) c.error else c.primary, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Install only add-ons you trust, for content you have the right to watch. Cinemora doesn't include or recommend any.",
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }
            }
        }
        item {
            SettingsCard(if (state.addons.isEmpty()) "Installed" else "Installed · ${state.addons.size}") {
                if (state.addons.isEmpty()) {
                    Text("No add-ons yet.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                }
                state.addons.forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outline.copy(alpha = 0.5f))
                    AddonRow(a, i > 0, i < state.addons.lastIndex, { onToggle(a, it) }, { onMove(a, it) }) { confirmRemove = a }
                }
            }
        }
        item {
            Text(
                "Cinemora uses add-ons for streams today. Add-on catalogs and subtitles come in a later update.",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = s.screen + 4.dp),
            )
        }
    }
    confirmRemove?.let { a ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove ${a.manifest.name}?") },
            text = { Text("Its streams won't appear any more. You can install it again later.") },
            confirmButton = { TextButton(onClick = { confirmRemove = null; onRemove(a) }) { Text("Remove", color = c.error) } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AddonRow(a: Addon, canUp: Boolean, canDown: Boolean, onToggle: (Boolean) -> Unit, onMove: (Int) -> Unit, onRemove: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val m = a.manifest
    // Configured add-on URLs can contain the user's keys, so only the host is shown.
    val host = runCatching { java.net.URI(a.url).host }.getOrNull().orEmpty()
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(m.logo, m.name.take(1), Modifier.size(40.dp).clip(MaterialTheme.shapes.small))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleSmall, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(m.version.takeIf { it.isNotEmpty() }?.let { "v$it" }, host).filterNotNull().joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1)
            }
            Switch(checked = a.entry.enabled, onCheckedChange = onToggle)
        }
        if (!m.description.isNullOrBlank()) {
            Text(m.description, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, end = 8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                m.resourceNames.mapNotNull { ResourceLabels[it] }.distinct().joinToString(" · ").ifEmpty { "No supported resources" },
                style = MaterialTheme.typography.labelSmall, color = c.primary, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onMove(-1) }, enabled = canUp) { Icon(Icons.Filled.KeyboardArrowUp, "Move up", tint = c.onSurface.copy(alpha = if (canUp) 0.9f else 0.25f)) }
            IconButton(onClick = { onMove(1) }, enabled = canDown) { Icon(Icons.Filled.KeyboardArrowDown, "Move down", tint = c.onSurface.copy(alpha = if (canDown) 0.9f else 0.25f)) }
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, "Remove", tint = c.error) }
        }
    }
}
