package com.cinemora.app.feature.settings

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.sync.Trakt
import com.cinemora.app.core.data.sync.TraktDeviceCode
import com.cinemora.app.core.data.sync.TraktSync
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

data class TraktState(
    val hasApp: Boolean = false,
    val user: String? = null,
    val code: TraktDeviceCode? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

class TraktViewModel(private val trakt: Trakt, private val sync: TraktSync) : ViewModel() {
    private val local = MutableStateFlow(TraktState(hasApp = trakt.hasApp))
    val state: StateFlow<TraktState> = combine(trakt.user, local) { u, l -> l.copy(user = u) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TraktState(hasApp = trakt.hasApp, user = trakt.user.value))
    private var poll: Job? = null

    fun saveApp(id: String, secret: String) {
        local.value = try { trakt.saveApp(id, secret); TraktState(hasApp = true) } catch (e: Exception) { local.value.copy(error = e.message) }
    }

    fun signIn() {
        poll?.cancel()
        local.value = local.value.copy(busy = true, error = null, message = null)
        poll = viewModelScope.launch {
            val code = try { trakt.startSignIn() } catch (e: Exception) { local.value = local.value.copy(busy = false, error = e.message); return@launch }
            local.value = local.value.copy(busy = false, code = code)
            try {
                while (!trakt.checkSignIn(code)) delay(code.intervalSec * 1000L)
                local.value = local.value.copy(code = null, busy = true, message = "Signed in. Importing your history…")
                val r = sync.importAll()
                local.value = local.value.copy(busy = false, message = r.summary())
            } catch (e: Exception) {
                local.value = local.value.copy(code = null, busy = false, error = e.message)
            }
        }
    }

    fun cancelSignIn() { poll?.cancel(); local.value = local.value.copy(code = null, busy = false) }

    fun importNow() {
        local.value = local.value.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            local.value = try { local.value.copy(busy = false, message = sync.importAll().summary()) }
            catch (e: Exception) { local.value.copy(busy = false, error = e.message ?: "Import failed") }
        }
    }

    fun signOut() { trakt.signOut(); local.value = TraktState(hasApp = trakt.hasApp) }
    fun forgetApp() { trakt.forgetApp(); local.value = TraktState() }
}

@Composable
fun TraktContent(
    state: TraktState, contentPadding: PaddingValues, onBack: () -> Unit,
    onSaveApp: (String, String) -> Unit, onSignIn: () -> Unit, onCancel: () -> Unit, onImport: () -> Unit, onSignOut: () -> Unit, onForgetApp: () -> Unit,
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item { BackHeader("Trakt", onBack) }
        item {
            when {
                state.user != null -> SettingsCard("Signed in") {
                    Column(Modifier.padding(16.dp)) {
                        Text(state.user, style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                        Text(
                            "What you watch is sent to Trakt as you watch it (scrobbling), and marking an episode watched or a title on your watchlist updates Trakt too. Your Trakt history and watchlist come into Cinemora when you sign in, and again when the app opens (at most every six hours).",
                            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (state.busy) CircularProgressIndicator(Modifier.size(24.dp)) else OutlinedButton(onClick = onImport) { Text("Import from Trakt now") }
                        Feedback(state)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outline.copy(alpha = 0.5f))
                    TextButton(onClick = onSignOut, modifier = Modifier.padding(horizontal = 6.dp)) { Text("Sign out", color = c.error) }
                }
                state.code != null -> SettingsCard("Approve on Trakt") {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Open ${state.code.verificationUrl} and enter", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        Text(state.code.userCode, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 4.sp), color = c.primary)
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.code.verificationUrl))) } }) { Text("Open Trakt") }
                            Spacer(Modifier.width(12.dp))
                            TextButton(onClick = onCancel) { Text("Cancel") }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Waiting for approval…", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        }
                    }
                }
                state.hasApp -> SettingsCard("Sign in") {
                    Column(Modifier.padding(16.dp)) {
                        Text("Your Trakt app is saved. Sign in with a short code on trakt.tv; no password is entered in Cinemora.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        if (state.busy) CircularProgressIndicator(Modifier.size(24.dp)) else Button(onClick = onSignIn) { Text("Sign in to Trakt") }
                        Feedback(state)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outline.copy(alpha = 0.5f))
                    TextButton(onClick = onForgetApp, modifier = Modifier.padding(horizontal = 6.dp)) { Text("Remove app keys", color = c.error) }
                }
                else -> {
                    var id by remember { mutableStateOf("") }
                    var secret by remember { mutableStateOf("") }
                    SettingsCard("Your Trakt app") {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "Trakt asks each person to use their own free app. On trakt.tv open Settings → Your API Apps → New Application, give it any name, set the Redirect URI to urn:ietf:wg:oauth:2.0:oob and save. Copy its Client ID and Client Secret here. They're stored encrypted on this device.",
                                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(id, { id = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Client ID") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation())
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(secret, { secret = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Client Secret") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation())
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { onSaveApp(id, secret) }, enabled = id.isNotBlank() && secret.isNotBlank()) { Text("Save") }
                            Feedback(state)
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Only titles with an IMDb id are synced (not files from your own servers or folders). Cinemora is not affiliated with Trakt.",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen + 4.dp),
            )
        }
    }
}

@Composable
private fun Feedback(state: TraktState) {
    val c = MaterialTheme.colorScheme
    state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 10.dp)) }
    state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.primary, modifier = Modifier.padding(top = 10.dp)) }
}
