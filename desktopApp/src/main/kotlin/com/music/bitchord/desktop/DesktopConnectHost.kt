package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectApiError
import com.music.bitchord.data.connect.ConnectAutomixState
import com.music.bitchord.data.connect.ConnectClientFrame
import com.music.bitchord.data.connect.ConnectCrypto
import com.music.bitchord.data.connect.ConnectDiscoveryPacket
import com.music.bitchord.data.connect.ConnectHostInfo
import com.music.bitchord.data.connect.ConnectKaraokeState
import com.music.bitchord.data.connect.ConnectPairLink
import com.music.bitchord.data.connect.ConnectPlaybackState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectQueueState
import com.music.bitchord.data.connect.ConnectSecureChannel
import com.music.bitchord.data.connect.ConnectServerFrame
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.connect.ConnectV2AuthResponse
import com.music.bitchord.data.connect.CrossControlLog
import com.music.bitchord.data.connect.PairingGuard
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.BindException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

@Serializable
internal data class ConnectPairedClient(
    val clientId: String,
    val clientName: String,
    val platform: String = "android",
    val token: String,
    val pairedAtMs: Long = System.currentTimeMillis(),
    val identityFingerprint: String = "",
    val protocolVersion: Int = 1,
) {
    val requiresRepair: Boolean
        get() = protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION || identityFingerprint.isBlank()
}

internal data class ConnectConnectedClient(
    val sessionId: String,
    val clientId: String,
    val clientName: String,
    val remoteAddress: String,
    val connectedAtMs: Long,
    val receiverId: String? = null,
)

internal data class ConnectPendingPairRequest(
    val requestId: String,
    val clientId: String,
    val clientName: String,
    val platform: String,
    val remoteAddress: String,
    val requestedAtMs: Long = System.currentTimeMillis(),
    val clientFingerprint: String = "",
)

internal data class ConnectDiscoveredPeer(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val host: String,
    val port: Int,
    val identityFingerprint: String = "",
    val protocolVersion: Int = ConnectProtocol.VERSION,
)

/** Bridge from incoming LAN remote commands to the desktop playback engine/service. */
internal interface ConnectPlaybackDelegate {
    fun currentPlaybackState(): ConnectPlaybackState
    suspend fun awaitPlaybackReady() {}
    fun pauseComplete(): Boolean = !currentPlaybackState().isPlaying
    fun currentQueueState(): ConnectQueueState
    fun play()
    fun pause()
    fun togglePlayPause()
    fun seek(positionMs: Long)
    fun next()
    fun previous()
    fun setVolume(volume: Float)
    fun setRepeat(repeatMode: String)
    fun setShuffle(shuffle: Boolean)
    fun loadQueue(
        tracks: List<ConnectTrack>,
        index: Int,
        positionMs: Long,
        play: Boolean,
        repeatMode: String?,
        karaoke: ConnectKaraokeState? = null,
    )
    fun updateUpcoming(tracks: List<ConnectTrack>)
    fun jumpTo(videoId: String, index: Int?, positionMs: Long, play: Boolean)
    fun swapVersion(track: ConnectTrack?, isVideo: Boolean?) {}
    fun setKaraoke(karaoke: ConnectKaraokeState) {}
    fun setAutoplay(enabled: Boolean) {}
    fun setAutomix(enabled: Boolean) {}
}

/**
 * Embedded HTTP + WebSocket server that exposes BitChord Desktop as a Spotify Connect-style
 * LAN playback receiver for BitChord Android.
 */
