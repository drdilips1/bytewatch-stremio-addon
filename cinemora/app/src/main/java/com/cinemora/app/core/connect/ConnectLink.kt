package com.cinemora.app.core.connect

import android.util.Base64
import com.cinemora.app.core.security.SecretStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** This device, as other Cinemora devices see it. */
data class ConnectIdentity(val id: String, val name: String)

/** A device paired with this one. The key never leaves the Keystore-encrypted store. */
data class PairedPeer(val id: String, val name: String, val key: ByteArray) {
    override fun equals(other: Any?) = other is PairedPeer && other.id == id && other.name == name && other.key.contentEquals(key)
    override fun hashCode() = id.hashCode()
}

/** The paired devices, kept as one Keystore-encrypted secret. */
class PeerStore(private val secrets: SecretStore) {
    @Synchronized fun all(): List<PairedPeer> = runCatching {
        val arr = JSONArray(secrets.get(KEY) ?: return emptyList())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            PairedPeer(o.getString("id"), o.getString("name"), Base64.decode(o.getString("key"), Base64.NO_WRAP))
        }
    }.getOrDefault(emptyList())

    fun get(id: String) = all().firstOrNull { it.id == id }

    @Synchronized fun save(peer: PairedPeer) = write(all().filter { it.id != peer.id } + peer)

    @Synchronized fun remove(id: String) = write(all().filter { it.id != id })

    private fun write(list: List<PairedPeer>) {
        if (list.isEmpty()) { secrets.remove(KEY); return }
        secrets.put(KEY, JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name).put("key", Base64.encodeToString(it.key, Base64.NO_WRAP)) }).toString())
    }

    private companion object { const val KEY = "connect_peers" }
}

/** Length-prefixed frames: a type byte (0 plain JSON, 1 sealed), then the bytes. */
class Wire(private val socket: Socket) : Closeable {
    private val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    private val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
    var channel: SecureChannel? = null

    val remote: InetAddress? get() = socket.inetAddress

    fun timeout(ms: Int) { socket.soTimeout = ms }

    fun sendPlain(o: JSONObject) = frame(0, o.toString().toByteArray())

    fun send(o: JSONObject) {
        val ch = channel ?: throw IllegalStateException("not secured")
        frame(1, ch.seal(o.toString().toByteArray()))
    }

    private fun frame(type: Int, bytes: ByteArray) = synchronized(output) {
        output.writeByte(type); output.writeInt(bytes.size); output.write(bytes); output.flush()
    }

    /** The next frame as JSON; sealed frames are opened with [channel]. [plainOnly] refuses sealed frames and vice versa. */
    fun receive(): Frame {
        val type = input.readUnsignedByte()
        val len = input.readInt()
        if (len < 0 || len > MAX_FRAME) throw IOException("Frame too large")
        val bytes = ByteArray(len).also(input::readFully)
        return when (type) {
            0 -> Frame(JSONObject(String(bytes)), sealed = false)
            1 -> Frame(JSONObject(String((channel ?: throw SecurityException("Unexpected sealed frame")).open(bytes))), sealed = true)
            else -> throw IOException("Unknown frame")
        }
    }

    fun receiveSealed(): JSONObject = receive().also { if (!it.sealed) throw SecurityException("Expected an encrypted message") }.json

    override fun close() { runCatching { socket.close() } }

    data class Frame(val json: JSONObject, val sealed: Boolean)

    companion object { const val MAX_FRAME = 8 * 1024 * 1024 }
}

private fun ByteArray.b64() = Base64.encodeToString(this, Base64.NO_WRAP)
private fun String.unb64(): ByteArray = Base64.decode(this, Base64.NO_WRAP)

/** What the listening device does with requests from a paired device. Called on a background thread. */
interface ConnectHandler {
    /** A paired device asked for something ("status", "cmd", "handoff", "sync"); return the reply. */
    fun handle(from: PairedPeer, request: JSONObject): JSONObject
    /** Pairing progress on this device, for its screen. */
    fun pairing(state: PairingState) {}
}

sealed interface PairingState {
    data object Off : PairingState
    /** Waiting for the other device to choose this one. */
    data object Waiting : PairingState
    /** Show this code; the user types it on [peerName]. */
    data class ShowCode(val code: String, val peerName: String) : PairingState
    data class Paired(val peerName: String) : PairingState
    data class Failed(val reason: String) : PairingState
}

/**
 * Listens for other Cinemora devices on the local network. Only addresses on the local network are answered (not
 * the internet); a pairing is only possible while the user has "Pair a device" open, and one failed code closes it.
 */
