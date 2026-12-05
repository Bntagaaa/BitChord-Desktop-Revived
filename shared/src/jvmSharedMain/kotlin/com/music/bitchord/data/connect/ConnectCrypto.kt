package com.music.bitchord.data.connect

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic primitives for BitChord Cross Control Protocol v2.
 *
 * Uses standard JCA primitives available on both desktop JVM and Android (API 26+):
 * - Long-term device identity: EC P-256 (`secp256r1`) keypair, SHA256withECDSA
 * - Ephemeral key exchange: ECDH on P-256 (forward secrecy per WebSocket session)
 * - Key derivation: HKDF-SHA256 (RFC 5869)
 * - Authenticated frame encryption: AES-256-GCM with strictly monotonic 64-bit sequence nonces
 */
object ConnectCrypto {
    private const val EC_CURVE = "secp256r1"
    private const val SIGNATURE_ALG = "SHA256withECDSA"
    private const val HMAC_ALG = "HmacSHA256"
    private const val AES_GCM_ALG = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val NONCE_BYTES = 12
    private const val AES_KEY_BYTES = 32
    private const val SEQ_HEADER_BYTES = 8
    private val TRANSCRIPT_PREFIX = "BitChord-Connect-v2-Transcript".toByteArray(StandardCharsets.UTF_8)
    private val REVERSE_INFO_PREFIX = "BitChord-Connect-v2-Reverse".toByteArray(StandardCharsets.UTF_8)

    private val secureRandom = SecureRandom()

    data class IdentityKeyPair(
        val privateKey: PrivateKey,
        val publicKey: PublicKey,
        val publicKeySpki: ByteArray,
        val privateKeyPkcs8: ByteArray,
    ) {
        val publicKeyBase64: String = encodeBase64Url(publicKeySpki)
        val privateKeyBase64: String = encodeBase64Url(privateKeyPkcs8)
        val fingerprint: String = fingerprintOf(publicKeySpki)

        fun shortFingerprint(): String = formatShortFingerprint(fingerprint)

        fun serialize(): String = "$publicKeyBase64.$privateKeyBase64"

        companion object {
            fun generate(): IdentityKeyPair {
                val kp = generateEcKeyPair()
                return IdentityKeyPair(
                    privateKey = kp.private,
                    publicKey = kp.public,
                    publicKeySpki = kp.public.encoded,
                    privateKeyPkcs8 = kp.private.encoded,
                )
            }

            fun deserialize(encoded: String?): IdentityKeyPair? {
                if (encoded.isNullOrBlank()) return null
                val parts = encoded.split('.')
                if (parts.size != 2) return null
                return runCatching {
                    val pubBytes = decodeBase64Url(parts[0])
                    val privBytes = decodeBase64Url(parts[1])
                    val kf = KeyFactory.getInstance("EC")
                    val pub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
                    val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
                    IdentityKeyPair(
                        privateKey = priv,
                        publicKey = pub,
                        publicKeySpki = pub.encoded,
                        privateKeyPkcs8 = priv.encoded,
                    )
                }.getOrNull()
            }
        }
    }

    data class SessionKeys(
        val clientToServerKey: ByteArray,
        val serverToClientKey: ByteArray,
        val clientToServerIv: ByteArray,
        val serverToClientIv: ByteArray,
    )

