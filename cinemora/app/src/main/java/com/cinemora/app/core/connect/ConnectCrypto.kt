package com.cinemora.app.core.connect

import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The cryptography behind Cinemora Connect, using only what Android and Java ship (no extra library).
 *
 * Pairing: both devices make a fresh P-256 key and agree a secret (ECDH). The device that starts first sends only a
 * hash of its key (a commitment) and reveals the key after seeing the other's, so nobody in the middle can try keys
 * until the 6-digit codes match. The code is derived from both keys and the secret; the user reads it on one screen
 * and types it on the other. A mismatch ends the attempt, so an attacker gets one guess in a million per attempt.
 * The agreed secret becomes a 256-bit pairing key, kept Keystore-encrypted on both devices.
 *
 * Every later connection derives fresh session keys from the pairing key and two random nonces, and every message is
 * AES-256-GCM with a counter, so messages can't be read, changed, replayed or reordered.
 */
object ConnectCrypto {
    private val rng = SecureRandom()

    fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), rng) }.generateKeyPair()

    fun publicBytes(kp: KeyPair): ByteArray = kp.public.encoded

    fun random(n: Int = 16): ByteArray = ByteArray(n).also(rng::nextBytes)

    fun sha256(vararg parts: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run { parts.forEach(::update); digest() }

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256")); parts.forEach(::update); doFinal()
    }

    /** HKDF-SHA256 (RFC 5869), one 32-byte block. */
    fun hkdf(secret: ByteArray, info: String, salt: ByteArray = ByteArray(32)): ByteArray {
        val prk = hmac(salt, secret)
        return hmac(prk, info.toByteArray(), byteArrayOf(1))
    }

    fun agree(own: PrivateKey, peerPublic: ByteArray): ByteArray {
        val peer = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerPublic))
        return KeyAgreement.getInstance("ECDH").run { init(own); doPhase(peer, true); generateSecret() }
    }

    /** The 6-digit pairing code both screens work out. */
    fun code(secret: ByteArray, initiatorPublic: ByteArray, responderPublic: ByteArray): String {
        val h = hmac(secret, "cinemora-code".toByteArray(), initiatorPublic, responderPublic)
        val n = (ByteBuffer.wrap(h, 0, 4).int and 0x7fffffff) % 1_000_000
        return n.toString().padStart(6, '0')
    }

    fun pairKey(secret: ByteArray, initiatorPublic: ByteArray, responderPublic: ByteArray): ByteArray =
        hkdf(secret, "cinemora-pair", salt = sha256(initiatorPublic, responderPublic))

    /** Session keys for one connection; [initiator] is the device that connected. */
    fun channel(pairKey: ByteArray, initiatorNonce: ByteArray, responderNonce: ByteArray, initiator: Boolean): SecureChannel {
        val salt = sha256(initiatorNonce, responderNonce)
        val toResponder = hkdf(pairKey, "cinemora-i2r", salt)
        val toInitiator = hkdf(pairKey, "cinemora-r2i", salt)
        return if (initiator) SecureChannel(toResponder, toInitiator) else SecureChannel(toInitiator, toResponder)
    }

    fun constantTimeEquals(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}

/** AES-256-GCM in both directions with message counters: a replayed, dropped or reordered message fails to open. */
class SecureChannel(private val sendKey: ByteArray, private val receiveKey: ByteArray) {
    private var sent = 0L
    private var received = 0L

    @Synchronized fun seal(plain: ByteArray): ByteArray {
        val n = sent++
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(sendKey, "AES"), GCMParameterSpec(128, iv(n))) }
        return ByteBuffer.allocate(8).putLong(n).array() + c.doFinal(plain)
    }

    @Synchronized fun open(data: ByteArray): ByteArray {
        if (data.size < 8 + 16) throw SecurityException("Message too short")
        val n = ByteBuffer.wrap(data, 0, 8).long
        if (n != received) throw SecurityException("Message out of order")
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(receiveKey, "AES"), GCMParameterSpec(128, iv(n))) }
        val plain = try { c.doFinal(data, 8, data.size - 8) } catch (e: Exception) { throw SecurityException("Message could not be verified") }
        received++
        return plain
    }

    private fun iv(n: Long) = ByteBuffer.allocate(12).putInt(0).putLong(n).array()
}