class ConnectServer(
    private val identity: () -> ConnectIdentity,
    private val peers: PeerStore,
    private val handler: ConnectHandler,
    private val bindAddress: InetAddress? = null,
) {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "cinemora-connect").apply { isDaemon = true } }
    private val open = AtomicInteger()
    @Volatile var pairingOpen = false
        private set

    val port: Int get() = server?.localPort ?: 0
    val running: Boolean get() = server?.isClosed == false

    @Synchronized fun start(): Int {
        server?.takeIf { !it.isClosed }?.let { return it.localPort }
        val s = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(bindAddress, 0), 8) }
        server = s
        pool.execute {
            while (!s.isClosed) {
                val socket = try { s.accept() } catch (e: IOException) { break }
                if (!isLocal(socket.inetAddress) || open.get() >= MAX_CONNECTIONS) { runCatching { socket.close() }; continue }
                open.incrementAndGet()
                pool.execute { try { serve(Wire(socket)) } catch (_: Exception) { } finally { open.decrementAndGet(); runCatching { socket.close() } } }
            }
        }
        return s.localPort
    }

    @Synchronized fun stop() { runCatching { server?.close() }; server = null; closePairing() }

    fun openPairing() { pairingOpen = true; handler.pairing(PairingState.Waiting) }
    fun closePairing() { if (pairingOpen) { pairingOpen = false; handler.pairing(PairingState.Off) } }

    private fun serve(wire: Wire) {
        wire.timeout(HANDSHAKE_TIMEOUT_MS)
        val first = wire.receive().json
        when (first.optString("t")) {
            "pair1" -> respondPairing(wire, first)
            "hello" -> respondSession(wire, first)
            else -> wire.sendPlain(JSONObject().put("t", "error"))
        }
    }

    private fun respondPairing(wire: Wire, pair1: JSONObject) {
        if (!pairingOpen) { wire.sendPlain(JSONObject().put("t", "refused").put("why", "Open Pair a device on ${identity().name} first")); return }
        pairingOpen = false // one attempt at a time; a wrong code needs a new "Pair a device"
        val me = identity()
        val peerId = pair1.getString("id"); val peerName = pair1.optString("name", "Device").take(60)
        val commit = pair1.getString("commit").unb64()
        val nI = pair1.getString("nonce").unb64()
        val kp = ConnectCrypto.keyPair()
        val pubR = ConnectCrypto.publicBytes(kp)
        val nR = ConnectCrypto.random()
        wire.sendPlain(JSONObject().put("t", "pair2").put("id", me.id).put("name", me.name).put("pub", pubR.b64()).put("nonce", nR.b64()))
        val pair3 = wire.receive().json
        val pubI = pair3.getString("pub").unb64()
        if (!ConnectCrypto.sha256(pubI).contentEquals(commit)) { handler.pairing(PairingState.Failed("The other device didn't follow the pairing steps")); return }
        val secret = ConnectCrypto.agree(kp.private, pubI)
        handler.pairing(PairingState.ShowCode(ConnectCrypto.code(secret, pubI, pubR), peerName))
        val key = ConnectCrypto.pairKey(secret, pubI, pubR)
        wire.channel = ConnectCrypto.channel(key, nI, nR, initiator = false)
        wire.timeout(PAIRING_TIMEOUT_MS)
        val confirm = try { wire.receive() } catch (e: Exception) { handler.pairing(PairingState.Failed("Pairing timed out")); return }
        if (!confirm.sealed || confirm.json.optString("t") != "paired") { handler.pairing(PairingState.Failed("The code didn't match. Try again.")); return }
        peers.save(PairedPeer(peerId, peerName, key))
        wire.send(JSONObject().put("t", "paired"))
        handler.pairing(PairingState.Paired(peerName))
    }

    private fun respondSession(wire: Wire, hello: JSONObject) {
        val peer = peers.get(hello.getString("id")) ?: run { wire.sendPlain(JSONObject().put("t", "unknown")); return }
        val nI = hello.getString("nonce").unb64()
        val nR = ConnectCrypto.random()
        wire.sendPlain(JSONObject().put("t", "hello").put("id", identity().id).put("nonce", nR.b64()))
        wire.channel = ConnectCrypto.channel(peer.key, nI, nR, initiator = false)
        wire.timeout(SESSION_IDLE_MS)
        while (true) {
            val req = try { wire.receiveSealed() } catch (e: IOException) { return }
            val reply = if (req.optString("t") == "auth") JSONObject().put("t", "ok").put("name", identity().name)
                else runCatching { handler.handle(peer, req) }.getOrElse { JSONObject().put("t", "error").put("msg", it.message ?: "Failed") }
            wire.send(reply)
        }
    }

    companion object {
        const val MAX_CONNECTIONS = 4
        const val HANDSHAKE_TIMEOUT_MS = 10_000
        const val PAIRING_TIMEOUT_MS = 120_000
        const val SESSION_IDLE_MS = 60_000

        /** Loopback, link-local and private (RFC 1918 / unique-local) addresses only. */
        fun isLocal(a: InetAddress?): Boolean {
            a ?: return false
            if (a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress) return true
            val b = a.address
            return b.size == 16 && (b[0].toInt() and 0xfe) == 0xfc // fc00::/7
        }
    }
}

