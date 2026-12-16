package com.music.bitchord.playback.connect

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.music.bitchord.auth.EncryptedPrefs
import com.music.bitchord.data.connect.ConnectApiError
import com.music.bitchord.data.connect.ConnectClientFrame
import com.music.bitchord.data.connect.ConnectCrypto
import com.music.bitchord.data.connect.ConnectDiscoveryPacket
import com.music.bitchord.data.connect.ConnectHostInfo
import com.music.bitchord.data.connect.ConnectPlaybackState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectQueueState
import com.music.bitchord.data.connect.ConnectSecureChannel
import com.music.bitchord.data.connect.ConnectServerFrame
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.connect.ConnectV2AuthRequest
import com.music.bitchord.data.connect.ConnectV2AuthResponse
import com.music.bitchord.data.connect.IncomingOutputHandoff
import com.music.bitchord.data.connect.PairingGuard
import com.music.bitchord.playback.connect.DesktopConnectPlayback.Companion.fromWireRepeat
import com.music.bitchord.playback.connect.DesktopConnectPlayback.Companion.isLocalOnlySong
import com.music.bitchord.playback.connect.DesktopConnectPlayback.Companion.toAndroidSong
import com.music.bitchord.playback.connect.DesktopConnectPlayback.Companion.toConnectTrack
import com.music.bitchord.playback.connect.DesktopConnectPlayback.Companion.toWireRepeat
import com.music.bitchord.playback.toMediaItem
import com.music.bitchord.playback.toSong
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
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.math.roundToInt

@Serializable
data class AndroidPairedPeer(
    val clientId: String,
    val clientName: String,
    val platform: String = "pc",
    val token: String,
    val pairedAtMs: Long = System.currentTimeMillis(),
    val identityFingerprint: String = "",
    val protocolVersion: Int = 1,
) {
    val requiresRepair: Boolean
        get() = protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION || identityFingerprint.isBlank()
}

internal data class AndroidPendingPairRequest(
    val requestId: String,
    val clientId: String,
    val clientName: String,
    val platform: String,
    val remoteAddress: String,
    val requestedAtMs: Long = System.currentTimeMillis(),
    val clientFingerprint: String = "",
)

/**
 * Embedded HTTP + WebSocket Connect receiver on Android so BitChord Desktop can discover,
 * pair (1-tap Allow/Decline or PIN), and remotely control playback on the phone over
 * Protocol v2's application-layer encrypted channel.
 */
object AndroidConnectHost {
    private const val TAG = "BitChordAndroidConnect"
    private const val PREFS_NAME = "bitchord_android_connect_server"
    private const val PREFS_SECURE_NAME = "bitchord_android_connect_server_secure"
    private const val KEY_ENABLED = "host_enabled"
    private const val KEY_AUTO_ROTATE_PIN = "auto_rotate_pin"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_PIN = "pairing_pin"
    private const val KEY_PAIRED_CLIENTS = "paired_clients_v1"
    private const val KEY_IDENTITY = "identity_v2"
    private const val HEARTBEAT_MS = 3_000L
    private const val PAIR_PROMPT_TIMEOUT_MS = 30_000L
    private const val MAX_WS_FRAME_BYTES = 262_144L

    data class State(
        val enabled: Boolean = true,
        val autoRotatePin: Boolean = true,
        val running: Boolean = false,
        val port: Int = ConnectProtocol.DEFAULT_PORT,
        val deviceId: String = "",
        val deviceName: String = "",
        val pin: String = "",
        val identityFingerprint: String = "",
        val shortFingerprint: String = "",
        val pairedClients: List<AndroidPairedPeer> = emptyList(),
        val connectedClientsCount: Int = 0,
    )

