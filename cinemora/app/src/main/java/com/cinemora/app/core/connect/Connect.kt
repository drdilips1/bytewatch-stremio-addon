package com.cinemora.app.core.connect

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.cinemora.app.core.data.playback.PlaybackEntry
import com.cinemora.app.core.data.playback.PlaybackRepository
import com.cinemora.app.core.data.sync.Backup
import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/** The player on screen, for remote control from a paired device. Methods are called on a background thread. */
interface RemoteTarget {
    fun status(): PlaybackSession?
    /** "toggle", "play", "pause", "seekBy" (ms), "seekTo" (ms), "stop". */
    fun command(action: String, ms: Long)
}

object RemoteBus {
    @Volatile var target: RemoteTarget? = null
}

/** A Cinemora device seen on this Wi-Fi. */
data class NearbyDevice(val id: String, val name: String, val host: InetAddress, val port: Int, val paired: Boolean)

/** A title another device asked this one to continue. */
data class Handoff(val session: PlaybackSession, val fromName: String)

/**
 * Cinemora Connect: phone as remote, Screen Handoff and Continuity sync between the user's own devices on the same
 * Wi-Fi. No account, no Cinemora server, nothing reachable from the internet.
 *
 * Battery: this device listens only while Cinemora is open and Connect is on; looking for other devices happens only
 * while a Connect screen is open, and for a few seconds when the app opens (at most every 15 minutes) to sync.
 */
