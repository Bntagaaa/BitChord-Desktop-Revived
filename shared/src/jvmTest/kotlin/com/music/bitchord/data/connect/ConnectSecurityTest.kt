package com.music.bitchord.data.connect

import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConnectSecurityTest {

    @Test
    fun identityKeyPairRoundTripsSerializationAndFingerprint() {
        val id = ConnectCrypto.IdentityKeyPair.generate()
        assertEquals(64, id.fingerprint.length)
        assertEquals(19, id.shortFingerprint().length) // XXXX-XXXX-XXXX-XXXX

        val restored = ConnectCrypto.IdentityKeyPair.deserialize(id.serialize())
        assertNotNull(restored)
        assertEquals(id.fingerprint, restored.fingerprint)
        assertEquals(id.publicKeyBase64, restored.publicKeyBase64)
    }

    @Test
    fun sessionCipherEncryptsDecryptsAndRejectsTamperOrReplay() {
        val clientEph = ConnectCrypto.generateEcKeyPair()
        val hostEph = ConnectCrypto.generateEcKeyPair()
        val secretC = ConnectCrypto.ecdhSharedSecret(clientEph.private, hostEph.public.encoded)
        val secretH = ConnectCrypto.ecdhSharedSecret(hostEph.private, clientEph.public.encoded)
        assertTrue(secretC.contentEquals(secretH))

        val transcript = ConnectCrypto.sha256("test-transcript".toByteArray())
        val keysC = ConnectCrypto.deriveSessionKeys(secretC, transcript)
        val keysH = ConnectCrypto.deriveSessionKeys(secretH, transcript)

        val clientCipher = ConnectCrypto.SessionCipher(keysC, isClient = true)
        val hostCipher = ConnectCrypto.SessionCipher(keysH, isClient = false)

        val frame0 = clientCipher.encryptString("""{"type":"ping","clientMs":1}""")
        val frame1 = clientCipher.encryptString("""{"type":"ping","clientMs":2}""")

        assertEquals("""{"type":"ping","clientMs":1}""", hostCipher.decryptString(frame0))

        // Replay of frame0 must fail
        assertFailsWith<ConnectSecurityException> {
            hostCipher.decryptString(frame0)
        }

        // Tampered frame1 must fail without advancing rxSeq
        val tampered = frame1.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        assertFailsWith<ConnectSecurityException> {
            hostCipher.decryptString(tampered)
        }

        // Authentic frame1 still decrypts cleanly
        assertEquals("""{"type":"ping","clientMs":2}""", hostCipher.decryptString(frame1))
    }

    @Test
    fun transcriptSignatureAndTokenProofVerifyCorrectly() {
        val clientId = ConnectCrypto.IdentityKeyPair.generate()
        val hostId = ConnectCrypto.IdentityKeyPair.generate()
        val clientHello = ConnectV2ClientHello(
            clientId = "phone-1",
            clientIdPub = clientId.publicKeyBase64,
            clientEphPub = ConnectCrypto.encodeBase64Url(ConnectCrypto.generateEcKeyPair().public.encoded),
            clientNonce = ConnectCrypto.encodeBase64Url(ConnectCrypto.randomBytes(32)),
        )
        val hostHello = ConnectV2HostHello(
            deviceId = "pc-1",
            deviceName = "Desk",
            platform = "pc",
            hostIdPub = hostId.publicKeyBase64,
            hostEphPub = ConnectCrypto.encodeBase64Url(ConnectCrypto.generateEcKeyPair().public.encoded),
            hostNonce = ConnectCrypto.encodeBase64Url(ConnectCrypto.randomBytes(32)),
            signature = "",
        )
        val transcript = ConnectCrypto.computeTranscriptHash(clientHello, hostHello)
        val hostSig = ConnectCrypto.signTranscript(hostId.privateKey, transcript, ConnectSecureChannel.LABEL_HOST_HELLO)
        assertTrue(ConnectCrypto.verifyTranscript(hostId.publicKeyBase64, transcript, ConnectSecureChannel.LABEL_HOST_HELLO, hostSig))
        assertFalse(ConnectCrypto.verifyTranscript(clientId.publicKeyBase64, transcript, ConnectSecureChannel.LABEL_HOST_HELLO, hostSig))

        val token = ConnectCrypto.generateToken()
        val proof = ConnectCrypto.computeTokenProof(token, transcript, ConnectSecureChannel.LABEL_TOKEN_PROOF)
        assertTrue(ConnectCrypto.verifyTokenProof(token, transcript, ConnectSecureChannel.LABEL_TOKEN_PROOF, proof))
        assertFalse(ConnectCrypto.verifyTokenProof("wrong-token", transcript, ConnectSecureChannel.LABEL_TOKEN_PROOF, proof))

        val rev1 = ConnectCrypto.deriveReverseToken(token, "pc-1", "phone-1")
        val rev2 = ConnectCrypto.deriveReverseToken(token, "pc-1", "phone-2")
        assertNotEquals(token, rev1)
        assertNotEquals(rev1, rev2)
    }

    @Test
    fun originAndHostChecksBlockBrowserAndDnsRebinding() {
        assertFalse(ConnectCrypto.isOriginRejected(null))
        assertFalse(ConnectCrypto.isOriginRejected(""))
        assertTrue(ConnectCrypto.isOriginRejected("https://evil.example"))
        assertTrue(ConnectCrypto.isOriginRejected("http://localhost:3000"))

        assertTrue(ConnectCrypto.isAllowedHostHeader("192.168.1.50:17420"))
        assertTrue(ConnectCrypto.isAllowedHostHeader("[fe80::1]:17420"))
        assertTrue(ConnectCrypto.isAllowedHostHeader("localhost:17420"))
        assertTrue(ConnectCrypto.isAllowedHostHeader("my-pc.local:17420"))
        assertTrue(ConnectCrypto.isAllowedHostHeader("my-pc.tail1234.ts.net:17420"))
        assertTrue(ConnectCrypto.isAllowedHostHeader("desktop:17420"))
        assertFalse(ConnectCrypto.isAllowedHostHeader("evil.com:17420"))
        assertFalse(ConnectCrypto.isAllowedHostHeader("attacker.example.org"))
    }

    @Test
    fun pairingGuardRateLimitsPinAndEnforcesSinglePromptSlot() {
        var now = 1_000_000L
        var rotated = 0
        val guard = PairingGuard(clockMs = { now }, onGlobalLockout = { rotated++ })

        assertNull(guard.checkPinAllowed("192.168.1.10"))
        repeat(4) { guard.recordPinFailure("192.168.1.10") }
        assertNull(guard.checkPinAllowed("192.168.1.10"))

        guard.recordPinFailure("192.168.1.10") // 5th failure triggers 30s lockout
        assertNotNull(guard.checkPinAllowed("192.168.1.10"))

        now += 31_000L
        assertNull(guard.checkPinAllowed("192.168.1.10"))

        // Global failure budget across multiple IPs triggers rotation
        repeat(10) { i -> guard.recordPinFailure("192.168.1.${20 + i}") }
        assertEquals(1, rotated)
        assertNotNull(guard.checkPinAllowed("192.168.1.99"))

        // Single prompt slot prevents hijacking
        val (r1, _) = guard.tryAcquirePromptSlot("192.168.1.5", "req-1")
        assertEquals(PairingGuard.PromptAcquireResult.ACQUIRED, r1)
        val (r2, _) = guard.tryAcquirePromptSlot("192.168.1.6", "req-2")
        assertEquals(PairingGuard.PromptAcquireResult.BUSY, r2)

        guard.releasePromptSlot("192.168.1.5", "req-1", declined = true)
        val (r3, retry) = guard.tryAcquirePromptSlot("192.168.1.5", "req-3")
        assertEquals(PairingGuard.PromptAcquireResult.RATE_LIMITED, r3)
        assertNotNull(retry)

        now += 16_000L
        val (r4, _) = guard.tryAcquirePromptSlot("192.168.1.5", "req-4")
        assertEquals(PairingGuard.PromptAcquireResult.ACQUIRED, r4)
    }

    @Test
    fun pinValidationEnforcesMinimumSixDigits() {
        assertFalse(ConnectCrypto.isValidPin("1234"))
        assertFalse(ConnectCrypto.isValidPin("12345"))
        assertTrue(ConnectCrypto.isValidPin("123456"))
        assertTrue(ConnectCrypto.isValidPin("123456789012"))
        assertFalse(ConnectCrypto.isValidPin("1234567890123"))
        assertFalse(ConnectCrypto.isValidPin("12345a"))
        val generated = ConnectCrypto.generatePin()
        assertTrue(ConnectCrypto.isValidPin(generated))
    }

    @Test
    fun concurrentSendEncryptedPreservesStrictSequenceOrdering() = kotlinx.coroutines.runBlocking {
        val clientEph = ConnectCrypto.generateEcKeyPair()
        val hostEph = ConnectCrypto.generateEcKeyPair()
        val secret = ConnectCrypto.ecdhSharedSecret(clientEph.private, hostEph.public.encoded)
        val transcript = ConnectCrypto.sha256("concurrent-order-test".toByteArray())
        val keys = ConnectCrypto.deriveSessionKeys(secret, transcript)

        val outgoing = kotlinx.coroutines.channels.Channel<io.ktor.websocket.Frame>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        val incoming = kotlinx.coroutines.channels.Channel<io.ktor.websocket.Frame>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        val fakeWs = object : io.ktor.websocket.WebSocketSession {
            override val coroutineContext = kotlin.coroutines.EmptyCoroutineContext
            override val incoming: kotlinx.coroutines.channels.ReceiveChannel<io.ktor.websocket.Frame> = incoming
            override val outgoing: kotlinx.coroutines.channels.SendChannel<io.ktor.websocket.Frame> = outgoing
            override val extensions: List<io.ktor.websocket.WebSocketExtension<*>> = emptyList()
            override var masking: Boolean = false
            override var maxFrameSize: Long = Long.MAX_VALUE
            override suspend fun flush() {}
            @Deprecated("Deprecated in Ktor")
            override fun terminate() {}
        }

        val sender = ConnectSecureChannel.SecureSession(fakeWs, ConnectCrypto.SessionCipher(keys, isClient = true))
        val receiverCipher = ConnectCrypto.SessionCipher(keys, isClient = false)

        // Launch 32 coroutines on Dispatchers.Default sending 20 frames each concurrently (640 frames total).
        val jobs = kotlinx.coroutines.coroutineScope {
            (0 until 32).map { worker ->
                launch(kotlinx.coroutines.Dispatchers.Default) {
                    repeat(20) { idx ->
                        sender.sendEncrypted("""{"w":$worker,"i":$idx}""")
                    }
                }
            }
        }
        jobs.forEach { it.join() }
        outgoing.close()

        var count = 0
        for (frame in outgoing) {
            val bytes = (frame as io.ktor.websocket.Frame.Binary).data
            // Must never throw Out-of-order or replayed frame!
            val plain = receiverCipher.decryptString(bytes)
            assertTrue(plain.startsWith("{\"w\":"))
            count++
        }
        assertEquals(640, count)
    }
}
