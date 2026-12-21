package com.music.bitchord.data.connect

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * BitChord Connect v1.11 cryptography, byte-for-byte compatible with
 * `ConnectCrypto.kt` (BitChord Android v1.11+), `desktop/src/connect/crypto.ts` (BitChord PC),
 * and `bitchord-rust/src/connect/crypto.rs`.
 *
 * - **Pairing:** ephemeral P-256 ECDH. Both screens display a 6-digit code derived from the
 *   shared secret and the handshake transcript; the 32-byte pairing key is derived from the
 *   same secret via HKDF-SHA256.
 * - **Session:** each connection derives two 32-byte AES-256-GCM keys (`c2s`, `s2c`) from the
 *   pairing key and both hellos' 16-byte nonces. Every binary frame is an 8-byte big-endian
 *   strictly increasing counter followed by ciphertext + 16-byte GCM tag, with 12-byte IV
 *   `[0, 0, 0, 0, counter_be...]`.
 */
object ConnectCrypto {
    private val PAIR_CONTEXT = "bitchord-connect/v1 pair".toByteArray(StandardCharsets.UTF_8)
    private val KEY_INFO = "bitchord-connect/v1 key".toByteArray(StandardCharsets.UTF_8)
    private val SESSION_INFO = "bitchord-connect/v1 session".toByteArray(StandardCharsets.UTF_8)

    const val NONCE_BYTES = 16
    const val KEY_BYTES = 32
    private const val TAG_BYTES = 16
    private const val TAG_BITS = TAG_BYTES * 8

    private val rng = SecureRandom()

    private val p256Spec: ECParameterSpec by lazy {
        val params = AlgorithmParameters.getInstance("EC")
        params.init(ECGenParameterSpec("secp256r1"))
        params.getParameterSpec(ECParameterSpec::class.java)
    }

    /** Cryptographically random bytes of length [size]. */
    fun randomBytes(size: Int): ByteArray = ByteArray(size).also(rng::nextBytes)

    /** Cryptographically random 16-byte handshake nonce. */
    fun nonce(): ByteArray = randomBytes(NONCE_BYTES)

