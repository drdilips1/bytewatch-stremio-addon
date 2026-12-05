package com.cinemora.app.feature.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.R
import com.cinemora.app.core.connect.ConnectClient
import com.cinemora.app.core.connect.NearbyDevice
import com.cinemora.app.core.connect.PairingState
import com.cinemora.app.core.connect.PlaybackSession
import com.cinemora.app.core.data.sync.SyncFile
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.SettingsCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Typing the code shown on another device. */
data class CodeEntry(val peerName: String, val busy: Boolean = false, val error: String? = null)

data class ConnectUi(
    val enabled: Boolean = false,
    val deviceName: String = "",
    val pairing: PairingState = PairingState.Off,
    val nearby: List<NearbyDevice> = emptyList(),
    val paired: List<Pair<String, String>> = emptyList(),
    val code: CodeEntry? = null,
    val message: String? = null,
    val busyId: String? = null,
    val syncFileOn: Boolean = false,
    val syncFileFolder: String? = null,
    val syncNote: String? = null,
)

class ConnectViewModel(private val connect: com.cinemora.app.core.connect.Connect, private val syncFile: SyncFile) : ViewModel() {
    private val _local = MutableStateFlow(ConnectUi())
    val local: StateFlow<ConnectUi> = _local
    private var pending: ConnectClient.PendingPairing? = null

    val connectApi get() = connect

    init { connect.startDiscovery(); refreshFile() }

    private fun refreshFile() { val c = syncFile.config; _local.value = _local.value.copy(syncFileOn = c != null, syncFileFolder = c?.folder) }

    fun pair(d: NearbyDevice) {
        _local.value = _local.value.copy(busyId = d.id, message = null)
        viewModelScope.launch {
            runCatching { connect.beginPairing(d) }
                .onSuccess { pending = it; _local.value = _local.value.copy(busyId = null, code = CodeEntry(it.peerName)) }
                .onFailure { _local.value = _local.value.copy(busyId = null, message = it.message ?: "Couldn't reach ${d.name}") }
        }
    }

    fun submitCode(code: String) {
        val p = pending ?: return
        _local.value = _local.value.copy(code = _local.value.code?.copy(busy = true, error = null))
        viewModelScope.launch {
            val ok = runCatching { connect.confirmPairing(p, code) }.getOrDefault(false)
            pending = null
            _local.value = if (ok) _local.value.copy(code = null, message = "Paired with ${p.peerName}")
            else _local.value.copy(code = null, message = "The code didn't match. Choose ${p.peerName} again for a new code.")
        }
    }

    fun cancelCode() { pending?.cancel(); pending = null; _local.value = _local.value.copy(code = null) }

    fun sync(id: String) {
        _local.value = _local.value.copy(busyId = id, message = null)
        viewModelScope.launch {
            val r = runCatching { connect.syncWith(id) }
            _local.value = _local.value.copy(busyId = null, message = r.getOrElse { it.message ?: "Sync failed" })
        }
    }

    fun setUpFile(folder: String, user: String, password: String, phrase: String, done: (String?) -> Unit) {
        viewModelScope.launch {
            val r = runCatching { syncFile.setUp(folder, user, password, phrase) }
            refreshFile()
            done(r.exceptionOrNull()?.message)
            r.onSuccess { _local.value = _local.value.copy(message = it) }
        }
    }

    fun syncFileNow() {
        _local.value = _local.value.copy(busyId = "file")
        viewModelScope.launch {
            val r = runCatching { syncFile.sync() }
            _local.value = _local.value.copy(busyId = null, message = r.getOrElse { it.message ?: "Sync failed" })
        }
    }

    fun turnOffFile() { syncFile.clear(); refreshFile() }
    fun dismissMessage() { _local.value = _local.value.copy(message = null) }

    override fun onCleared() { connect.stopDiscovery(); connect.closePairing(); pending?.cancel() }
}