internal class DesktopConnectServer(
    private val deviceId: String,
    initialDeviceName: String,
    private val appVersion: String,
    private val preferredPort: Int = ConnectProtocol.DEFAULT_PORT,
    private val enableMdns: Boolean = true,
    initialPin: String? = null,
    private val onPinChanged: (String) -> Unit = {},
    initialPairedClients: List<ConnectPairedClient> = emptyList(),
    private val onPairedClientsChanged: (List<ConnectPairedClient>) -> Unit = {},
    private val onPeerDiscovered: (ConnectDiscoveredPeer) -> Unit = {},
    private val onPeerLost: (String) -> Unit = {},
    private val delegate: ConnectPlaybackDelegate,
    private val controlledDeviceId: () -> String? = { PhoneConnectController.remote.value.let { if (it.active) it.deviceId else null } },
    private val identity: ConnectCrypto.IdentityKeyPair = ConnectCrypto.IdentityKeyPair.generate(),
    private val autoRotatePinOnPair: () -> Boolean = { true },
    private val onPeerHandoffToPhone: (String) -> Unit = { PhoneConnectController.onPeerHandoffToPhone(it) },
    private val onReleaseRemoteControl: () -> Unit = { PhoneConnectController.takeLocalOwnership() },
) {
    data class Snapshot(
        val running: Boolean = false,
        val port: Int = ConnectProtocol.DEFAULT_PORT,
        val deviceId: String = "",
        val deviceName: String = "",
        val pin: String = "",
        val identityFingerprint: String = "",
        val shortFingerprint: String = "",
        val addresses: List<String> = emptyList(),
        val mdnsActive: Boolean = false,
        val pairedClients: List<ConnectPairedClient> = emptyList(),
        val connectedClients: List<ConnectConnectedClient> = emptyList(),
        val error: String? = null,
    ) {
        val primaryAddress: String? get() = addresses.firstOrNull()
        val pairLink: String?
            get() = primaryAddress?.let { host ->
                ConnectPairLink(
                    host = host,
                    port = port,
                    pin = pin,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    fingerprint = identityFingerprint.takeIf { it.isNotBlank() },
                ).toUriString()
            }
    }

    private class ActiveSession(
        val returnDeviceId: String?,
        val handoff: com.music.bitchord.data.connect.IncomingOutputHandoff = com.music.bitchord.data.connect.IncomingOutputHandoff(),
        val info: ConnectConnectedClient,
        val sessionEpoch: Long,
        val secureSession: ConnectSecureChannel.SecureSession,
        private val recentCommandIds: LinkedHashSet<String> = LinkedHashSet(),
    ) {
        @Volatile var pausedForHandoff: Boolean = false

        fun markCommandSeen(commandId: String?): Boolean {
            if (commandId.isNullOrBlank()) return true
            synchronized(recentCommandIds) {
                if (!recentCommandIds.add(commandId)) return false
                if (recentCommandIds.size > 64) {
                    val first = recentCommandIds.firstOrNull()
                    if (first != null) recentCommandIds.remove(first)
                }
                return true
            }
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pairedLock = Any()
    private val paired = LinkedHashMap<String, ConnectPairedClient>().apply {
        initialPairedClients.forEach { put(it.clientId, it) }
    }
    private val sessions = ConcurrentHashMap<String, ActiveSession>()
    private val pairingGuard = PairingGuard(onGlobalLockout = {
        CrossControlLog.record(CrossControlLog.CAT_AUTH, "Global pairing failure threshold reached; rotating PIN")
        rotatePin()
    })
    private val pendingApprovals = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val stateSeq = AtomicLong(0L)
    private val queueSeq = AtomicLong(0L)
    private val sessionEpochCounter = AtomicLong(0L)

    @Volatile private var deviceName: String = initialDeviceName.ifBlank { defaultDesktopDeviceName() }
    @Volatile private var currentPin: String = normalizePin(initialPin) ?: generateRandomPin()
    @Volatile private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    @Volatile private var boundPort: Int = preferredPort
    private val mdnsInstances = mutableListOf<JmDNS>()
    @Volatile private var mdnsDiscoveryListener: ServiceListener? = null
    @Volatile private var udpSocket: DatagramSocket? = null
    private var udpJob: Job? = null
    private var heartbeatJob: Job? = null

    private val _pendingPairRequest = MutableStateFlow<ConnectPendingPairRequest?>(null)
    val pendingPairRequest: StateFlow<ConnectPendingPairRequest?> = _pendingPairRequest.asStateFlow()

    private val _snapshot = MutableStateFlow(
        Snapshot(
            running = false,
            port = preferredPort,
            deviceId = deviceId,
            deviceName = deviceName,
            pin = currentPin,
            identityFingerprint = identity.fingerprint,
            shortFingerprint = identity.shortFingerprint(),
            pairedClients = initialPairedClients,
        ),
    )
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    suspend fun start() {
        if (server != null) return
        val addresses = discoverLocalIpv4Addresses()
        val started = startKtorServer(preferredPort)
        server = started.first
        boundPort = started.second
        val mdnsOk = if (enableMdns) startMdns(boundPort) else false
        if (enableMdns) startUdpListener()
        _snapshot.update {
            it.copy(
                running = true,
                port = boundPort,
                deviceName = deviceName,
                pin = currentPin,
                identityFingerprint = identity.fingerprint,
                shortFingerprint = identity.shortFingerprint(),
                addresses = addresses,
                mdnsActive = mdnsOk,
                error = null,
            )
        }
        startHeartbeat()
        DesktopTrackLog.log("connect: listening on :$boundPort (addresses=${addresses.joinToString()}, mdns=$mdnsOk)")
    }

    fun stop() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        stopPeerDiscovery()
        stopUdpListener()
        stopMdns()
        pendingApprovals.values.forEach { it.complete(false) }
        pendingApprovals.clear()
        _pendingPairRequest.value = null
        val active = sessions.values.toList()
        sessions.clear()
        active.forEach { entry ->
            runCatching {
                scope.launch {
                    runCatching {
                        entry.secureSession.close(CloseReason(CloseReason.Codes.GOING_AWAY, "server_stopped"))
                    }
                }
            }
        }
        val runningServer = server
        server = null
        if (runningServer != null) {
            runCatching { runningServer.stop(gracePeriodMillis = 250L, timeoutMillis = 1_000L) }
        }
        scope.cancel()
        _snapshot.update {
            it.copy(
                running = false,
                mdnsActive = false,
                connectedClients = emptyList(),
            )
        }
    }

    fun rotatePin(): String {
        val next = generateRandomPin()
        currentPin = next
        onPinChanged(next)
        _snapshot.update { it.copy(pin = next) }
        return next
    }

    fun setPin(rawPin: String): Result<String> {
        val normalized = normalizePin(rawPin)
            ?: return Result.failure(IllegalArgumentException("PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits."))
        currentPin = normalized
        onPinChanged(normalized)
        _snapshot.update { it.copy(pin = normalized) }
        return Result.success(normalized)
    }

    fun updateDeviceName(name: String) {
        val cleaned = name.trim().take(64).ifBlank { defaultDesktopDeviceName() }
        if (cleaned == deviceName) return
        deviceName = cleaned
        _snapshot.update { it.copy(deviceName = cleaned) }
        if (enableMdns && server != null) {
            scope.launch {
                stopMdns()
                val ok = startMdns(boundPort)
                _snapshot.update { it.copy(mdnsActive = ok) }
            }
        }
    }

    fun refreshAddresses() {
        val addresses = discoverLocalIpv4Addresses()
        _snapshot.update { it.copy(addresses = addresses) }
        if (enableMdns && server != null && !snapshot.value.mdnsActive && addresses.isNotEmpty()) {
            scope.launch {
                stopMdns()
                val ok = startMdns(boundPort)
                _snapshot.update { it.copy(mdnsActive = ok) }
            }
        }
    }

    fun hasActiveSessions(): Boolean = sessions.isNotEmpty()

    fun hasActiveSessionFor(deviceId: String): Boolean =
        sessions.values.any { it.returnDeviceId == deviceId || it.info.clientId == deviceId }

    fun disconnectSession(sessionId: String) {
        val active = sessions[sessionId] ?: return
        scope.launch { active.secureSession.close(CloseReason(CloseReason.Codes.NORMAL, "settings_disconnect")) }
    }

    fun revokeClient(clientId: String) {
        val updated = synchronized(pairedLock) {
            if (paired.remove(clientId) == null) return
            paired.values.toList()
        }
        onPairedClientsChanged(updated)
        val toClose = sessions.values.filter { it.info.clientId == clientId }
        toClose.forEach { entry ->
            sessions.remove(entry.info.sessionId)
            scope.launch {
                runCatching {
                    entry.secureSession.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "revoked"))
                }
            }
        }
        _snapshot.update {
            it.copy(
                pairedClients = updated,
                connectedClients = sessions.values.map(ActiveSession::info).sortedBy(ConnectConnectedClient::connectedAtMs),
            )
        }
    }

    fun notifyPlaybackChanged() {
        if (sessions.isEmpty()) return
        val frame = buildStateFrame(bumpSeq = true)
        broadcast(frame)
    }

    fun notifyQueueChanged() {
        if (sessions.isEmpty()) return
        val qSeq = queueSeq.incrementAndGet()
        val rawQueue = delegate.currentQueueState().copy(seq = qSeq)
        val now = System.currentTimeMillis()
        val queueFrame = ConnectServerFrame(
            type = ConnectProtocol.FRAME_QUEUE,
            serverMs = now,
            queue = rawQueue,
        )
        val stateFrame = buildStateFrame(bumpSeq = true)
        broadcast(queueFrame, stateFrame)
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            var tickCount = 0
            while (isActive) {
                delay(HEARTBEAT_MS)
                tickCount++
                if (sessions.isNotEmpty()) {
                    broadcast(buildStateFrame(bumpSeq = false))
                }
                // Periodically check for IP / interface changes (e.g., sleep/wake or Wi-Fi switch).
                if (tickCount % 5 == 0 && server != null) {
                    val latest = discoverLocalIpv4Addresses()
                    if (latest != _snapshot.value.addresses) {
                        CrossControlLog.record(
                            CrossControlLog.CAT_CONNECTION,
                            "Network addresses changed: ${latest.joinToString()}",
                        )
                        _snapshot.update { it.copy(addresses = latest) }
                        if (enableMdns && latest.isNotEmpty()) {
                            stopMdns()
                            val ok = startMdns(boundPort)
                            _snapshot.update { it.copy(mdnsActive = ok) }
                        }
                    }
                }
            }
        }
    }

    private suspend fun startKtorServer(
        port: Int,
    ): Pair<EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>, Int> {
        fun isRequestOriginAndHostValid(call: ApplicationCall): Boolean {
            if (ConnectCrypto.isOriginRejected(call.request.headers[HttpHeaders.Origin])) return false
            if (!ConnectCrypto.isAllowedHostHeader(call.request.headers[HttpHeaders.Host])) return false
            return true
        }

        fun create(bindPort: Int) = embeddedServer(CIO, host = "0.0.0.0", port = bindPort) {
            install(WebSockets) {
                pingPeriodMillis = 15_000L
                timeoutMillis = 30_000L
                maxFrameSize = MAX_WS_FRAME_BYTES
                masking = false
            }
            routing {
                get("/connect/info") {
                    if (!isRequestOriginAndHostValid(call)) {
                        call.respondText(
                            json.encodeToString(ConnectApiError("forbidden_origin", "Request origin or host is not allowed.")),
                            ContentType.Application.Json,
                            HttpStatusCode.Forbidden,
                        )
                        return@get
                    }
                    // Minimize unauthenticated info: never expose activeTrackTitle, isPlaying, appVersion, or client counts.
                    val info = ConnectHostInfo(
                        protocolVersion = ConnectProtocol.VERSION,
                        deviceId = deviceId,
                        deviceName = deviceName,
                        platform = "pc",
                        port = boundPort,
                        identityFingerprint = identity.fingerprint,
                        pairModes = listOf(ConnectProtocol.PAIR_MODE_PIN, ConnectProtocol.PAIR_MODE_PROMPT),
                    )
                    call.respondText(
                        json.encodeToString(info),
                        ContentType.Application.Json,
                        HttpStatusCode.OK,
                    )
                }

                post("/connect/pair") {
                    if (!isRequestOriginAndHostValid(call)) {
                        call.respondText(
                            json.encodeToString(ConnectApiError("forbidden_origin", "Request origin or host is not allowed.")),
                            ContentType.Application.Json,
                            HttpStatusCode.Forbidden,
                        )
                        return@post
                    }
                    call.respondText(
                        json.encodeToString(
                            ConnectApiError(
                                "protocol_incompatible",
                                "BitChord Cross Control requires protocol v${ConnectProtocol.VERSION}. Update BitChord on both devices.",
                            ),
                        ),
                        ContentType.Application.Json,
                        HttpStatusCode.UpgradeRequired,
                    )
                }

                webSocket("/connect/ws") {
                    CrossControlLog.record(CrossControlLog.CAT_AUTH, "Rejected legacy v1 WebSocket connection")
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "protocol_incompatible"))
                }

                webSocket(ConnectProtocol.WS_V2_PATH) {
                    if (!isRequestOriginAndHostValid(call)) {
                        CrossControlLog.record(CrossControlLog.CAT_AUTH, "Rejected v2 WebSocket with disallowed Origin/Host")
                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "forbidden_origin"))
                        return@webSocket
                    }
                    val remoteHost = call.request.origin.remoteHost
                    var authenticatedClient: ConnectPairedClient? = null
                    var authenticatedIsReverse = false
                    var authenticatedReceiverId: String? = null
                    var authenticatedReceiverPort: Int? = null
                    var authenticatedToken: String? = null

                    val handshake = try {
                        ConnectSecureChannel.performHostHandshake(
                            session = this,
                            deviceId = deviceId,
                            deviceName = deviceName,
                            platform = "pc",
                            hostIdentity = identity,
                        ) { clientHello, clientFingerprint, transcriptHash, req ->
                            when (req.kind) {
                                ConnectProtocol.AUTH_KIND_PAIR -> handleV2Pair(
                                    remoteHost = remoteHost,
                                    clientId = clientHello.clientId.trim().take(128),
                                    clientFingerprint = clientFingerprint,
                                    req = req,
                                )
                                ConnectProtocol.AUTH_KIND_AUTH, ConnectProtocol.AUTH_KIND_PROBE -> {
                                    val pairedMatch = authenticateV2Client(
                                        clientId = clientHello.clientId,
                                        clientFingerprint = clientFingerprint,
                                        transcriptHash = transcriptHash,
                                        tokenProof = req.tokenProof,
                                    )
                                    val reverseMatch = if (pairedMatch == null && req.isReverse) {
                                        PhoneConnectController.authenticateReverseV2(
                                            clientId = clientHello.clientId,
                                            clientFingerprint = clientFingerprint,
                                            transcriptHash = transcriptHash,
                                            tokenProof = req.tokenProof,
                                        )
                                    } else {
                                        null
                                    }
                                    val client = pairedMatch ?: reverseMatch
                                    if (client == null) {
                                        CrossControlLog.record(CrossControlLog.CAT_AUTH, "Rejected unauthorized v2 connection from $remoteHost")
                                        ConnectV2AuthResponse(
                                            ok = false,
                                            error = "auth_failed",
                                            message = "Authentication failed. Pair again with the PIN.",
                                        )
                                    } else if (req.kind == ConnectProtocol.AUTH_KIND_PROBE) {
                                        val playback = delegate.currentPlaybackState()
                                        ConnectV2AuthResponse(
                                            ok = true,
                                            deviceId = deviceId,
                                            deviceName = deviceName,
                                            hostFingerprint = identity.fingerprint,
                                            isPlaying = playback.isPlaying,
                                            activeTrackTitle = playback.track?.title,
                                        )
                                    } else {
                                        authenticatedClient = client
                                        authenticatedIsReverse = pairedMatch == null
                                        authenticatedReceiverId = req.receiverId?.trim()?.take(128)?.takeIf { it.isNotEmpty() }
                                        authenticatedReceiverPort = req.receiverPort?.takeIf { it in 1..65535 }
                                        authenticatedToken = pairedMatch?.token
                                        ConnectV2AuthResponse(
                                            ok = true,
                                            deviceId = deviceId,
                                            deviceName = deviceName,
                                            hostFingerprint = identity.fingerprint,
                                        )
                                    }
                                }
                                else -> ConnectV2AuthResponse(
                                    ok = false,
                                    error = "invalid_request",
                                    message = "Unsupported auth kind.",
                                )
                            }
                        }
                    } catch (_: CancellationException) {
                        return@webSocket
                    } catch (error: Exception) {
                        CrossControlLog.record(CrossControlLog.CAT_AUTH, "v2 handshake failed (${error.javaClass.simpleName})")
                        return@webSocket
                    } ?: return@webSocket

                    if (!handshake.authResponse.ok) return@webSocket
                    if (handshake.authRequest.kind != ConnectProtocol.AUTH_KIND_AUTH) {
                        // Pairing or status probe completed; close cleanly.
                        handshake.session.close(CloseReason(CloseReason.Codes.NORMAL, "done"))
                        return@webSocket
                    }

                    val client = authenticatedClient ?: return@webSocket
                    val receiverId = authenticatedReceiverId
                    val receiverPort = authenticatedReceiverPort
                    val pairedToken = authenticatedToken
                    if (!authenticatedIsReverse && pairedToken != null && receiverId != null && receiverPort != null) {
                        PhoneConnectController.rememberReturnRoute(
                            clientId = client.clientId,
                            receiverId = receiverId,
                            name = client.clientName,
                            host = remoteHost,
                            port = receiverPort,
                            pairedToken = pairedToken,
                            peerFingerprint = handshake.clientFingerprint,
                            hostDeviceId = deviceId,
                        )
                    }
                    val sessionId = UUID.randomUUID().toString()
                    val epoch = sessionEpochCounter.incrementAndGet()
                    val routeId = PhoneConnectController.returnDevice(
                        clientId = client.clientId,
                        advertised = receiverId,
                        reverse = authenticatedIsReverse,
                        address = remoteHost,
                        peerFingerprint = handshake.clientFingerprint,
                    )
                    val active = ActiveSession(
                        returnDeviceId = routeId,
                        info = ConnectConnectedClient(
                            sessionId = sessionId,
                            clientId = client.clientId,
                            clientName = client.clientName,
                            remoteAddress = remoteHost,
                            connectedAtMs = System.currentTimeMillis(),
                            receiverId = routeId,
                        ),
                        sessionEpoch = epoch,
                        secureSession = handshake.session,
                    )
                    // Close any stale duplicate session for the same clientId so only one session is active per peer.
                    val staleSessions = sessions.values.filter { it.info.clientId == client.clientId }
                    staleSessions.forEach { stale ->
                        sessions.remove(stale.info.sessionId)
                        CrossControlLog.record(
                            CrossControlLog.CAT_SESSION,
                            "Replaced stale session for ${client.clientName}",
                            sessionId = stale.info.sessionId,
                        )
                        scope.launch {
                            runCatching {
                                stale.secureSession.close(CloseReason(CloseReason.Codes.GOING_AWAY, "session_replaced"))
                            }
                        }
                    }
                    sessions[sessionId] = active
                    publishConnectedClients()
                    CrossControlLog.record(
                        CrossControlLog.CAT_CONNECTION,
                        "Encrypted v2 connection established from ${client.clientName} ($remoteHost)",
                        sessionId = sessionId,
                    )
                    var handedOffToPeer = false
                    try {
                        val now = System.currentTimeMillis()
                        val controlled = controlledDeviceId()
                        val controlsConnectingPeer = controlled != null &&
                            (active.returnDeviceId == controlled || active.returnDeviceId == null)
                        active.handoff.begin(controlsConnectingPeer)
                        val welcome = ConnectServerFrame(
                            type = ConnectProtocol.FRAME_WELCOME,
                            canReturnOutput = active.returnDeviceId != null,
                            controlsPeer = controlsConnectingPeer,
                            deviceId = deviceId,
                            deviceName = deviceName,
                            serverMs = now,
                            state = snapshotPlaybackState(now, sessionId = sessionId, epoch = epoch),
                            queue = delegate.currentQueueState().copy(seq = queueSeq.get()),
                            sessionId = sessionId,
                            sessionEpoch = epoch,
                            protocolVersion = ConnectProtocol.VERSION,
                        )
                        sendFrame(active, welcome)
                        if (controlsConnectingPeer) {
                            // The peer Desktop was controlling just opened a fresh control session
                            // to Desktop. Release Desktop's outbound remote ownership immediately so
                            // both sides cannot deadlock if the peer adopts Desktop's state without
                            // sending loadQueue or claim_output.
                            CrossControlLog.record(
                                CrossControlLog.CAT_OWNERSHIP,
                                "Peer ${client.clientName} connected to control PC; releasing outbound phone ownership",
                                sessionId = sessionId,
                            )
                            kotlinx.coroutines.withContext(Dispatchers.Swing) { onReleaseRemoteControl() }
                        }
                        CrossControlLog.record(
                            CrossControlLog.CAT_SESSION,
                            "Initial synchronization sent (epoch=$epoch)",
                            sessionId = sessionId,
                        )

                        while (true) {
                            val text = active.secureSession.receiveEncrypted(MAX_WS_FRAME_BYTES.toInt()) ?: break
                            val message = runCatching { json.decodeFromString<ConnectClientFrame>(text) }.getOrNull()
                                ?: continue
                            handleClientMessage(active, message)
                        }
                        val reason = runCatching { closeReason.await() }.getOrNull()
                        handedOffToPeer = reason?.message == "handoff_to_phone" && active.returnDeviceId != null
                    } catch (_: CancellationException) {
                        // Normal shutdown
                    } catch (error: Exception) {
                        CrossControlLog.record(
                            CrossControlLog.CAT_CONNECTION,
                            "WebSocket session ended (${error.javaClass.simpleName})",
                            sessionId = sessionId,
                        )
                        DesktopTrackLog.log("connect: ws session ended (${error.javaClass.simpleName})")
                    } finally {
                        if (sessions.remove(sessionId, active)) {
                            publishConnectedClients()
                            if ((handedOffToPeer || active.pausedForHandoff) && sessions.isEmpty() && active.returnDeviceId != null) {
                                onPeerHandoffToPhone(active.returnDeviceId)
                            } else {
                                PhoneConnectController.refreshPeerReachability()
                            }
                            CrossControlLog.record(
                                CrossControlLog.CAT_SESSION,
                                "Session closed for ${client.clientName}",
                                sessionId = sessionId,
                            )
                        }
                    }
                }
            }
        }

        val engine = try {
            create(port).also { it.start(wait = false) }
        } catch (bind: BindException) {
            if (port == 0) throw bind
            DesktopTrackLog.log("connect: port $port in use, falling back to ephemeral port")
            create(0).also { it.start(wait = false) }
        }
        val actualPort = engine.engine.resolvedConnectors().firstOrNull()?.port ?: port
        return engine to actualPort
    }

    private suspend fun handleClientMessage(active: ActiveSession, message: ConnectClientFrame) {
        if (message.protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION) {
            sendFrame(
                active,
                ConnectServerFrame(
                    type = ConnectProtocol.FRAME_ERROR,
                    error = "protocol_incompatible",
                    message = "Incompatible Cross Control protocol version.",
                    sessionId = active.info.sessionId,
                    sessionEpoch = active.sessionEpoch,
                ),
            )
            return
        }
        // Reject stale session callbacks if the client explicitly tagged an older session/epoch.
        if (message.sessionId != null && message.sessionId != active.info.sessionId) return
        if (message.sessionEpoch != null && message.sessionEpoch != active.sessionEpoch) return

        when (message.type) {
            ConnectProtocol.FRAME_PING -> {
                sendFrame(
                    active,
                    ConnectServerFrame(
                        type = ConnectProtocol.FRAME_PONG,
                        clientMs = message.clientMs,
                        serverMs = System.currentTimeMillis(),
                        sessionId = active.info.sessionId,
                        sessionEpoch = active.sessionEpoch,
                    ),
                )
            }
            ConnectProtocol.FRAME_SYNC -> {
                val now = System.currentTimeMillis()
                sendFrame(
                    active,
                    ConnectServerFrame(
                        type = ConnectProtocol.FRAME_QUEUE,
                        serverMs = now,
                        queue = delegate.currentQueueState().copy(seq = queueSeq.get()),
                        sessionId = active.info.sessionId,
                        sessionEpoch = active.sessionEpoch,
                    ),
                )
                sendFrame(active, buildStateFrame(bumpSeq = false, sessionId = active.info.sessionId, epoch = active.sessionEpoch))
            }
            ConnectProtocol.FRAME_CONTROL -> {
                if (!active.markCommandSeen(message.commandId)) return
                if (message.action == ConnectProtocol.ACTION_PLAY_ON_CONTROLLER) {
                    val peer = active.returnDeviceId
                    if (peer == null) {
                        sendFrame(active, ConnectServerFrame(type = ConnectProtocol.FRAME_ERROR, error = "no_return_route", commandId = message.commandId))
                    } else {
                        kotlinx.coroutines.withContext(Dispatchers.Swing) { PhoneConnectController.connect(peer) }
                    }
                    return
                }
                if (!active.handoff.accepts(message.action, controlledDeviceId() != null)) {
                    sendFrame(active, ConnectServerFrame(type = ConnectProtocol.FRAME_ERROR, error = "owner_changed", commandId = message.commandId))
                    return
                }
                if (message.action == ConnectProtocol.ACTION_CLAIM_OUTPUT) {
                    kotlinx.coroutines.withContext(Dispatchers.Swing) {
                        PhoneConnectController.takeLocalOwnership()
                        message.karaoke?.let { delegate.setKaraoke(it.sanitized()) }
                    }
                    return
                }
                if (message.action in setOf(
                        ConnectProtocol.ACTION_PLAY,
                        ConnectProtocol.ACTION_TOGGLE_PLAY_PAUSE,
                        ConnectProtocol.ACTION_LOAD_QUEUE,
                        ConnectProtocol.ACTION_JUMP_TO,
                    )
                ) {
                    active.pausedForHandoff = false
                }
                delegate.awaitPlaybackReady()
                kotlinx.coroutines.withContext(Dispatchers.Swing) { handleControl(message) }
                if (message.action == ConnectProtocol.ACTION_PAUSE && message.clientMs != null) {
                    val paused = kotlinx.coroutines.withTimeoutOrNull(1500L) {
                        while (!kotlinx.coroutines.withContext(Dispatchers.Swing) { delegate.pauseComplete() }) delay(25L)
                        true
                    } == true
                    if (paused) active.pausedForHandoff = true
                    sendFrame(
                        active,
                        ConnectServerFrame(
                            type = if (paused) ConnectProtocol.FRAME_PAUSED else ConnectProtocol.FRAME_ERROR,
                            error = if (paused) null else "pause_timeout",
                            clientMs = message.clientMs,
                            sessionId = active.info.sessionId,
                            sessionEpoch = active.sessionEpoch,
                            commandId = message.commandId,
                        ),
                    )
                } else if (message.commandId != null) {
                    sendFrame(active, buildStateFrame(true, active.info.sessionId, active.sessionEpoch).copy(commandId = message.commandId))
                }
            }
        }
    }

    private fun handleControl(message: ConnectClientFrame) {
        when (message.action) {
            ConnectProtocol.ACTION_PLAY -> delegate.play()
            ConnectProtocol.ACTION_PAUSE, ConnectProtocol.ACTION_STOP -> delegate.pause()
            ConnectProtocol.ACTION_TOGGLE_PLAY_PAUSE -> delegate.togglePlayPause()
            ConnectProtocol.ACTION_SEEK -> message.positionMs?.let { delegate.seek(it.coerceAtLeast(0L)) }
            ConnectProtocol.ACTION_NEXT -> delegate.next()
            ConnectProtocol.ACTION_PREVIOUS -> delegate.previous()
            ConnectProtocol.ACTION_SET_VOLUME -> message.volume?.let { delegate.setVolume(it.coerceIn(0f, 1f)) }
            ConnectProtocol.ACTION_SET_REPEAT -> message.repeatMode?.let { delegate.setRepeat(it) }
            ConnectProtocol.ACTION_SET_SHUFFLE -> message.shuffle?.let { delegate.setShuffle(it) }
            ConnectProtocol.ACTION_SET_AUTOPLAY -> message.autoplay?.let { delegate.setAutoplay(it) }
            ConnectProtocol.ACTION_SET_AUTOMIX -> message.automix?.let { delegate.setAutomix(it.enabled) }
            ConnectProtocol.ACTION_LOAD_QUEUE -> {
                val tracks = message.tracks.orEmpty().take(ConnectProtocol.MAX_QUEUE_ITEMS).map(ConnectTrack::sanitized)
                if (tracks.isNotEmpty()) {
                    val idx = (message.index ?: 0).coerceIn(0, tracks.lastIndex)
                    delegate.loadQueue(
                        tracks = tracks,
                        index = idx,
                        positionMs = (message.positionMs ?: 0L).coerceAtLeast(0L),
                        play = message.play ?: true,
                        repeatMode = message.repeatMode,
                        karaoke = message.karaoke?.sanitized(),
                    )
                    message.shuffle?.let { delegate.setShuffle(it) }
                    message.autoplay?.let { delegate.setAutoplay(it) }
                }
            }
            ConnectProtocol.ACTION_UPDATE_UPCOMING -> {
                delegate.updateUpcoming(
                    message.tracks.orEmpty().take(ConnectProtocol.MAX_QUEUE_ITEMS).map(ConnectTrack::sanitized),
                )
            }
            ConnectProtocol.ACTION_JUMP_TO -> {
                val vid = message.videoId?.trim()?.take(128)?.takeIf { it.isNotBlank() } ?: return
                delegate.jumpTo(
                    videoId = vid,
                    index = message.index,
                    positionMs = (message.positionMs ?: 0L).coerceAtLeast(0L),
                    play = message.play ?: true,
                )
            }
            ConnectProtocol.ACTION_SWAP_VERSION -> {
                delegate.swapVersion(message.track?.sanitized(), message.isVideo)
            }
            ConnectProtocol.ACTION_SET_KARAOKE -> {
                message.karaoke?.let { delegate.setKaraoke(it.sanitized()) }
            }
        }
    }

    private fun buildStateFrame(
        bumpSeq: Boolean,
        sessionId: String? = null,
        epoch: Long = sessionEpochCounter.get(),
    ): ConnectServerFrame {
        val now = System.currentTimeMillis()
        val seq = if (bumpSeq) stateSeq.incrementAndGet() else stateSeq.get()
        return ConnectServerFrame(
            type = ConnectProtocol.FRAME_STATE,
            serverMs = now,
            state = snapshotPlaybackState(now, sessionId = sessionId, epoch = epoch).copy(seq = seq),
            sessionId = sessionId,
            sessionEpoch = epoch,
        )
    }

    private fun snapshotPlaybackState(
        nowMs: Long,
        sessionId: String? = null,
        epoch: Long = sessionEpochCounter.get(),
    ): ConnectPlaybackState =
        delegate.currentPlaybackState().copy(
            seq = stateSeq.get(),
            queueSeq = queueSeq.get(),
            anchorMs = nowMs,
            sessionId = sessionId,
            sessionEpoch = epoch,
            ownerDeviceId = deviceId,
        )

    private fun broadcast(vararg frames: ConnectServerFrame) {
        if (frames.isEmpty()) return
        val payloads = frames.map { json.encodeToString(it) }
        sessions.values.forEach { active ->
            scope.launch {
                for (encoded in payloads) {
                    sendRaw(active, encoded)
                }
            }
        }
    }

    private suspend fun sendFrame(active: ActiveSession, frame: ConnectServerFrame) {
        sendRaw(active, json.encodeToString(frame))
    }

    private suspend fun sendRaw(active: ActiveSession, payload: String) {
        runCatching { active.secureSession.sendEncrypted(payload) }
            .onFailure {
                sessions.remove(active.info.sessionId)
                publishConnectedClients()
            }
    }

    private fun publishConnectedClients() {
        val list = sessions.values.map(ActiveSession::info).sortedBy(ConnectConnectedClient::connectedAtMs)
        _snapshot.update { it.copy(connectedClients = list) }
    }

    private suspend fun handleV2Pair(
        remoteHost: String,
        clientId: String,
        clientFingerprint: String,
        req: com.music.bitchord.data.connect.ConnectV2AuthRequest,
    ): ConnectV2AuthResponse {
        val clientName = req.clientName.trim().take(80)
        if (clientId.isBlank() || clientName.isBlank()) {
            return ConnectV2AuthResponse(
                ok = false,
                error = "invalid_request",
                message = "Missing clientId or clientName.",
            )
        }
        val isPrompt = req.mode.equals(ConnectProtocol.PAIR_MODE_PROMPT, ignoreCase = true)
        if (isPrompt) {
            val reqId = UUID.randomUUID().toString()
            val (acquire, retrySec) = pairingGuard.tryAcquirePromptSlot(remoteHost, reqId)
            when (acquire) {
                PairingGuard.PromptAcquireResult.BUSY -> return ConnectV2AuthResponse(
                    ok = false,
                    error = "pair_busy",
                    message = "Another pairing request is currently awaiting approval on PC.",
                )
                PairingGuard.PromptAcquireResult.RATE_LIMITED -> return ConnectV2AuthResponse(
                    ok = false,
                    error = "rate_limited",
                    message = "Too many pairing requests. Wait a moment before trying again.",
                    retryAfterSec = retrySec,
                )
                PairingGuard.PromptAcquireResult.ACQUIRED -> Unit
            }
            val deferred = CompletableDeferred<Boolean>()
            pendingApprovals[reqId] = deferred
            _pendingPairRequest.value = ConnectPendingPairRequest(
                requestId = reqId,
                clientId = clientId,
                clientName = clientName,
                platform = req.platform.trim().take(32).ifBlank { "android" },
                remoteAddress = remoteHost,
                clientFingerprint = ConnectCrypto.formatShortFingerprint(clientFingerprint),
            )
            val approved = try {
                withTimeoutOrNull(PAIR_PROMPT_TIMEOUT_MS) { deferred.await() }
            } finally {
                pendingApprovals.remove(reqId)
                if (_pendingPairRequest.value?.requestId == reqId) {
                    _pendingPairRequest.value = null
                }
            }
            pairingGuard.releasePromptSlot(remoteHost, reqId, declined = approved != true)
            if (approved == null) {
                return ConnectV2AuthResponse(ok = false, error = "pair_timeout", message = "Pairing request timed out.")
            }
            if (!approved) {
                return ConnectV2AuthResponse(ok = false, error = "pair_declined", message = "Pairing request was declined on PC.")
            }
        } else {
            val retrySec = pairingGuard.checkPinAllowed(remoteHost)
            if (retrySec != null) {
                return ConnectV2AuthResponse(
                    ok = false,
                    error = "rate_limited",
                    message = "Too many failed pairing attempts. Try again shortly.",
                    retryAfterSec = retrySec,
                )
            }
            val submittedPin = req.pin.filter(Char::isDigit)
            if (!ConnectCrypto.constantTimeEquals(submittedPin, currentPin)) {
                pairingGuard.recordPinFailure(remoteHost)
                return ConnectV2AuthResponse(ok = false, error = "invalid_pin", message = "Incorrect pairing PIN.")
            }
            pairingGuard.recordPinSuccess(remoteHost)
        }

        val token = ConnectCrypto.generateToken()
        val entry = ConnectPairedClient(
            clientId = clientId,
            clientName = clientName,
            platform = req.platform.trim().take(32).ifBlank { "android" },
            token = token,
            pairedAtMs = System.currentTimeMillis(),
            identityFingerprint = clientFingerprint,
            protocolVersion = ConnectProtocol.VERSION,
        )
        val updated = synchronized(pairedLock) {
            paired[entry.clientId] = entry
            paired.values.toList()
        }
        onPairedClientsChanged(updated)
        _snapshot.update { it.copy(pairedClients = updated) }
        if (!isPrompt && autoRotatePinOnPair()) {
            rotatePin()
        }
        val recId = req.receiverId?.trim()?.take(128)?.takeIf { it.isNotEmpty() }
        val recPort = req.receiverPort?.takeIf { it in 1..65535 }
        if (recId != null && recPort != null) {
            PhoneConnectController.rememberReturnRoute(
                clientId = entry.clientId,
                receiverId = recId,
                name = entry.clientName,
                host = remoteHost,
                port = recPort,
                pairedToken = token,
                peerFingerprint = clientFingerprint,
                hostDeviceId = deviceId,
            )
        }
        return ConnectV2AuthResponse(
            ok = true,
            token = token,
            deviceId = deviceId,
            deviceName = deviceName,
            hostFingerprint = identity.fingerprint,
            protocolVersion = ConnectProtocol.VERSION,
        )
    }

    private fun authenticateV2Client(
        clientId: String,
        clientFingerprint: String,
        transcriptHash: ByteArray,
        tokenProof: String,
    ): ConnectPairedClient? {
        if (clientId.isBlank() || clientFingerprint.isBlank() || tokenProof.isBlank()) return null
        val entry = synchronized(pairedLock) { paired[clientId] } ?: return null
        if (entry.requiresRepair) return null
        if (!ConnectCrypto.constantTimeEquals(entry.identityFingerprint, clientFingerprint)) return null
        if (!ConnectCrypto.verifyTokenProof(entry.token, transcriptHash, ConnectSecureChannel.LABEL_TOKEN_PROOF, tokenProof)) {
            return null
        }
        return entry
    }

    private fun startMdns(port: Int): Boolean {
        val candidates = discoverMdnsBindAddresses()
        if (candidates.isEmpty()) return false
        var registeredAny = false
        val props = mapOf(
            "id" to deviceId,
            "name" to deviceName,
            "v" to ConnectProtocol.VERSION.toString(),
            "platform" to "pc",
            "fp" to identity.fingerprint,
        )
        // Unique instance name avoids collisions when multiple PCs run BitChord on the same LAN.
        val serviceName = "${deviceName.take(40)}-${deviceId.take(6)}"
        synchronized(mdnsInstances) {
            for (addr in candidates) {
                runCatching {
                    val jmdns = JmDNS.create(addr, "bitchord-${deviceId.take(8)}")
                    val info = ServiceInfo.create(
                        ConnectProtocol.MDNS_SERVICE_TYPE_LOCAL,
                        serviceName,
                        port,
                        0,
                        0,
                        props,
                    )
                    jmdns.registerService(info)
                    mdnsInstances += jmdns
                    registeredAny = true
                }.onFailure {
                    DesktopTrackLog.log("connect: mDNS register failed on ${addr.hostAddress}: ${it.message}")
                }
            }
        }
        return registeredAny
    }

    fun respondToPairRequest(requestId: String, allow: Boolean) {
        pendingApprovals.remove(requestId)?.complete(allow)
        if (_pendingPairRequest.value?.requestId == requestId) {
            _pendingPairRequest.value = null
        }
    }

    fun startPeerDiscovery() {
        val listener = object : ServiceListener {
            override fun serviceAdded(event: ServiceEvent) {
                event.dns.requestServiceInfo(event.type, event.name, 1_500)
            }

            override fun serviceRemoved(event: ServiceEvent) {
                val id = event.info?.getPropertyString("id")?.trim()
                if (!id.isNullOrEmpty() && id != deviceId) {
                    onPeerLost(id)
                }
            }

            override fun serviceResolved(event: ServiceEvent) {
                val info = event.info ?: return
                val id = info.getPropertyString("id")?.trim().orEmpty()
                val platform = info.getPropertyString("platform")?.trim().orEmpty()
                if (id.isEmpty() || id == deviceId) return
                if (platform.isNotEmpty() && !platform.equals("android", ignoreCase = true)) return
                val host = info.inet4Addresses.firstOrNull()?.hostAddress
                    ?: info.hostAddresses.firstOrNull { '.' in it && !it.startsWith("127.") }
                    ?: return
                val port = info.port.takeIf { it in 1..65535 } ?: return
                val name = info.getPropertyString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: event.name
                val fp = ConnectPairLink.normalizeFingerprint(info.getPropertyString("fp")).orEmpty()
                val version = info.getPropertyString("v")?.toIntOrNull() ?: 1
                onPeerDiscovered(
                    ConnectDiscoveredPeer(
                        deviceId = id,
                        deviceName = name,
                        platform = platform.ifBlank { "android" },
                        host = host,
                        port = port,
                        identityFingerprint = fp,
                        protocolVersion = version,
                    ),
                )
            }
        }
        synchronized(mdnsInstances) {
            stopPeerDiscoveryLocked()
            mdnsDiscoveryListener = listener
            mdnsInstances.forEach { jmdns ->
                runCatching { jmdns.addServiceListener(ConnectProtocol.MDNS_SERVICE_TYPE_LOCAL, listener) }
            }
        }
        scope.launch {
            sendUdpProbe()
        }
    }

    fun stopPeerDiscovery() {
        synchronized(mdnsInstances) {
            stopPeerDiscoveryLocked()
        }
    }

    private fun stopPeerDiscoveryLocked() {
        val existing = mdnsDiscoveryListener ?: return
        mdnsDiscoveryListener = null
        mdnsInstances.forEach { jmdns ->
            runCatching { jmdns.removeServiceListener(ConnectProtocol.MDNS_SERVICE_TYPE_LOCAL, existing) }
        }
    }

    private fun startUdpListener() {
        if (udpSocket != null) return
        val socket = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(ConnectProtocol.DISCOVERY_PORT))
            }
        }.onFailure {
            DesktopTrackLog.log("connect: UDP discovery bind failed on :${ConnectProtocol.DISCOVERY_PORT}: ${it.message}")
        }.getOrNull() ?: return
        udpSocket = socket
        udpJob = scope.launch {
            val buf = ByteArray(2048)
            while (isActive && !socket.isClosed) {
                val packet = DatagramPacket(buf, buf.size)
                val received = runCatching { socket.receive(packet) }.isSuccess
                if (!received) break
                val text = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                val msg = runCatching { json.decodeFromString<ConnectDiscoveryPacket>(text) }.getOrNull() ?: continue
                if (msg.deviceId == deviceId) continue
                val senderIp = packet.address?.hostAddress ?: continue
                val msgFp = ConnectPairLink.normalizeFingerprint(msg.identityFingerprint).orEmpty()
                when (msg.kind) {
                    ConnectProtocol.DISCOVERY_PROBE -> {
                        if (msg.platform.equals("android", ignoreCase = true) && msg.port in 1..65535) {
                            onPeerDiscovered(
                                ConnectDiscoveredPeer(
                                    deviceId = msg.deviceId,
                                    deviceName = msg.deviceName.ifBlank { senderIp },
                                    platform = msg.platform,
                                    host = senderIp,
                                    port = msg.port,
                                    identityFingerprint = msgFp,
                                    protocolVersion = msg.protocolVersion,
                                ),
                            )
                        }
                        val reply = ConnectDiscoveryPacket(
                            kind = ConnectProtocol.DISCOVERY_ANNOUNCE,
                            deviceId = deviceId,
                            deviceName = deviceName,
                            platform = "pc",
                            port = boundPort,
                            identityFingerprint = identity.fingerprint,
                        )
                        val bytes = json.encodeToString(reply).toByteArray(StandardCharsets.UTF_8)
                        runCatching {
                            socket.send(DatagramPacket(bytes, bytes.size, packet.address, packet.port))
                        }
                    }
                    ConnectProtocol.DISCOVERY_ANNOUNCE -> {
                        if (msg.platform.equals("android", ignoreCase = true) && msg.port in 1..65535) {
                            onPeerDiscovered(
                                ConnectDiscoveredPeer(
                                    deviceId = msg.deviceId,
                                    deviceName = msg.deviceName.ifBlank { senderIp },
                                    platform = msg.platform,
                                    host = senderIp,
                                    port = msg.port,
                                    identityFingerprint = msgFp,
                                    protocolVersion = msg.protocolVersion,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun stopUdpListener() {
        udpJob?.cancel()
        udpJob = null
        runCatching { udpSocket?.close() }
        udpSocket = null
    }

    private fun sendUdpProbe() {
        val socket = udpSocket ?: return
        val probe = ConnectDiscoveryPacket(
            kind = ConnectProtocol.DISCOVERY_PROBE,
            deviceId = deviceId,
            deviceName = deviceName,
            platform = "pc",
            port = boundPort,
            identityFingerprint = identity.fingerprint,
        )
        val bytes = json.encodeToString(probe).toByteArray(StandardCharsets.UTF_8)
        val targets = discoverBroadcastAddresses()
        for (addr in targets) {
            runCatching {
                socket.send(DatagramPacket(bytes, bytes.size, addr, ConnectProtocol.DISCOVERY_PORT))
            }
        }
    }

    private fun stopMdns() {
        synchronized(mdnsInstances) {
            stopPeerDiscoveryLocked()
            mdnsInstances.forEach { jmdns ->
                runCatching { jmdns.unregisterAllServices() }
                runCatching { jmdns.close() }
            }
            mdnsInstances.clear()
        }
    }

    companion object {
        private const val HEARTBEAT_MS = 3_000L
        private const val PAIR_PROMPT_TIMEOUT_MS = 30_000L
        private const val MAX_WS_FRAME_BYTES = 262_144L
        const val MIN_PIN_LENGTH = ConnectProtocol.MIN_PIN_LENGTH
        const val MAX_PIN_LENGTH = ConnectProtocol.MAX_PIN_LENGTH

        internal fun normalizePin(raw: String?): String? {
            val digits = raw?.filter(Char::isDigit).orEmpty()
            return digits.takeIf { it.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH }
        }

        internal fun generateRandomPin(): String = ConnectCrypto.generatePin(MIN_PIN_LENGTH)

        internal fun defaultDesktopDeviceName(): String =
            runCatching { InetAddress.getLocalHost().hostName }
                .getOrNull()
                ?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("localhost", ignoreCase = true) }
                ?: "BitChord PC"

        internal fun discoverMdnsBindAddresses(): List<InetAddress> =
            discoverNetworkIpv4Addresses().filter { !it.isLinkLocalAddress && !it.isLoopbackAddress }

        internal fun discoverLocalIpv4Addresses(): List<String> =
            discoverNetworkIpv4Addresses()
                .map { it.hostAddress }
                .distinct()
                .sortedWith(compareBy(::addressPriority, { it }))

        private fun discoverBroadcastAddresses(): List<InetAddress> = runCatching {
            val result = linkedSetOf<InetAddress>()
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback || isVirtualOrBridgeInterface(iface)) continue
                for (ifa in iface.interfaceAddresses) {
                    val bcast = ifa.broadcast
                    if (bcast is Inet4Address && !bcast.isLoopbackAddress) {
                        result += bcast
                    }
                }
            }
            result += InetAddress.getByName("255.255.255.255")
            result.toList()
        }.getOrDefault(listOf(InetAddress.getByName("255.255.255.255")))

        private fun discoverNetworkIpv4Addresses(): List<Inet4Address> = runCatching {
            val result = mutableListOf<Inet4Address>()
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                if (isVirtualOrBridgeInterface(iface) && !isTailscaleInterface(iface)) continue
                if (iface.isPointToPoint && !isTailscaleInterface(iface)) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        result += addr
                    }
                }
            }
            result
        }.getOrDefault(emptyList())

        private fun isVirtualOrBridgeInterface(iface: NetworkInterface): Boolean {
            val n = "${iface.name} ${iface.displayName}".lowercase()
            return n.startsWith("docker") ||
                n.startsWith("br-") ||
                n.startsWith("veth") ||
                n.startsWith("virbr") ||
                n.startsWith("vboxnet") ||
                n.startsWith("vmnet") ||
                n.startsWith("cni") ||
                n.startsWith("flannel") ||
                n.startsWith("kube")
        }

        private fun isTailscaleInterface(iface: NetworkInterface): Boolean {
            val n = "${iface.name} ${iface.displayName}".lowercase()
            return "tailscale" in n || "zerotier" in n || "wireguard" in n
        }

        private fun addressPriority(ip: String): Int = when {
            ip.startsWith("192.168.") -> 0
            ip.startsWith("10.") -> 1
            ip.startsWith("172.") -> 2
            ip.startsWith("100.") -> 3 // Tailscale / CGNAT overlay
            else -> 4
        }
    }
}

