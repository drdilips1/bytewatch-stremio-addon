package com.cinemora.app.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small key/value store for tokens. Never log what goes in here. */
interface SecretStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

/**
 * Values are encrypted with AES-256-GCM under a key that lives in the Android Keystore and never leaves it.
 * Only the ciphertext (IV + data) is written to app-private SharedPreferences.
 *
 * Speed: the Keystore key handle (not the key itself, which never leaves the Keystore) is looked up once, and
 * decrypted values are kept in this process's memory. Before, every read cost a Keystore round trip and a
 * decryption, and artwork requests read secrets for every image.
 */
class KeystoreSecretStore(context: Context) : SecretStore {
    private val prefs = context.getSharedPreferences("cinemora_secrets", Context.MODE_PRIVATE)

    @Volatile private var cachedKey: SecretKey? = null
    /** Decrypted values; a missing entry means "not read yet". Cleared per key on put and remove. */
    private val plain = HashMap<String, String?>()

    private fun key(): SecretKey = cachedKey ?: loadKey().also { cachedKey = it }

    private fun loadKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    @Synchronized
    override fun get(key: String): String? {
        if (plain.containsKey(key)) return plain[key]
        return read(key).also { plain[key] = it }
    }

    private fun read(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV))
            String(cipher.doFinal(bytes, IV, bytes.size - IV), Charsets.UTF_8)
        } catch (e: Exception) {
            // Key lost (e.g. restored backup on a new device): the secret is unrecoverable, so forget it.
            prefs.edit().remove(key).apply()
            cachedKey = null
            null
        }
    }

    @Synchronized
    override fun put(key: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(key, Base64.encodeToString(out, Base64.NO_WRAP)).apply()
        plain[key] = value
    }

    @Synchronized
    override fun remove(key: String) { prefs.edit().remove(key).apply(); plain[key] = null }

    private companion object {
        const val ALIAS = "cinemora_secrets"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

/** For tests and previews. */
class MemorySecretStore : SecretStore {
    private val map = HashMap<String, String>()
    override fun get(key: String) = map[key]
    override fun put(key: String, value: String) { map[key] = value }
    override fun remove(key: String) { map.remove(key) }
}
