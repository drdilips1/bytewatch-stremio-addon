package com.cinemora.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.BackHeader
import com.cinemora.app.core.design.components.SettingsCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TmdbState(val connected: Boolean = false, val busy: Boolean = false, val error: String? = null, val message: String? = null)

class TmdbViewModel(private val tmdb: Tmdb) : ViewModel() {
    private val local = MutableStateFlow(TmdbState())
    val state: StateFlow<TmdbState> = combine(tmdb.connected, local) { c, l -> l.copy(connected = c) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TmdbState(connected = tmdb.isConnected))

    fun connect(key: String) {
        local.value = TmdbState(busy = true)
        viewModelScope.launch {
            local.value = try { tmdb.connect(key); TmdbState(message = "Key accepted") } catch (e: Exception) { TmdbState(error = e.message ?: "Couldn't check the key") }
        }
    }

    /** Checks the saved key still works (e.g. after it was revoked on the TMDB website). */
    fun test() {
        local.value = TmdbState(busy = true)
        viewModelScope.launch {
            local.value = try { tmdb.findByImdb(com.cinemora.app.core.model.TitleType.Movie, "tt0133093"); TmdbState(message = "The key works") }
            catch (e: Exception) { TmdbState(error = e.message ?: "The key didn't work") }
        }
    }

    fun remove() { tmdb.signOut(); local.value = TmdbState() }
}

@Composable
fun TmdbContent(state: TmdbState, contentPadding: PaddingValues, onBack: () -> Unit, onConnect: (String) -> Unit, onTest: () -> Unit, onRemove: () -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item { BackHeader("TMDB", onBack) }
        item {
            if (state.connected) {
                SettingsCard("Your key") {
                    Column(Modifier.padding(16.dp)) {
                        Text("Connected", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                        Text("Stored encrypted on this device. Cast, recommendations, collections, episode details and language browsing are on.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        if (state.busy) CircularProgressIndicator(Modifier.size(24.dp)) else OutlinedButton(onClick = onTest) { Text("Test key") }
                        Feedback(state)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outline.copy(alpha = 0.5f))
                    TextButton(onClick = onRemove, modifier = Modifier.padding(horizontal = 6.dp)) { Text("Remove key", color = c.error) }
                }
            } else {
                var key by remember { mutableStateOf("") }
                SettingsCard("Add your key") {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Create a free account at themoviedb.org, then open Settings → API and copy the API key or the read access token. It's checked with TMDB, then stored encrypted on this device.",
                            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            key, { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("API key or read access token") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        )
                        Spacer(Modifier.height(12.dp))
                        if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
                        else Button(onClick = { onConnect(key); key = "" }, enabled = key.isNotBlank()) { Text("Save key") }
                        Feedback(state)
                    }
                }
            }
        }
        item {
            Text(
                "Without a key Cinemora keeps using Cinemeta for artwork and details. This product uses the TMDB API but is not endorsed or certified by TMDB.",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = s.screen + 4.dp),
            )
        }
    }
}

@Composable
private fun Feedback(state: TmdbState) {
    val c = MaterialTheme.colorScheme
    state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 10.dp)) }
    state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.primary, modifier = Modifier.padding(top = 10.dp)) }
}
