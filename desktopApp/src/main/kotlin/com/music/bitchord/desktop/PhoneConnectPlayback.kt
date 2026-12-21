package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectAutomixState
import com.music.bitchord.data.connect.ConnectClientFrame
import com.music.bitchord.data.connect.ConnectCrypto
import com.music.bitchord.data.connect.ConnectFailureReason
import com.music.bitchord.data.connect.ConnectHostInfo
import com.music.bitchord.data.connect.ConnectKaraokeState
import com.music.bitchord.data.connect.ConnectPairLink
import com.music.bitchord.data.connect.ConnectPlaybackState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectQueueState
import com.music.bitchord.data.connect.ConnectSecureChannel
import com.music.bitchord.data.connect.ConnectServerFrame
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.connect.ConnectV2AuthRequest
import com.music.bitchord.data.connect.CrossControlConnectionState
import com.music.bitchord.data.connect.CrossControlLog
import com.music.bitchord.data.connect.HostIdentityMismatchException
import com.music.bitchord.data.connect.ProtocolIncompatibleException
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.player.KaraokeStatus
import com.music.bitchord.ui.player.KaraokeStem
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.websocket.CloseReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

@Serializable
internal data class SavedPhoneDevice(
    val deviceId: String,
    val name: String,
    val host: String,
    val port: Int = ConnectProtocol.DEFAULT_PORT,
    val token: String,
    val lastConnectedMs: Long = 0L,
    val pairedClientId: String? = null,
    val identityFingerprint: String = "",
    val protocolVersion: Int = 1,
) {
    val requiresRepair: Boolean
        get() = protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION || identityFingerprint.isBlank()
}

internal data class PhoneConnectDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val paired: Boolean,
    val online: Boolean,
    val connecting: Boolean,
    val connected: Boolean,
    val connectionState: CrossControlConnectionState = when {
        connected -> CrossControlConnectionState.CONNECTED
        connecting -> CrossControlConnectionState.CONNECTING
        else -> CrossControlConnectionState.DISCONNECTED
    },
    val failureReason: ConnectFailureReason = ConnectFailureReason.NONE,
    val requiresRepair: Boolean = false,
    val shortFingerprint: String = "",
)

internal data class PhoneRemotePlaybackState(
    val active: Boolean = false,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val track: ConnectTrack? = null,
    val queue: List<ConnectTrack> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0L,
    val anchorMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val repeatMode: String = ConnectProtocol.REPEAT_OFF,
    val shuffle: Boolean = false,
    val clockOffsetMs: Long = 0L,
    val sessionId: String? = null,
    val sessionEpoch: Long = 0L,
    val karaoke: ConnectKaraokeState? = null,
    val autoplay: Boolean? = null,
    val automix: ConnectAutomixState? = null,
) {
    fun effectiveDurationMs(): Long =
        durationMs.takeIf { it > 0L } ?: track?.durationMs?.takeIf { it > 0L } ?: 0L

    fun estimatedPositionMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (!active) return 0L
        if (!isPlaying || isLoading || buffering) return positionMs.coerceAtLeast(0L)
        val serverNow = nowMs + clockOffsetMs
        val elapsed = (serverNow - anchorMs).coerceAtLeast(0L)
        val est = positionMs.coerceAtLeast(0L) + elapsed
        val cap = effectiveDurationMs()
        return if (cap > 0L) est.coerceAtMost(cap) else est
    }
}

/**
 * Desktop-side client for controlling BitChord Android over LAN Connect.
 *
 * When a Phone is selected as Desktop's Audio Output:
 * - Desktop's local [DesktopPlaybackEngine] is paused/stopped immediately.
 * - Audio plays on the Phone, while Desktop's player UI remains functional and synced.
 * - A local output selection asks the peer to establish the return controller before releasing ownership.
 */
internal object PhoneConnectController {
    private const val KEY_SAVED_PHONES = "connect_saved_phones_v1"
    private const val KEY_AUTO_RECONNECT = "connect_auto_reconnect"
    private const val PING_INTERVAL_MS = 6_000L
    private const val PONG_TIMEOUT_NS = 18_000_000_000L
    private const val RETURN_OUTPUT_FALLBACK_MS = 2_500L
    private const val MAX_RECONNECT_ATTEMPTS = 5
    private val RECONNECT_BACKOFF_MS = longArrayOf(2_000L, 4_000L, 8_000L, 16_000L, 30_000L)