/** Cinemora Connect: this device, pairing, paired devices, and the sync file. */
@Composable
fun ConnectContent(
    state: ConnectUi,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onOpenPairing: () -> Unit,
    onClosePairing: () -> Unit,
    onPair: (NearbyDevice) -> Unit,
    onCode: (String) -> Unit,
    onCancelCode: () -> Unit,
    onRemote: (String) -> Unit,
    onSync: (String) -> Unit,
    onForget: (String) -> Unit,
    onSetUpFile: (String, String, String, String, (String?) -> Unit) -> Unit,
    onSyncFile: () -> Unit,
    onTurnOffFile: () -> Unit,
) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.statusBarsPadding().padding(start = s.screen - 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.onBackground) }
                    Text("Cinemora Connect", style = MaterialTheme.typography.headlineSmall, color = c.onBackground)
                }
                Text(
                    "Use your phone as a remote, move what you're watching to another screen, and keep your library and history the same on every device. On the same Wi-Fi, with no account and nothing on the internet.",
                    style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen),
                )
            }
            state.message?.let { m -> item { Box(Modifier.padding(horizontal = s.screen)) { Note(m) } } }
            item {
                SettingsCard("This device") {
                    Row(Modifier.fillMaxWidth().clickable { onEnabled(!state.enabled) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Visible to my devices", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                            Text("${state.deviceName} · only while Cinemora is open", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        }
                        Switch(state.enabled, onEnabled)
                    }
                    if (state.enabled) PairingBlock(state.pairing, state.deviceName, onOpenPairing, onClosePairing)
                }
            }
            val unpaired = state.nearby.filter { !it.paired }
            item {
                SettingsCard("On this Wi-Fi") {
                    if (unpaired.isEmpty()) Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Looking for other Cinemora devices… On the other device, turn on Visible to my devices.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    unpaired.forEach { d ->
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(d.name, style = MaterialTheme.typography.titleSmall, color = c.onSurface, modifier = Modifier.weight(1f))
                            if (state.busyId == d.id) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            else TextButton(onClick = { onPair(d) }) { Text("Pair") }
                        }
                    }
                }
            }
            item {
                SettingsCard("My devices") {
                    if (state.paired.isEmpty()) Text("None yet. Pair a device to use it as a remote, hand off and sync.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                    state.paired.forEach { (id, name) ->
                        val here = state.nearby.any { it.id == id }
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(if (here) c.primary else c.outlineVariant))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(name, style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                                    Text(if (here) "On this Wi-Fi" else "Not seen right now", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                                }
                                if (state.busyId == id) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                            Row(Modifier.padding(start = 12.dp)) {
                                TextButton(onClick = { onRemote(id) }, enabled = here) { Text("Remote") }
                                TextButton(onClick = { onSync(id) }, enabled = here && state.busyId == null) { Text("Sync now") }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { onForget(id) }) { Text("Forget", color = c.onSurfaceVariant) }
                            }
                        }
                    }
                    if (state.paired.isNotEmpty()) Text(
                        "Library and watch history sync by themselves when Cinemora opens and a paired device is on the Wi-Fi (at most every 15 minutes). The newest change of each title wins.",
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    )
                }
            }
            item { SyncFileCard(state, onSetUpFile, onSyncFile, onTurnOffFile) }
        }
        state.code?.let { CodeSheet(it, onCode, onCancelCode) }
    }
}

@Composable
private fun Note(text: String) {
    val c = MaterialTheme.colorScheme
    Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.primary.copy(alpha = 0.14f)).padding(14.dp))
}

