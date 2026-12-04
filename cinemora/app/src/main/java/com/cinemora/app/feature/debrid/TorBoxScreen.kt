package com.cinemora.app.feature.debrid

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
import com.cinemora.app.core.data.debrid.DebridAccount
import com.cinemora.app.core.data.debrid.TorBox
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.BackHeader
import com.cinemora.app.core.design.components.SettingsCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TorBoxViewModel(private val tb: TorBox) : ViewModel() {
    private val local = MutableStateFlow(DebridScreenState())
    val state: StateFlow<DebridScreenState> = combine(tb.account, local) { a, l -> l.copy(account = a) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DebridScreenState(account = tb.account.value))

    init {
        if (tb.isConnected) viewModelScope.launch { runCatching { tb.refreshUser() }.onFailure { local.value = DebridScreenState(error = it.message) } }
    }

    fun connect(key: String) {
        local.value = DebridScreenState(busy = true)
        viewModelScope.launch {
            local.value = try { tb.connect(key); DebridScreenState() } catch (e: Exception) { DebridScreenState(error = e.message ?: "Couldn't verify the key") }
        }
    }

    fun signOut() { tb.signOut(); local.value = DebridScreenState() }
}

@Composable
fun TorBoxContent(state: DebridScreenState, contentPadding: PaddingValues, onBack: () -> Unit, onConnect: (String) -> Unit, onSignOut: () -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item { BackHeader("TorBox", onBack) }
        when (val a = state.account) {
            is DebridAccount.Connected -> item {
                SettingsCard("Account") {
                    Column(Modifier.padding(16.dp)) {
                        val u = a.user
                        Text(u?.username ?: "Connected", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                        if (u != null) {
                            Text(
                                (u.plan ?: if (u.premium) "Paid plan" else "Free") + (u.expiration?.let { " · until $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                            )
                        }
                        if (state.error != null) Text(state.error, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 6.dp))
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outline.copy(alpha = 0.5f))
                    TextButton(onClick = onSignOut, modifier = Modifier.padding(horizontal = 6.dp)) { Text("Sign out", color = c.error) }
                }
            }
            DebridAccount.Disconnected -> item {
                var key by remember { mutableStateOf("") }
                SettingsCard("Connect") {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Paste your API key from torbox.app → Settings. It's checked with TorBox, then stored encrypted on this device.",
                            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            key, { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("API key") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        )
                        Spacer(Modifier.height(12.dp))
                        if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
                        else Button(onClick = { onConnect(key); key = "" }, enabled = key.isNotBlank()) { Text("Connect TorBox") }
                        if (state.error != null) Text(state.error, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
        item {
            Text(
                "TorBox can tell which torrents it already has, so cached streams are marked ⚡ before you pick one. Follow TorBox's terms and only play content you're allowed to.",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = s.screen + 4.dp),
            )
        }
    }
}