    data class State(
        val devices: List<PhoneConnectDevice> = emptyList(),
        val connectedDeviceId: String? = null,
        val connectedName: String? = null,
        val connectingDeviceId: String? = null,
        val connectionState: CrossControlConnectionState = CrossControlConnectionState.DISCONNECTED,
        val targetDeviceId: String? = null,
        val failureReason: ConnectFailureReason = ConnectFailureReason.NONE,
        val reconnectAttempt: Int = 0,
        val discovering: Boolean = false,
        val pairing: Boolean = false,
        val error: String? = null,
    ) {
        val connected: Boolean get() = connectionState == CrossControlConnectionState.CONNECTED && connectedDeviceId != null
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient by lazy {
        HttpClient(OkHttp) {
            expectSuccess = false
            install(WebSockets)
            engine {
                config {
                    connectTimeout(5, TimeUnit.SECONDS)
                    readTimeout(0, TimeUnit.SECONDS)
                    writeTimeout(10, TimeUnit.SECONDS)
                    pingInterval(15, TimeUnit.SECONDS)
                }
            }
        }
    }

    private val persistence by lazy { DesktopPersistence() }
    private val secrets by lazy { ConnectSecretStore.shared }
    private val lock = Any()
    private val savedPhones = LinkedHashMap<String, SavedPhoneDevice>()
    private val discoveredPeers = LinkedHashMap<String, ConnectDiscoveredPeer>()

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _remote = MutableStateFlow(PhoneRemotePlaybackState())
    val remote: StateFlow<PhoneRemotePlaybackState> = _remote.asStateFlow()

    private val _autoReconnect = MutableStateFlow(persistence.boolean(KEY_AUTO_RECONNECT, true))
    val autoReconnect: StateFlow<Boolean> = _autoReconnect.asStateFlow()

    private const val KEY_ROUTE = "last_remote_output"

    private fun rememberOutput(id: String?) {
        persistence.saveString(KEY_ROUTE, id.orEmpty())
    }

    fun onForeground() {
        if (serviceRef == null) return
        if (_state.value.connected) {
            sendControl(ConnectClientFrame.sync())
            return
        }
        probeSavedPhones()
        restoreOutput()
    }

    private fun restoreOutput(reachableId: String? = null) {
        val service = serviceRef ?: return
        val id = persistence.string(KEY_ROUTE, "").takeIf { it.isNotEmpty() } ?: return
        if (reachableId != null && id != reachableId) return
        val restore = com.music.bitchord.data.connect.canRestoreRemoteOutput(
            id, _autoReconnect.value && !manualDisconnect, _state.value.connectionState,
            locallyBusy = service.engine.playingOrStarting,
            hasIncomingController = DesktopConnectHost.state.value.connectedClients.isNotEmpty(),
        )
        if (!restore) return
        connect(id, isReconnect = true)
    }

    fun setAutoReconnect(enabled: Boolean) {
        _autoReconnect.value = enabled
        persistence.saveBoolean(KEY_AUTO_RECONNECT, enabled)
        if (!enabled) {
            reconnectJob?.cancel()
            reconnectJob = null
            if (_state.value.connectionState == CrossControlConnectionState.RECONNECTING) {
                _state.update {
                    it.copy(
                        connectingDeviceId = null,
                        connectionState = CrossControlConnectionState.DISCONNECTED,
                        reconnectAttempt = 0,
                    )
                }
                publishDevices()
            }
        }
    }

    @Volatile private var routeGeneration = 0L
    @Volatile private var pauseReceipt: Pair<Long, kotlinx.coroutines.CompletableDeferred<Unit>>? = null
    private var karaokeDebounceJob: Job? = null
    @Volatile private var karaokeRequestedAtNanos = 0L
    @Volatile private var repeatRequestedAtNanos = 0L
    @Volatile private var shuffleRequestedAtNanos = 0L
    @Volatile private var autoplayRequestedAtNanos = 0L
    @Volatile private var automixRequestedAtNanos = 0L
    private const val KARAOKE_GRACE_NS = 600_000_000L
    private const val MODE_GRACE_NS = 600_000_000L
    private const val KARAOKE_DEBOUNCE_MS = 60L
    @Volatile private var canReturnOutput = false
    @Volatile private var session: ConnectSecureChannel.SecureSession? = null
    private var connectionJob: Job? = null
    private var reconnectJob: Job? = null
    private var returnOutputFallbackJob: Job? = null
    private var durationSyncJob: Job? = null
    @Volatile private var activeDevice: SavedPhoneDevice? = null
    @Volatile private var serviceRef: DesktopPlaybackService? = null
    @Volatile private var lastSeq: Long = -1L
    @Volatile private var currentSessionId: String? = null
    @Volatile private var currentSessionEpoch: Long = 0L
    @Volatile private var lastServerActivityNanos: Long = 0L
    @Volatile private var manualDisconnect: Boolean = false
    private var discoveryRefCount = 0

    init {
        loadSavedPhones()
        publishDevices()
    }

    private var probeJob: Job? = null

    fun detachService() {
        probeJob?.cancel()
        serviceRef = null
    }

    fun attachService(service: DesktopPlaybackService) {
        serviceRef = service
        onForeground()
        probeJob?.cancel()
        probeJob = scope.launch {
            while (isActive) {
                if (!_state.value.connected) probeSavedPhones()
                delay(4000L)
            }
        }
    }

    fun onPeerDiscovered(peer: ConnectDiscoveredPeer) {
        if (!peer.platform.equals("android", ignoreCase = true)) return
        // Do NOT overwrite savedPhones[deviceId] host/port from unauthenticated discovery;
        // candidate endpoints are verified cryptographically during the v2 handshake.
        synchronized(lock) {
            discoveredPeers[peer.deviceId] = peer
        }
        publishDevices()
    }

    fun onPeerLost(deviceId: String) {
        synchronized(lock) {
            discoveredPeers.remove(deviceId)
        }
        publishDevices()
    }

    /**
     * Starts on-demand discovery (mDNS + UDP broadcast + saved phone probe) while the
     * Audio Output popup or Connect settings page is open.
     */
    fun discover(): () -> Unit {
        synchronized(lock) {
            discoveryRefCount++
            if (discoveryRefCount == 1) {
                DesktopConnectHost.startPeerDiscovery()
                _state.update { it.copy(discovering = true) }
            }
        }
        probeSavedPhones()
        publishDevices()
        return {
            synchronized(lock) {
                discoveryRefCount = (discoveryRefCount - 1).coerceAtLeast(0)
                if (discoveryRefCount == 0) {
                    DesktopConnectHost.stopPeerDiscovery()
                    _state.update { it.copy(discovering = false) }
                }
            }
        }
    }

    fun pairWithPrompt(host: String, port: Int, nameHint: String? = null, expectedFingerprint: String? = null) {
        pairInternal(host, port, pin = "", mode = ConnectProtocol.PAIR_MODE_PROMPT, nameHint = nameHint, expectedFingerprint = expectedFingerprint)
    }

    fun pairWithPin(host: String, port: Int, pin: String, nameHint: String? = null, expectedFingerprint: String? = null) {
        pairInternal(host, port, pin = pin.filter(Char::isDigit), mode = ConnectProtocol.PAIR_MODE_PIN, nameHint = nameHint, expectedFingerprint = expectedFingerprint)
    }

    private fun pairInternal(
        host: String,
        port: Int,
        pin: String,
        mode: String,
        nameHint: String?,
        expectedFingerprint: String? = null,
    ) {
        val cleanHost = host.trim()
        if (!ConnectPairLink.isValidHost(cleanHost) || port !in 1..65535) {
            _state.update { it.copy(error = "Invalid phone host or port.") }
            return
        }
        _state.update { it.copy(pairing = true, error = null) }
        scope.launch {
            val hostSnap = DesktopConnectHost.awaitRunningSnapshot()
            val clientIdentity = DesktopConnectHost.identity
            val result = runCatching {
                var pairedDevice: SavedPhoneDevice? = null
                httpClient.webSocket(urlString = "ws://$cleanHost:$port${ConnectProtocol.WS_V2_PATH}") {
                    val hs = ConnectSecureChannel.performClientHandshake(
                        session = this,
                        clientId = hostSnap.deviceId,
                        clientIdentity = clientIdentity,
                        expectedHostFingerprint = expectedFingerprint,
                        authTimeoutMs = if (mode == ConnectProtocol.PAIR_MODE_PROMPT) 65_000L else 15_000L,
                    ) { transcriptHash ->
                        ConnectV2AuthRequest(
                            kind = ConnectProtocol.AUTH_KIND_PAIR,
                            clientSignature = ConnectCrypto.signTranscript(
                                clientIdentity.privateKey,
                                transcriptHash,
                                ConnectSecureChannel.LABEL_CLIENT_AUTH,
                            ),
                            mode = mode,
                            pin = pin,
                            clientName = hostSnap.deviceName.ifBlank { "BitChord PC" },
                            platform = "pc",
                            receiverId = hostSnap.deviceId.takeIf { hostSnap.running && it.isNotBlank() },
                            receiverPort = hostSnap.port.takeIf { hostSnap.running && it in 1..65535 },
                        )
                    }
                    if (!hs.authResponse.ok || hs.authResponse.token.isNullOrBlank()) {
                        val msg = hs.authResponse.message?.takeIf { it.isNotBlank() }
                            ?: hs.authResponse.error
                            ?: "Pairing rejected"
                        throw IllegalStateException(msg)
                    }
                    pairedDevice = SavedPhoneDevice(
                        deviceId = hs.authResponse.deviceId ?: hs.hostHello.deviceId,
                        name = hs.authResponse.deviceName?.ifBlank { null } ?: hs.hostHello.deviceName.ifBlank { nameHint ?: cleanHost },
                        host = cleanHost,
                        port = port,
                        token = hs.authResponse.token!!,
                        lastConnectedMs = System.currentTimeMillis(),
                        identityFingerprint = hs.hostFingerprint,
                        protocolVersion = ConnectProtocol.VERSION,
                    )
                    hs.session.close(CloseReason(CloseReason.Codes.NORMAL, "paired"))
                }
                pairedDevice ?: throw IllegalStateException("Pairing did not complete")
            }
            result.onSuccess { saved ->
                synchronized(lock) {
                    savedPhones[saved.deviceId] = saved
                    persistSavedPhonesLocked()
                }
                _state.update { it.copy(pairing = false, error = null) }
                publishDevices()
                connect(saved.deviceId)
            }.onFailure { err ->
                val message = when (err) {
                    is ProtocolIncompatibleException -> ConnectFailureReason.PROTOCOL_INCOMPATIBLE.userMessage(nameHint)
                    is HostIdentityMismatchException -> ConnectFailureReason.IDENTITY_MISMATCH.userMessage(nameHint)
                    else -> err.message ?: "Pairing failed"
                }
                _state.update { it.copy(pairing = false, error = message) }
            }
        }
    }

    fun connect(deviceId: String, isReconnect: Boolean = false, reconnectAttempt: Int = 0) {
        val currentState = _state.value
        if (!isReconnect && (
                (currentState.connected && currentState.connectedDeviceId == deviceId) ||
                    (currentState.connectionState.isInProgress && currentState.targetDeviceId == deviceId)
                )
        ) {
            return
        }
        val (saved, candidateHost, candidatePort, candidateName) = synchronized(lock) {
            val base = savedPhones[deviceId] ?: return
            val live = discoveredPeers[deviceId]
            val useLive = live != null &&
                (live.identityFingerprint.isBlank() || ConnectCrypto.constantTimeEquals(live.identityFingerprint, base.identityFingerprint))
            Quad(
                base,
                if (useLive) live!!.host else base.host,
                if (useLive) live!!.port else base.port,
                if (useLive) live!!.deviceName.ifBlank { base.name } else base.name,
            )
        }
        if (saved.requiresRepair) {
            _state.update {
                it.copy(
                    connectionState = CrossControlConnectionState.FAILED,
                    targetDeviceId = saved.deviceId,
                    failureReason = ConnectFailureReason.PROTOCOL_INCOMPATIBLE,
                    error = ConnectFailureReason.PROTOCOL_INCOMPATIBLE.userMessage(saved.name),
                )
            }
            publishDevices()
            return
        }
        if (!isReconnect) {
            rememberOutput(null)
            reconnectJob?.cancel()
            reconnectJob = null
        }
        manualDisconnect = false
        disconnectInternal(resumeHere = false, preserveReconnect = isReconnect, keepOutput = _remote.value.active)
        manualDisconnect = false
        activeDevice = saved
        val connectionGeneration = routeGeneration
        lastSeq = -1L
        currentSessionId = null
        currentSessionEpoch = 0L
        lastServerActivityNanos = System.nanoTime()

        _state.update {
            it.copy(
                connectingDeviceId = saved.deviceId,
                targetDeviceId = saved.deviceId,
                connectionState = if (isReconnect) CrossControlConnectionState.RECONNECTING else CrossControlConnectionState.CONNECTING,
                failureReason = ConnectFailureReason.NONE,
                reconnectAttempt = reconnectAttempt,
                error = null,
            )
        }
        publishDevices()
        CrossControlLog.record(
            if (isReconnect) CrossControlLog.CAT_RECONNECT else CrossControlLog.CAT_CONNECTION,
            "${if (isReconnect) "Reconnecting (attempt $reconnectAttempt)" else "Connecting"} to ${saved.name} ($candidateHost:$candidatePort)",
        )

        // Do NOT pause local desktop playback before FRAME_WELCOME confirms connection & handoff.
        connectionJob = scope.launch {
            var disconnectError: String? = null
            var failureReason = ConnectFailureReason.NONE
            var unauthorized = false
            var wasConnected = false
            val hostSnap = DesktopConnectHost.awaitRunningSnapshot()
            val clientIdentity = DesktopConnectHost.identity
            try {
                _state.update {
                    if (connectionGeneration == routeGeneration && !isReconnect) {
                        it.copy(connectionState = CrossControlConnectionState.AUTHENTICATING)
                    } else it
                }
                publishDevices()
                httpClient.webSocket(urlString = "ws://$candidateHost:$candidatePort${ConnectProtocol.WS_V2_PATH}") {
                    val hs = ConnectSecureChannel.performClientHandshake(
                        session = this,
                        clientId = hostSnap.deviceId,
                        clientIdentity = clientIdentity,
                        expectedHostFingerprint = saved.identityFingerprint,
                        expectedHostDeviceId = saved.deviceId,
                    ) { transcriptHash ->
                        ConnectV2AuthRequest(
                            kind = ConnectProtocol.AUTH_KIND_AUTH,
                            clientSignature = ConnectCrypto.signTranscript(
                                clientIdentity.privateKey,
                                transcriptHash,
                                ConnectSecureChannel.LABEL_CLIENT_AUTH,
                            ),
                            tokenProof = ConnectCrypto.computeTokenProof(
                                saved.token,
                                transcriptHash,
                                ConnectSecureChannel.LABEL_TOKEN_PROOF,
                            ),
                            isReverse = saved.pairedClientId != null,
                            receiverId = hostSnap.deviceId.takeIf { hostSnap.running && it.isNotBlank() },
                            receiverPort = hostSnap.port.takeIf { hostSnap.running && it in 1..65535 },
                        )
                    }
                    if (!hs.authResponse.ok) {
                        unauthorized = hs.authResponse.error == "auth_failed"
                        failureReason = when (hs.authResponse.error) {
                            "protocol_incompatible" -> ConnectFailureReason.PROTOCOL_INCOMPATIBLE
                            else -> ConnectFailureReason.AUTH_FAILED
                        }
                        disconnectError = hs.authResponse.message?.takeIf { it.isNotBlank() }
                            ?: failureReason.userMessage(saved.name)
                        return@webSocket
                    }

                    // Handshake cryptographically proved pinned identity: safe to persist updated host/port.
                    val verifiedDevice = synchronized(lock) {
                        val current = savedPhones[saved.deviceId] ?: saved
                        if (current.host != candidateHost || current.port != candidatePort || current.name != candidateName) {
                            val updated = current.copy(
                                host = candidateHost,
                                port = candidatePort,
                                name = candidateName,
                                lastConnectedMs = System.currentTimeMillis(),
                            )
                            savedPhones[saved.deviceId] = updated
                            persistSavedPhonesLocked()
                            updated
                        } else {
                            current
                        }
                    }
                    activeDevice = verifiedDevice
                    val secureSession = hs.session
                    session = secureSession
                    lastServerActivityNanos = System.nanoTime()
                    _state.update {
                        if (connectionGeneration == routeGeneration) {
                            it.copy(connectionState = CrossControlConnectionState.SYNCHRONIZING)
                        } else it
                    }
                    publishDevices()
                    val pingJob = launch {
                        while (isActive) {
                            delay(PING_INTERVAL_MS)
                            val elapsedNs = System.nanoTime() - lastServerActivityNanos
                            if (elapsedNs > PONG_TIMEOUT_NS) {
                                CrossControlLog.record(
                                    CrossControlLog.CAT_CONNECTION,
                                    "Heartbeat timeout (${elapsedNs / 1_000_000_000L}s) for ${verifiedDevice.name}",
                                    sessionId = currentSessionId,
                                )
                                runCatching {
                                    secureSession.close(CloseReason(CloseReason.Codes.GOING_AWAY, "heartbeat_timeout"))
                                }
                                break
                            }
                            sendFrame(
                                ConnectClientFrame.ping(System.currentTimeMillis()).copy(
                                    sessionId = currentSessionId,
                                    sessionEpoch = currentSessionEpoch.takeIf { it > 0L },
                                ),
                            )
                        }
                    }
                    try {
                        while (true) {
                            val text = secureSession.receiveEncrypted() ?: break
                            lastServerActivityNanos = System.nanoTime()
                            val serverFrame = runCatching {
                                json.decodeFromString<ConnectServerFrame>(text)
                            }.getOrNull() ?: continue
                            if (connectionGeneration != routeGeneration && serverFrame.type != ConnectProtocol.FRAME_PAUSED) continue
                            if (serverFrame.type == ConnectProtocol.FRAME_WELCOME) {
                                wasConnected = true
                            }
                            handleServerFrame(
                                device = verifiedDevice,
                                frame = serverFrame,
                                isReconnect = isReconnect,
                            )
                        }
                        val reason = closeReason.await()
                        if (reason?.message == "settings_disconnect" && connectionGeneration == routeGeneration) {
                            PhoneConnectController.peerDisconnected()
                            manualDisconnect = true
                        } else if (reason?.code == CloseReason.Codes.VIOLATED_POLICY.code) {
                            if (reason.message == "protocol_incompatible") {
                                failureReason = ConnectFailureReason.PROTOCOL_INCOMPATIBLE
                                disconnectError = failureReason.userMessage(verifiedDevice.name)
                            } else {
                                unauthorized = true
                                failureReason = ConnectFailureReason.AUTH_FAILED
                                disconnectError = "Device was unpaired on Phone. Pair again."
                                CrossControlLog.record(CrossControlLog.CAT_AUTH, "Session rejected (unpaired)", sessionId = currentSessionId)
                            }
                        } else if (!manualDisconnect && reason?.message == "heartbeat_timeout") {
                            failureReason = ConnectFailureReason.TIMEOUT
                            disconnectError = failureReason.userMessage(verifiedDevice.name)
                        } else if (!manualDisconnect) {
                            failureReason = ConnectFailureReason.APP_CLOSED
                            disconnectError = failureReason.userMessage(verifiedDevice.name)
                        }
                    } finally {
                        pingJob.cancel()
                        if (session === secureSession) session = null
                    }
                }
            } catch (_: CancellationException) {
                if (connectionGeneration != routeGeneration) return@launch
                failureReason = ConnectFailureReason.NETWORK_UNREACHABLE
                disconnectError = failureReason.userMessage(saved.name)
            } catch (e: HostIdentityMismatchException) {
                failureReason = ConnectFailureReason.IDENTITY_MISMATCH
                disconnectError = failureReason.userMessage(saved.name)
                CrossControlLog.record(CrossControlLog.CAT_AUTH, "Host identity mismatch for ${saved.name}", sessionId = currentSessionId)
            } catch (e: ProtocolIncompatibleException) {
                failureReason = ConnectFailureReason.PROTOCOL_INCOMPATIBLE
                disconnectError = failureReason.userMessage(saved.name)
            } catch (e: Exception) {
                failureReason = classifyFailure(e)
                disconnectError = failureReason.userMessage(saved.name)
                CrossControlLog.record(
                    CrossControlLog.CAT_CONNECTION,
                    "Connection failed (${failureReason.name}): ${e.javaClass.simpleName}",
                    sessionId = currentSessionId,
                )
            } finally {
                if (connectionGeneration == routeGeneration) {
                    activeDevice = null
                    currentSessionId = null
                    currentSessionEpoch = 0L
                    if (manualDisconnect || unauthorized) _remote.value = PhoneRemotePlaybackState()
                    else if (_remote.value.active) _remote.update { it.copy(isLoading = true, isPlaying = false) }
                    if (unauthorized) {
                        synchronized(lock) {
                            savedPhones.remove(saved.deviceId)
                            persistSavedPhonesLocked()
                        }
                    }
                    CrossControlDiagnosticsManager.invalidate()
                    val shouldReconnect = !manualDisconnect && !unauthorized &&
                        failureReason != ConnectFailureReason.IDENTITY_MISMATCH &&
                        failureReason != ConnectFailureReason.PROTOCOL_INCOMPATIBLE &&
                        _autoReconnect.value &&
                        (wasConnected || isReconnect) && reconnectAttempt < MAX_RECONNECT_ATTEMPTS
                    if (shouldReconnect) {
                        val nextAttempt = reconnectAttempt + 1
                        _state.update {
                            it.copy(
                                connectedDeviceId = null,
                                connectedName = null,
                                connectingDeviceId = saved.deviceId,
                                targetDeviceId = saved.deviceId,
                                connectionState = CrossControlConnectionState.RECONNECTING,
                                failureReason = failureReason,
                                reconnectAttempt = nextAttempt,
                                error = null,
                            )
                        }
                        publishDevices()
                        scheduleReconnect(saved.deviceId, nextAttempt)
                    } else {
                        val finalState = if (!manualDisconnect && failureReason != ConnectFailureReason.NONE) {
                            CrossControlConnectionState.FAILED
                        } else {
                            CrossControlConnectionState.DISCONNECTED
                        }
                        _state.update {
                            it.copy(
                                connectedDeviceId = null,
                                connectedName = null,
                                connectingDeviceId = null,
                                targetDeviceId = if (finalState == CrossControlConnectionState.FAILED) saved.deviceId else null,
                                connectionState = finalState,
                                failureReason = if (manualDisconnect) ConnectFailureReason.NONE else failureReason,
                                reconnectAttempt = 0,
                                error = if (manualDisconnect) null else disconnectError,
                            )
                        }
                        publishDevices()
                    }
                }
            }
        }
    }

    private fun scheduleReconnect(deviceId: String, attempt: Int) {
        reconnectJob?.cancel()
        val baseDelay = RECONNECT_BACKOFF_MS[(attempt - 1).coerceIn(0, RECONNECT_BACKOFF_MS.lastIndex)]
        val jitter = (Math.random() * 600.0).toLong()
        val delayMs = baseDelay + jitter
        CrossControlLog.record(
            CrossControlLog.CAT_RECONNECT,
            "Recovery attempt $attempt/$MAX_RECONNECT_ATTEMPTS scheduled in ${delayMs}ms",
        )
        reconnectJob = scope.launch {
            delay(delayMs)
            if (manualDisconnect) return@launch
            connect(deviceId, isReconnect = true, reconnectAttempt = attempt)
        }
    }

    private fun classifyFailure(e: Exception): ConnectFailureReason = when (e) {
        is java.net.SocketTimeoutException -> ConnectFailureReason.TIMEOUT
        is java.net.ConnectException -> ConnectFailureReason.APP_CLOSED
        is java.net.UnknownHostException -> ConnectFailureReason.DEVICE_OFFLINE
        is java.net.NoRouteToHostException -> ConnectFailureReason.NETWORK_UNREACHABLE
        is java.net.BindException -> ConnectFailureReason.BIND_FAILED
        else -> {
            val msg = e.message?.lowercase().orEmpty()
            when {
                "timeout" in msg -> ConnectFailureReason.TIMEOUT
                "refused" in msg -> ConnectFailureReason.APP_CLOSED
                "unreachable" in msg -> ConnectFailureReason.NETWORK_UNREACHABLE
                else -> ConnectFailureReason.UNKNOWN
            }
        }
    }

    fun takeLocalOwnership() {
        if (_state.value.run { connected || connectingDeviceId != null } || _remote.value.active) {
            disconnect(resumeHere = false)
        } else {
            rememberOutput(null)
        }
    }

    fun disconnect(resumeHere: Boolean) {
        manualDisconnect = true
        rememberOutput(null)
        reconnectJob?.cancel()
        reconnectJob = null
        disconnectInternal(resumeHere, preserveReconnect = false)
    }

    fun cancelConnect() {
        manualDisconnect = true
        rememberOutput(null)
        reconnectJob?.cancel()
        reconnectJob = null
        disconnectInternal(resumeHere = false, preserveReconnect = false)
    }

    fun forgetDevice(deviceId: String) {
        if (_state.value.connectedDeviceId == deviceId ||
            _state.value.connectingDeviceId == deviceId ||
            _state.value.targetDeviceId == deviceId
        ) {
            manualDisconnect = true
            rememberOutput(null)
            reconnectJob?.cancel()
            reconnectJob = null
            disconnectInternal(resumeHere = false, preserveReconnect = false)
        }
        synchronized(lock) {
            savedPhones.remove(deviceId)
            persistSavedPhonesLocked()
        }
        publishDevices()
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    internal fun authenticateReverseV2(
        clientId: String,
        clientFingerprint: String,
        transcriptHash: ByteArray,
        tokenProof: String,
    ): ConnectPairedClient? = synchronized(lock) {
        if (clientId.isBlank() || clientFingerprint.isBlank() || tokenProof.isBlank()) return@synchronized null
        val localDeviceId = DesktopConnectHost.state.value.deviceId
        savedPhones.values.firstOrNull { saved ->
            saved.pairedClientId == null &&
                !saved.requiresRepair &&
                ConnectCrypto.constantTimeEquals(saved.identityFingerprint, clientFingerprint) &&
                ConnectCrypto.verifyTokenProof(
                    ConnectCrypto.deriveReverseToken(saved.token, saved.deviceId, localDeviceId),
                    transcriptHash,
                    ConnectSecureChannel.LABEL_TOKEN_PROOF,
                    tokenProof,
                )
        }?.let {
            ConnectPairedClient(
                clientId = it.deviceId,
                clientName = it.name,
                platform = "android",
                token = it.token,
                identityFingerprint = it.identityFingerprint,
                protocolVersion = ConnectProtocol.VERSION,
            )
        }
    }

    internal fun peerDisconnected() {
        manualDisconnect = true
        rememberOutput(null)
        reconnectJob?.cancel()
    }

    internal fun returnDevice(
        clientId: String,
        advertised: String?,
        reverse: Boolean,
        address: String,
        peerFingerprint: String? = null,
    ): String? =
        synchronized(lock) {
            savedPhones.values.firstOrNull {
                if (reverse) {
                    it.deviceId == clientId
                } else if (advertised != null) {
                    it.deviceId == advertised && (it.pairedClientId == clientId || it.pairedClientId == null)
                } else {
                    it.pairedClientId == clientId ||
                        (!peerFingerprint.isNullOrBlank() &&
                            it.identityFingerprint.isNotBlank() &&
                            ConnectCrypto.constantTimeEquals(it.identityFingerprint, peerFingerprint))
                }
            }?.deviceId
        }

    internal fun rememberReturnRoute(
        clientId: String,
        receiverId: String,
        name: String,
        host: String,
        port: Int,
        pairedToken: String,
        peerFingerprint: String,
        hostDeviceId: String,
    ) {
        if (receiverId.isBlank() || receiverId.length > 128 || port !in 1..65535 || peerFingerprint.isBlank()) return
        val derivedReverse = ConnectCrypto.deriveReverseToken(pairedToken, hostDeviceId, clientId)
        synchronized(lock) {
            val existing = savedPhones[receiverId]
            val route = if (existing != null && existing.pairedClientId == null) {
                if (existing.identityFingerprint.isNotBlank() &&
                    !ConnectCrypto.constantTimeEquals(existing.identityFingerprint, peerFingerprint)
                ) {
                    return
                }
                existing.copy(
                    name = name.ifBlank { existing.name },
                    host = host,
                    port = port,
                    identityFingerprint = peerFingerprint,
                    protocolVersion = ConnectProtocol.VERSION,
                )
            } else if (existing != null && existing.pairedClientId != clientId) {
                return
            } else {
                SavedPhoneDevice(
                    deviceId = receiverId,
                    name = name,
                    host = host,
                    port = port,
                    token = derivedReverse,
                    pairedClientId = clientId,
                    identityFingerprint = peerFingerprint,
                    protocolVersion = ConnectProtocol.VERSION,
                )
            }
            val changed = existing?.copy(lastConnectedMs = 0L) != route.copy(lastConnectedMs = 0L)
            if (changed) {
                savedPhones[receiverId] = route
                persistSavedPhonesLocked()
            }
            val currentDiscovered = discoveredPeers[receiverId]
            if (currentDiscovered == null || currentDiscovered.host != host || currentDiscovered.port != port) {
                discoveredPeers[receiverId] = ConnectDiscoveredPeer(
                    deviceId = receiverId,
                    deviceName = route.name,
                    platform = "android",
                    host = host,
                    port = port,
                    identityFingerprint = peerFingerprint,
                    protocolVersion = ConnectProtocol.VERSION,
                )
            } else if (!changed) {
                return
            }
        }
        publishDevices()
    }

    internal fun refreshPeerReachability() {
        if (!_state.value.connected) probeSavedPhones()
    }

    internal fun onPeerHandoffToPhone(deviceId: String) {
        if (serviceRef == null) return
        if (_state.value.connected || _state.value.connectionState.isInProgress) return
        if (DesktopConnectHost.hasActiveSessions()) return
        scope.launch(Dispatchers.Swing) {
            if (serviceRef?.engine?.playingOrStarting == true) return@launch
            if (_state.value.connected || _state.value.connectionState.isInProgress) return@launch
            if (DesktopConnectHost.hasActiveSessions()) return@launch
            CrossControlLog.record(CrossControlLog.CAT_OWNERSHIP, "Re-attaching to phone after handoff")
            connect(deviceId, isReconnect = true)
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    // ---- Transport commands sent from Desktop UI -> Phone -----------------------

    fun play() = sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_PLAY))
    fun pause() = sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_PAUSE))
    fun togglePlayPause() = sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_TOGGLE_PLAY_PAUSE))
    fun next() = sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_NEXT))
    fun previous() = sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_PREVIOUS))
    fun seek(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        _remote.update { it.copy(positionMs = clamped, anchorMs = System.currentTimeMillis() + it.clockOffsetMs) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SEEK, positionMs = clamped))
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _remote.update { it.copy(volume = clamped) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_VOLUME, volume = clamped))
    }

    fun setRepeat(repeatMode: String) {
        repeatRequestedAtNanos = System.nanoTime()
        _remote.update { it.copy(repeatMode = repeatMode) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_REPEAT, repeatMode = repeatMode))
    }

    fun setShuffle(shuffle: Boolean) {
        shuffleRequestedAtNanos = System.nanoTime()
        _remote.update { it.copy(shuffle = shuffle) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_SHUFFLE, shuffle = shuffle))
    }

    fun setAutoplay(enabled: Boolean) {
        autoplayRequestedAtNanos = System.nanoTime()
        _remote.update { it.copy(autoplay = enabled) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_AUTOPLAY, autoplay = enabled))
    }

    fun setAutomixEnabled(on: Boolean) {
        if (!_remote.value.active) return
        if (on && _remote.value.automix?.available == false) return
        val base = _remote.value.automix ?: ConnectAutomixState()
        val next = base.copy(enabled = on).sanitized()
        automixRequestedAtNanos = System.nanoTime()
        _remote.update { it.copy(automix = next) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_AUTOMIX, automix = next))
    }

    fun loadQueue(tracks: List<ConnectTrack>, index: Int, positionMs: Long = 0L, play: Boolean = true) {
        if (tracks.isEmpty()) return
        sendControl(
            ConnectClientFrame.control(
                action = ConnectProtocol.ACTION_LOAD_QUEUE,
                tracks = tracks.take(ConnectProtocol.MAX_QUEUE_ITEMS),
                index = index.coerceIn(0, tracks.lastIndex),
                positionMs = positionMs.coerceAtLeast(0L),
                play = play,
            ),
        )
    }

    fun jumpTo(videoId: String, index: Int? = null, positionMs: Long = 0L, play: Boolean = true) {
        sendControl(
            ConnectClientFrame.control(
                action = ConnectProtocol.ACTION_JUMP_TO,
                videoId = videoId,
                index = index,
                positionMs = positionMs.coerceAtLeast(0L),
                play = play,
            ),
        )
    }

    fun swapTrackVersion(target: Song) {
        if (!_remote.value.active) return
        sendControl(
            ConnectClientFrame.control(
                action = ConnectProtocol.ACTION_SWAP_VERSION,
                track = target.toConnectTrack(),
                videoId = target.videoId,
                isVideo = target.isVideo,
                positionMs = _remote.value.estimatedPositionMs(),
                play = _remote.value.isPlaying,
            ),
        )
    }

    fun setKaraokeEnabled(on: Boolean) {
        if (!_remote.value.active) return
        if (on && _remote.value.karaoke?.featureEnabled == false) return
        karaokeDebounceJob?.cancel()
        karaokeDebounceJob = null
        val base = _remote.value.karaoke ?: DesktopPlayerSettings.snapshotLocalKaraoke()
        val next = base.copy(
            enabled = on,
            status = if (on) ConnectProtocol.KARAOKE_PREPARING else ConnectProtocol.KARAOKE_OFF,
        ).sanitized()
        karaokeRequestedAtNanos = System.nanoTime()
        _remote.update { it.copy(karaoke = next) }
        sendControl(
            ConnectClientFrame.control(
                action = ConnectProtocol.ACTION_SET_KARAOKE,
                karaoke = next,
            ),
        )
    }

    fun setKaraokeLevel(stem: KaraokeStem, value: Float) {
        if (!_remote.value.active) return
        val clamped = value.coerceIn(0f, 1f)
        val base = _remote.value.karaoke ?: DesktopPlayerSettings.snapshotLocalKaraoke()
        val next = when (stem) {
            KaraokeStem.Vocals -> base.copy(vocals = clamped)
            KaraokeStem.Drums -> base.copy(drums = clamped)
            KaraokeStem.Bass -> base.copy(bass = clamped)
            KaraokeStem.Other -> base.copy(other = clamped)
        }.sanitized()
        karaokeRequestedAtNanos = System.nanoTime()
        _remote.update { it.copy(karaoke = next) }
        karaokeDebounceJob?.cancel()
        karaokeDebounceJob = scope.launch {
            delay(KARAOKE_DEBOUNCE_MS)
            if (!_remote.value.active) return@launch
            sendControl(
                ConnectClientFrame.control(
                    action = ConnectProtocol.ACTION_SET_KARAOKE,
                    karaoke = next,
                ),
            )
        }
    }

    // ---- Internals --------------------------------------------------------------

    private fun disconnectInternal(resumeHere: Boolean, preserveReconnect: Boolean = false, keepOutput: Boolean = false) {
        val generation = ++routeGeneration
        returnOutputFallbackJob?.cancel()
        returnOutputFallbackJob = null
        durationSyncJob?.cancel()
        durationSyncJob = null
        karaokeDebounceJob?.cancel()
        karaokeDebounceJob = null
        val pauseFrame = sessionFrame(ConnectClientFrame.control(ConnectProtocol.ACTION_PAUSE)).copy(clientMs = generation)
        val prevSession = session
        val prevJob = connectionJob
        val prevRemote = _remote.value
        session = null
        connectionJob = null
        activeDevice = null
        currentSessionId = null
        currentSessionEpoch = 0L

        fun clearRoute() {
            if (!keepOutput) _remote.value = PhoneRemotePlaybackState()
            _state.update {
                it.copy(
                    connectedDeviceId = null,
                    connectedName = null,
                    connectingDeviceId = null,
                    targetDeviceId = if (preserveReconnect) it.targetDeviceId else null,
                    connectionState = if (preserveReconnect) it.connectionState else CrossControlConnectionState.DISCONNECTED,
                    failureReason = if (preserveReconnect) it.failureReason else ConnectFailureReason.NONE,
                    reconnectAttempt = if (preserveReconnect) it.reconnectAttempt else 0,
                    error = if (preserveReconnect) it.error else null,
                )
            }
            publishDevices()
        }

        if (resumeHere && prevSession != null) {
            val trackToResume = prevRemote.track?.toDesktopConnectSong()
            val pos = prevRemote.estimatedPositionMs()
            val shouldPlay = prevRemote.isPlaying
            val queueSongs = prevRemote.queue.map { it.toDesktopConnectSong() }
            val handoffKaraoke = prevRemote.karaoke?.sanitized()?.takeIf { it.enabled }
            scope.launch {
                val confirmed = pauseBeforeReturn(prevSession, generation, "handoff_to_pc", pauseFrame)
                CrossControlLog.record(CrossControlLog.CAT_OWNERSHIP, "Return to PC: pause confirmed=$confirmed")
                prevJob?.cancel()
                kotlinx.coroutines.withContext(Dispatchers.Swing) {
                    if (generation != routeGeneration) return@withContext
                    clearRoute()
                    if (!confirmed) {
                        _state.update { it.copy(error = "Phone did not confirm pause.") }
                        return@withContext
                    }
                    val svc = serviceRef
                    if (svc != null && trackToResume != null) {
                        if (queueSongs.isNotEmpty()) {
                            val idx = queueSongs.indexOfFirst { it.videoId == trackToResume.videoId }.coerceAtLeast(0)
                            svc.loadRemoteQueue(
                                tracks = prevRemote.queue,
                                index = idx,
                                positionMs = pos,
                                play = shouldPlay,
                                repeatMode = prevRemote.repeatMode,
                            )
                        } else {
                            svc.engine.load(trackToResume, playWhenReady = shouldPlay, startAtMs = pos)
                        }
                    } else if (shouldPlay) {
                        svc?.play()
                    }
                    if (handoffKaraoke != null) {
                        DesktopPlayerSettings.applyLocalKaraoke(handoffKaraoke)
                    }
                }
            }
        } else {
            clearRoute()
            if (prevSession != null) {
                scope.launch {
                    withTimeoutOrNull(300L) {
                        runCatching { prevSession.close(CloseReason(CloseReason.Codes.NORMAL, "disconnect")) }
                    }
                    prevJob?.cancel()
                }
            } else {
                prevJob?.cancel()
            }
        }
    }

    private suspend fun handleServerFrame(
        device: SavedPhoneDevice,
        frame: ConnectServerFrame,
        isReconnect: Boolean = false,
    ) {
        if (currentSessionEpoch > 0L && frame.sessionEpoch > 0L && frame.sessionEpoch < currentSessionEpoch) {
            return
        }
        when (frame.type) {
            ConnectProtocol.FRAME_PAUSED -> {
                pauseReceipt?.takeIf { it.first == frame.clientMs }?.second?.complete(Unit)
            }
            ConnectProtocol.FRAME_PONG -> {
                val sent = frame.clientMs ?: return
                val now = System.currentTimeMillis()
                val rtt = (now - sent).coerceAtLeast(0L)
                if (rtt < 1_000L) {
                    _remote.update { it.copy(clockOffsetMs = frame.serverMs - (sent + rtt / 2L)) }
                }
            }
            ConnectProtocol.FRAME_ERROR -> {
                if (frame.error != "protocol_incompatible") _state.update { it.copy(error = "Phone could not apply the playback command.") }
                if (frame.error == "protocol_incompatible") {
                    _state.update {
                        it.copy(
                            failureReason = ConnectFailureReason.PROTOCOL_INCOMPATIBLE,
                            error = ConnectFailureReason.PROTOCOL_INCOMPATIBLE.userMessage(device.name),
                        )
                    }
                }
            }
            ConnectProtocol.FRAME_WELCOME -> {
                canReturnOutput = frame.canReturnOutput
                val now = System.currentTimeMillis()
                val offset = if (frame.serverMs > 0L) frame.serverMs - now else 0L
                CrossControlLog.record(CrossControlLog.CAT_OWNERSHIP, "Phone is the selected playback output")
                rememberOutput(device.deviceId)
                val resolvedName = frame.deviceName?.takeIf { it.isNotBlank() } ?: device.name
                currentSessionId = frame.sessionId ?: frame.state?.sessionId
                currentSessionEpoch = maxOf(frame.sessionEpoch, frame.state?.sessionEpoch ?: 0L)
                synchronized(lock) {
                    savedPhones[device.deviceId] = device.copy(name = resolvedName, lastConnectedMs = now)
                    persistSavedPhonesLocked()
                }
                val s = frame.state
                val q = frame.queue
                if (s != null) lastSeq = s.seq
                val queueItems = q?.items.orEmpty()
                val effectiveDur = resolveRemoteDurationMs(
                    track = s?.track,
                    reportedDurationMs = s?.effectiveDurationMs() ?: 0L,
                    queue = queueItems,
                )
                _remote.value = PhoneRemotePlaybackState(
                    active = true,
                    deviceId = device.deviceId,
                    deviceName = resolvedName,
                    track = s?.track,
                    queue = queueItems,
                    queueIndex = s?.queueIndex ?: q?.index ?: -1,
                    isPlaying = s?.isPlaying ?: false,
                    isLoading = s?.isLoading ?: false,
                    buffering = s?.buffering ?: false,
                    positionMs = s?.positionMs ?: 0L,
                    anchorMs = s?.anchorMs ?: now,
                    durationMs = effectiveDur,
                    volume = s?.volume ?: 1f,
                    repeatMode = s?.repeatMode ?: ConnectProtocol.REPEAT_OFF,
                    shuffle = s?.shuffle ?: false,
                    clockOffsetMs = offset,
                    sessionId = currentSessionId,
                    sessionEpoch = currentSessionEpoch,
                    karaoke = s?.karaoke?.sanitized(),
                    autoplay = s?.autoplay,
                    automix = s?.automix?.sanitized(),
                )
                scheduleDurationSyncIfMissing(s?.track?.videoId, effectiveDur)
                _state.update {
                    it.copy(
                        connectedDeviceId = device.deviceId,
                        connectedName = resolvedName,
                        connectingDeviceId = null,
                        targetDeviceId = device.deviceId,
                        connectionState = CrossControlConnectionState.CONNECTED,
                        failureReason = ConnectFailureReason.NONE,
                        reconnectAttempt = 0,
                        error = null,
                    )
                }
                publishDevices()
                CrossControlLog.record(
                    CrossControlLog.CAT_SESSION,
                    "Initial synchronization completed with $resolvedName",
                    sessionId = currentSessionId,
                )

                var handoffKaraoke: ConnectKaraokeState? = null
                val load = kotlinx.coroutines.withContext(Dispatchers.Swing) {
                    val service = serviceRef ?: return@withContext null
                    val localKaraoke = DesktopPlayerSettings.snapshotLocalKaraoke().takeIf { it.enabled }
                    handoffKaraoke = localKaraoke
                    // Stop local karaoke DSP immediately while Phone is the active output.
                    DesktopPlayerSettings.localKaraokeEnabled.value = false
                    DesktopPlayerSettings.localKaraokeStatus.value = KaraokeStatus.Off
                    val local = service.liveQueue.value
                    val current = local.current
                    val playing = service.engine.playingOrStarting
                    if (isReconnect || (!playing && s?.track != null && !frame.controlsPeer)) return@withContext null
                    val playable = local.songs.withIndex().filter { it.value.localPath == null && it.value.localUri == null }
                    val index = playable.indexOfFirst { it.index == local.index }
                    if (index < 0 || current == null) {
                        if (playing) {
                            disconnect(false)
                            _state.update { it.copy(error = "This local file cannot be played on the phone.") }
                        }
                        return@withContext null
                    }
                    val start = (index - 10).coerceAtLeast(0)
                    val tracks = playable.drop(start).take(ConnectProtocol.MAX_QUEUE_ITEMS).map { it.value.toConnectTrack() }
                    val position = service.engine.state.value.positionMs.coerceAtLeast(0L)
                    service.engine.pause()
                    val kToSend = if (playing && localKaraoke != null) {
                        localKaraoke.copy(status = ConnectProtocol.KARAOKE_PREPARING).sanitized().also {
                            karaokeRequestedAtNanos = System.nanoTime()
                            _remote.update { prev -> prev.copy(karaoke = it) }
                        }
                    } else null
                    ConnectClientFrame.control(
                        action = ConnectProtocol.ACTION_LOAD_QUEUE, tracks = tracks, index = index - start,
                        positionMs = position, play = playing, repeatMode = service.repeatState.value,
                        shuffle = service.shuffleState.value,
                        autoplay = service.autoplayState.value,
                        karaoke = kToSend,
                    )
                }
                if (load != null) {
                    val stopped = withTimeoutOrNull(1500L) {
                        while (serviceRef?.engine?.let { it.playingOrStarting || it.state.value.isPlaying } == true) delay(20L)
                        true
                    } == true
                    if (stopped) sendFrame(load) else {
                        disconnect(false)
                        _state.update { it.copy(error = "PC did not confirm pause. Playback stayed on this output.") }
                    }
                } else if (!isReconnect && frame.controlsPeer && session != null) {
                    val claimKaraoke = handoffKaraoke?.copy(status = ConnectProtocol.KARAOKE_PREPARING)?.sanitized()
                    if (claimKaraoke != null) {
                        karaokeRequestedAtNanos = System.nanoTime()
                        _remote.update { prev -> prev.copy(karaoke = claimKaraoke) }
                    }
                    sendFrame(ConnectClientFrame.control(ConnectProtocol.ACTION_CLAIM_OUTPUT, karaoke = claimKaraoke))
                }
            }
            ConnectProtocol.FRAME_QUEUE -> {
                val q = frame.queue ?: return
                _remote.update { prev ->
                    val resolvedDur = resolveRemoteDurationMs(
                        track = prev.track,
                        reportedDurationMs = prev.durationMs,
                        queue = q.items,
                        previous = prev,
                    )
                    prev.copy(queue = q.items, queueIndex = q.index, durationMs = resolvedDur)
                }
            }
            ConnectProtocol.FRAME_STATE -> {
                val s = frame.state ?: return
                if (s.seq > 0L && s.seq < lastSeq) return
                if (s.seq > 0L) lastSeq = s.seq
                val effectiveDur = s.effectiveDurationMs()
                var resolvedForSync = 0L
                _remote.update { prev ->
                    val preservedDur = resolveRemoteDurationMs(
                        track = s.track,
                        reportedDurationMs = effectiveDur,
                        queue = prev.queue,
                        previous = prev,
                    )
                    resolvedForSync = preservedDur
                    val nowNs = System.nanoTime()
                    prev.copy(
                        track = s.track,
                        queueIndex = s.queueIndex,
                        isPlaying = s.isPlaying,
                        isLoading = s.isLoading,
                        buffering = s.buffering,
                        positionMs = s.positionMs,
                        anchorMs = s.anchorMs,
                        durationMs = preservedDur,
                        volume = s.volume,
                        repeatMode = if (nowNs - repeatRequestedAtNanos >= MODE_GRACE_NS) s.repeatMode else prev.repeatMode,
                        shuffle = if (nowNs - shuffleRequestedAtNanos >= MODE_GRACE_NS) s.shuffle else prev.shuffle,
                        autoplay = if (nowNs - autoplayRequestedAtNanos >= MODE_GRACE_NS) s.autoplay else prev.autoplay,
                        automix = if (nowNs - automixRequestedAtNanos >= MODE_GRACE_NS) s.automix?.sanitized() else prev.automix,
                        karaoke = if (nowNs - karaokeRequestedAtNanos >= KARAOKE_GRACE_NS) {
                            s.karaoke?.sanitized()
                        } else {
                            prev.karaoke
                        },
                    )
                }
                scheduleDurationSyncIfMissing(s.track?.videoId, resolvedForSync)
            }
        }
    }

    private fun resolveRemoteDurationMs(
        track: ConnectTrack?,
        reportedDurationMs: Long,
        queue: List<ConnectTrack>,
        previous: PhoneRemotePlaybackState? = null,
    ): Long {
        if (reportedDurationMs > 0L) return reportedDurationMs
        val videoId = track?.videoId?.takeIf { it.isNotBlank() } ?: return 0L
        track.durationMs?.takeIf { it > 0L }?.let { return it }
        if (previous != null && previous.track?.videoId == videoId && previous.durationMs > 0L) {
            return previous.durationMs
        }
        queue.firstOrNull { it.videoId == videoId }?.durationMs?.takeIf { it > 0L }?.let { return it }
        val localQueue = serviceRef?.liveQueue?.value?.songs
        localQueue?.firstOrNull { it.videoId == videoId }?.toConnectTrack()?.durationMs?.takeIf { it > 0L }?.let { return it }
        return 0L
    }

    private fun scheduleDurationSyncIfMissing(videoId: String?, durationMs: Long) {
        if (videoId.isNullOrBlank() || durationMs > 0L) {
            durationSyncJob?.cancel()
            durationSyncJob = null
            return
        }
        if (durationSyncJob?.isActive == true) return
        val generation = routeGeneration
        durationSyncJob = scope.launch {
            repeat(4) {
                delay(1_000L)
                if (routeGeneration != generation) return@launch
                val current = _remote.value
                if (!current.active || current.track?.videoId != videoId || current.effectiveDurationMs() > 0L) {
                    return@launch
                }
                sendFrame(ConnectClientFrame.sync())
            }
        }
    }

    // Only the serialized probe modifies this set. A peer coming online after retry exhaustion
    // gets one recovery attempt, even if the controller window stayed open.
    private val reachablePeers = mutableSetOf<String>()
    private val probing = java.util.concurrent.atomic.AtomicBoolean()

    private fun probeSavedPhones() {
        val snapshot = synchronized(lock) { savedPhones.values.toList() }
        if (snapshot.isEmpty() || !probing.compareAndSet(false, true)) return
        scope.launch {
            for (saved in snapshot) {
                if (saved.requiresRepair) continue
                val online = runCatching {
                    val res = kotlinx.coroutines.withTimeout(3500L) { httpClient.get("http://${saved.host}:${saved.port}/connect/info") }
                    if (res.status.isSuccess()) {
                        val info = json.decodeFromString<ConnectHostInfo>(res.bodyAsText())
                        if (info.deviceId != saved.deviceId) return@runCatching false
                        if (info.protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION) return@runCatching false
                        val fp = ConnectPairLink.normalizeFingerprint(info.identityFingerprint).orEmpty()
                        if (fp.isNotBlank() && saved.identityFingerprint.isNotBlank() &&
                            !ConnectCrypto.constantTimeEquals(fp, saved.identityFingerprint)
                        ) {
                            return@runCatching false
                        }
                        onPeerDiscovered(
                            ConnectDiscoveredPeer(
                                deviceId = info.deviceId,
                                deviceName = info.deviceName.ifBlank { saved.name },
                                platform = info.platform,
                                host = saved.host,
                                port = saved.port,
                                identityFingerprint = fp,
                                protocolVersion = info.protocolVersion,
                            ),
                        )
                        true
                    } else false
                }.getOrDefault(false)
                if (!online) reachablePeers.remove(saved.deviceId)
                else if (reachablePeers.add(saved.deviceId)) {
                    kotlinx.coroutines.withContext(Dispatchers.Swing) { restoreOutput(saved.deviceId) }
                }
            }
        }.invokeOnCompletion { probing.set(false) }
    }

    fun selectLocalOutput() {
        if (session == null) {
            takeLocalOwnership()
            return
        }
        val remoteId = _remote.value.deviceId
        if (!canReturnOutput || (remoteId != null && DesktopConnectHost.hasActiveSessionFor(remoteId))) {
            CrossControlLog.record(
                CrossControlLog.CAT_OWNERSHIP,
                "Switching to PC via direct local resume (canReturnOutput=$canReturnOutput)",
            )
            disconnect(resumeHere = true)
            return
        }
        val targetGeneration = routeGeneration
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_PLAY_ON_CONTROLLER))
        returnOutputFallbackJob?.cancel()
        returnOutputFallbackJob = scope.launch {
            delay(RETURN_OUTPUT_FALLBACK_MS)
            if (routeGeneration == targetGeneration && _remote.value.active) {
                CrossControlLog.record(
                    CrossControlLog.CAT_OWNERSHIP,
                    "Phone did not establish return controller in time; falling back to local resume",
                )
                kotlinx.coroutines.withContext(Dispatchers.Swing) {
                    if (routeGeneration == targetGeneration && _remote.value.active) {
                        disconnect(resumeHere = true)
                    }
                }
            }
        }
    }

    private fun sendControl(frame: ConnectClientFrame) {
        val active = session ?: run {
            if (frame.type == ConnectProtocol.FRAME_CONTROL) _state.update { it.copy(error = "Phone is unreachable. Reconnect or disconnect in Cross Control settings.") }
            return
        }
        scope.launch { sendRaw(active, frame) }
    }

    private suspend fun pauseBeforeReturn(
        socket: ConnectSecureChannel.SecureSession,
        generation: Long,
        reason: String,
        pause: ConnectClientFrame,
    ): Boolean {
        val receipt = kotlinx.coroutines.CompletableDeferred<Unit>()
        pauseReceipt = generation to receipt
        return try {
            com.music.bitchord.data.connect.confirmHandoff(
                pauseAndFlush = {
                    socket.sendEncrypted(json.encodeToString(pause))
                    socket.raw.flush()
                    receipt.await()
                },
                close = { socket.close(CloseReason(CloseReason.Codes.NORMAL, reason)) },
            )
        } finally {
            if (pauseReceipt?.first == generation) pauseReceipt = null
        }
    }

    private suspend fun sendFrame(frame: ConnectClientFrame) {
        val active = session ?: return
        sendRaw(active, frame)
    }

    private fun sessionFrame(frame: ConnectClientFrame): ConnectClientFrame =
        if (frame.type != ConnectProtocol.FRAME_CONTROL) frame else frame.copy(
            sessionId = currentSessionId,
            sessionEpoch = currentSessionEpoch.takeIf { it > 0L },
            commandId = frame.commandId ?: java.util.UUID.randomUUID().toString(),
        )

    private suspend fun sendRaw(target: ConnectSecureChannel.SecureSession, frame: ConnectClientFrame) {
        if (session !== target) return
        com.music.bitchord.data.connect.sendOnSession(
            send = { target.sendEncrypted(json.encodeToString(sessionFrame(frame))) },
            onFailure = { error ->
                CrossControlLog.record(CrossControlLog.CAT_CONNECTION, "Send failed: ${error.javaClass.simpleName}", currentSessionId)
                target.raw.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            },
        )
    }

    private fun publishDevices() {
        val st = _state.value
        fun deviceConnectionState(id: String): Pair<CrossControlConnectionState, ConnectFailureReason> = when {
            st.connectedDeviceId == id -> CrossControlConnectionState.CONNECTED to ConnectFailureReason.NONE
            st.targetDeviceId == id -> st.connectionState to st.failureReason
            st.connectingDeviceId == id -> CrossControlConnectionState.CONNECTING to ConnectFailureReason.NONE
            else -> CrossControlConnectionState.DISCONNECTED to ConnectFailureReason.NONE
        }
        val merged = synchronized(lock) {
            val byId = LinkedHashMap<String, PhoneConnectDevice>()
            for (d in discoveredPeers.values) {
                val saved = savedPhones[d.deviceId]
                val (connState, failReason) = deviceConnectionState(d.deviceId)
                val fp = saved?.identityFingerprint?.takeIf { it.isNotBlank() } ?: d.identityFingerprint
                byId[d.deviceId] = PhoneConnectDevice(
                    id = d.deviceId,
                    name = d.deviceName,
                    host = d.host,
                    port = d.port,
                    paired = saved != null,
                    online = true,
                    connecting = connState.isInProgress,
                    connected = connState == CrossControlConnectionState.CONNECTED,
                    connectionState = connState,
                    failureReason = failReason,
                    requiresRepair = saved?.requiresRepair == true,
                    shortFingerprint = if (fp.isNotBlank()) ConnectCrypto.formatShortFingerprint(fp) else "",
                )
            }
            for (s in savedPhones.values) {
                if (s.deviceId !in byId) {
                    val (connState, failReason) = deviceConnectionState(s.deviceId)
                    byId[s.deviceId] = PhoneConnectDevice(
                        id = s.deviceId,
                        name = s.name,
                        host = s.host,
                        port = s.port,
                        paired = true,
                        online = connState == CrossControlConnectionState.CONNECTED,
                        connecting = connState.isInProgress,
                        connected = connState == CrossControlConnectionState.CONNECTED,
                        connectionState = connState,
                        failureReason = failReason,
                        requiresRepair = s.requiresRepair,
                        shortFingerprint = if (s.identityFingerprint.isNotBlank()) {
                            ConnectCrypto.formatShortFingerprint(s.identityFingerprint)
                        } else "",
                    )
                }
            }
            byId.values.sortedWith(
                compareByDescending<PhoneConnectDevice> { it.connected }
                    .thenByDescending { it.online }
                    .thenByDescending { it.paired }
                    .thenBy { it.name.lowercase() },
            )
        }
        _state.update { it.copy(devices = merged) }
    }

    private fun loadSavedPhones() {
        val raw = secrets.getOrMigrate(persistence.preferences, KEY_SAVED_PHONES)?.trim().orEmpty()
        if (raw.isEmpty()) return
        val list = runCatching { json.decodeFromString<List<SavedPhoneDevice>>(raw) }.getOrDefault(emptyList())
        synchronized(lock) {
            savedPhones.clear()
            list.forEach { savedPhones[it.deviceId] = it }
        }
    }

    private fun persistSavedPhonesLocked() {
        runCatching {
            secrets.putString(KEY_SAVED_PHONES, json.encodeToString(savedPhones.values.toList()))
        }
    }
}

internal fun PhoneRemotePlaybackState.toVideoClockState(
    seeks: Int,
    nowMs: Long = System.currentTimeMillis(),
    nowNanos: Long = System.nanoTime(),
): DesktopPlaybackState = DesktopPlaybackState(
    song = track?.toDesktopConnectSong(),
    isPlaying = isPlaying,
    volume = volume,
    isLoading = isLoading,
    positionMs = estimatedPositionMs(nowMs),
    positionSampledAtNanos = nowNanos,
    seeks = seeks,
    awaitingAudio = isLoading || buffering,
    durationMs = effectiveDurationMs(),
)