/** The connecting side. */
object ConnectClient {
    private fun connect(host: InetAddress, port: Int): Wire {
        if (!ConnectServer.isLocal(host)) throw IOException("Only devices on this network")
        val s = Socket()
        s.connect(InetSocketAddress(host, port), 5_000)
        return Wire(s).also { it.timeout(15_000) }
    }

    /** First half of pairing: returns once the other screen shows its code. */
    fun beginPairing(me: ConnectIdentity, host: InetAddress, port: Int): PendingPairing {
        val wire = connect(host, port)
        try {
            val kp = ConnectCrypto.keyPair()
            val pubI = ConnectCrypto.publicBytes(kp)
            val nI = ConnectCrypto.random()
            wire.sendPlain(JSONObject().put("t", "pair1").put("id", me.id).put("name", me.name).put("commit", ConnectCrypto.sha256(pubI).b64()).put("nonce", nI.b64()))
            val pair2 = wire.receive().json
            if (pair2.optString("t") == "refused") throw IOException(pair2.optString("why", "The other device isn't ready to pair"))
            if (pair2.optString("t") != "pair2") throw IOException("Unexpected answer")
            val pubR = pair2.getString("pub").unb64()
            val nR = pair2.getString("nonce").unb64()
            wire.sendPlain(JSONObject().put("t", "pair3").put("pub", pubI.b64()))
            val secret = ConnectCrypto.agree(kp.private, pubR)
            val key = ConnectCrypto.pairKey(secret, pubI, pubR)
            wire.channel = ConnectCrypto.channel(key, nI, nR, initiator = true)
            return PendingPairing(wire, pair2.getString("id"), pair2.optString("name", "Device").take(60), ConnectCrypto.code(secret, pubI, pubR), key)
        } catch (e: Exception) { wire.close(); throw e }
    }

    class PendingPairing internal constructor(private val wire: Wire, val peerId: String, val peerName: String, private val code: String, private val key: ByteArray) {
        /** Second half: the code the user typed. True and saved when it matches; a wrong code ends this attempt. */
        fun confirm(typed: String, peers: PeerStore): Boolean = try {
            if (!ConnectCrypto.constantTimeEquals(typed.filter(Char::isDigit), code)) {
                wire.sendPlain(JSONObject().put("t", "abort")); false
            } else {
                wire.send(JSONObject().put("t", "paired"))
                val ok = wire.receiveSealed().optString("t") == "paired"
                if (ok) peers.save(PairedPeer(peerId, peerName, key))
                ok
            }
        } finally { wire.close() }

        fun cancel() = wire.close()
    }

    /** An encrypted connection to a paired device. */
    fun open(me: ConnectIdentity, peer: PairedPeer, host: InetAddress, port: Int): Session {
        val wire = connect(host, port)
        try {
            val nI = ConnectCrypto.random()
            wire.sendPlain(JSONObject().put("t", "hello").put("id", me.id).put("nonce", nI.b64()))
            val hello = wire.receive().json
            if (hello.optString("t") == "unknown") throw IOException("${peer.name} no longer knows this device. Pair again.")
            if (hello.optString("t") != "hello" || hello.optString("id") != peer.id) throw IOException("That isn't ${peer.name}")
            wire.channel = ConnectCrypto.channel(peer.key, nI, hello.getString("nonce").unb64(), initiator = true)
            val s = Session(wire)
            if (s.request(JSONObject().put("t", "auth")).optString("t") != "ok") throw IOException("${peer.name} refused the connection")
            return s
        } catch (e: Exception) { wire.close(); throw e }
    }

    class Session internal constructor(private val wire: Wire) : Closeable {
        @Synchronized fun request(o: JSONObject): JSONObject { wire.send(o); return wire.receiveSealed() }
        override fun close() = wire.close()
    }
}
