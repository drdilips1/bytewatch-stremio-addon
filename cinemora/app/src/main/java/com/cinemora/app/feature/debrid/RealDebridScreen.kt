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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.debrid.DebridAccount
import com.cinemora.app.core.data.debrid.DeviceCode
import com.cinemora.app.core.data.debrid.RealDebrid
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.BackHeader
import com.cinemora.app.core.design.components.SettingsCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DebridScreenState(
    val account: DebridAccount = DebridAccount.Disconnected,
    val code: DeviceCode? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

class RealDebridViewModel(private val rd: RealDebrid) : ViewModel() {
    private val local = MutableStateFlow(DebridScreenState())
    val state: StateFlow<DebridScreenState> = combine(rd.account, local) { a, l -> l.copy(account = a) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DebridScreenState(account = rd.account.value))
    private var login: Job? = null

    init {
        if (rd.isConnected) viewModelScope.launch { runCatching { rd.refreshUser() }.onFailure { local.value = local.value.copy(error = it.message) } }
    }

    fun startLogin() {
        login?.cancel()
        local.value = DebridScreenState(busy = true)
        login = viewModelScope.launch {
            try {
                val code = rd.startDeviceLogin()
                local.value = DebridScreenState(code = code)
                rd.completeDeviceLogin(code)
                local.value = DebridScreenState()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                local.value = DebridScreenState(error = e.message ?: "Sign-in failed")
            }
        }
    }

    fun cancelLogin() { login?.cancel(); local.value = DebridScreenState() }

    fun useToken(token: String) {
        local.value = DebridScreenState(busy = true)
        viewModelScope.launch {
            local.value = try { rd.useApiToken(token); DebridScreenState() } catch (e: Exception) { DebridScreenState(error = e.message ?: "Couldn't verify the token") }
        }
    }

    fun signOut() { rd.signOut(); local.value = DebridScreenState() }
}

@Composable
fun RealDebridContent(
    state: DebridScreenState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onStartLogin: () -> Unit,
    onCancelLogin: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopy: (String) -> Unit,
    onUseToken: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item { BackHeader("Real-Debrid", onBack) }
        when (val a = state.account) {
            is DebridAccount.Connected -> item {
                SettingsCard("Account") {
                    Column(Modifier.padding(16.dp)) {
                        val u = a.user
                        Text(u?.username ?: "Connected", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                        if (u != null) {
                            Text(
                                (if (u.premium) "Premium" else "Free account: most streams need premium") + (u.expiration?.let { if (u.premium) " · until $it" else "" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = if (u.premium) c.onSurfaceVariant else c.error,
                            )
                            u.points?.let { Text("$it fidelity points", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                        }
                        Text(
                            if (a.viaApiToken) "Signed in with an API token" else "Signed in with a device code",
                            style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                        if (state.error != null) Text(state.error, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 6.dp))
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outline.copy(alpha = 0.5f))
                    TextButton(onClick = onSignOut, modifier = Modifier.padding(horizontal = 6.dp)) { Text("Sign out", color = c.error) }
                }
            }
            DebridAccount.Disconnected -> {
                item {
                    SettingsCard("Sign in") {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "Connect your own Real-Debrid account to play torrent streams from your add-ons. Cinemora never sees your password.",
                                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(14.dp))
                            val code = state.code
                            when {
                                code != null -> {
                                    Text("1. Open ${code.verificationUrl.removePrefix("https://")}", style = MaterialTheme.typography.bodyMedium, color = c.onSurface)
                                    Text("2. Enter this code:", style = MaterialTheme.typography.bodyMedium, color = c.onSurface)
                                    Text(
                                        code.userCode, fontFamily = FontFamily.Monospace, fontSize = 34.sp, letterSpacing = 4.sp,
                                        color = c.primary, modifier = Modifier.padding(vertical = 10.dp),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(onClick = { onOpenUrl(code.verificationUrl) }) { Text("Open website") }
                                        OutlinedButton(onClick = { onCopy(code.userCode) }) { Text("Copy code") }
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Waiting for approval…", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.weight(1f))
                                        TextButton(onClick = onCancelLogin) { Text("Cancel") }
                                    }
                                }
                                state.busy -> CircularProgressIndicator(Modifier.size(24.dp))
                                else -> Button(onClick = onStartLogin) { Text("Sign in with Real-Debrid") }
                            }
                            if (state.error != null) Text(state.error, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 10.dp))
                        }
                    }
                }
                if (state.code == null) item {
                    var token by remember { mutableStateOf("") }
                    SettingsCard("Or use an API token") {
                        Column(Modifier.padding(16.dp)) {
                            Text("Find it at real-debrid.com/apitoken. It's stored encrypted on this device.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                token, { token = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("API token") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(onClick = { onUseToken(token); token = "" }, enabled = token.isNotBlank() && !state.busy) { Text("Save token") }
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Real-Debrid works on links and torrents you give it, through your add-ons. Streams that aren't cached on Real-Debrid yet have to be fetched first, which can take minutes. Follow Real-Debrid's terms and only play content you're allowed to.",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = s.screen + 4.dp),
            )
        }
    }
}