    /** Cryptographically random 24-hex-character device identifier (12 bytes). */
    fun randomId(): String = randomBytes(12).joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }

    /**
     * Ephemeral P-256 key pair with its 65-byte X9.62 uncompressed public key (`0x04 || X(32) || Y(32)`).
     */
    class P256KeyPair private constructor(
        private val privateKey: PrivateKey,
        val pubBytes: ByteArray,
    ) {
        /** Computes the 32-byte shared X coordinate with a peer's 65-byte uncompressed P-256 point. */
        fun agree(peerPub: ByteArray): ByteArray {
            require(peerPub.size == 65 && peerPub[0] == 0x04.toByte()) {
                "not an uncompressed P-256 point"
            }
            val x = BigInteger(1, peerPub.copyOfRange(1, 33))
            val y = BigInteger(1, peerPub.copyOfRange(33, 65))
            val peerKey = KeyFactory.getInstance("EC")
                .generatePublic(ECPublicKeySpec(ECPoint(x, y), p256Spec))
            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(privateKey)
            ka.doPhase(peerKey, true)
            val raw = ka.generateSecret()
            return leftPad32(raw)
        }

        companion object {
            fun generate(): P256KeyPair {
                val gen = KeyPairGenerator.getInstance("EC")
                gen.initialize(ECGenParameterSpec("secp256r1"), rng)
                val kp = gen.generateKeyPair()
                val pub = kp.public as ECPublicKey
                return P256KeyPair(kp.private, encodeUncompressedPoint(pub.w))
            }

            /** Deterministic P-256 key pair from a 32-byte big-endian private scalar (used in tests). */
            internal fun fromRawPrivate(scalarBytes: ByteArray): P256KeyPair {
                require(scalarBytes.size == 32) { "P-256 private scalar must be 32 bytes" }
                val s = BigInteger(1, scalarBytes)
                val kf = KeyFactory.getInstance("EC")
                val priv = kf.generatePrivate(ECPrivateKeySpec(s, p256Spec))
                val pubPoint = scalarMultiplyP256(s, p256Spec.generator)
                return P256KeyPair(priv, encodeUncompressedPoint(pubPoint))
            }

            private fun encodeUncompressedPoint(point: ECPoint): ByteArray {
                val out = ByteArray(65)
                out[0] = 0x04
                val x = toUnsigned32(point.affineX)
                val y = toUnsigned32(point.affineY)
                System.arraycopy(x, 0, out, 1, 32)
                System.arraycopy(y, 0, out, 33, 32)
                return out
            }
        }
    }

    /**
     * SHA-256 transcript binding both identities, nonces, and public keys (dialler first).
     */
    fun transcript(
        clientId: String,
        serverId: String,
        clientNonce: ByteArray,
        serverNonce: ByteArray,
        clientPub: ByteArray,
        serverPub: ByteArray,
    ): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val sep = byteArrayOf(0)
        digest.update(PAIR_CONTEXT)
        digest.update(sep)
        digest.update(clientId.toByteArray(StandardCharsets.UTF_8))
        digest.update(sep)
        digest.update(serverId.toByteArray(StandardCharsets.UTF_8))
        digest.update(sep)
        digest.update(clientNonce)
        digest.update(serverNonce)
        digest.update(clientPub)
        digest.update(serverPub)
        return digest.digest()
    }

    /** Six-digit verification code displayed on both screens during pairing. */
    fun pairingCode(shared: ByteArray, script: ByteArray): String {
        val digest = hmacSha256(shared, script)
        val n = (
            ((digest[0].toInt() and 0xff) shl 24) or
                ((digest[1].toInt() and 0xff) shl 16) or
                ((digest[2].toInt() and 0xff) shl 8) or
                (digest[3].toInt() and 0xff)
            ) and 0x7fff_ffff
        return "%06d".format(Locale.ROOT, n % 1_000_000)
    }

    /** Persistent 32-byte pairing key derived via HKDF-SHA256. */
    fun pairingKey(shared: ByteArray, script: ByteArray): ByteArray =
        hkdfSha256(ikm = shared, salt = script, info = KEY_INFO, length = KEY_BYTES)

    /** Per-connection AES-256-GCM keys: `(clientToServer, serverToClient)`. */
    fun sessionKeys(key: ByteArray, clientNonce: ByteArray, serverNonce: ByteArray): Pair<ByteArray, ByteArray> {
        val salt = ByteArray(clientNonce.size + serverNonce.size)
        System.arraycopy(clientNonce, 0, salt, 0, clientNonce.size)
        System.arraycopy(serverNonce, 0, salt, clientNonce.size, serverNonce.size)
        val okm = hkdfSha256(ikm = key, salt = salt, info = SESSION_INFO, length = KEY_BYTES * 2)
        return okm.copyOfRange(0, KEY_BYTES) to okm.copyOfRange(KEY_BYTES, KEY_BYTES * 2)
    }

    /** Sealed session half-channels (send & receive) with strictly increasing replay counters. */
    class Channel(sendKey: ByteArray, receiveKey: ByteArray) {
        val sender = ChannelSender(sendKey)
        val receiver = ChannelReceiver(receiveKey)

        fun seal(plain: ByteArray): ByteArray = sender.seal(plain)
        fun open(frame: ByteArray): ByteArray? = receiver.open(frame)
    }

    class ChannelSender(key: ByteArray) {
        private val keySpec = SecretKeySpec(key.copyOf(), "AES")
        private var sent: Long = 0L
        private val lock = Any()

        /** Encrypts [plain] under the next counter and returns `[counter_be(8) || ciphertext || tag(16)]`. */
        fun seal(plain: ByteArray): ByteArray = synchronized(lock) {
            check(sent < Long.MAX_VALUE) { "frame counter exhausted" }
            val counter = ++sent
            val iv = counterIv(counter)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, iv))
            val body = cipher.doFinal(plain)
            val out = ByteArray(8 + body.size)
            ByteBuffer.wrap(out, 0, 8).order(ByteOrder.BIG_ENDIAN).putLong(counter)
            System.arraycopy(body, 0, out, 8, body.size)
            out
        }
    }

    class ChannelReceiver(key: ByteArray) {
        private val keySpec = SecretKeySpec(key.copyOf(), "AES")
        private var received: Long = 0L
        private val lock = Any()

        /** Decrypts and authenticates a frame, returning `null` for forged, truncated, or replayed frames. */
        fun open(frame: ByteArray): ByteArray? = synchronized(lock) {
            if (frame.size < 8 + TAG_BYTES) return null
            val counter = ByteBuffer.wrap(frame, 0, 8).order(ByteOrder.BIG_ENDIAN).long
            if (counter <= 0L || counter <= received) return null
            val iv = counterIv(counter)
            val plain = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, iv))
                cipher.doFinal(frame, 8, frame.size - 8)
            }.getOrNull() ?: return null
            received = counter
            plain
        }
    }

    private fun counterIv(counter: Long): ByteArray {
        val iv = ByteArray(12)
        ByteBuffer.wrap(iv, 4, 8).order(ByteOrder.BIG_ENDIAN).putLong(counter)
        return iv
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /** RFC 5869 HKDF-SHA256 extract + expand. */
    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(actualSalt, ikm)
        val out = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var block = 1
        while (offset < length) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(block.toByte())
            t = mac.doFinal()
            val copy = minOf(t.size, length - offset)
            System.arraycopy(t, 0, out, offset, copy)
            offset += copy
            block++
        }
        return out
    }

    private fun toUnsigned32(v: BigInteger): ByteArray = leftPad32(v.toByteArray())

    private fun leftPad32(raw: ByteArray): ByteArray {
        if (raw.size == 32) return raw
        if (raw.size > 32) return raw.copyOfRange(raw.size - 32, raw.size)
        val out = ByteArray(32)
        System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
        return out
    }

    // Minimal P-256 affine point multiplication for deterministic test-vector key derivation.
    private val P256_P = BigInteger("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFF", 16)
    private val P256_A = P256_P.subtract(BigInteger.valueOf(3))

    private fun scalarMultiplyP256(k: BigInteger, base: ECPoint): ECPoint {
        var result: ECPoint = ECPoint.POINT_INFINITY
        var addend: ECPoint = base
        var n = k
        while (n.signum() > 0) {
            if (n.testBit(0)) result = ecAdd(result, addend)
            addend = ecDouble(addend)
            n = n.shiftRight(1)
        }
        return result
    }

    private fun ecAdd(p: ECPoint, q: ECPoint): ECPoint {
        if (p == ECPoint.POINT_INFINITY) return q
        if (q == ECPoint.POINT_INFINITY) return p
        if (p.affineX == q.affineX) {
            return if (p.affineY == q.affineY) ecDouble(p) else ECPoint.POINT_INFINITY
        }
        val num = q.affineY.subtract(p.affineY).mod(P256_P)
        val den = q.affineX.subtract(p.affineX).mod(P256_P).modInverse(P256_P)
        val lambda = num.multiply(den).mod(P256_P)
        val xr = lambda.multiply(lambda).subtract(p.affineX).subtract(q.affineX).mod(P256_P)
        val yr = lambda.multiply(p.affineX.subtract(xr)).subtract(p.affineY).mod(P256_P)
        return ECPoint(xr, yr)
    }

    private fun ecDouble(p: ECPoint): ECPoint {
        if (p == ECPoint.POINT_INFINITY || p.affineY.signum() == 0) return ECPoint.POINT_INFINITY
        val num = p.affineX.multiply(p.affineX).multiply(BigInteger.valueOf(3)).add(P256_A).mod(P256_P)
        val den = p.affineY.shiftLeft(1).mod(P256_P).modInverse(P256_P)
        val lambda = num.multiply(den).mod(P256_P)
        val xr = lambda.multiply(lambda).subtract(p.affineX.shiftLeft(1)).mod(P256_P)
        val yr = lambda.multiply(p.affineX.subtract(xr)).subtract(p.affineY).mod(P256_P)
        return ECPoint(xr, yr)
    }
}
