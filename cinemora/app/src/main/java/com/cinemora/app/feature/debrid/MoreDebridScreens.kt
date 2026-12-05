package com.cinemora.app.feature.debrid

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.debrid.AllDebrid
import com.cinemora.app.core.data.debrid.DebridAccount
import com.cinemora.app.core.data.debrid.DebridUser
import com.cinemora.app.core.data.debrid.Premiumize
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.BackHeader
import com.cinemora.app.core.design.components.SettingsCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class KeyDebridState(
    val account: DebridAccount = DebridAccount.Disconnected,
    val busy: Boolean = false,
    val error: String? = null,
    /** AllDebrid PIN while waiting for the user to approve it, with the page to open. */
    val pin: String? = null,
    val pinUrl: String? = null,
)

class AllDebridViewModel(private val ad: AllDebrid) : ViewModel() {
    private val local = MutableStateFlow(KeyDebridState())
    val state: StateFlow<KeyDebridState> = combine(ad.account, local) { a, l -> l.copy(account = a) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KeyDebridState(account = ad.account.value))
    private var wait: Job? = null

    init { if (ad.isConnected) viewModelScope.launch { runCatching { ad.refreshUser() }.onFailure { local.value = KeyDebridState(error = it.message) } } }

    /** Starts the PIN sign-in; returns the page the user should open. */
    fun startPin(onOpen: (String) -> Unit) {
        local.value = KeyDebridState(busy = true)
        wait?.cancel()
        wait = viewModelScope.launch {
            try {
                val p = ad.startPin()
                local.value = KeyDebridState(busy = true, pin = p.pin, pinUrl = p.userUrl)
                onOpen(p.userUrl)
                repeat((p.expiresIn / 3).coerceIn(20, 200)) {
                    delay(3000)
                    if (ad.checkPin(p)) { local.value = KeyDebridState(); return@launch }
                }
                local.value = KeyDebridState(error = "The code expired. Try again.")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                local.value = KeyDebridState(error = e.message ?: "Couldn't sign in")
            }
        }
    }

    fun cancelPin() { wait?.cancel(); local.value = KeyDebridState() }

    fun connect(key: String) {
        local.value = KeyDebridState(busy = true)
        viewModelScope.launch {
            local.value = try { ad.connect(key); KeyDebridState() } catch (e: Exception) { KeyDebridState(error = e.message ?: "Couldn't verify the key") }
        }
    }

    fun signOut() { wait?.cancel(); ad.signOut(); local.value = KeyDebridState() }
}

class PremiumizeViewModel(private val pm: Premiumize) : ViewModel() {
    private val local = MutableStateFlow(KeyDebridState())
    val state: StateFlow<KeyDebridState> = combine(pm.account, local) { a, l -> l.copy(account = a) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KeyDebridState(account = pm.account.value))

    init { if (pm.isConnected) viewModelScope.launch { runCatching { pm.refreshUser() }.onFailure { local.value = KeyDebridState(error = it.message) } } }

    fun connect(key: String) {
        local.value = KeyDebridState(busy = true)
        viewModelScope.launch {
            local.value = try { pm.connect(key); KeyDebridState() } catch (e: Exception) { KeyDebridState(error = e.message ?: "Couldn't verify the key") }
        }
    }

    fun signOut() { pm.signOut(); local.value = KeyDebridState() }
}

@Composable
fun AllDebridContent(
    state: KeyDebridState, contentPadding: PaddingValues, onBack: () -> Unit,
    onStartPin: () -> Unit, onCancelPin: () -> Unit, onConnect: (String) -> Unit, onSignOut: () -> Unit,
) = KeyDebridPage(
    "AllDebrid", state, contentPadding, onBack, onConnect, onSignOut,
    keyHelp = "Or paste an API key from alldebrid.com → API keys.",
    footer = "AllDebrid no longer says which torrents it already has, so its streams aren't marked ⚡ in advance; one-tap Play prefers links your add-ons mark ready. Follow AllDebrid's terms and only play content you're allowed to.",
) {
    val c = MaterialTheme.colorScheme
    Text("Sign in on alldebrid.com: Cinemora shows a code, you approve it there, and only the resulting key is kept, encrypted on this device.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
    if (state.pin != null) {
        Text(state.pin, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 4.sp), color = c.primary)
        Text("Enter it at ${state.pinUrl?.substringAfter("://")?.trimEnd('/') ?: "alldebrid.com/pin"}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
            Text("Waiting for approval…", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            TextButton(onClick = onCancelPin) { Text("Cancel") }
        }
    } else if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
    else Button(onClick = onStartPin) { Text("Sign in with AllDebrid") }
}

@Composable
fun PremiumizeContent(state: KeyDebridState, contentPadding: PaddingValues, onBack: () -> Unit, onConnect: (String) -> Unit, onSignOut: () -> Unit) = KeyDebridPage(
    "Premiumize", state, contentPadding, onBack, onConnect, onSignOut,
    keyHelp = "Paste your API key from premiumize.me → Account. It's checked with Premiumize, then stored encrypted on this device.",
    footer = "Premiumize can tell which torrents it already has, so cached streams are marked ⚡ and one-tap Play can start them straight away. Follow Premiumize's terms and only play content you're allowed to.",
)

/** Account card when connected; otherwise optional extra sign-in content and an API key field. */
@Composable
private fun KeyDebridPage(
    name: String, state: KeyDebridState, contentPadding: PaddingValues, onBack: () -> Unit,
    onConnect: (String) -> Unit, onSignOut: () -> Unit, keyHelp: String, footer: String,
    extra: (@Composable () -> Unit)? = null,
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item { BackHeader(name, onBack) }
        when (val a = state.account) {
            is DebridAccount.Connected -> item { AccountCard(a.user, state.error, onSignOut) }
            DebridAccount.Disconnected -> item {
                SettingsCard("Connect") {
                    Column(Modifier.padding(16.dp)) {
                        if (extra != null) {
                            extra()
                            Spacer(Modifier.height(16.dp))
                            HorizontalDivider(color = c.outline.copy(alpha = 0.4f))
                            Spacer(Modifier.height(16.dp))
                        }
                        var key by remember { mutableStateOf("") }
                        Text(keyHelp, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            key, { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("API key") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        )
                        Spacer(Modifier.height(12.dp))
                        if (state.busy && state.pin == null) CircularProgressIndicator(Modifier.size(24.dp))
                        else Button(onClick = { onConnect(key); key = "" }, enabled = key.isNotBlank() && state.pin == null) { Text("Connect with key") }
                        if (state.error != null) Text(state.error, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
        item { Text(footer, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen + 4.dp)) }
    }
}

@Composable
private fun AccountCard(u: DebridUser?, error: String?, onSignOut: () -> Unit) {
    val c = MaterialTheme.colorScheme
    SettingsCard("Account") {
        Column(Modifier.padding(16.dp)) {
            Text(u?.username ?: "Connected", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
            if (u != null) Text((u.plan ?: if (u.premium) "Premium" else "Free") + (u.expiration?.let { " · until $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 6.dp))
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outline.copy(alpha = 0.5f))
        TextButton(onClick = onSignOut, modifier = Modifier.padding(horizontal = 6.dp)) { Text("Sign out", color = c.error) }
    }
}