    private class ActiveSession(
        val sessionId: String,
        val sessionEpoch: Long,
        val clientId: String,
        val clientName: String,
        val returnDeviceId: String?,
        val secureSession: ConnectSecureChannel.SecureSession,
        val handoff: IncomingOutputHandoff = IncomingOutputHandoff(),
        private val recentCommandIds: LinkedHashSet<String> = LinkedHashSet(),
    ) {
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

    private val startupLog = Logger.getLogger(TAG)
    private val prefsLock = Any()
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val listenerStartupLock = Mutex()
    private var listenerStartup: Job? = null
    private val pairedLock = Any()
    private val paired = LinkedHashMap<String, AndroidPairedPeer>()
    private val sessions = ConcurrentHashMap<String, ActiveSession>()
    private val pendingApprovals = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val pairingGuard = PairingGuard(onGlobalLockout = {
        Log.w(TAG, "Global pairing failure threshold reached; rotating PIN")
        rotatePin()
    })
    private val stateSeq = AtomicLong(0L)
    private val queueSeq = AtomicLong(0L)
    private val sessionEpochCounter = AtomicLong(0L)

    @Volatile private var appContext: Context? = null
    @Volatile private var prefs: SharedPreferences? = null
    @Volatile private var playerProvider: (() -> ExoPlayer?)? = null
    @Volatile private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    @Volatile private var boundPort: Int = ConnectProtocol.DEFAULT_PORT
    @Volatile private var nsdRegistration: NsdManager.RegistrationListener? = null
    @Volatile private var udpSocket: DatagramSocket? = null
    private var udpJob: Job? = null
    private var heartbeatJob: Job? = null
    @Volatile private var deviceId: String = ""
    @Volatile private var deviceName: String = "Android Phone"
    @Volatile private var currentPin: String = ""
    @Volatile private var hostEnabled: Boolean = true
    @Volatile private var autoRotatePinEnabled: Boolean = true
    @Volatile private var cachedIdentity: ConnectCrypto.IdentityKeyPair? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _pendingPairRequest = MutableStateFlow<AndroidPendingPairRequest?>(null)
    internal val pendingPairRequest: StateFlow<AndroidPendingPairRequest?> = _pendingPairRequest.asStateFlow()

    fun currentPort(): Int = boundPort

    internal fun ensureIdentity(context: Context): ConnectCrypto.IdentityKeyPair = synchronized(prefsLock) {
        ensurePrefs(context.applicationContext)
        loadOrCreateIdentity()
    }

    private fun ensurePrefs(app: Context) {
        if (prefs != null) return
        val store = EncryptedPrefs.openForConnect(app, PREFS_SECURE_NAME, PREFS_NAME)
        prefs = store
        try {
            initializePrefs(store)
        } catch (failure: Exception) {
            prefs = null
            cachedIdentity = null
            throw failure
        } catch (failure: LinkageError) {
            prefs = null
            cachedIdentity = null
            throw failure
        }
    }

    private fun initializePrefs(store: SharedPreferences) {
        hostEnabled = store.getBoolean(KEY_ENABLED, true)
        autoRotatePinEnabled = store.getBoolean(KEY_AUTO_ROTATE_PIN, true)
        deviceId = loadOrCreateDeviceId()
        deviceName = deviceDisplayName()
        currentPin = loadOrCreatePin()
        val id = loadOrCreateIdentity()
        loadPairedClients()
        _state.update {
            it.copy(
                enabled = hostEnabled,
                autoRotatePin = autoRotatePinEnabled,
                deviceId = deviceId,
                deviceName = deviceName,
                pin = currentPin,
                identityFingerprint = id.fingerprint,
                shortFingerprint = id.shortFingerprint(),
                pairedClients = synchronized(pairedLock) { paired.values.toList() },
            )
        }
    }

    @Synchronized
    fun start(context: Context, player: () -> ExoPlayer?) {
        val app = context.applicationContext
        appContext = app
        playerProvider = player
        startListenerInternal(app)
    }

    // The host lock protects publication and stop; the mutex lets a canceled
    // start release its socket before another attempt tries to bind.
    private fun startListenerInternal(app: Context) {
        if (server != null || listenerStartup?.isActive == true) return
        listenerStartup = scope.launch(start = CoroutineStart.LAZY) {
            listenerStartupLock.withLock {
                try {
                    val identity = ensureIdentity(app)
                    if (!hostEnabled) return@withLock
                    currentCoroutineContext().ensureActive()
                    val (engine, actualPort) = startKtorServer(ConnectProtocol.DEFAULT_PORT, identity)
                    var published = false
                    try {
                        val startupContext = currentCoroutineContext()
                        synchronized(this@AndroidConnectHost) {
                            startupContext.ensureActive()
                            boundPort = actualPort
                            server = engine
                            published = true
                            try {
                                registerNsd(app, actualPort, identity.fingerprint)
                            } catch (failure: Exception) {
                                startupLog.log(Level.WARNING, "Cross Control mDNS registration failed", failure)
                            }
                            startUdpListener(identity.fingerprint)
                            startHeartbeat()
                            _state.update { it.copy(running = true, port = actualPort) }
                        }
                        startupLog.info("AndroidConnectHost listening on :$actualPort")
                    } finally {
                        if (!published) stopConnectCio(engine)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    startupLog.log(Level.WARNING, "Cross Control listener could not start", failure)
                } catch (failure: LinkageError) {
                    startupLog.log(Level.WARNING, "Cross Control listener is unavailable on this Android runtime", failure)
                }
            }
        }.also { it.start() }
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        hostEnabled = enabled
        prefs?.edit()?.putBoolean(KEY_ENABLED, enabled)?.apply()
        _state.update { it.copy(enabled = enabled) }
        if (enabled) {
            val app = appContext
            if (app != null && server == null) {
                startListenerInternal(app)
            }
        } else {
            stop()
        }
    }

    @Synchronized
    fun setAutoRotatePin(enabled: Boolean) {
        autoRotatePinEnabled = enabled
        prefs?.edit()?.putBoolean(KEY_AUTO_ROTATE_PIN, enabled)?.apply()
        _state.update { it.copy(autoRotatePin = enabled) }
    }

    @Synchronized
    fun rotatePin(): String {
        val next = ConnectCrypto.generatePin(ConnectProtocol.MIN_PIN_LENGTH)
        currentPin = next
        prefs?.edit()?.putString(KEY_PIN, next)?.apply()
        _state.update { it.copy(pin = next) }
        return next
    }

    fun revokeClient(clientId: String) {
        val updated = synchronized(pairedLock) {
            if (paired.remove(clientId) == null) return
            savePairedClientsLocked()
            paired.values.toList()
        }
        val toClose = sessions.values.filter { it.clientId == clientId }
        toClose.forEach { entry ->
            sessions.remove(entry.sessionId)
            scope.launch {
                runCatching {
                    entry.secureSession.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "revoked"))
                }
            }
        }
        _state.update {
            it.copy(
                pairedClients = updated,
                connectedClientsCount = sessions.size,
            )
        }
    }

