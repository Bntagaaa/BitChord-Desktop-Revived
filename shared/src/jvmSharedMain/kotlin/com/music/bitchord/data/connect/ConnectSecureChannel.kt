package com.music.bitchord.data.connect

import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Application-layer encrypted transport for BitChord Cross Control Protocol v2.
 *
 * Handshake over WebSocket `/connect/v2`:
 * 1. Client -> Host (text): [ConnectV2ClientHello]
 * 2. Host -> Client (text): [ConnectV2HostHello] (signed by host long-term EC identity key)
 *    - Both sides derive AES-256-GCM session keys via ECDH(eph, eph) + HKDF(transcriptHash)
 *    - Client verifies host signature and pinned [expectedHostFingerprint] (if known)
 * 3. Client -> Host (encrypted binary): [ConnectV2AuthRequest] (signed by client identity key)
 * 4. Host -> Client (encrypted binary): [ConnectV2AuthResponse]
 * 5. All subsequent [ConnectClientFrame] / [ConnectServerFrame] messages travel as encrypted binary frames.
 */
object ConnectSecureChannel {
    const val LABEL_HOST_HELLO = "bitchord-v2-host-hello"
    const val LABEL_CLIENT_AUTH = "bitchord-v2-client-auth"
    const val LABEL_TOKEN_PROOF = "bitchord-v2-token-proof"

    const val MAX_HANDSHAKE_BYTES = 16 * 1024
    const val MAX_ENCRYPTED_FRAME_BYTES = 512 * 1024

    private val wireJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    class SecureSession(
        val raw: WebSocketSession,
        private val cipher: ConnectCrypto.SessionCipher,
    ) {
        private val sendMutex = Mutex()

        suspend fun sendEncrypted(plaintextJson: String) {
            sendMutex.withLock {
                val encrypted = cipher.encryptString(plaintextJson)
                raw.send(Frame.Binary(true, encrypted))
            }
        }

        /**
         * Receives and decrypts the next application frame.
         * Returns `null` when the peer closes the WebSocket cleanly.
         * Throws [ConnectSecurityException] on tampering, replay, oversize, or unexpected plaintext frames.
         */
        suspend fun receiveEncrypted(maxBytes: Int = MAX_ENCRYPTED_FRAME_BYTES): String? {
            for (frame in raw.incoming) {
                when (frame) {
                    is Frame.Binary -> {
                        val bytes = frame.readBytes()
                        if (bytes.size > maxBytes) {
                            throw ConnectSecurityException("Encrypted frame exceeds limit (${bytes.size} > $maxBytes)")
                        }
                        return cipher.decryptString(bytes)
                    }
                    is Frame.Close -> return null
                    is Frame.Text -> throw ConnectSecurityException("Unexpected unencrypted text frame on v2 channel")
                    else -> continue
                }
            }
            return null
        }

        suspend fun close(reason: CloseReason = CloseReason(CloseReason.Codes.NORMAL, "bye")) {
            runCatching { raw.close(reason) }
        }
    }

    data class ClientHandshakeResult(
        val session: SecureSession,
        val hostHello: ConnectV2HostHello,
        val hostFingerprint: String,
        val authResponse: ConnectV2AuthResponse,
    )

    data class HostHandshakeResult(
        val session: SecureSession,
        val clientHello: ConnectV2ClientHello,
        val clientFingerprint: String,
        val authRequest: ConnectV2AuthRequest,
        val authResponse: ConnectV2AuthResponse,
    )

