package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectApiError
import com.music.bitchord.data.connect.ConnectClientFrame
import com.music.bitchord.data.connect.ConnectFailureReason
import com.music.bitchord.data.connect.ConnectHostInfo
import com.music.bitchord.data.connect.ConnectPairRequest
import com.music.bitchord.data.connect.ConnectPairResponse
import com.music.bitchord.data.connect.ConnectPlaybackState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectQueueState
import com.music.bitchord.data.connect.ConnectServerFrame
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.connect.CrossControlConnectionState
import com.music.bitchord.data.connect.CrossControlLog
import com.music.bitchord.data.model.Song
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
)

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
    @Volatile private var canReturnOutput = false
    private val sendMutex = Mutex()
    @Volatile private var session: DefaultClientWebSocketSession? = null
    private var connectionJob: Job? = null
    private var reconnectJob: Job? = null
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
        synchronized(lock) {
            discoveredPeers[peer.deviceId] = peer
            savedPhones[peer.deviceId]?.let { existing ->
                if (existing.host != peer.host || existing.port != peer.port || existing.name != peer.deviceName) {
                    savedPhones[peer.deviceId] = existing.copy(
                        host = peer.host,
                        port = peer.port,
                        name = peer.deviceName,
                    )
                    persistSavedPhonesLocked()
                }
            }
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

    fun pairWithPrompt(host: String, port: Int, nameHint: String? = null) {
        pairInternal(host, port, pin = "", mode = ConnectProtocol.PAIR_MODE_PROMPT, nameHint = nameHint)
    }

    fun pairWithPin(host: String, port: Int, pin: String, nameHint: String? = null) {
        pairInternal(host, port, pin = pin.filter(Char::isDigit), mode = ConnectProtocol.PAIR_MODE_PIN, nameHint = nameHint)
    }

    private fun pairInternal(host: String, port: Int, pin: String, mode: String, nameHint: String?) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty() || port !in 1..65535) {
            _state.update { it.copy(error = "Invalid phone host or port.") }
            return
        }
        _state.update { it.copy(pairing = true, error = null) }
        scope.launch {
            val hostSnap = DesktopConnectHost.state.value
            val req = ConnectPairRequest(
                pin = pin,
                clientId = hostSnap.deviceId,
                clientName = hostSnap.deviceName.ifBlank { "BitChord PC" },
                platform = "pc",
                mode = mode,
                clientPort = hostSnap.port,
            )
            val result = runCatching {
                val res = httpClient.post("http://$cleanHost:$port/connect/pair") {
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(req))
                }
                val text = res.bodyAsText()
                if (!res.status.isSuccess()) {
                    val apiErr = runCatching { json.decodeFromString<ConnectApiError>(text) }.getOrNull()
                    throw IllegalStateException(
                        apiErr?.message?.takeIf { it.isNotBlank() }
                            ?: "Pairing rejected (HTTP ${res.status.value})",
                    )
                }
                val paired = json.decodeFromString<ConnectPairResponse>(text)
                SavedPhoneDevice(
                    deviceId = paired.deviceId,
                    name = paired.deviceName.ifBlank { nameHint ?: cleanHost },
                    host = cleanHost,
                    port = port,
                    token = paired.token,
                    lastConnectedMs = System.currentTimeMillis(),
                )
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
                _state.update { it.copy(pairing = false, error = err.message ?: "Pairing failed") }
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
        val saved = synchronized(lock) {
            val base = savedPhones[deviceId] ?: return
            val live = discoveredPeers[deviceId]
            if (live != null && (live.host != base.host || live.port != base.port || live.deviceName != base.name)) {
                val updated = base.copy(host = live.host, port = live.port, name = live.deviceName)
                savedPhones[deviceId] = updated
                persistSavedPhonesLocked()
                updated
            } else {
                base
            }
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
            "${if (isReconnect) "Reconnecting (attempt $reconnectAttempt)" else "Connecting"} to ${saved.name} (${saved.host}:${saved.port})",
        )

        // Do NOT pause local desktop playback before FRAME_WELCOME confirms connection & handoff.
        connectionJob = scope.launch {
            var disconnectError: String? = null
            var failureReason = ConnectFailureReason.NONE
            var unauthorized = false
            var wasConnected = false
            try {
                _state.update {
                    if (connectionGeneration == routeGeneration && !isReconnect) {
                        it.copy(connectionState = CrossControlConnectionState.AUTHENTICATING)
                    } else it
                }
                publishDevices()
                httpClient.webSocket(
                    urlString = "ws://${saved.host}:${saved.port}/connect/ws",
                    request = {
                        header(HttpHeaders.Authorization, "Bearer ${saved.token}")
                        val receiver = DesktopConnectHost.state.value
                        if (receiver.running && receiver.deviceId.isNotBlank() && receiver.port in 1..65535) {
                            header("X-BitChord-Receiver-Id", receiver.deviceId)
                            header("X-BitChord-Receiver-Port", receiver.port.toString())
                        }
                    },
                ) {
                    session = this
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
                                    "Heartbeat timeout (${elapsedNs / 1_000_000_000L}s) for ${saved.name}",
                                    sessionId = currentSessionId,
                                )
                                runCatching {
                                    close(CloseReason(CloseReason.Codes.GOING_AWAY, "heartbeat_timeout"))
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
                        for (frame in incoming) {
                            if (frame !is Frame.Text) continue
                            lastServerActivityNanos = System.nanoTime()
                            val serverFrame = runCatching {
                                json.decodeFromString<ConnectServerFrame>(frame.readText())
                            }.getOrNull() ?: continue
                            if (connectionGeneration != routeGeneration && serverFrame.type != ConnectProtocol.FRAME_PAUSED) continue
                            if (serverFrame.type == ConnectProtocol.FRAME_WELCOME) {
                                wasConnected = true
                            }
                            handleServerFrame(
                                device = saved,
                                frame = serverFrame,
                                isReconnect = isReconnect,
                            )
                        }
                        val reason = closeReason.await()
                        if (reason?.message == "settings_disconnect" && connectionGeneration == routeGeneration) {
                            PhoneConnectController.peerDisconnected()
                            manualDisconnect = true
                        } else if (reason?.code == CloseReason.Codes.VIOLATED_POLICY.code) {
                            unauthorized = true
                            failureReason = ConnectFailureReason.AUTH_FAILED
                            disconnectError = "Device was unpaired on Phone. Pair again."
                            CrossControlLog.record(CrossControlLog.CAT_AUTH, "Session rejected (unpaired)", sessionId = currentSessionId)
                        } else if (!manualDisconnect && reason?.message == "heartbeat_timeout") {
                            failureReason = ConnectFailureReason.TIMEOUT
                            disconnectError = failureReason.userMessage(saved.name)
                        } else if (!manualDisconnect) {
                            failureReason = ConnectFailureReason.APP_CLOSED
                            disconnectError = failureReason.userMessage(saved.name)
                        }
                    } finally {
                        pingJob.cancel()
                        if (session === this) session = null
                    }
                }
            } catch (_: CancellationException) {
                if (connectionGeneration != routeGeneration) return@launch
                failureReason = ConnectFailureReason.NETWORK_UNREACHABLE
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
                    val shouldReconnect = !manualDisconnect && !unauthorized && _autoReconnect.value &&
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

    // Derive a distinct bearer for the return connection from the original pairing secret.
    private fun reverseToken(token: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(("BitChord reverse route v1/" + token).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    internal fun reverseClient(token: String): ConnectPairedClient? = synchronized(lock) {
        savedPhones.values.firstOrNull { it.pairedClientId == null &&
            java.security.MessageDigest.isEqual(reverseToken(it.token).toByteArray(), token.toByteArray())
        }?.let { ConnectPairedClient(it.deviceId, it.name, "android", token) }
    }

    internal fun peerDisconnected() {
        manualDisconnect = true
        rememberOutput(null)
        reconnectJob?.cancel()
    }

    internal fun returnDevice(clientId: String, advertised: String?, reverse: Boolean, address: String): String? =
        synchronized(lock) {
            savedPhones.values.firstOrNull {
                if (reverse) {
                    it.deviceId == clientId
                } else if (advertised != null) {
                    it.deviceId == advertised && (it.pairedClientId == clientId || it.pairedClientId == null)
                } else {
                    it.pairedClientId == clientId
                }
            }?.deviceId
        }

    internal fun rememberReturnRoute(clientId: String, id: String, name: String, host: String, port: Int, token: String) {
        if (id.isBlank() || id.length > 128 || port !in 1..65535) return
        synchronized(lock) {
            val existing = savedPhones[id]
            val route = if (existing != null && existing.pairedClientId == null) {
                existing.copy(name = name.ifBlank { existing.name }, host = host, port = port)
            } else if (existing != null && existing.pairedClientId != clientId) {
                return
            } else {
                SavedPhoneDevice(id, name, host, port, reverseToken(token), pairedClientId = clientId)
            }
            if (existing?.copy(lastConnectedMs = 0L) == route.copy(lastConnectedMs = 0L)) return
            savedPhones[id] = route
            persistSavedPhonesLocked()
        }
        publishDevices()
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
        _remote.update { it.copy(positionMs = clamped, anchorMs = System.currentTimeMillis()) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SEEK, positionMs = clamped))
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _remote.update { it.copy(volume = clamped) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_VOLUME, volume = clamped))
    }

    fun setRepeat(repeatMode: String) {
        _remote.update { it.copy(repeatMode = repeatMode) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_REPEAT, repeatMode = repeatMode))
    }

    fun setShuffle(shuffle: Boolean) {
        _remote.update { it.copy(shuffle = shuffle) }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_SHUFFLE, shuffle = shuffle))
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

    // ---- Internals --------------------------------------------------------------

    private fun disconnectInternal(resumeHere: Boolean, preserveReconnect: Boolean = false, keepOutput: Boolean = false) {
        val generation = ++routeGeneration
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
                val effectiveDur = s?.effectiveDurationMs() ?: 0L
                _remote.value = PhoneRemotePlaybackState(
                    active = true,
                    deviceId = device.deviceId,
                    deviceName = resolvedName,
                    track = s?.track,
                    queue = q?.items.orEmpty(),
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
                )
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

                val load = kotlinx.coroutines.withContext(Dispatchers.Swing) {
                    val service = serviceRef ?: return@withContext null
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
                    ConnectClientFrame.control(
                        action = ConnectProtocol.ACTION_LOAD_QUEUE, tracks = tracks, index = index - start,
                        positionMs = position, play = playing, repeatMode = service.repeatState.value,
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
                    sendFrame(ConnectClientFrame.control(ConnectProtocol.ACTION_CLAIM_OUTPUT))
                }
            }
            ConnectProtocol.FRAME_QUEUE -> {
                val q = frame.queue ?: return
                _remote.update {
                    it.copy(queue = q.items, queueIndex = q.index)
                }
            }
            ConnectProtocol.FRAME_STATE -> {
                val s = frame.state ?: return
                if (s.seq > 0L && s.seq < lastSeq) return
                if (s.seq > 0L) lastSeq = s.seq
                val effectiveDur = s.effectiveDurationMs()
                _remote.update { prev ->
                    val preservedDur = effectiveDur.takeIf { it > 0L }
                        ?: if (prev.track?.videoId == s.track?.videoId) prev.durationMs else 0L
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
                        repeatMode = s.repeatMode,
                        shuffle = s.shuffle,
                    )
                }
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
                val online = runCatching {
                    val res = kotlinx.coroutines.withTimeout(3500L) { httpClient.get("http://${saved.host}:${saved.port}/connect/info") }
                    if (res.status.isSuccess()) {
                        val info = json.decodeFromString<ConnectHostInfo>(res.bodyAsText())
                        if (info.deviceId != saved.deviceId) return@runCatching false
                        onPeerDiscovered(
                            ConnectDiscoveredPeer(
                                deviceId = info.deviceId,
                                deviceName = info.deviceName.ifBlank { saved.name },
                                platform = info.platform,
                                host = saved.host,
                                port = saved.port,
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
        if (session == null) { _state.update { it.copy(error = "Reconnect to the phone or disconnect in Cross Control settings.") }; return }
        if (!canReturnOutput) {
            _state.update { it.copy(error = "Enable Cross Control on both updated devices to move playback here.") }
            return
        }
        sendControl(ConnectClientFrame.control(ConnectProtocol.ACTION_PLAY_ON_CONTROLLER))
    }

    private fun sendControl(frame: ConnectClientFrame) {
        val active = session ?: run {
            if (frame.type == ConnectProtocol.FRAME_CONTROL) _state.update { it.copy(error = "Phone is unreachable. Reconnect or disconnect in Cross Control settings.") }
            return
        }
        scope.launch { sendRaw(active, frame) }
    }

    private suspend fun pauseBeforeReturn(socket: DefaultClientWebSocketSession, generation: Long, reason: String, pause: ConnectClientFrame): Boolean {
        val receipt = kotlinx.coroutines.CompletableDeferred<Unit>()
        pauseReceipt = generation to receipt
        return try {
            com.music.bitchord.data.connect.confirmHandoff(
                pauseAndFlush = {
                    sendMutex.withLock {
                        socket.send(Frame.Text(json.encodeToString(pause)))
                        socket.flush()
                    }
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

    private suspend fun sendRaw(target: DefaultClientWebSocketSession, frame: ConnectClientFrame) {
        sendMutex.withLock {
            if (session !== target) return
            com.music.bitchord.data.connect.sendOnSession(
                send = { target.send(Frame.Text(json.encodeToString(sessionFrame(frame)))) },
                onFailure = { error ->
                    CrossControlLog.record(CrossControlLog.CAT_CONNECTION, "Send failed: ${error.javaClass.simpleName}", currentSessionId)
                    target.coroutineContext[kotlinx.coroutines.Job]?.cancel()
                },
            )
        }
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
        val raw = persistence.string(KEY_SAVED_PHONES, "").trim()
        if (raw.isEmpty()) return
        val list = runCatching { json.decodeFromString<List<SavedPhoneDevice>>(raw) }.getOrDefault(emptyList())
        synchronized(lock) {
            savedPhones.clear()
            list.forEach { savedPhones[it.deviceId] = it }
        }
    }

    private fun persistSavedPhonesLocked() {
        runCatching {
            persistence.saveString(KEY_SAVED_PHONES, json.encodeToString(savedPhones.values.toList()))
        }
    }
}