/**
 * Process-wide controller for BitChord Desktop LAN Connect.
 *
 * Wired into [DesktopBackgroundPlaybackHost] so Android stays connected even when the desktop
 * window is minimized to the system tray.
 */
internal object DesktopConnectHost {
    private const val KEY_ENABLED = "connect_lan_enabled"
    private const val KEY_AUTO_ROTATE_PIN = "connect_auto_rotate_pin"
    private const val KEY_DEVICE_ID = "connect_device_id"
    private const val KEY_DEVICE_NAME = "connect_device_name"
    private const val KEY_PIN = "connect_pairing_pin"
    private const val KEY_PAIRED_CLIENTS = "connect_paired_clients_v1"
    private const val KEY_IDENTITY = "connect_identity_v2"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val persistence by lazy { DesktopPersistence() }
    private val secrets by lazy { ConnectSecretStore.shared }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val identity: ConnectCrypto.IdentityKeyPair by lazy { loadOrCreateIdentity() }

    private val _enabled = MutableStateFlow(persistence.boolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _autoRotatePin = MutableStateFlow(persistence.boolean(KEY_AUTO_ROTATE_PIN, true))
    val autoRotatePin: StateFlow<Boolean> = _autoRotatePin.asStateFlow()

    private val _state = MutableStateFlow(
        DesktopConnectServer.Snapshot(
            deviceId = loadOrCreateDeviceId(),
            deviceName = loadDeviceName(),
            pin = loadOrCreatePin(),
            identityFingerprint = identity.fingerprint,
            shortFingerprint = identity.shortFingerprint(),
            pairedClients = loadPairedClients(),
        ),
    )
    val state: StateFlow<DesktopConnectServer.Snapshot> = _state.asStateFlow()

    private val _pendingPairRequest = MutableStateFlow<ConnectPendingPairRequest?>(null)
    val pendingPairRequest: StateFlow<ConnectPendingPairRequest?> = _pendingPairRequest.asStateFlow()

    @Volatile private var server: DesktopConnectServer? = null
    private var snapshotForwardJob: Job? = null
    private var pairForwardJob: Job? = null
    private var deferredStartJob: Job? = null
    private var attachedService: DesktopPlaybackService? = null

    @Synchronized
    fun attach(service: DesktopPlaybackService) {
        CrossControlLog.sink = { DesktopTrackLog.log(it) }
        attachedService = service
        deferredStartJob?.cancel()
        deferredStartJob = null
        if (_enabled.value) {
            deferredStartJob = scope.launch {
                delay(2_000L)
                synchronized(this@DesktopConnectHost) {
                    if (_enabled.value && attachedService === service && server == null) {
                        startInternal(service)
                    }
                }
            }
        }
        PhoneConnectController.attachService(service)
    }

    @Synchronized
    fun detach(service: DesktopPlaybackService) {
        if (attachedService !== service) return
        deferredStartJob?.cancel()
        deferredStartJob = null
        attachedService = null
        PhoneConnectController.detachService()
        stopInternal()
    }

    @Synchronized
    fun setEnabled(value: Boolean) {
        if (_enabled.value == value) return
        _enabled.value = value
        persistence.saveBoolean(KEY_ENABLED, value)
        deferredStartJob?.cancel()
        deferredStartJob = null
        if (value) {
            attachedService?.let(::startInternal)
        } else {
            stopInternal()
        }
    }

    fun setAutoRotatePin(value: Boolean) {
        if (_autoRotatePin.value == value) return
        _autoRotatePin.value = value
        persistence.saveBoolean(KEY_AUTO_ROTATE_PIN, value)
    }

    fun setDeviceName(name: String) {
        val cleaned = name.trim().take(64).ifBlank { DesktopConnectServer.defaultDesktopDeviceName() }
        persistence.saveString(KEY_DEVICE_NAME, cleaned)
        server?.updateDeviceName(cleaned)
        if (server == null) {
            _state.update { it.copy(deviceName = cleaned) }
        }
    }

    fun rotatePin(): String {
        val running = server
        if (running != null) return running.rotatePin()
        val next = DesktopConnectServer.generateRandomPin()
        savePin(next)
        _state.update { it.copy(pin = next) }
        return next
    }

    fun setCustomPin(rawPin: String): Result<String> {
        val running = server
        if (running != null) return running.setPin(rawPin)
        val normalized = DesktopConnectServer.normalizePin(rawPin)
            ?: return Result.failure(
                IllegalArgumentException(
                    "PIN must be ${DesktopConnectServer.MIN_PIN_LENGTH} to ${DesktopConnectServer.MAX_PIN_LENGTH} digits.",
                ),
            )
        savePin(normalized)
        _state.update { it.copy(pin = normalized) }
        return Result.success(normalized)
    }

    fun refreshNetwork() {
        CrossControlDiagnosticsManager.invalidate()
        server?.refreshAddresses()
    }

    internal suspend fun awaitRunningSnapshot(timeoutMs: Long = 2_000L): DesktopConnectServer.Snapshot {
        val current = _state.value
        if (!_enabled.value || current.running) return current
        synchronized(this) {
            if (_enabled.value && server == null && attachedService != null) {
                deferredStartJob?.cancel()
                deferredStartJob = null
                startInternal(attachedService!!)
            }
        }
        if (server == null) return _state.value
        withTimeoutOrNull(timeoutMs) {
            _state.first { it.running || it.error != null || !_enabled.value || server == null }
        }
        return _state.value
    }

    internal fun hasActiveSessions(): Boolean = server?.hasActiveSessions() == true

    internal fun hasActiveSessionFor(deviceId: String): Boolean = server?.hasActiveSessionFor(deviceId) == true

    fun disconnectSession(sessionId: String) { server?.disconnectSession(sessionId) }

    fun revokeClient(clientId: String) {
        val running = server
        if (running != null) {
            running.revokeClient(clientId)
        } else {
            val updated = loadPairedClients().filterNot { it.clientId == clientId }
            savePairedClients(updated)
            _state.update { it.copy(pairedClients = updated) }
        }
    }

    fun onPlaybackChanged() {
        server?.notifyPlaybackChanged()
    }

    fun onQueueChanged() {
        server?.notifyQueueChanged()
    }

    fun respondToPairRequest(requestId: String, allow: Boolean) {
        server?.respondToPairRequest(requestId, allow)
    }

    fun startPeerDiscovery() {
        server?.startPeerDiscovery()
    }

    fun stopPeerDiscovery() {
        server?.stopPeerDiscovery()
    }

    private fun startInternal(service: DesktopPlaybackService) {
        if (server != null) return
        val deviceId = loadOrCreateDeviceId()
        val deviceName = loadDeviceName()
        val pin = loadOrCreatePin()
        val paired = loadPairedClients()
        val version = System.getProperty("bitchord.version").orEmpty()
        val instance = DesktopConnectServer(
            deviceId = deviceId,
            initialDeviceName = deviceName,
            appVersion = version,
            initialPin = pin,
            onPinChanged = ::savePin,
            initialPairedClients = paired,
            onPairedClientsChanged = ::savePairedClients,
            onPeerDiscovered = PhoneConnectController::onPeerDiscovered,
            onPeerLost = PhoneConnectController::onPeerLost,
            delegate = ServiceDelegate(service),
            identity = identity,
            autoRotatePinOnPair = { _autoRotatePin.value },
        )
        server = instance
        snapshotForwardJob?.cancel()
        snapshotForwardJob = scope.launch {
            instance.snapshot.collect { _state.value = it }
        }
        pairForwardJob?.cancel()
        pairForwardJob = scope.launch {
            instance.pendingPairRequest.collect { _pendingPairRequest.value = it }
        }
        scope.launch {
            runCatching { instance.start() }.onFailure { error ->
                DesktopTrackLog.log("connect: failed to start server: ${error.message}")
                _state.update {
                    it.copy(
                        running = false,
                        error = error.message ?: "Failed to start LAN Connect server",
                    )
                }
            }
        }
    }

    private fun stopInternal() {
        snapshotForwardJob?.cancel()
        snapshotForwardJob = null
        pairForwardJob?.cancel()
        pairForwardJob = null
        _pendingPairRequest.value = null
        val running = server
        server = null
        running?.stop()
        _state.update {
            it.copy(
                running = false,
                mdnsActive = false,
                connectedClients = emptyList(),
                error = null,
            )
        }
    }

    private fun loadOrCreateIdentity(): ConnectCrypto.IdentityKeyPair {
        val existing = ConnectCrypto.IdentityKeyPair.deserialize(secrets.getString(KEY_IDENTITY))
        if (existing != null) return existing
        val created = ConnectCrypto.IdentityKeyPair.generate()
        runCatching { secrets.putString(KEY_IDENTITY, created.serialize()) }
        return created
    }

    private fun loadOrCreateDeviceId(): String {
        val existing = persistence.string(KEY_DEVICE_ID, "").trim()
        if (existing.isNotEmpty()) return existing
        val created = UUID.randomUUID().toString()
        persistence.saveString(KEY_DEVICE_ID, created)
        return created
    }

    private fun loadDeviceName(): String =
        persistence.string(KEY_DEVICE_NAME, "").trim().ifBlank { DesktopConnectServer.defaultDesktopDeviceName() }

    private fun loadOrCreatePin(): String {
        val migrated = secrets.getOrMigrate(persistence.preferences, KEY_PIN)
        val existing = DesktopConnectServer.normalizePin(migrated)
        if (existing != null) return existing
        val created = DesktopConnectServer.generateRandomPin()
        savePin(created)
        return created
    }

    private fun savePin(pin: String) {
        runCatching { secrets.putString(KEY_PIN, pin) }
    }

    private fun loadPairedClients(): List<ConnectPairedClient> {
        val raw = secrets.getOrMigrate(persistence.preferences, KEY_PAIRED_CLIENTS)?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return runCatching { json.decodeFromString<List<ConnectPairedClient>>(raw) }.getOrDefault(emptyList())
    }

    private fun savePairedClients(clients: List<ConnectPairedClient>) {
        runCatching { secrets.putString(KEY_PAIRED_CLIENTS, json.encodeToString(clients)) }
    }

    private class ServiceDelegate(
        private val service: DesktopPlaybackService,
    ) : ConnectPlaybackDelegate {
        override fun currentPlaybackState(): ConnectPlaybackState {
            val engineState = service.engine.state.value
            val queue = service.liveQueue.value
            val song = engineState.song ?: service.selectedSong.value ?: queue.current
            val positionMs = if (engineState.isPlaying && !engineState.isLoading && !engineState.awaitingAudio &&
                engineState.positionSampledAtNanos > 0L
            ) {
                val elapsed = ((System.nanoTime() - engineState.positionSampledAtNanos) / 1_000_000L).coerceAtLeast(0L)
                val est = engineState.positionMs + elapsed
                if (engineState.durationMs > 0L) est.coerceAtMost(engineState.durationMs) else est
            } else {
                engineState.positionMs.coerceAtLeast(0L)
            }
            val fallbackDurationMs = engineState.durationMs.takeIf { it > 0L }
                ?: song?.toConnectTrack()?.durationMs?.takeIf { it > 0L }
                ?: service.selectedSong.value?.takeIf { it.videoId == song?.videoId }?.toConnectTrack()?.durationMs?.takeIf { it > 0L }
                ?: queue.songs.firstOrNull { it.videoId == song?.videoId }?.toConnectTrack()?.durationMs?.takeIf { it > 0L }
                ?: 0L
            val track = song?.toConnectTrack(fallbackDurationMs)
            val effectiveDuration = fallbackDurationMs.takeIf { it > 0L }
                ?: track?.durationMs?.takeIf { it > 0L }
                ?: 0L
            return ConnectPlaybackState(
                queueIndex = queue.index.takeIf { it in queue.songs.indices } ?: -1,
                track = track,
                isPlaying = service.engine.playingOrStarting,
                isLoading = engineState.isLoading,
                buffering = engineState.awaitingAudio,
                positionMs = positionMs,
                anchorMs = System.currentTimeMillis(),
                durationMs = effectiveDuration,
                volume = DesktopPlayerHost.volumeLevel.value.coerceIn(0f, 1f),
                repeatMode = service.repeatState.value,
                shuffle = service.shuffleState.value,
                karaoke = DesktopPlayerSettings.snapshotLocalKaraoke(),
                autoplay = service.autoplayState.value,
                automix = ConnectAutomixState(
                    enabled = service.automixState.value && service.automixUnavailableReason.value == null,
                    available = service.automixUnavailableReason.value == null,
                    unavailableReason = service.automixUnavailableReason.value,
                ),
            )
        }

        override fun currentQueueState(): ConnectQueueState {
            val queue = service.liveQueue.value
            val playable = queue.songs.withIndex()
                .filter { (_, song) -> song.localPath == null && song.localUri == null }
            if (playable.isEmpty()) return ConnectQueueState(index = -1, items = emptyList())
            val mappedCurrent = playable.indexOfFirst { it.index == queue.index }.takeIf { it >= 0 } ?: 0
            val windowStart = (mappedCurrent - 10).coerceAtLeast(0)
            val windowEnd = (windowStart + ConnectProtocol.MAX_QUEUE_ITEMS).coerceAtMost(playable.size)
            val slice = playable.subList(windowStart, windowEnd)
            val engineState = service.engine.state.value
            val items = slice.map { (_, song) ->
                val dur = if (song.videoId == engineState.song?.videoId) engineState.durationMs else 0L
                song.toConnectTrack(dur)
            }
            return ConnectQueueState(
                index = (mappedCurrent - windowStart).coerceIn(0, items.lastIndex),
                items = items,
            )
        }

        override fun play() {
            PhoneConnectController.takeLocalOwnership()
            service.play()
        }
        override suspend fun awaitPlaybackReady() = service.awaitRestored()
        override fun pauseComplete() = !service.engine.state.value.isPlaying && !service.engine.playingOrStarting
        override fun pause() = service.pause()
        override fun togglePlayPause() {
            PhoneConnectController.takeLocalOwnership()
            service.togglePlayPause()
        }
        override fun seek(positionMs: Long) = service.seek(positionMs)
        override fun next() = service.next()
        override fun previous() = service.previous()
        override fun setVolume(volume: Float) = service.volume(volume.toDouble())
        override fun setShuffle(shuffle: Boolean) = service.shuffle(shuffle)
        override fun setAutoplay(enabled: Boolean) = service.setAutoplay(enabled)
        override fun setAutomix(enabled: Boolean) = service.setAutomix(enabled)
        override fun setRepeat(repeatMode: String) {
            val loopStatus = when (repeatMode.uppercase()) {
                ConnectProtocol.REPEAT_ONE -> "Track"
                ConnectProtocol.REPEAT_ALL -> "Playlist"
                else -> "None"
            }
            service.loopStatus(loopStatus)
        }

        override fun loadQueue(
            tracks: List<ConnectTrack>,
            index: Int,
            positionMs: Long,
            play: Boolean,
            repeatMode: String?,
            karaoke: ConnectKaraokeState?,
        ) {
            PhoneConnectController.takeLocalOwnership()
            service.loadRemoteQueue(tracks, index, positionMs, play, repeatMode)
            if (karaoke != null) {
                DesktopPlayerSettings.applyLocalKaraoke(karaoke)
                DesktopConnectHost.onPlaybackChanged()
            }
        }

        override fun updateUpcoming(tracks: List<ConnectTrack>) = service.updateRemoteUpcoming(tracks)

        override fun jumpTo(videoId: String, index: Int?, positionMs: Long, play: Boolean) {
            PhoneConnectController.takeLocalOwnership()
            service.jumpToRemote(videoId, index, positionMs, play)
        }

        override fun swapVersion(track: ConnectTrack?, isVideo: Boolean?) {
            PhoneConnectController.takeLocalOwnership()
            service.swapRemoteVersion(track, isVideo)
        }

        override fun setKaraoke(karaoke: ConnectKaraokeState) {
            DesktopPlayerSettings.applyLocalKaraoke(karaoke)
            DesktopConnectHost.onPlaybackChanged()
        }
    }
}

internal fun Song.toConnectTrack(durationMs: Long = 0L): ConnectTrack = ConnectTrack(
    videoId = videoId,
    title = title,
    artist = artist,
    albumName = albumName,
    thumbnailUrl = thumbnailUrl,
    durationMs = durationMs.takeIf { it > 0L } ?: parseDurationTextMs(durationText),
    isVideo = isVideo,
    fromAutoplay = queueTier == QueueTier.AUTOPLAY || fromAutoplay,
)

internal fun ConnectTrack.toDesktopConnectSong(): Song = Song(
    videoId = videoId,
    title = title,
    artist = artist,
    albumName = albumName,
    thumbnailUrl = thumbnailUrl,
    durationText = durationMs?.takeIf { it > 0L }?.let { ms ->
        val total = ms / 1000L
        "%d:%02d".format(total / 60L, total % 60L)
    },
    isVideo = isVideo,
    isVideoOrigin = isVideo,
    queueTier = if (fromAutoplay) QueueTier.AUTOPLAY else QueueTier.USER_QUEUE,
)

private fun parseDurationTextMs(text: String?): Long? {
    val parts = text?.trim()?.split(':')?.mapNotNull(String::toLongOrNull) ?: return null
    return when (parts.size) {
        2 -> (parts[0] * 60L + parts[1]) * 1000L
        3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
        else -> null
    }?.takeIf { it > 0L }
}