    suspend fun performClientHandshake(
        session: WebSocketSession,
        clientId: String,
        clientIdentity: ConnectCrypto.IdentityKeyPair,
        expectedHostFingerprint: String? = null,
        expectedHostDeviceId: String? = null,
        helloTimeoutMs: Long = 10_000L,
        authTimeoutMs: Long = 15_000L,
        buildAuthRequest: (transcriptHash: ByteArray) -> ConnectV2AuthRequest,
    ): ClientHandshakeResult {
        val clientEph = ConnectCrypto.generateEcKeyPair()
        val clientHello = ConnectV2ClientHello(
            protocolVersion = ConnectProtocol.VERSION,
            clientId = clientId,
            clientIdPub = clientIdentity.publicKeyBase64,
            clientEphPub = ConnectCrypto.encodeBase64Url(clientEph.public.encoded),
            clientNonce = ConnectCrypto.encodeBase64Url(ConnectCrypto.randomBytes(32)),
        )
        session.send(Frame.Text(wireJson.encodeToString(clientHello)))

        val hostHelloText = withTimeoutOrNull(helloTimeoutMs) {
            readNextTextFrame(session, MAX_HANDSHAKE_BYTES)
        } ?: throw ConnectSecurityException("Timed out waiting for host hello")

        // Check if host replied with a protocol error frame instead of HostHello.
        val hostHello = runCatching { wireJson.decodeFromString<ConnectV2HostHello>(hostHelloText) }.getOrNull()
        if (hostHello == null) {
            val apiError = runCatching { wireJson.decodeFromString<ConnectApiError>(hostHelloText) }.getOrNull()
            if (apiError?.error == "protocol_incompatible") {
                throw ProtocolIncompatibleException(apiError.message.ifBlank { "Incompatible Cross Control version." })
            }
            throw ConnectSecurityException(apiError?.message?.ifBlank { apiError.error } ?: "Malformed host hello")
        }

        if (hostHello.protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION) {
            throw ProtocolIncompatibleException("Host uses unsupported Cross Control protocol v${hostHello.protocolVersion}")
        }
        if (expectedHostDeviceId != null && hostHello.deviceId != expectedHostDeviceId) {
            throw ConnectSecurityException("Host device ID mismatch (expected=$expectedHostDeviceId, got=${hostHello.deviceId})")
        }

        val hostFingerprint = ConnectCrypto.fingerprintOfBase64(hostHello.hostIdPub)
            ?: throw ConnectSecurityException("Invalid host identity key")
        val normalizedExpected = ConnectPairLink.normalizeFingerprint(expectedHostFingerprint)
        if (normalizedExpected != null && !ConnectCrypto.constantTimeEquals(normalizedExpected, hostFingerprint)) {
            throw HostIdentityMismatchException(normalizedExpected, hostFingerprint)
        }

        val transcriptHash = ConnectCrypto.computeTranscriptHash(clientHello, hostHello)
        if (!ConnectCrypto.verifyTranscript(hostHello.hostIdPub, transcriptHash, LABEL_HOST_HELLO, hostHello.signature)) {
            throw ConnectSecurityException("Host handshake signature verification failed")
        }

        val sharedSecret = runCatching {
            ConnectCrypto.ecdhSharedSecret(clientEph.private, ConnectCrypto.decodeBase64Url(hostHello.hostEphPub))
        }.getOrElse { error ->
            throw ConnectSecurityException("Key agreement failed", error)
        }
        val keys = ConnectCrypto.deriveSessionKeys(sharedSecret, transcriptHash)
        val cipher = ConnectCrypto.SessionCipher(keys, isClient = true)
        val secureSession = SecureSession(session, cipher)

        val authRequest = buildAuthRequest(transcriptHash)
        secureSession.sendEncrypted(wireJson.encodeToString(authRequest))

        val authResponseText = withTimeoutOrNull(authTimeoutMs) {
            secureSession.receiveEncrypted(MAX_HANDSHAKE_BYTES)
        } ?: throw ConnectSecurityException("Timed out waiting for host authentication response")

        val authResponse = runCatching { wireJson.decodeFromString<ConnectV2AuthResponse>(authResponseText) }
            .getOrElse { error -> throw ConnectSecurityException("Malformed authentication response", error) }

        return ClientHandshakeResult(
            session = secureSession,
            hostHello = hostHello,
            hostFingerprint = hostFingerprint,
            authResponse = authResponse,
        )
    }