    fun generateEcKeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec(EC_CURVE), secureRandom)
        return kpg.generateKeyPair()
    }

    fun decodeEcPublicKey(spkiBytes: ByteArray): PublicKey {
        val kf = KeyFactory.getInstance("EC")
        return kf.generatePublic(X509EncodedKeySpec(spkiBytes))
    }

    fun randomBytes(length: Int): ByteArray = ByteArray(length).also(secureRandom::nextBytes)

    fun generateToken(): String = encodeBase64Url(randomBytes(32))

    fun generatePin(length: Int = ConnectProtocol.MIN_PIN_LENGTH): String {
        val safeLen = length.coerceIn(ConnectProtocol.MIN_PIN_LENGTH, ConnectProtocol.MAX_PIN_LENGTH)
        return buildString(safeLen) {
            repeat(safeLen) { append(secureRandom.nextInt(10)) }
        }
    }

    fun isValidPin(pin: String): Boolean {
        val digits = pin.filter(Char::isDigit)
        return digits.length == pin.length &&
            digits.length in ConnectProtocol.MIN_PIN_LENGTH..ConnectProtocol.MAX_PIN_LENGTH
    }

    fun fingerprintOf(spkiBytes: ByteArray): String =
        sha256(spkiBytes).joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    fun fingerprintOfBase64(spkiBase64: String): String? =
        runCatching { fingerprintOf(decodeBase64Url(spkiBase64)) }.getOrNull()

    fun formatShortFingerprint(fingerprint: String): String {
        val clean = fingerprint.lowercase().filter { it in '0'..'9' || it in 'a'..'f' }
        if (clean.length < 16) return clean.uppercase()
        return clean.substring(0, 16).uppercase().chunked(4).joinToString("-")
    }

    fun ecdhSharedSecret(localPrivate: PrivateKey, remotePublicSpki: ByteArray): ByteArray {
        val remotePub = decodeEcPublicKey(remotePublicSpki)
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(localPrivate)
        ka.doPhase(remotePub, true)
        return ka.generateSecret()
    }

    fun computeTranscriptHash(
        clientHello: ConnectV2ClientHello,
        hostHello: ConnectV2HostHello,
    ): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(TRANSCRIPT_PREFIX)
        fun feed(s: String) {
            val bytes = s.toByteArray(StandardCharsets.UTF_8)
            md.update(ByteBuffer.allocate(4).putInt(bytes.size).array())
            md.update(bytes)
        }
        feed(clientHello.protocolVersion.toString())
        feed(clientHello.clientId)
        feed(clientHello.clientIdPub)
        feed(clientHello.clientEphPub)
        feed(clientHello.clientNonce)
        feed(hostHello.protocolVersion.toString())
        feed(hostHello.deviceId)
        feed(hostHello.deviceName)
        feed(hostHello.platform)
        feed(hostHello.hostIdPub)
        feed(hostHello.hostEphPub)
        feed(hostHello.hostNonce)
        return md.digest()
    }

    fun signTranscript(privateKey: PrivateKey, transcriptHash: ByteArray, label: String): String {
        val sig = Signature.getInstance(SIGNATURE_ALG)
        sig.initSign(privateKey, secureRandom)
        sig.update(label.toByteArray(StandardCharsets.UTF_8))
        sig.update(transcriptHash)
        return encodeBase64Url(sig.sign())
    }

    fun verifyTranscript(
        publicKeySpkiBase64: String,
        transcriptHash: ByteArray,
        label: String,
        signatureBase64: String,
    ): Boolean = runCatching {
        val pub = decodeEcPublicKey(decodeBase64Url(publicKeySpkiBase64))
        val sig = Signature.getInstance(SIGNATURE_ALG)
        sig.initVerify(pub)
        sig.update(label.toByteArray(StandardCharsets.UTF_8))
        sig.update(transcriptHash)
        sig.verify(decodeBase64Url(signatureBase64))
    }.getOrDefault(false)

    fun deriveSessionKeys(sharedSecret: ByteArray, transcriptHash: ByteArray): SessionKeys {
        val prk = hkdfExtract(salt = transcriptHash, ikm = sharedSecret)
        val c2sKey = hkdfExpand(prk, "c2s-key".toByteArray(StandardCharsets.UTF_8), AES_KEY_BYTES)
        val s2cKey = hkdfExpand(prk, "s2c-key".toByteArray(StandardCharsets.UTF_8), AES_KEY_BYTES)
        val c2sIv = hkdfExpand(prk, "c2s-iv".toByteArray(StandardCharsets.UTF_8), NONCE_BYTES)
        val s2cIv = hkdfExpand(prk, "s2c-iv".toByteArray(StandardCharsets.UTF_8), NONCE_BYTES)
        return SessionKeys(c2sKey, s2cKey, c2sIv, s2cIv)
    }

    /**
     * Derives a domain-separated reverse-route key from a paired bearer token and both device IDs.
     * Because the v2 token is never transmitted in plaintext over the wire, reverse routes remain
     * bound to the mutually authenticated pairing secret.
     */
    fun deriveReverseToken(token: String, hostDeviceId: String, clientId: String): String {
        val salt = "$hostDeviceId|$clientId".toByteArray(StandardCharsets.UTF_8)
        val prk = hkdfExtract(salt = salt, ikm = token.toByteArray(StandardCharsets.UTF_8))
        val derived = hkdfExpand(prk, REVERSE_INFO_PREFIX, 32)
        return encodeBase64Url(derived)
    }

    fun computeTokenProof(token: String, transcriptHash: ByteArray, label: String): String {
        val mac = Mac.getInstance(HMAC_ALG)
        mac.init(SecretKeySpec(token.toByteArray(StandardCharsets.UTF_8), HMAC_ALG))
        mac.update(label.toByteArray(StandardCharsets.UTF_8))
        mac.update(transcriptHash)
        return encodeBase64Url(mac.doFinal())
    }

    fun verifyTokenProof(
        token: String,
        transcriptHash: ByteArray,
        label: String,
        presentedProof: String,
    ): Boolean {
        if (token.isBlank() || presentedProof.isBlank()) return false
        val expected = computeTokenProof(token, transcriptHash, label)
        return constantTimeEquals(expected, presentedProof)
    }

    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(
            a.toByteArray(StandardCharsets.UTF_8),
            b.toByteArray(StandardCharsets.UTF_8),
        )

    fun hkdfExtract(salt: ByteArray, ikm: ByteArray): ByteArray {
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val mac = Mac.getInstance(HMAC_ALG)
        mac.init(SecretKeySpec(actualSalt, HMAC_ALG))
        return mac.doFinal(ikm)
    }

    fun hkdfExpand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..(255 * 32)) { "Invalid HKDF length: $length" }
        val mac = Mac.getInstance(HMAC_ALG)
        val keySpec = SecretKeySpec(prk, HMAC_ALG)
        val out = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.init(keySpec)
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val take = minOf(t.size, length - offset)
            System.arraycopy(t, 0, out, offset, take)
            offset += take
            counter++
        }
        return out
    }

    fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    fun encodeBase64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun decodeBase64Url(encoded: String): ByteArray =
        Base64.getUrlDecoder().decode(encoded)

    /**
     * Rejects browser-initiated cross-origin requests (CSWSH / cross-origin POST).
     * Native BitChord desktop and Android clients do not send an `Origin` header.
     */
    fun isOriginRejected(originHeader: String?): Boolean = !originHeader.isNullOrBlank()

    /**
     * Guards against DNS rebinding attacks by allowing only IP literals, `localhost`, `.local`,
     * `.lan`, `.home`, `.internal`, Tailscale `.ts.net`, or single-label LAN hostnames.
     */
    fun isAllowedHostHeader(hostHeader: String?): Boolean {
        val raw = hostHeader?.trim() ?: return true
        if (raw.isEmpty()) return true
        val host = if (raw.startsWith("[")) {
            val close = raw.indexOf(']')
            if (close <= 1) return false
            raw.substring(1, close)
        } else {
            val colon = raw.lastIndexOf(':')
            if (colon > 0 && raw.indexOf(':') == colon) raw.substring(0, colon) else raw
        }.lowercase()
        if (!ConnectPairLink.isValidHost(host)) return false
        if (host == "localhost") return true
        if (isIpLiteral(host)) return true
        if (!host.contains('.')) return true
        return host.endsWith(".local") ||
            host.endsWith(".lan") ||
            host.endsWith(".home") ||
            host.endsWith(".internal") ||
            host.endsWith(".ts.net")
    }

    private fun isIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true // Already validated as IPv6 chars by isValidHost
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() && part.length <= 3 && part.all(Char::isDigit) && (part.toIntOrNull() ?: -1) in 0..255
        }
    }

    /**
     * Stateful AES-256-GCM transport cipher for a single v2 WebSocket session.
     * Uses TLS 1.3-style XORed monotonic sequence nonces to prevent replay and reordering.
     */
    class SessionCipher(
        keys: SessionKeys,
        isClient: Boolean,
    ) {
        private val txKey = SecretKeySpec(if (isClient) keys.clientToServerKey else keys.serverToClientKey, "AES")
        private val rxKey = SecretKeySpec(if (isClient) keys.serverToClientKey else keys.clientToServerKey, "AES")
        private val txIvBase = if (isClient) keys.clientToServerIv else keys.serverToClientIv
        private val rxIvBase = if (isClient) keys.serverToClientIv else keys.clientToServerIv

        private val txLock = Any()
        private val rxLock = Any()
        private var txSeq: Long = 0L
        private var expectedRxSeq: Long = 0L

        fun encrypt(plaintext: ByteArray): ByteArray = synchronized(txLock) {
            val seq = txSeq++
            val nonce = deriveNonce(txIvBase, seq)
            val seqBytes = ByteBuffer.allocate(SEQ_HEADER_BYTES).putLong(seq).array()
            val cipher = Cipher.getInstance(AES_GCM_ALG)
            cipher.init(Cipher.ENCRYPT_MODE, txKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.updateAAD(seqBytes)
            val ciphertext = cipher.doFinal(plaintext)
            ByteArray(SEQ_HEADER_BYTES + ciphertext.size).apply {
                System.arraycopy(seqBytes, 0, this, 0, SEQ_HEADER_BYTES)
                System.arraycopy(ciphertext, 0, this, SEQ_HEADER_BYTES, ciphertext.size)
            }
        }

        fun encryptString(plaintext: String): ByteArray =
            encrypt(plaintext.toByteArray(StandardCharsets.UTF_8))

        fun decrypt(frame: ByteArray): ByteArray = synchronized(rxLock) {
            if (frame.size < SEQ_HEADER_BYTES + (GCM_TAG_BITS / 8)) {
                throw ConnectSecurityException("Truncated encrypted frame")
            }
            val seq = ByteBuffer.wrap(frame, 0, SEQ_HEADER_BYTES).long
            if (seq != expectedRxSeq) {
                throw ConnectSecurityException("Out-of-order or replayed frame (expected=$expectedRxSeq, got=$seq)")
            }
            val nonce = deriveNonce(rxIvBase, seq)
            val cipher = Cipher.getInstance(AES_GCM_ALG)
            cipher.init(Cipher.DECRYPT_MODE, rxKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.updateAAD(frame, 0, SEQ_HEADER_BYTES)
            val plaintext = try {
                cipher.doFinal(frame, SEQ_HEADER_BYTES, frame.size - SEQ_HEADER_BYTES)
            } catch (error: Exception) {
                throw ConnectSecurityException("Frame authentication failed", error)
            }
            expectedRxSeq++
            plaintext
        }

        fun decryptString(frame: ByteArray): String =
            String(decrypt(frame), StandardCharsets.UTF_8)

        private fun deriveNonce(baseIv: ByteArray, seq: Long): ByteArray {
            val nonce = baseIv.copyOf(NONCE_BYTES)
            for (i in 0 until 8) {
                val shift = (7 - i) * 8
                val b = ((seq ushr shift) and 0xFFL).toInt()
                nonce[NONCE_BYTES - 8 + i] = (nonce[NONCE_BYTES - 8 + i].toInt() xor b).toByte()
            }
            return nonce
        }
    }
}

open class ConnectSecurityException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class HostIdentityMismatchException(
    val expectedFingerprint: String,
    val actualFingerprint: String,
) : ConnectSecurityException("Host identity fingerprint mismatch (expected=$expectedFingerprint, actual=$actualFingerprint)")

class ProtocolIncompatibleException(
    message: String,
) : ConnectSecurityException(message)
