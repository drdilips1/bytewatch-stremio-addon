package com.cinemora.app.core.data.sync

import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Continuity sync through one encrypted file in the user's own WebDAV or Nextcloud folder, for devices that aren't on
 * the same Wi-Fi. Holds the library and watch history only (no logins, keys or stream links), encrypted with a
 * passphrase the user picks (PBKDF2-SHA256, 210,000 rounds, AES-256-GCM). The server only ever sees ciphertext.
 * Each sync reads the file, keeps the newest change of every title, and writes it back; if another device wrote in
 * between (ETag changed), it starts over once.
 */
class SyncFile(private val http: OkHttpClient, private val secrets: SecretStore, private val backup: () -> Backup) {
    data class Config(val folder: String, val user: String, val password: String, val passphrase: String)

    private val _note = MutableStateFlow<String?>(null)
    val note: StateFlow<String?> = _note
    private val lock = Mutex()
    @Volatile private var lastSync = 0L

    val config: Config? get() {
        val folder = secrets.get(K_URL) ?: return null
        val phrase = secrets.get(K_PHRASE) ?: return null
        return Config(folder, secrets.get(K_USER).orEmpty(), secrets.get(K_PASS).orEmpty(), phrase)
    }

    /** Saves the folder and passphrase, then syncs once to check them. */
    suspend fun setUp(folder: String, user: String, password: String, passphrase: String): String {
        val url = folder.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }.trimEnd('/') + "/"
        if (passphrase.length < MIN_PASSPHRASE) throw IOException("Use a passphrase of at least $MIN_PASSPHRASE characters")
        val old = config
        secrets.put(K_URL, url); secrets.put(K_USER, user.trim()); secrets.put(K_PASS, password); secrets.put(K_PHRASE, passphrase)
        return try { sync() } catch (e: Exception) {
            // Keep the previous working set-up rather than a broken one.
            if (old != null) { secrets.put(K_URL, old.folder); secrets.put(K_USER, old.user); secrets.put(K_PASS, old.password); secrets.put(K_PHRASE, old.passphrase) } else clear()
            throw e
        }
    }

    fun clear() { listOf(K_URL, K_USER, K_PASS, K_PHRASE).forEach(secrets::remove); _note.value = null }

    /** When the app opens, at most every 15 minutes. */
    suspend fun syncIfDue() {
        if (config == null || System.currentTimeMillis() - lastSync < EVERY_MS) return
        runCatching { sync() }.onFailure { _note.value = "Sync file: ${it.message}" }
    }

    suspend fun sync(): String = lock.withLock {
        val c = config ?: throw IOException("Set up the sync file first")
        withContext(Dispatchers.IO) {
            var result: String? = null
            for (attempt in 0..1) {
                val (remote, etag) = read(c)
                val merged = remote?.let { backup().restore(decrypt(it, c.passphrase)) }
                if (write(c, encrypt(backup().exportSync().toByteArray(), c.passphrase), etag)) {
                    lastSync = System.currentTimeMillis()
                    result = if (merged == null) "Sync file created" else "Synced: ${merged.library} titles, ${merged.history} history entries"
                    break
                }
            }
            (result ?: throw IOException("Another device kept changing the file; try again")).also { _note.value = it }
        }
    }

    private fun request(c: Config) = Request.Builder().url(c.folder + FILE_NAME).apply {
        if (c.user.isNotEmpty()) header("Authorization", Credentials.basic(c.user, c.password))
    }

    private fun read(c: Config): Pair<ByteArray?, String?> = http.newCall(request(c).get().build()).execute().use { r ->
        when {
            r.code == 404 -> null to null
            r.code == 401 || r.code == 403 -> throw IOException("Wrong user name or password for the folder")
            !r.isSuccessful -> throw IOException("The folder answered ${r.code}")
            else -> r.body!!.bytes() to r.header("ETag")
        }
    }

    /** False if the file changed since it was read. */
    private fun write(c: Config, bytes: ByteArray, etag: String?): Boolean {
        val req = request(c).put(bytes.toRequestBody("application/octet-stream".toMediaType())).apply {
            if (etag != null) header("If-Match", etag) else header("If-None-Match", "*")
        }.build()
        return http.newCall(req).execute().use { r ->
            when {
                r.code == 412 -> false
                r.code == 401 || r.code == 403 -> throw IOException("Wrong user name or password for the folder")
                r.code == 404 || r.code == 409 -> throw IOException("That folder doesn't exist")
                !r.isSuccessful -> throw IOException("The folder answered ${r.code}")
                else -> true
            }
        }
    }

    companion object {
        const val FILE_NAME = "cinemora-sync.bin"
        const val MIN_PASSPHRASE = 8
        const val EVERY_MS = 15 * 60_000L
        private const val K_URL = "syncfile_url"
        private const val K_USER = "syncfile_user"
        private const val K_PASS = "syncfile_pass"
        private const val K_PHRASE = "syncfile_phrase"
        private val MAGIC = "CINEMORA-SYNC-1".toByteArray()
        const val ROUNDS = 210_000
        private val rng = SecureRandom()
        private val keyCache = HashMap<String, SecretKeySpec>()

        private fun key(passphrase: String, salt: ByteArray): SecretKeySpec = synchronized(keyCache) {
            val k = passphrase + "\u0000" + salt.joinToString("") { "%02x".format(it) }
            keyCache.getOrPut(k) {
                val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                SecretKeySpec(f.generateSecret(PBEKeySpec(passphrase.toCharArray(), salt, ROUNDS, 256)).encoded, "AES")
            }
        }

        /** MAGIC · salt(16) · iv(12) · AES-GCM(data), the header authenticated too. */
        fun encrypt(data: ByteArray, passphrase: String): ByteArray {
            val salt = ByteArray(16).also(rng::nextBytes)
            val iv = ByteArray(12).also(rng::nextBytes)
            val header = MAGIC + salt + iv
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv)); updateAAD(header) }
            return header + c.doFinal(data)
        }

        fun decrypt(file: ByteArray, passphrase: String): String {
            if (file.size < MAGIC.size + 28 + 16 || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw IOException("That isn't a Cinemora sync file")
            val b = ByteBuffer.wrap(file)
            val salt = file.copyOfRange(MAGIC.size, MAGIC.size + 16)
            val iv = file.copyOfRange(MAGIC.size + 16, MAGIC.size + 28)
            b.position(MAGIC.size + 28)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv)); updateAAD(file.copyOfRange(0, MAGIC.size + 28))
            }
            return try { String(c.doFinal(file, MAGIC.size + 28, file.size - MAGIC.size - 28)) } catch (e: Exception) {
                throw IOException("Wrong passphrase, or the file was changed")
            }
        }
    }
}