    suspend fun performHostHandshake(
        session: WebSocketSession,
        deviceId: String,
        deviceName: String,
        platform: String,
        hostIdentity: ConnectCrypto.IdentityKeyPair,
        helloTimeoutMs: Long = 10_000L,
        authTimeoutMs: Long = 10_000L,
        onAuthRequest: suspend (
            clientHello: ConnectV2ClientHello,
            clientFingerprint: String,
            transcriptHash: ByteArray,
            request: ConnectV2AuthRequest,
        ) -> ConnectV2AuthResponse,
    ): HostHandshakeResult? {
        val clientHelloText = withTimeoutOrNull(helloTimeoutMs) {
            readNextTextFrame(session, MAX_HANDSHAKE_BYTES)
        } ?: return null

        val clientHello = runCatching { wireJson.decodeFromString<ConnectV2ClientHello>(clientHelloText) }.getOrNull()
        if (clientHello == null || clientHello.clientId.isBlank() || clientHello.clientIdPub.isBlank() ||
            clientHello.clientEphPub.isBlank() || clientHello.clientNonce.isBlank()
        ) {
            sendPlainErrorAndClose(session, "invalid_request", "Malformed client hello.")
            return null
        }

        if (clientHello.protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION) {
            sendPlainErrorAndClose(
                session,
                "protocol_incompatible",
                "Incompatible Cross Control version. Update BitChord on both devices.",
            )
            return null
        }

        val clientFingerprint = ConnectCrypto.fingerprintOfBase64(clientHello.clientIdPub)
        if (clientFingerprint == null) {
            sendPlainErrorAndClose(session, "invalid_request", "Invalid client identity key.")
            return null
        }

        val hostEph = ConnectCrypto.generateEcKeyPair()
        val hostHelloUnsigned = ConnectV2HostHello(
            protocolVersion = ConnectProtocol.VERSION,
            deviceId = deviceId,
            deviceName = deviceName,
            platform = platform,
            hostIdPub = hostIdentity.publicKeyBase64,
            hostEphPub = ConnectCrypto.encodeBase64Url(hostEph.public.encoded),
            hostNonce = ConnectCrypto.encodeBase64Url(ConnectCrypto.randomBytes(32)),
            signature = "",
        )
        val transcriptHash = ConnectCrypto.computeTranscriptHash(clientHello, hostHelloUnsigned)
        val signature = ConnectCrypto.signTranscript(hostIdentity.privateKey, transcriptHash, LABEL_HOST_HELLO)
        val hostHello = hostHelloUnsigned.copy(signature = signature)
        session.send(Frame.Text(wireJson.encodeToString(hostHello)))

        val sharedSecret = runCatching {
            ConnectCrypto.ecdhSharedSecret(hostEph.private, ConnectCrypto.decodeBase64Url(clientHello.clientEphPub))
        }.getOrElse {
            sendPlainErrorAndClose(session, "handshake_failed", "Key agreement failed.")
            return null
        }

        val keys = ConnectCrypto.deriveSessionKeys(sharedSecret, transcriptHash)
        val cipher = ConnectCrypto.SessionCipher(keys, isClient = false)
        val secureSession = SecureSession(session, cipher)

        val authRequestText = withTimeoutOrNull(authTimeoutMs) {
            runCatching { secureSession.receiveEncrypted(MAX_HANDSHAKE_BYTES) }.getOrNull()
        } ?: return null

        val authRequest = runCatching { wireJson.decodeFromString<ConnectV2AuthRequest>(authRequestText) }.getOrNull()
        if (authRequest == null) {
            secureSession.sendEncrypted(
                wireJson.encodeToString(ConnectV2AuthResponse(ok = false, error = "invalid_request", message = "Malformed auth request.")),
            )
            secureSession.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "invalid_request"))
            return null
        }

        if (!ConnectCrypto.verifyTranscript(clientHello.clientIdPub, transcriptHash, LABEL_CLIENT_AUTH, authRequest.clientSignature)) {
            secureSession.sendEncrypted(
                wireJson.encodeToString(ConnectV2AuthResponse(ok = false, error = "auth_failed", message = "Client identity signature invalid.")),
            )
            secureSession.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "auth_failed"))
            return null
        }

        val authResponse = onAuthRequest(clientHello, clientFingerprint, transcriptHash, authRequest)
        secureSession.sendEncrypted(wireJson.encodeToString(authResponse))
        if (!authResponse.ok) {
            secureSession.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, authResponse.error ?: "auth_failed"))
        }
        return HostHandshakeResult(
            session = secureSession,
            clientHello = clientHello,
            clientFingerprint = clientFingerprint,
            authRequest = authRequest,
            authResponse = authResponse,
        )
    }

    private suspend fun sendPlainErrorAndClose(session: WebSocketSession, error: String, message: String) {
        runCatching {
            session.send(Frame.Text(wireJson.encodeToString(ConnectApiError(error = error, message = message))))
            session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, error))
        }
    }

    private suspend fun readNextTextFrame(session: WebSocketSession, maxBytes: Int): String? {
        for (frame in session.incoming) {
            when (frame) {
                is Frame.Text -> {
                    val text = frame.readText()
                    if (text.length > maxBytes) {
                        throw ConnectSecurityException("Handshake frame exceeds limit")
                    }
                    return text
                }
                is Frame.Close -> return null
                else -> continue
            }
        }
        return null
    }
}
