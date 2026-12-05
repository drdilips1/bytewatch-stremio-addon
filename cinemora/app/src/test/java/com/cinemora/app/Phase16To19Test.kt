package com.cinemora.app

import android.view.KeyEvent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.cast.CastRules
import com.cinemora.app.core.connect.ConnectClient
import com.cinemora.app.core.connect.ConnectCrypto
import com.cinemora.app.core.connect.ConnectHandler
import com.cinemora.app.core.connect.ConnectIdentity
import com.cinemora.app.core.connect.ConnectServer
import com.cinemora.app.core.connect.PairedPeer
import com.cinemora.app.core.connect.PairingState
import com.cinemora.app.core.connect.PeerStore
import com.cinemora.app.core.connect.Wire
import com.cinemora.app.core.data.library.CinemoraDatabase
import com.cinemora.app.core.data.library.LibraryRepository
import com.cinemora.app.core.data.playback.PlaybackRepository
import com.cinemora.app.core.data.sync.Backup
import com.cinemora.app.core.data.sync.SyncFile
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.player.TvKey
import com.cinemora.app.core.player.TvKeys
import com.cinemora.app.core.security.MemorySecretStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class Phase16To19Test {

    // ---------- Phase 16: TV remote keys ----------

    @Test fun tvRemoteKeysInThePlayer() {
        assertEquals(TvKey.TogglePlay, TvKeys.action(KeyEvent.KEYCODE_DPAD_CENTER, controlsShowing = false, locked = false, panelOpen = false))
        assertEquals(TvKey.TogglePlay, TvKeys.action(KeyEvent.KEYCODE_ENTER, false, false, false))
        assertEquals(TvKey.SeekBack, TvKeys.action(KeyEvent.KEYCODE_DPAD_LEFT, false, false, false))
        assertEquals(TvKey.SeekForward, TvKeys.action(KeyEvent.KEYCODE_DPAD_RIGHT, false, false, false))
        assertEquals(TvKey.ShowControls, TvKeys.action(KeyEvent.KEYCODE_DPAD_DOWN, false, false, false))
        assertEquals("with the controls up, keys move focus", TvKey.PassThrough, TvKeys.action(KeyEvent.KEYCODE_DPAD_LEFT, true, false, false))
        assertEquals(TvKey.PassThrough, TvKeys.action(KeyEvent.KEYCODE_DPAD_CENTER, false, false, panelOpen = true))
        assertEquals(TvKey.PassThrough, TvKeys.action(KeyEvent.KEYCODE_DPAD_CENTER, false, locked = true, panelOpen = false))
        assertEquals("media keys go to the media session", TvKey.PassThrough, TvKeys.action(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, false, false, false))
        assertEquals("back still leaves", TvKey.PassThrough, TvKeys.action(KeyEvent.KEYCODE_BACK, false, false, false))
    }

    // ---------- Phase 17: Cast ----------

    @Test fun whatCanBeCast() {
        assertEquals(CastRules.Verdict.Yes, CastRules.check("https://cdn.torbox.app/x/Film.mkv", emptyMap(), "TorBox"))
        assertTrue(CastRules.check("https://x/y.mp4", mapOf("Authorization" to "x"), "Jellyfin") is CastRules.Verdict.No)
        assertTrue(CastRules.check("content://media/1", emptyMap(), "Local file") is CastRules.Verdict.No)
        assertTrue(CastRules.check("smb://nas/films/a.mkv", emptyMap(), "Network folder") is CastRules.Verdict.No)
        assertTrue(CastRules.check("rtsp://cam", emptyMap(), "Link") is CastRules.Verdict.No)
        assertEquals("application/x-mpegURL", CastRules.mimeType("https://x/live/index.m3u8?token=1"))
        assertEquals("video/x-matroska", CastRules.mimeType("https://x/Film.MKV"))
        assertEquals("debrid links without a name", "video/mp4", CastRules.mimeType("https://x/dl/123456"))
    }

    // ---------- Phase 18: crypto ----------

    @Test fun bothSidesWorkOutTheSameCodeAndKeys() {
        val a = ConnectCrypto.keyPair(); val b = ConnectCrypto.keyPair()
        val pa = ConnectCrypto.publicBytes(a); val pb = ConnectCrypto.publicBytes(b)
        val s1 = ConnectCrypto.agree(a.private, pb); val s2 = ConnectCrypto.agree(b.private, pa)
        assertArrayEquals(s1, s2)
        val code = ConnectCrypto.code(s1, pa, pb)
        assertEquals(code, ConnectCrypto.code(s2, pa, pb))
        assertTrue(code.matches(Regex("\\d{6}")))
        assertFalse("a stranger's key gives another code", code == ConnectCrypto.code(ConnectCrypto.agree(ConnectCrypto.keyPair().private, pb), pa, pb))
        assertArrayEquals(ConnectCrypto.pairKey(s1, pa, pb), ConnectCrypto.pairKey(s2, pa, pb))
    }

    @Test fun messagesCantBeReadChangedOrReplayed() {
        val key = ConnectCrypto.random(32); val n1 = ConnectCrypto.random(); val n2 = ConnectCrypto.random()
        val phone = ConnectCrypto.channel(key, n1, n2, initiator = true)
        val tv = ConnectCrypto.channel(key, n1, n2, initiator = false)
        val m1 = phone.seal("pause".toByteArray())
        assertFalse(String(m1).contains("pause"))
        assertEquals("pause", String(tv.open(m1)))
        assertEquals("ok", String(phone.open(tv.seal("ok".toByteArray()))))
        try { tv.open(m1); fail("replay") } catch (e: SecurityException) { }
        val m2 = phone.seal("seek".toByteArray()).also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        try { tv.open(m2); fail("tampered") } catch (e: SecurityException) { }
        val other = ConnectCrypto.channel(key, n1, ConnectCrypto.random(), initiator = false)
        try { other.open(phone.seal("x".toByteArray())); fail("other session") } catch (e: SecurityException) { }
    }

    @Test fun onlyLocalAddresses() {
        assertTrue(ConnectServer.isLocal(InetAddress.getByName("192.168.1.20")))
        assertTrue(ConnectServer.isLocal(InetAddress.getByName("10.0.0.5")))
        assertTrue(ConnectServer.isLocal(InetAddress.getByName("127.0.0.1")))
        assertTrue(ConnectServer.isLocal(InetAddress.getByName("fe80::1")))
        assertTrue(ConnectServer.isLocal(InetAddress.getByName("fd12::1")))
        assertFalse(ConnectServer.isLocal(InetAddress.getByName("8.8.8.8")))
        assertFalse(ConnectServer.isLocal(InetAddress.getByName("2001:4860::8888")))
    }

    // ---------- Phase 18: pairing and sessions over a real socket ----------

    private class Tv {
        val states = LinkedBlockingQueue<PairingState>()
        val peers = PeerStore(MemorySecretStore())
        val handler = object : ConnectHandler {
            override fun handle(from: PairedPeer, request: JSONObject) = JSONObject().put("t", "status").put("echo", request.optString("t")).put("from", from.name)
            override fun pairing(state: PairingState) { states.add(state) }
        }
        val server = ConnectServer({ ConnectIdentity("tv-id", "Living Room TV") }, peers, handler, InetAddress.getLoopbackAddress())
        fun next(): PairingState = states.poll(10, TimeUnit.SECONDS) ?: error("no pairing state")
    }

    private val phone = ConnectIdentity("phone-id", "Galaxy S24")
    private val loop = InetAddress.getLoopbackAddress()

    @Test fun pairThenTalk() {
        val tv = Tv(); val port = tv.server.start()
        val phonePeers = PeerStore(MemorySecretStore())
        try {
            ConnectClient.beginPairing(phone, loop, port); fail("pairing must be opened on the TV first")
        } catch (e: IOException) { assertTrue(e.message!!.contains("Pair a device")) }

        tv.server.openPairing()
        assertEquals(PairingState.Waiting, tv.next())
        val pending = ConnectClient.beginPairing(phone, loop, port)
        assertEquals("Living Room TV", pending.peerName)
        val shown = tv.next() as PairingState.ShowCode
        assertEquals("Galaxy S24", shown.peerName)
        assertTrue(pending.confirm(shown.code, phonePeers))
        assertEquals(PairingState.Paired("Galaxy S24"), tv.next())
        val onPhone = phonePeers.get("tv-id")!!; val onTv = tv.peers.get("phone-id")!!
        assertArrayEquals("both keep the same pairing key", onPhone.key, onTv.key)

        ConnectClient.open(phone, onPhone, loop, port).use { s ->
            val r = s.request(JSONObject().put("t", "status"))
            assertEquals("status", r.getString("echo")); assertEquals("Galaxy S24", r.getString("from"))
            assertEquals("several requests on one connection", "cmd", s.request(JSONObject().put("t", "cmd")).getString("echo"))
        }
        // A device the TV doesn't know, or one with the wrong key, gets nowhere.
        try { ConnectClient.open(ConnectIdentity("stranger", "X"), onPhone, loop, port); fail() } catch (e: IOException) { assertTrue(e.message!!.contains("Pair again")) }
        try { ConnectClient.open(phone, onPhone.copy(key = ConnectCrypto.random(32)), loop, port); fail() } catch (e: Exception) { }
        tv.server.stop()
    }

    @Test fun aWrongCodeEndsTheAttempt() {
        val tv = Tv(); val port = tv.server.start()
        tv.server.openPairing(); tv.next()
        val pending = ConnectClient.beginPairing(phone, loop, port)
        val shown = tv.next() as PairingState.ShowCode
        val wrong = ((shown.code.toInt() + 1) % 1_000_000).toString().padStart(6, '0')
        val phonePeers = PeerStore(MemorySecretStore())
        assertFalse(pending.confirm(wrong, phonePeers))
        assertTrue(tv.next() is PairingState.Failed)
        assertNull(tv.peers.get("phone-id")); assertNull(phonePeers.get("tv-id"))
        assertFalse("one try per Pair a device", tv.server.pairingOpen)
        try { ConnectClient.beginPairing(phone, loop, port); fail() } catch (e: IOException) { }
        tv.server.stop()
    }

    @Test fun aKeyThatDoesntMatchItsCommitmentIsRefused() {
        val tv = Tv(); val port = tv.server.start()
        tv.server.openPairing(); tv.next()
        Wire(Socket(loop, port)).use { w ->
            val b64 = { b: ByteArray -> android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP) }
            w.sendPlain(JSONObject().put("t", "pair1").put("id", "mitm").put("name", "M").put("commit", b64(ConnectCrypto.sha256(ConnectCrypto.publicBytes(ConnectCrypto.keyPair())))).put("nonce", b64(ConnectCrypto.random())))
            assertEquals("pair2", w.receive().json.getString("t"))
            // Reveals a different key than the one it committed to (what a key-grinding attacker would need).
            w.sendPlain(JSONObject().put("t", "pair3").put("pub", b64(ConnectCrypto.publicBytes(ConnectCrypto.keyPair()))))
        }
        val s = tv.next()
        assertTrue("$s", s is PairingState.Failed)
        assertNull(tv.peers.get("mitm"))
        tv.server.stop()
    }

    // ---------- Phase 19: sync ----------

    private fun repos(): Pair<LibraryRepository, PlaybackRepository> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CinemoraDatabase::class.java).allowMainThreadQueries().build()
        return LibraryRepository(db.library()) to PlaybackRepository(db.playback())
    }

    @Test fun libraryRemovalsTravelAndNewestWins() = runBlocking {
        val (libA, pbA) = repos(); val (libB, pbB) = repos()
        val a = Backup(libA, pbA, null, null, null); val b = Backup(libB, pbB, null, null, null)
        val film = Title("tt0133093", TitleType.Movie, "The Matrix")
        libA.toggleWatchlist(film)
        pbA.save("tt0133093", "https://debrid/link.mkv", "The Matrix", "TorBox", 3_000_000, 8_000_000, false)
        b.restore(a.exportSync())
        assertEquals(listOf("tt0133093"), libB.watchlist.first().map { it.id })
        assertEquals(3_000_000, pbB.get("tt0133093")!!.positionMs)
        assertEquals("stream links never travel", "", pbB.get("tt0133093")!!.uri)
        assertFalse(a.exportSync().contains("debrid/link"))

        Thread.sleep(5)
        libB.toggleWatchlist(film) // removed on B
        a.restore(b.exportSync())
        assertTrue("the removal reaches A", libA.watchlist.first().isEmpty())
        assertNotNull("kept hidden so the removal can travel", libA.state("tt0133093").first())
    }

    @Test fun syncFileIsEncryptedAndPassphraseBound() {
        val data = """{"app":"Cinemora","library":[{"id":"tt1"}]}""".toByteArray()
        val file = SyncFile.encrypt(data, "correct horse")
        assertFalse(String(file).contains("tt1"))
        assertEquals(String(data), SyncFile.decrypt(file, "correct horse"))
        try { SyncFile.decrypt(file, "wrong horse"); fail() } catch (e: IOException) { assertTrue(e.message!!.contains("passphrase")) }
        file[file.size - 3] = (file[file.size - 3].toInt() xor 1).toByte()
        try { SyncFile.decrypt(file, "correct horse"); fail() } catch (e: IOException) { }
        try { SyncFile.decrypt("hello".toByteArray(), "correct horse"); fail() } catch (e: IOException) { }
    }

    @Test fun syncFileReadsMergesAndWritesBack() = runBlocking {
        val server = MockWebServer()
        var stored: ByteArray? = null
        var etag = 0
        val requests = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                requests += "${r.method} ${r.getHeader("If-Match") ?: r.getHeader("If-None-Match") ?: ""}"
                if (r.getHeader("Authorization") != okhttp3.Credentials.basic("me", "pw")) return MockResponse().setResponseCode(401)
                return when (r.method) {
                    "GET" -> stored?.let { MockResponse().setBody(Buffer().write(it)).setHeader("ETag", "\"$etag\"") } ?: MockResponse().setResponseCode(404)
                    "PUT" -> {
                        val cond = r.getHeader("If-Match")
                        if (cond != null && cond != "\"$etag\"") MockResponse().setResponseCode(412)
                        else { stored = r.body.readByteArray(); etag++; MockResponse().setResponseCode(201) }
                    }
                    else -> MockResponse().setResponseCode(405)
                }
            }
        }
        server.start()
        val folder = server.url("/dav/Cinemora").toString()
        val (libA, pbA) = repos(); val (libB, pbB) = repos()
        libA.toggleWatchlist(Title("tt1", TitleType.Movie, "One"))
        val fileA = SyncFile(OkHttpClient(), MemorySecretStore()) { Backup(libA, pbA, null, null, null) }
        assertEquals("Sync file created", fileA.setUp(folder, "me", "pw", "long passphrase"))
        assertTrue(requests.last().startsWith("PUT *"))
        assertFalse(String(stored!!).contains("tt1"))

        libB.toggleWatchlist(Title("tt2", TitleType.Movie, "Two"))
        val fileB = SyncFile(OkHttpClient(), MemorySecretStore()) { Backup(libB, pbB, null, null, null) }
        fileB.setUp(folder, "me", "pw", "long passphrase")
        assertEquals(setOf("tt1", "tt2"), libB.watchlist.first().map { it.id }.toSet())
        assertTrue(requests.last().startsWith("PUT \"1\""))
        fileA.sync()
        assertEquals(setOf("tt1", "tt2"), libA.watchlist.first().map { it.id }.toSet())

        try { SyncFile(OkHttpClient(), MemorySecretStore()) { Backup(libB, pbB, null, null, null) }.setUp(folder, "me", "pw", "other passphrase"); fail() }
        catch (e: IOException) { assertTrue(e.message!!.contains("passphrase")) }
        try { SyncFile(OkHttpClient(), MemorySecretStore()) { Backup(libB, pbB, null, null, null) }.setUp(folder, "me", "nope", "long passphrase"); fail() }
        catch (e: IOException) { assertTrue(e.message!!.contains("password")) }
        try { SyncFile(OkHttpClient(), MemorySecretStore()) { Backup(libB, pbB, null, null, null) }.setUp(folder, "me", "pw", "short"); fail() }
        catch (e: IOException) { }
        server.shutdown()
    }
}