    @Synchronized
    fun stop() {
        listenerStartup?.cancel()
        heartbeatJob?.cancel()
        heartbeatJob = null
        stopUdpListener()
        unregisterNsd()
        pendingApprovals.values.forEach { it.complete(false) }
        pendingApprovals.clear()
        _pendingPairRequest.value = null
        val active = sessions.values.toList()
        sessions.clear()
        active.forEach { entry ->
            scope.launch {
                runCatching { entry.secureSession.close(CloseReason(CloseReason.Codes.GOING_AWAY, "server_stopped")) }
            }
        }
        val running = server
        server = null
        boundPort = ConnectProtocol.DEFAULT_PORT
        if (running != null) {
            runCatching { running.stop(gracePeriodMillis = 200L, timeoutMillis = 800L) }
        }
        _state.update { it.copy(running = false, port = boundPort, connectedClientsCount = 0) }
    }

    fun respondToPairRequest(requestId: String, allow: Boolean) {
        pendingApprovals.remove(requestId)?.complete(allow)
        if (_pendingPairRequest.value?.requestId == requestId) {
            _pendingPairRequest.value = null
        }
    }

    fun onPlaybackChanged() {
        if (sessions.isEmpty()) return
        main.post {
            val frame = buildStateFrame(bumpSeq = true)
            broadcast(frame)
        }
    }