class Connect(
    private val context: Context,
    secrets: SecretStore,
    private val scope: CoroutineScope,
    private val playback: () -> PlaybackRepository,
    private val backup: () -> Backup,
) {
    val peers = PeerStore(secrets)
    val identity: ConnectIdentity by lazy { DeviceProfile.identity(context) }
    private val prefs = context.getSharedPreferences("cinemora_connect", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val enabled: StateFlow<Boolean> = _enabled
    private val _pairing = MutableStateFlow<PairingState>(PairingState.Off)
    val pairing: StateFlow<PairingState> = _pairing
    private val _nearby = MutableStateFlow<List<NearbyDevice>>(emptyList())
    val nearby: StateFlow<List<NearbyDevice>> = _nearby
    private val _paired = MutableStateFlow(peers.all().map { it.id to it.name })
    /** (id, name) of every paired device. */
    val paired: StateFlow<List<Pair<String, String>>> = _paired
    private val _incoming = MutableStateFlow<Handoff?>(null)
    val incoming: StateFlow<Handoff?> = _incoming
    private val _syncNote = MutableStateFlow<String?>(null)
    val syncNote: StateFlow<String?> = _syncNote

    private val handler = object : ConnectHandler {
        override fun handle(from: PairedPeer, request: JSONObject): JSONObject = when (request.optString("t")) {
            "status" -> status()
            "cmd" -> { RemoteBus.target?.command(request.optString("do"), request.optLong("ms")); Thread.sleep(150); status() }
            "handoff" -> receiveHandoff(from, request)
            "sync" -> {
                val result = runBlocking { backup().restore(request.getString("data")) }
                _syncNote.value = "Synced with ${from.name}: ${result.library} titles, ${result.history} history entries"
                JSONObject().put("t", "sync").put("data", runBlocking { backup().exportSync() })
            }
            else -> JSONObject().put("t", "error").put("msg", "Not supported")
        }

        override fun pairing(state: PairingState) {
            _pairing.value = state
            if (state is PairingState.Paired) { refreshPaired(); refreshNearbyPaired() }
        }
    }

    private val server = ConnectServer({ identity }, peers, handler)
    private var foreground = false

    private fun status(): JSONObject = JSONObject().put("t", "status").apply { RemoteBus.target?.status()?.let { put("session", it.encode()) } }

    private fun receiveHandoff(from: PairedPeer, request: JSONObject): JSONObject {
        val s = PlaybackSession.decode(request.getString("session")) ?: return JSONObject().put("t", "error").put("msg", "Unreadable")
        if (s.resolve != Resolve.FindStream) return JSONObject().put("t", "error").put("msg", "Only films and series from add-ons can move between devices")
        // Saved as this device's own place, so its player resumes there once it has found its own stream.
        runBlocking {
            playback().import(PlaybackEntry(s.contentId, "", s.title, "Handoff", s.positionMs, s.durationMs, false, System.currentTimeMillis()))
        }
        RemoteBus.target?.command("stop", 0)
        _incoming.value = Handoff(s, from.name)
        return JSONObject().put("t", "ok")
    }

    fun clearIncoming() { _incoming.value = null }

    // ---------- on / off and the app's lifecycle ----------

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        _enabled.value = on
        update()
    }

    fun onForeground() { foreground = true; update(); autoSync() }
    fun onBackground() { foreground = false; update() }

    private fun update() {
        val want = _enabled.value && foreground
        scope.launch(Dispatchers.IO) {
            if (want && !server.running) { runCatching { server.start() }.onSuccess { register(it) } }
            else if (!want && server.running) { unregister(); server.stop(); closeSessions() }
        }
    }

    fun openPairing() { if (!server.running) update(); server.openPairing() }
    fun closePairing() = server.closePairing()

    fun forget(id: String) { peers.remove(id); sessions.remove(id)?.close(); refreshPaired(); refreshNearbyPaired() }

    private fun refreshPaired() { _paired.value = peers.all().map { it.id to it.name } }
    private fun refreshNearbyPaired() { val ids = peers.all().map { it.id }.toSet(); _nearby.value = _nearby.value.map { it.copy(paired = it.id in ids) } }

    // ---------- network service discovery ----------

    private val nsd by lazy { context.getSystemService(NsdManager::class.java) }
    private var registration: NsdManager.RegistrationListener? = null

    private fun register(port: Int) {
        val m = nsd ?: return
        val info = NsdServiceInfo().apply { serviceName = identity.name; serviceType = SERVICE; this.port = port; setAttribute("id", identity.id) }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }
        registration = l
        runCatching { m.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    private fun unregister() { registration?.let { l -> runCatching { nsd?.unregisterService(l) } }; registration = null }

    private var discovery: NsdManager.DiscoveryListener? = null
    private var discoveryUsers = 0
    private val names = ConcurrentHashMap<String, String>() // service name → device id
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    /** Looks for other Cinemora devices; pair with [stopDiscovery]. */
    @Synchronized fun startDiscovery() {
        discoveryUsers++
        if (discovery != null) return
        val m = nsd ?: return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) { synchronized(this@Connect) { discovery = null } }
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { if (info.serviceName != identity.name) enqueue(info) }
            override fun onServiceLost(info: NsdServiceInfo) {
                val id = names.remove(info.serviceName) ?: return
                _nearby.value = _nearby.value.filter { it.id != id }
            }
        }
        discovery = l
        runCatching { m.discoverServices(SERVICE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { discovery = null }
    }

    @Synchronized fun stopDiscovery() {
        discoveryUsers = (discoveryUsers - 1).coerceAtLeast(0)
        if (discoveryUsers > 0) return
        discovery?.let { l -> runCatching { nsd?.stopServiceDiscovery(l) } }
        discovery = null
    }

    @Synchronized private fun enqueue(info: NsdServiceInfo) {
        resolveQueue.addLast(info)
        if (!resolving) resolveNext()
    }

    /** Android resolves one service at a time. */
    @Synchronized private fun resolveNext() {
        val next = resolveQueue.removeFirstOrNull() ?: run { resolving = false; return }
        resolving = true
        @Suppress("DEPRECATION")
        runCatching {
            nsd?.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, code: Int) { resolveNext() }
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val id = i.attributes["id"]?.let { String(it) }
                    val host = i.host
                    if (id != null && host != null && id != identity.id) {
                        names[i.serviceName] = id
                        val d = NearbyDevice(id, i.serviceName, host, i.port, peers.get(id) != null)
                        _nearby.value = _nearby.value.filter { it.id != id } + d
                        if (d.paired && pendingSync.remove(id)) scope.launch(Dispatchers.IO) { runCatching { syncWith(id) } }
                    }
                    resolveNext()
                }
            })
        }.onFailure { resolving = false }
    }

    // ---------- talking to a paired device ----------

    private val sessions = ConcurrentHashMap<String, ConnectClient.Session>()

    private fun closeSessions() { sessions.values.forEach { it.close() }; sessions.clear() }

    private fun device(id: String) = _nearby.value.firstOrNull { it.id == id } ?: throw IOException("${peers.get(id)?.name ?: "That device"} isn't on this Wi-Fi right now")

    /** Sends one request, reconnecting once if an idle connection was closed. */
    suspend fun request(id: String, o: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val peer = peers.get(id) ?: throw IOException("Not paired")
        fun session() = sessions[id] ?: device(id).let { d -> ConnectClient.open(identity, peer, d.host, d.port).also { sessions[id] = it } }
        try { session().request(o) } catch (e: Exception) {
            sessions.remove(id)?.close()
            if (e is SecurityException) throw IOException("The connection couldn't be verified")
            session().request(o)
        }
    }

    suspend fun beginPairing(d: NearbyDevice): ConnectClient.PendingPairing = withContext(Dispatchers.IO) { ConnectClient.beginPairing(identity, d.host, d.port) }

    suspend fun confirmPairing(p: ConnectClient.PendingPairing, code: String): Boolean = withContext(Dispatchers.IO) {
        p.confirm(code, peers).also { ok -> if (ok) { refreshPaired(); refreshNearbyPaired(); scope.launch(Dispatchers.IO) { runCatching { syncWith(p.peerId) } } } }
    }

    suspend fun status(id: String): PlaybackSession? = request(id, JSONObject().put("t", "status")).optString("session").takeIf { it.isNotEmpty() }?.let(PlaybackSession::decode)

    suspend fun command(id: String, action: String, ms: Long = 0): PlaybackSession? =
        request(id, JSONObject().put("t", "cmd").put("do", action).put("ms", ms)).optString("session").takeIf { it.isNotEmpty() }?.let(PlaybackSession::decode)

    /** Asks [id] to continue [session]; throws with the other device's reason if it can't. */
    suspend fun handoff(id: String, session: PlaybackSession) {
        val r = request(id, JSONObject().put("t", "handoff").put("session", session.encode()))
        if (r.optString("t") != "ok") throw IOException(r.optString("msg", "The other device couldn't continue it"))
    }

    // ---------- Continuity sync ----------

    private val pendingSync = ConcurrentHashMap.newKeySet<String>()
    private var lastAutoSync = 0L
    private var autoJob: Job? = null

    /** Exchanges library and watch history with [id]; both keep the newest change of each title. */
    suspend fun syncWith(id: String): String {
        val mine = backup().exportSync()
        val reply = request(id, JSONObject().put("t", "sync").put("data", mine))
        val r = backup().restore(reply.getString("data"))
        val note = "Synced with ${peers.get(id)?.name ?: "device"}: ${r.library} titles, ${r.history} history entries"
        _syncNote.value = note
        return note
    }

    /** When the app opens (at most every 15 min): a short look for paired devices, syncing with each one found. */
    private fun autoSync() {
        if (!_enabled.value || peers.all().isEmpty() || System.currentTimeMillis() - lastAutoSync < AUTO_SYNC_EVERY_MS) return
        lastAutoSync = System.currentTimeMillis()
        pendingSync.addAll(peers.all().map { it.id })
        _nearby.value.filter { it.paired && pendingSync.remove(it.id) }.forEach { d -> scope.launch(Dispatchers.IO) { runCatching { syncWith(d.id) } } }
        startDiscovery()
        autoJob?.cancel()
        autoJob = scope.launch { delay(AUTO_SYNC_LOOK_MS); pendingSync.clear(); stopDiscovery() }
    }

    companion object {
        const val SERVICE = "_cinemora._tcp."
        const val AUTO_SYNC_EVERY_MS = 15 * 60_000L
        const val AUTO_SYNC_LOOK_MS = 12_000L
    }
}