@Composable
private fun PairingBlock(state: PairingState, deviceName: String, onOpen: () -> Unit, onClose: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (state) {
            PairingState.Off, is PairingState.Paired, is PairingState.Failed -> {
                if (state is PairingState.Paired) Text("Paired with ${state.peerName}", style = MaterialTheme.typography.bodyMedium, color = c.primary, modifier = Modifier.padding(bottom = 8.dp))
                if (state is PairingState.Failed) Text(state.reason, style = MaterialTheme.typography.bodyMedium, color = c.error, modifier = Modifier.padding(bottom = 8.dp))
                OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("Pair a device") }
            }
            PairingState.Waiting -> {
                Text("On your other device, open Settings → Cinemora Connect and choose Pair next to $deviceName.", style = MaterialTheme.typography.bodyMedium, color = c.onSurface, textAlign = TextAlign.Center)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
                TextButton(onClick = onClose) { Text("Cancel") }
            }
            is PairingState.ShowCode -> {
                Text("Type this code on ${state.peerName}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                Text(
                    state.code.chunked(3).joinToString(" "), fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, color = c.onSurface,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Text("Only pair devices you own.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CodeSheet(entry: CodeEntry, onCode: (String) -> Unit, onCancel: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var code by rememberSaveable { mutableStateOf("") }
    androidx.activity.compose.BackHandler(onBack = onCancel)
    Box(Modifier.fillMaxSize().background(c.scrim.copy(alpha = 0.6f)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp).widthIn(max = 420.dp).fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(c.surfaceContainerHigh).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Pair with ${entry.peerName}", style = MaterialTheme.typography.titleLarge, color = c.onSurface)
            Text("Type the 6-digit code shown on ${entry.peerName}.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
            OutlinedTextField(
                code, { v -> code = v.filter(Char::isDigit).take(6) }, singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center, letterSpacing = 6.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onCode(code) }, enabled = code.length == 6 && !entry.busy) {
                    if (entry.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Pair")
                }
            }
        }
    }
}

@Composable
private fun SyncFileCard(state: ConnectUi, onSetUp: (String, String, String, String, (String?) -> Unit) -> Unit, onSync: () -> Unit, onOff: () -> Unit) {
    val c = MaterialTheme.colorScheme
    SettingsCard("Sync file (optional)") {
        Column(Modifier.padding(16.dp)) {
            Text(
                "For devices that aren't on the same Wi-Fi: one encrypted file in your own WebDAV or Nextcloud folder. Only library and watch history; the folder sees nothing but scrambled bytes.",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (state.syncFileOn) {
                Text(state.syncFileFolder.orEmpty() + SyncFile.FILE_NAME, style = MaterialTheme.typography.bodySmall, color = c.onSurface)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = onSync, enabled = state.busyId == null) { if (state.busyId == "file") CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Sync now") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = onOff) { Text("Turn off") }
                }
                Text("Also syncs when Cinemora opens, at most every 15 minutes. Use the same passphrase on every device.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            } else {
                var folder by rememberSaveable { mutableStateOf("") }
                var user by rememberSaveable { mutableStateOf("") }
                var pass by remember { mutableStateOf("") }
                var phrase by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                var error by remember { mutableStateOf<String?>(null) }
                OutlinedTextField(folder, { folder = it }, label = { Text("Folder address") }, placeholder = { Text("https://cloud.example.com/remote.php/dav/files/me/Cinemora") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(user, { user = it }, label = { Text("User name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pass, { pass = it }, label = { Text("Password or app password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phrase, { phrase = it }, label = { Text("Sync passphrase (8+ characters)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(top = 6.dp)) }
                Button(
                    onClick = { busy = true; error = null; onSetUp(folder, user, pass, phrase) { e -> busy = false; error = e } },
                    enabled = !busy && folder.isNotBlank() && phrase.length >= SyncFile.MIN_PASSPHRASE, modifier = Modifier.padding(top = 12.dp),
                ) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Turn on") }
                Text("The passphrase can't be recovered. Without it, the file can't be read by anyone, including you.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

// ---------- remote ----------

/** A paired device's player, controlled from here. */
@Composable
fun RemoteContent(
    deviceName: String,
    session: PlaybackSession?,
    error: String?,
    seekStepMs: Long,
    onBack: () -> Unit,
    onCommand: (String, Long) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.onBackground) }
            Text("Remote · $deviceName", style = MaterialTheme.typography.titleLarge, color = c.onBackground)
        }
        Spacer(Modifier.weight(0.4f))
        when {
            error != null -> Text(error, style = MaterialTheme.typography.bodyLarge, color = c.error, textAlign = TextAlign.Center)
            session == null -> Text("Nothing is playing on $deviceName. Start something there and it shows up here.", style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
            else -> {
                Text(session.title.substringBefore(" · "), style = MaterialTheme.typography.headlineSmall, color = c.onBackground, textAlign = TextAlign.Center)
                session.title.substringAfter(" · ", "").takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant) }
                Spacer(Modifier.height(20.dp))
                val frac = if (session.durationMs > 0) session.positionMs.toFloat() / session.durationMs else 0f
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(clock(session.positionMs), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text(if (session.durationMs > 0) clock(session.durationMs) else "", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.weight(0.3f))
        val enabled = session != null && error == null
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            IconButton(onClick = { onCommand("seekBy", -seekStepMs) }, enabled = enabled, modifier = Modifier.size(64.dp)) {
                Icon(ImageVector.vectorResource(R.drawable.ic_replay), "Back ${seekStepMs / 1000} seconds", tint = c.onBackground, modifier = Modifier.size(34.dp))
            }
            Box(Modifier.size(84.dp).clip(CircleShape).background(if (enabled) c.primary else c.surfaceVariant).clickable(enabled = enabled) { onCommand("toggle", 0) }, contentAlignment = Alignment.Center) {
                if (session?.playing == true) Icon(ImageVector.vectorResource(R.drawable.ic_pause), "Pause", tint = c.onPrimary, modifier = Modifier.size(38.dp))
                else Icon(Icons.Filled.PlayArrow, "Play", tint = c.onPrimary, modifier = Modifier.size(44.dp))
            }
            IconButton(onClick = { onCommand("seekBy", seekStepMs) }, enabled = enabled, modifier = Modifier.size(64.dp)) {
                Icon(ImageVector.vectorResource(R.drawable.ic_forward), "Forward ${seekStepMs / 1000} seconds", tint = c.onBackground, modifier = Modifier.size(34.dp))
            }
        }
        Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { onCommand("seekBy", -10 * 60_000L) }, enabled = enabled) { Text("−10 min") }
            OutlinedButton(onClick = { onCommand("seekBy", 10 * 60_000L) }, enabled = enabled) { Text("+10 min") }
        }
        Spacer(Modifier.weight(0.5f))
        TextButton(onClick = { onCommand("stop", 0) }, enabled = enabled, modifier = Modifier.padding(bottom = 32.dp)) { Text("Stop on $deviceName") }
    }
}

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Polls the remote device once a second while the remote screen is open. */
class RemoteViewModel(private val connect: com.cinemora.app.core.connect.Connect, val id: String) : ViewModel() {
    data class Ui(val session: PlaybackSession? = null, val error: String? = null)
    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui
    val name: String get() = connect.paired.value.firstOrNull { it.first == id }?.second ?: "Device"

    init {
        connect.startDiscovery()
        viewModelScope.launch {
            while (true) {
                _ui.value = runCatching { Ui(connect.status(id)) }.getOrElse { Ui(_ui.value.session, it.message ?: "Lost the connection") }
                delay(1_000)
            }
        }
    }

    fun command(action: String, ms: Long) {
        viewModelScope.launch { runCatching { connect.command(id, action, ms) }.onSuccess { _ui.value = Ui(it) } }
    }

    override fun onCleared() = connect.stopDiscovery()
}

/** Shown on the receiving device for a few seconds before a handed-off title starts, with a way to say no. */
@Composable
fun HandoffCard(title: String, fromName: String, onCancel: () -> Unit, onStart: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var left by remember { mutableStateOf(4) }
    LaunchedEffect(title) { while (left > 0) { delay(1_000); left-- }; onStart() }
    Box(Modifier.fillMaxSize().background(c.scrim.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp).widthIn(max = 460.dp).fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(c.surfaceContainerHigh).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("From $fromName", style = MaterialTheme.typography.labelLarge, color = c.primary)
            Text(title, style = MaterialTheme.typography.titleLarge, color = c.onSurface, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 8.dp))
            Text("Starting here in $left…", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onCancel) { Text("Not now") }
                Button(onClick = onStart) { Text("Play now") }
            }
        }
    }
}