    fun onQueueChanged() {
        if (sessions.isEmpty()) return
        main.post {
            val qSeq = queueSeq.incrementAndGet()
            val q = snapshotQueueState().copy(seq = qSeq)
            val now = System.currentTimeMillis()
            broadcast(
                ConnectServerFrame(
                    type = ConnectProtocol.FRAME_QUEUE,
                    serverMs = now,
                    queue = q,
                ),
                buildStateFrame(bumpSeq = true),
            )
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_MS)
                if (sessions.isNotEmpty()) {
                    main.post {
                        if (sessions.isNotEmpty()) broadcast(buildStateFrame(bumpSeq = false))
                    }
                }
            }
        }
    }

    private suspend fun startKtorServer(
        port: Int,
        identity: ConnectCrypto.IdentityKeyPair,
    ): Pair<EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>, Int> {
        fun isOriginAndHostValid(call: ApplicationCall): Boolean {
            if (ConnectCrypto.isOriginRejected(call.request.headers[HttpHeaders.Origin])) return false
            if (!ConnectCrypto.isAllowedHostHeader(call.request.headers[HttpHeaders.Host])) return false
            return true
        }

        val engineScope = CoroutineScope(scope.coroutineContext + CoroutineExceptionHandler { _, failure ->
            if (!failure.isConnectBindFailure()) startupLog.log(Level.WARNING, "Cross Control CIO engine failed", failure)
        })
        fun create(bindPort: Int) = engineScope.embeddedServer(
            CIO, host = "0.0.0.0", port = bindPort, watchPaths = emptyList(),
        ) {
            install(WebSockets) {
                pingPeriodMillis = 15_000L
                timeoutMillis = 30_000L
                maxFrameSize = MAX_WS_FRAME_BYTES
                masking = false
            }
            routing {
                get("/connect/info") {
                    if (!isOriginAndHostValid(call)) {
                        call.respondText(
                            json.encodeToString(ConnectApiError("forbidden_origin", "Request origin or host is not allowed.")),
                            ContentType.Application.Json,
                            HttpStatusCode.Forbidden,
                        )
                        return@get
                    }
                    // Minimize unauthenticated info: never expose playback state or paired client count.
                    val info = ConnectHostInfo(
                        protocolVersion = ConnectProtocol.VERSION,
                        deviceId = deviceId,
                        deviceName = deviceName,
                        platform = "android",
                        port = boundPort,
                        identityFingerprint = identity.fingerprint,
                        pairModes = listOf(ConnectProtocol.PAIR_MODE_PIN, ConnectProtocol.PAIR_MODE_PROMPT),
                    )
                    call.respondText(json.encodeToString(info), ContentType.Application.Json, HttpStatusCode.OK)
                }

                post("/connect/pair") {
                    if (!isOriginAndHostValid(call)) {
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
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "protocol_incompatible"))
                }

                webSocket(ConnectProtocol.WS_V2_PATH) {
                    if (!isOriginAndHostValid(call)) {
                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "forbidden_origin"))
                        return@webSocket
                    }
                    val remoteHost = call.request.origin.remoteHost
                    var authenticatedClient: AndroidPairedPeer? = null
                    var authenticatedIsReverse = false
                    var authenticatedReceiverId: String? = null
                    var authenticatedReceiverPort: Int? = null
                    var authenticatedToken: String? = null

                    val handshake = try {
                        ConnectSecureChannel.performHostHandshake(
                            session = this,
                            deviceId = deviceId,
                            deviceName = deviceName,
                            platform = "android",
                            hostIdentity = identity,
                        ) { clientHello, clientFingerprint, transcriptHash, req ->
                            when (req.kind) {
                                ConnectProtocol.AUTH_KIND_PAIR -> handleV2Pair(
                                    remoteHost = remoteHost,
                                    clientId = clientHello.clientId.trim().take(128),
                                    clientFingerprint = clientFingerprint,
                                    req = req,
                                    hostIdentity = identity,
                                )
                                ConnectProtocol.AUTH_KIND_AUTH, ConnectProtocol.AUTH_KIND_PROBE -> {
                                    val pairedMatch = authenticateV2Client(
                                        clientId = clientHello.clientId,
                                        clientFingerprint = clientFingerprint,
                                        transcriptHash = transcriptHash,
                                        tokenProof = req.tokenProof,
                                    )
                                    val reverseMatch = if (pairedMatch == null && req.isReverse) {
                                        DesktopConnectController.authenticateReverseV2(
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
                                        ConnectV2AuthResponse(
                                            ok = false,
                                            error = "auth_failed",
                                            message = "Authentication failed. Pair again.",
                                        )
                                    } else if (req.kind == ConnectProtocol.AUTH_KIND_PROBE) {
                                        val playback = withContext(Dispatchers.Main) {
                                            snapshotPlaybackState(System.currentTimeMillis())
                                        }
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
                    } catch (e: Exception) {
                        Log.d(TAG, "v2 handshake failed: ${e.javaClass.simpleName}")
                        return@webSocket
                    } ?: return@webSocket

                    if (!handshake.authResponse.ok) return@webSocket
                    if (handshake.authRequest.kind != ConnectProtocol.AUTH_KIND_AUTH) {
                        handshake.session.close(CloseReason(CloseReason.Codes.NORMAL, "done"))
                        return@webSocket
                    }

                    val client = authenticatedClient ?: return@webSocket
                    val receiverId = authenticatedReceiverId
                    val receiverPort = authenticatedReceiverPort
                    val pairedToken = authenticatedToken
                    if (!authenticatedIsReverse && pairedToken != null && receiverId != null && receiverPort != null) {
                        DesktopConnectController.rememberReturnRoute(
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
                    val routeId = DesktopConnectController.returnDevice(
                        clientId = client.clientId,
                        advertised = receiverId,
                        reverse = authenticatedIsReverse,
                        peerFingerprint = handshake.clientFingerprint,
                    )
                    val active = ActiveSession(
                        sessionId = sessionId,
                        sessionEpoch = epoch,
                        clientId = client.clientId,
                        clientName = client.clientName,
                        returnDeviceId = routeId,
                        secureSession = handshake.session,
                    )
                    // Evict stale duplicate sessions for the same clientId.
                    val staleSessions = sessions.values.filter { it.clientId == client.clientId }
                    staleSessions.forEach { stale ->
                        sessions.remove(stale.sessionId)
                        scope.launch {
                            runCatching {
                                stale.secureSession.close(CloseReason(CloseReason.Codes.GOING_AWAY, "session_replaced"))
                            }
                        }
                    }
                    sessions[sessionId] = active
                    _state.update { it.copy(connectedClientsCount = sessions.size) }
                    try {
                        val ctrlState = DesktopConnectController.state.value
                        val activeRemoteId = ctrlState.connectedDeviceId ?: ctrlState.connectingDeviceId
                        // Allow a newly opened authenticated session from the PC we were controlling
                        // (or any freshly connected paired PC while phone is controlling remote) to transfer output cleanly.
                        active.handoff.begin(activeRemoteId != null && (active.returnDeviceId == null || activeRemoteId == active.returnDeviceId))
                        val welcome = snapshotWelcomeFrame(active)
                        sendFrame(active, welcome)

                        while (true) {
                            val text = active.secureSession.receiveEncrypted(MAX_WS_FRAME_BYTES.toInt()) ?: break
                            val message = runCatching { json.decodeFromString<ConnectClientFrame>(text) }.getOrNull()
                                ?: continue
                            handleClientMessage(active, message)
                        }
                    } catch (_: CancellationException) {
                        // Normal shutdown
                    } catch (e: Exception) {
                        Log.d(TAG, "ws session ended: ${e.message}")
                    } finally {
                        if (sessions.remove(sessionId, active)) {
                            _state.update { it.copy(connectedClientsCount = sessions.size) }
                        }
                    }
                }
            }
        }

        return startConnectCio(port, ::create)
    }

    private suspend fun handleV2Pair(
        remoteHost: String,
        clientId: String,
        clientFingerprint: String,
        req: ConnectV2AuthRequest,
        hostIdentity: ConnectCrypto.IdentityKeyPair,
    ): ConnectV2AuthResponse {
        val clientName = req.clientName.trim().take(80)
        if (clientId.isBlank() || clientName.isBlank()) {
            return ConnectV2AuthResponse(ok = false, error = "invalid_request", message = "Missing clientId or clientName.")
        }
        val isPrompt = req.mode.equals(ConnectProtocol.PAIR_MODE_PROMPT, ignoreCase = true)
        if (isPrompt) {
            val reqId = UUID.randomUUID().toString()
            val (acquire, retrySec) = pairingGuard.tryAcquirePromptSlot(remoteHost, reqId)
            when (acquire) {
                PairingGuard.PromptAcquireResult.BUSY -> return ConnectV2AuthResponse(
                    ok = false,
                    error = "pair_busy",
                    message = "Another pairing request is awaiting approval on Phone.",
                )
                PairingGuard.PromptAcquireResult.RATE_LIMITED -> return ConnectV2AuthResponse(
                    ok = false,
                    error = "rate_limited",
                    message = "Too many pairing requests. Try again shortly.",
                    retryAfterSec = retrySec,
                )
                PairingGuard.PromptAcquireResult.ACQUIRED -> Unit
            }
            val deferred = CompletableDeferred<Boolean>()
            pendingApprovals[reqId] = deferred
            _pendingPairRequest.value = AndroidPendingPairRequest(
                requestId = reqId,
                clientId = clientId,
                clientName = clientName,
                platform = req.platform.trim().take(32).ifBlank { "pc" },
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
                return ConnectV2AuthResponse(ok = false, error = "pair_declined", message = "Pairing request was declined on Phone.")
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
        val entry = AndroidPairedPeer(
            clientId = clientId,
            clientName = clientName,
            platform = req.platform.trim().take(32).ifBlank { "pc" },
            token = token,
            identityFingerprint = clientFingerprint,
            protocolVersion = ConnectProtocol.VERSION,
        )
        val updated = synchronized(pairedLock) {
            paired[entry.clientId] = entry
            savePairedClientsLocked()
            paired.values.toList()
        }
        _state.update { it.copy(pairedClients = updated) }
        if (!isPrompt && autoRotatePinEnabled) {
            rotatePin()
        }
        val recId = req.receiverId?.trim()?.take(128)?.takeIf { it.isNotEmpty() }
        val recPort = req.receiverPort?.takeIf { it in 1..65535 }
        if (recId != null && recPort != null) {
            DesktopConnectController.rememberReturnRoute(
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
            hostFingerprint = hostIdentity.fingerprint,
            protocolVersion = ConnectProtocol.VERSION,
        )
    }

    private fun authenticateV2Client(
        clientId: String,
        clientFingerprint: String,
        transcriptHash: ByteArray,
        tokenProof: String,
    ): AndroidPairedPeer? {
        if (clientId.isBlank() || clientFingerprint.isBlank() || tokenProof.isBlank()) return null
        val entry = synchronized(pairedLock) { paired[clientId] } ?: return null
        if (entry.requiresRepair) return null
        if (!ConnectCrypto.constantTimeEquals(entry.identityFingerprint, clientFingerprint)) return null
        if (!ConnectCrypto.verifyTokenProof(entry.token, transcriptHash, ConnectSecureChannel.LABEL_TOKEN_PROOF, tokenProof)) {
            return null
        }
        return entry
    }

    private suspend fun snapshotWelcomeFrame(active: ActiveSession): ConnectServerFrame =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            main.post {
                val now = System.currentTimeMillis()
                val ctrlState = DesktopConnectController.state.value
                val activeRemoteId = ctrlState.connectedDeviceId ?: ctrlState.connectingDeviceId
                val controlsConnectingPeer = activeRemoteId != null &&
                    (active.returnDeviceId == activeRemoteId || active.returnDeviceId == null)
                val frame = ConnectServerFrame(
                    type = ConnectProtocol.FRAME_WELCOME,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    serverMs = now,
                    state = snapshotPlaybackState(now, active.sessionId, active.sessionEpoch),
                    queue = snapshotQueueState().copy(seq = queueSeq.get()),
                    sessionId = active.sessionId,
                    sessionEpoch = active.sessionEpoch,
                    protocolVersion = ConnectProtocol.VERSION,
                    canReturnOutput = active.returnDeviceId != null,
                    controlsPeer = controlsConnectingPeer,
                )
                cont.resumeWith(Result.success(frame))
            }
        }

    private suspend fun handleClientMessage(active: ActiveSession, message: ConnectClientFrame) {
        if (message.protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION) {
            sendFrame(
                active,
                ConnectServerFrame(
                    type = ConnectProtocol.FRAME_ERROR,
                    error = "protocol_incompatible",
                    message = "Incompatible Cross Control protocol version.",
                    sessionId = active.sessionId,
                    sessionEpoch = active.sessionEpoch,
                ),
            )
            return
        }
        if (message.sessionId != null && message.sessionId != active.sessionId) return
        if (message.sessionEpoch != null && message.sessionEpoch != active.sessionEpoch) return

        when (message.type) {
            ConnectProtocol.FRAME_PING -> {
                sendFrame(
                    active,
                    ConnectServerFrame(
                        type = ConnectProtocol.FRAME_PONG,
                        clientMs = message.clientMs,
                        serverMs = System.currentTimeMillis(),
                        sessionId = active.sessionId,
                        sessionEpoch = active.sessionEpoch,
                    ),
                )
            }
            ConnectProtocol.FRAME_SYNC -> {
                main.post {
                    val now = System.currentTimeMillis()
                    val qFrame = ConnectServerFrame(
                        type = ConnectProtocol.FRAME_QUEUE,
                        serverMs = now,
                        queue = snapshotQueueState().copy(seq = queueSeq.get()),
                        sessionId = active.sessionId,
                        sessionEpoch = active.sessionEpoch,
                    )
                    val sFrame = buildStateFrame(bumpSeq = false, sessionId = active.sessionId, epoch = active.sessionEpoch)
                    scope.launch {
                        sendFrame(active, qFrame)
                        sendFrame(active, sFrame)
                    }
                }
            }
            ConnectProtocol.FRAME_CONTROL -> {
                if (!active.markCommandSeen(message.commandId)) return
                if (message.action == ConnectProtocol.ACTION_PLAY_ON_CONTROLLER) {
                    val peer = active.returnDeviceId
                    if (peer == null) {
                        sendFrame(
                            active,
                            ConnectServerFrame(
                                type = ConnectProtocol.FRAME_ERROR,
                                error = "no_return_route",
                                commandId = message.commandId,
                            ),
                        )
                    } else {
                        withContext(Dispatchers.Main) { DesktopConnectController.connect(peer) }
                    }
                    return
                }
                val controllingRemote = DesktopConnectController.state.value.run { connected || connecting }
                if (!active.handoff.accepts(message.action, controllingRemote)) {
                    sendFrame(
                        active,
                        ConnectServerFrame(
                            type = ConnectProtocol.FRAME_ERROR,
                            error = "owner_changed",
                            commandId = message.commandId,
                        ),
                    )
                    return
                }
                withContext(Dispatchers.Main) { handleControlMain(message) }
                if (message.action == ConnectProtocol.ACTION_PAUSE && message.clientMs != null) {
                    sendFrame(
                        active,
                        ConnectServerFrame(
                            type = ConnectProtocol.FRAME_PAUSED,
                            clientMs = message.clientMs,
                            sessionId = active.sessionId,
                            sessionEpoch = active.sessionEpoch,
                            commandId = message.commandId,
                        ),
                    )
                } else if (message.commandId != null) {
                    val ack = withContext(Dispatchers.Main) {
                        buildStateFrame(bumpSeq = true, sessionId = active.sessionId, epoch = active.sessionEpoch)
                            .copy(commandId = message.commandId)
                    }
                    sendFrame(active, ack)
                }
            }
        }
    }

    private fun handleControlMain(message: ConnectClientFrame) {
        val player = playerProvider?.invoke() ?: return
        val action = message.action ?: return
        // Mutual exclusion: if phone was remotely controlling PC, drop PC control before playing on phone.
        if (action in setOf(
                ConnectProtocol.ACTION_PLAY,
                ConnectProtocol.ACTION_TOGGLE_PLAY_PAUSE,
                ConnectProtocol.ACTION_LOAD_QUEUE,
                ConnectProtocol.ACTION_JUMP_TO,
                ConnectProtocol.ACTION_CLAIM_OUTPUT,
            ) && DesktopConnectController.state.value.run { connected || connecting }
        ) {
            DesktopConnectController.disconnect(resumeHere = false)
        }

        when (action) {
            ConnectProtocol.ACTION_PLAY -> {
                if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare()
                player.play()
            }
            ConnectProtocol.ACTION_PAUSE, ConnectProtocol.ACTION_STOP -> player.pause()
            ConnectProtocol.ACTION_TOGGLE_PLAY_PAUSE -> {
                if (player.isPlaying || player.playWhenReady) player.pause() else {
                    if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare()
                    player.play()
                }
            }
            ConnectProtocol.ACTION_SEEK -> message.positionMs?.let { player.seekTo(it.coerceAtLeast(0L)) }
            ConnectProtocol.ACTION_NEXT -> if (player.hasNextMediaItem()) player.seekToNextMediaItem()
            ConnectProtocol.ACTION_PREVIOUS -> {
                if (player.currentPosition > 10_000L) player.seekTo(0L)
                else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
            }
            ConnectProtocol.ACTION_SET_VOLUME -> message.volume?.let { setMediaVolume(it.coerceIn(0f, 1f)) }
            ConnectProtocol.ACTION_SET_REPEAT -> message.repeatMode?.let { player.repeatMode = fromWireRepeat(it) }
            ConnectProtocol.ACTION_SET_SHUFFLE -> message.shuffle?.let { player.shuffleModeEnabled = it }
            ConnectProtocol.ACTION_LOAD_QUEUE -> {
                val tracks = message.tracks.orEmpty().take(ConnectProtocol.MAX_QUEUE_ITEMS).map(ConnectTrack::sanitized)
                if (tracks.isNotEmpty()) {
                    val idx = (message.index ?: 0).coerceIn(0, tracks.lastIndex)
                    val items = tracks.map { it.toAndroidSong().toMediaItem() }
                    player.setMediaItems(items, idx, (message.positionMs ?: 0L).coerceAtLeast(0L))
                    player.prepare()
                    message.repeatMode?.let { player.repeatMode = fromWireRepeat(it) }
                    if (message.play != false) player.play() else player.pause()
                }
            }
            ConnectProtocol.ACTION_JUMP_TO -> {
                val vid = message.videoId?.trim()?.take(128)?.takeIf { it.isNotBlank() } ?: return
                val idx = message.index?.takeIf { it in 0 until player.mediaItemCount && player.getMediaItemAt(it).mediaId == vid }
                    ?: (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == vid }
                if (idx != null) {
                    player.seekTo(idx, (message.positionMs ?: 0L).coerceAtLeast(0L))
                    if (message.play != false) player.play() else player.pause()
                }
            }
        }
        onPlaybackChanged()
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
            state = snapshotPlaybackState(now, sessionId, epoch).copy(seq = seq),
            sessionId = sessionId,
            sessionEpoch = epoch,
        )
    }

    private fun snapshotPlaybackState(
        nowMs: Long,
        sessionId: String? = null,
        epoch: Long = sessionEpochCounter.get(),
    ): ConnectPlaybackState {
        val player = playerProvider?.invoke()
        val song = player?.currentMediaItem?.toSong()
        val track = song?.takeUnless(::isLocalOnlySong)?.toConnectTrack(
            player?.duration?.takeIf { it > 0L } ?: 0L,
        )
        return ConnectPlaybackState(
            seq = stateSeq.get(),
            queueSeq = queueSeq.get(),
            queueIndex = player?.currentMediaItemIndex ?: -1,
            track = track,
            isPlaying = player?.isPlaying == true || player?.playWhenReady == true,
            isLoading = player?.playbackState == Player.STATE_BUFFERING,
            buffering = player?.playbackState == Player.STATE_BUFFERING,
            positionMs = player?.currentPosition?.coerceAtLeast(0L) ?: 0L,
            anchorMs = nowMs,
            durationMs = player?.duration?.takeIf { it > 0L } ?: 0L,
            volume = currentMediaVolume(),
            repeatMode = toWireRepeat(player?.repeatMode ?: Player.REPEAT_MODE_OFF),
            shuffle = player?.shuffleModeEnabled ?: false,
            sessionId = sessionId,
            sessionEpoch = epoch,
            ownerDeviceId = deviceId,
        )
    }

    private fun snapshotQueueState(): ConnectQueueState {
        val player = playerProvider?.invoke() ?: return ConnectQueueState()
        val count = player.mediaItemCount
        if (count == 0) return ConnectQueueState()
        val currentIdx = player.currentMediaItemIndex.coerceIn(0, count - 1)
        val start = (currentIdx - 10).coerceAtLeast(0)
        val end = (start + ConnectProtocol.MAX_QUEUE_ITEMS).coerceAtMost(count)
        val items = ArrayList<ConnectTrack>(end - start)
        var mappedIdx = -1
        for (i in start until end) {
            val song = player.getMediaItemAt(i).toSong()
            if (!isLocalOnlySong(song)) {
                if (i == currentIdx) mappedIdx = items.size
                items += song.toConnectTrack()
            }
        }
        return ConnectQueueState(index = mappedIdx, items = items)
    }

    private fun currentMediaVolume(): Float {
        val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 1f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    private fun setMediaVolume(fraction: Float) {
        val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (fraction.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    private fun broadcast(vararg frames: ConnectServerFrame) {
        if (frames.isEmpty()) return
        val payloads = frames.map { json.encodeToString(it) }
        sessions.values.forEach { active ->
            scope.launch {
                for (encoded in payloads) {
                    runCatching { active.secureSession.sendEncrypted(encoded) }
                        .onFailure {
                            sessions.remove(active.sessionId)
                            _state.update { s -> s.copy(connectedClientsCount = sessions.size) }
                            return@launch
                        }
                }
            }
        }
    }

    private suspend fun sendFrame(active: ActiveSession, frame: ConnectServerFrame) {
        val payload = json.encodeToString(frame)
        runCatching { active.secureSession.sendEncrypted(payload) }
    }

    private fun registerNsd(context: Context, port: Int, fingerprint: String) {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        unregisterNsd()
        val info = NsdServiceInfo().apply {
            serviceName = "${deviceName.take(36)}-${deviceId.take(6)}"
            serviceType = ConnectProtocol.MDNS_SERVICE_TYPE
            setPort(port)
            setAttribute("id", deviceId)
            setAttribute("name", deviceName)
            setAttribute("platform", "android")
            setAttribute("v", ConnectProtocol.VERSION.toString())
            setAttribute("fp", fingerprint)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD registration failed: $errorCode")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        nsdRegistration = listener
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun unregisterNsd() {
        val reg = nsdRegistration ?: return
        nsdRegistration = null
        val nsd = appContext?.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        runCatching { nsd.unregisterService(reg) }
    }

    private fun startUdpListener(fingerprint: String) {
        if (udpSocket != null) return
        val socket = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(ConnectProtocol.DISCOVERY_PORT))
            }
        }.onFailure {
            Log.w(TAG, "UDP discovery bind failed on :${ConnectProtocol.DISCOVERY_PORT}", it)
        }.getOrNull() ?: return
        udpSocket = socket
        udpJob = scope.launch {
            val buf = ByteArray(2048)
            while (isActive && !socket.isClosed) {
                val packet = DatagramPacket(buf, buf.size)
                val ok = runCatching { socket.receive(packet) }.isSuccess
                if (!ok) break
                val text = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                val msg = runCatching { json.decodeFromString<ConnectDiscoveryPacket>(text) }.getOrNull() ?: continue
                if (msg.deviceId == deviceId) continue
                if (msg.kind == ConnectProtocol.DISCOVERY_PROBE) {
                    val reply = ConnectDiscoveryPacket(
                        kind = ConnectProtocol.DISCOVERY_ANNOUNCE,
                        deviceId = deviceId,
                        deviceName = deviceName,
                        platform = "android",
                        port = boundPort,
                        identityFingerprint = fingerprint,
                    )
                    val bytes = json.encodeToString(reply).toByteArray(StandardCharsets.UTF_8)
                    runCatching {
                        socket.send(DatagramPacket(bytes, bytes.size, packet.address, packet.port))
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

    private fun loadOrCreateIdentity(): ConnectCrypto.IdentityKeyPair {
        cachedIdentity?.let { return it }
        val store = checkNotNull(prefs) { "Cross Control secure storage is unavailable" }
        val existing = ConnectCrypto.IdentityKeyPair.deserialize(store.getString(KEY_IDENTITY, null))
        if (existing != null) {
            cachedIdentity = existing
            return existing
        }
        val created = ConnectCrypto.IdentityKeyPair.generate()
        check(store.edit().putString(KEY_IDENTITY, created.serialize()).commit()) {
            "Unable to persist the Cross Control identity"
        }
        cachedIdentity = created
        return created
    }

    private fun loadOrCreateDeviceId(): String {
        val store = prefs ?: return UUID.randomUUID().toString()
        val existing = store.getString(KEY_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrEmpty()) return existing
        val created = UUID.randomUUID().toString()
        store.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    private fun loadOrCreatePin(): String {
        val store = prefs ?: return ConnectCrypto.generatePin(ConnectProtocol.MIN_PIN_LENGTH)
        val existing = store.getString(KEY_PIN, null)?.filter(Char::isDigit)
        if (!existing.isNullOrEmpty() && ConnectCrypto.isValidPin(existing)) return existing
        val created = ConnectCrypto.generatePin(ConnectProtocol.MIN_PIN_LENGTH)
        store.edit().putString(KEY_PIN, created).apply()
        return created
    }

    private fun loadPairedClients() {
        val raw = prefs?.getString(KEY_PAIRED_CLIENTS, null)?.trim().orEmpty()
        if (raw.isEmpty()) return
        val list = runCatching { json.decodeFromString<List<AndroidPairedPeer>>(raw) }.getOrDefault(emptyList())
        synchronized(pairedLock) {
            paired.clear()
            list.forEach { paired[it.clientId] = it }
        }
    }

    private fun savePairedClientsLocked() {
        val store = prefs ?: return
        runCatching {
            store.edit().putString(KEY_PAIRED_CLIENTS, json.encodeToString(paired.values.toList())).apply()
        }
    }

    private fun deviceDisplayName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        val brand = Build.MANUFACTURER?.trim().orEmpty()
        return when {
            model.isBlank() -> "Android Phone"
            brand.isNotBlank() && !model.startsWith(brand, ignoreCase = true) ->
                "${brand.replaceFirstChar(Char::uppercase)} $model"
            else -> model
        }.take(60)
    }
}
