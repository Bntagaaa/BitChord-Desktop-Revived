package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectApiError
import com.music.bitchord.data.connect.ConnectClientFrame
import com.music.bitchord.data.connect.ConnectHostInfo
import com.music.bitchord.data.connect.ConnectPairRequest
import com.music.bitchord.data.connect.ConnectPairResponse
import com.music.bitchord.data.connect.ConnectPlaybackState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectQueueState
import com.music.bitchord.data.connect.ConnectServerFrame
import com.music.bitchord.data.connect.ConnectTrack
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
) {
    fun estimatedPositionMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (!active) return 0L
        if (!isPlaying || isLoading || buffering) return positionMs.coerceAtLeast(0L)
        val serverNow = nowMs + clockOffsetMs
        val elapsed = (serverNow - anchorMs).coerceAtLeast(0L)
        val est = positionMs.coerceAtLeast(0L) + elapsed
        return if (durationMs > 0L) est.coerceAtMost(durationMs) else est
    }
}

/**
 * Desktop-side client for controlling BitChord Android over LAN Connect.
 *
 * When a Phone is selected as Desktop's Audio Output:
 * - Desktop's local [DesktopPlaybackEngine] is paused/stopped immediately.
 * - Audio plays on the Phone, while Desktop's player UI remains functional and synced.
 * - Switching back to a local Desktop audio output flushes `ACTION_PAUSE` to the Phone
 *   before closing the WebSocket so both devices never play simultaneously.
 */
internal object PhoneConnectController {
    private const val KEY_SAVED_PHONES = "connect_saved_phones_v1"
    private const val PING_INTERVAL_MS = 10_000L

    data class State(
        val devices: List<PhoneConnectDevice> = emptyList(),
        val connectedDeviceId: String? = null,
        val connectedName: String? = null,
        val connectingDeviceId: String? = null,
        val discovering: Boolean = false,
        val pairing: Boolean = false,
        val error: String? = null,
    ) {
        val connected: Boolean get() = connectedDeviceId != null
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

    @Volatile private var routeGeneration = 0L
    @Volatile private var pauseReceipt: Pair<Long, kotlinx.coroutines.CompletableDeferred<Unit>>? = null
    private val sendMutex = Mutex()
    @Volatile private var session: DefaultClientWebSocketSession? = null
    private var connectionJob: Job? = null
    @Volatile private var activeDevice: SavedPhoneDevice? = null
    @Volatile private var serviceRef: DesktopPlaybackService? = null
    @Volatile private var lastSeq: Long = -1L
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

    fun connect(deviceId: String) {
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
        disconnectInternal(resumeHere = false)
        activeDevice = saved
        val connectionGeneration = routeGeneration
        lastSeq = -1L
        _state.update { it.copy(connectingDeviceId = saved.deviceId, error = null) }
        publishDevices()

        val svc = serviceRef
        val localEngineState = svc?.engine?.state?.value
        val localQueue = svc?.liveQueue?.value
        val wasPlayingLocal = svc?.engine?.playingOrStarting == true
        val localPos = localEngineState?.positionMs?.coerceAtLeast(0L) ?: 0L
        val localTracks = localQueue?.songs
            ?.filter { it.localPath == null && it.localUri == null }
            ?.take(ConnectProtocol.MAX_QUEUE_ITEMS)
            ?.map { it.toConnectTrack() }
            .orEmpty()
        val localIdx = localQueue?.current?.videoId?.let { vid ->
            localTracks.indexOfFirst { it.videoId == vid }.takeIf { it >= 0 }
        } ?: 0
        val localRepeat = svc?.repeatState?.value

        // Stop local desktop audio immediately so both devices never play together.
        svc?.engine?.pause()

        connectionJob = scope.launch {
            var disconnectError: String? = null
            var unauthorized = false
            try {
                httpClient.webSocket(
                    urlString = "ws://${saved.host}:${saved.port}/connect/ws",
                    request = {
                        header(HttpHeaders.Authorization, "Bearer ${saved.token}")
                        val receiver = DesktopConnectHost.state.value
                        if (saved.pairedClientId == null && receiver.running) {
                            header("X-BitChord-Receiver-Id", receiver.deviceId)
                            header("X-BitChord-Receiver-Port", receiver.port.toString())
                        }
                    },
                ) {
                    session = this
                    val pingJob = launch {
                        while (isActive) {
                            sendFrame(ConnectClientFrame.ping(System.currentTimeMillis()))
                            delay(PING_INTERVAL_MS)
                        }
                    }
                    try {
                        for (frame in incoming) {
                            if (frame !is Frame.Text) continue
                            val serverFrame = runCatching {
                                json.decodeFromString<ConnectServerFrame>(frame.readText())
                            }.getOrNull() ?: continue
                            if (connectionGeneration != routeGeneration && serverFrame.type != ConnectProtocol.FRAME_PAUSED) continue
                            handleServerFrame(
                                device = saved,
                                frame = serverFrame,
                                initialHandoff = Triple(wasPlayingLocal, localTracks, Triple(localIdx, localPos, localRepeat)),
                            )
                        }
                        val reason = closeReason.await()
                        if (reason?.code == CloseReason.Codes.VIOLATED_POLICY.code) {
                            unauthorized = true
                            disconnectError = "Device was unpaired on Phone. Pair again."
                        }
                    } finally {
                        pingJob.cancel()
                        if (session === this) session = null
                    }
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (e: Exception) {
                DesktopTrackLog.log("phone-connect: ws failed for ${saved.host}:${saved.port}: ${e.message}")
                disconnectError = "Couldn't reach ${saved.name} (${saved.host}:${saved.port})"
            } finally {
                if (connectionGeneration == routeGeneration) {
                    if (unauthorized) {
                        synchronized(lock) {
                            savedPhones.remove(saved.deviceId)
                            persistSavedPhonesLocked()
                        }
                    }
                    activeDevice = null
                    _remote.value = PhoneRemotePlaybackState()
                    _state.update {
                        it.copy(
                            connectedDeviceId = null,
                            connectedName = null,
                            connectingDeviceId = null,
                            error = disconnectError,
                        )
                    }
                    publishDevices()
                }
            }
        }
    }

    fun disconnect(resumeHere: Boolean) {
        disconnectInternal(resumeHere)
    }

    fun forgetDevice(deviceId: String) {
        if (_state.value.connectedDeviceId == deviceId || _state.value.connectingDeviceId == deviceId) {
            disconnectInternal(resumeHere = false)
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

    internal fun rememberReturnRoute(clientId: String, id: String, name: String, host: String, port: Int, token: String) {
        if (id.isBlank() || id.length > 128 || port !in 1..65535) return
        synchronized(lock) {
            val existing = savedPhones[id]
            if (existing != null && existing.pairedClientId != clientId) return
            val route = SavedPhoneDevice(id, name, host, port, reverseToken(token), pairedClientId = clientId)
            if (existing?.copy(lastConnectedMs = 0L) == route) return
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

    private fun disconnectInternal(resumeHere: Boolean) {
        val generation = ++routeGeneration
        val prevSession = session
        val prevJob = connectionJob
        val prevRemote = _remote.value
        session = null
        connectionJob = null
        activeDevice = null

        fun clearRoute() {
            _remote.value = PhoneRemotePlaybackState()
            _state.update { it.copy(connectedDeviceId = null, connectedName = null, connectingDeviceId = null) }
            publishDevices()
        }

        if (resumeHere && prevSession != null) {
            val trackToResume = prevRemote.track?.toDesktopConnectSong()
            val pos = prevRemote.estimatedPositionMs()
            val shouldPlay = prevRemote.isPlaying
            val queueSongs = prevRemote.queue.map { it.toDesktopConnectSong() }
            scope.launch {
                val confirmed = pauseBeforeReturn(prevSession, generation, "handoff_to_pc")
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
        initialHandoff: Triple<Boolean, List<ConnectTrack>, Triple<Int, Long, String?>>,
    ) {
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
            ConnectProtocol.FRAME_WELCOME -> {
                val now = System.currentTimeMillis()
                val offset = if (frame.serverMs > 0L) frame.serverMs - now else 0L
                val resolvedName = frame.deviceName?.takeIf { it.isNotBlank() } ?: device.name
                synchronized(lock) {
                    savedPhones[device.deviceId] = device.copy(name = resolvedName, lastConnectedMs = now)
                    persistSavedPhonesLocked()
                }
                val s = frame.state
                val q = frame.queue
                if (s != null) lastSeq = s.seq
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
                    durationMs = s?.durationMs ?: 0L,
                    volume = s?.volume ?: 1f,
                    repeatMode = s?.repeatMode ?: ConnectProtocol.REPEAT_OFF,
                    shuffle = s?.shuffle ?: false,
                    clockOffsetMs = offset,
                )
                _state.update {
                    it.copy(
                        connectedDeviceId = device.deviceId,
                        connectedName = resolvedName,
                        connectingDeviceId = null,
                        error = null,
                    )
                }
                publishDevices()

                val (wasPlayingLocal, localTracks, tail) = initialHandoff
                val (localIdx, localPos, localRepeat) = tail
                val phoneHasTrack = s?.track != null
                if (wasPlayingLocal && localTracks.isNotEmpty()) {
                    sendFrame(
                        ConnectClientFrame.control(
                            action = ConnectProtocol.ACTION_LOAD_QUEUE,
                            tracks = localTracks,
                            index = localIdx,
                            positionMs = localPos,
                            play = true,
                            repeatMode = localRepeat,
                        ),
                    )
                } else if (!phoneHasTrack && localTracks.isNotEmpty()) {
                    sendFrame(
                        ConnectClientFrame.control(
                            action = ConnectProtocol.ACTION_LOAD_QUEUE,
                            tracks = localTracks,
                            index = localIdx,
                            positionMs = localPos,
                            play = false,
                            repeatMode = localRepeat,
                        ),
                    )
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
                _remote.update {
                    it.copy(
                        track = s.track,
                        queueIndex = s.queueIndex,
                        isPlaying = s.isPlaying,
                        isLoading = s.isLoading,
                        buffering = s.buffering,
                        positionMs = s.positionMs,
                        anchorMs = s.anchorMs,
                        durationMs = s.durationMs,
                        volume = s.volume,
                        repeatMode = s.repeatMode,
                        shuffle = s.shuffle,
                    )
                }
            }
        }
    }

    private val probing = java.util.concurrent.atomic.AtomicBoolean()

    private fun probeSavedPhones() {
        val snapshot = synchronized(lock) { savedPhones.values.toList() }
        if (snapshot.isEmpty() || !probing.compareAndSet(false, true)) return
        scope.launch {
            for (saved in snapshot) {
                runCatching {
                    val res = kotlinx.coroutines.withTimeout(3500L) { httpClient.get("http://${saved.host}:${saved.port}/connect/info") }
                    if (res.status.isSuccess()) {
                        val info = json.decodeFromString<ConnectHostInfo>(res.bodyAsText())
                        if (info.deviceId != saved.deviceId) return@runCatching
                        onPeerDiscovered(
                            ConnectDiscoveredPeer(
                                deviceId = info.deviceId,
                                deviceName = info.deviceName.ifBlank { saved.name },
                                platform = info.platform,
                                host = saved.host,
                                port = saved.port,
                            ),
                        )
                        if (info.isPlaying) java.awt.EventQueue.invokeLater {
                            val local = serviceRef?.engine?.state?.value
                            if (local != null && !local.isPlaying && !local.isLoading &&
                                !_state.value.connected && _state.value.connectingDeviceId == null
                            ) connect(saved.deviceId)
                        }
                    }
                }
            }
        }.invokeOnCompletion { probing.set(false) }
    }

    private fun sendControl(frame: ConnectClientFrame) {
        val active = session ?: return
        scope.launch { sendRaw(active, frame) }
    }

    private suspend fun pauseBeforeReturn(socket: DefaultClientWebSocketSession, generation: Long, reason: String): Boolean {
        val receipt = kotlinx.coroutines.CompletableDeferred<Unit>()
        pauseReceipt = generation to receipt
        return try {
            com.music.bitchord.data.connect.confirmHandoff(
                pauseAndFlush = {
                    val pause = ConnectClientFrame.control(ConnectProtocol.ACTION_PAUSE).copy(clientMs = generation)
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

    private suspend fun sendRaw(target: DefaultClientWebSocketSession, frame: ConnectClientFrame) {
        sendMutex.withLock {
            runCatching { target.send(Frame.Text(json.encodeToString(frame))) }
        }
    }

    private fun publishDevices() {
        val st = _state.value
        val merged = synchronized(lock) {
            val byId = LinkedHashMap<String, PhoneConnectDevice>()
            for (d in discoveredPeers.values) {
                val saved = savedPhones[d.deviceId]
                byId[d.deviceId] = PhoneConnectDevice(
                    id = d.deviceId,
                    name = d.deviceName,
                    host = d.host,
                    port = d.port,
                    paired = saved != null,
                    online = true,
                    connecting = st.connectingDeviceId == d.deviceId,
                    connected = st.connectedDeviceId == d.deviceId,
                )
            }
            for (s in savedPhones.values) {
                if (s.deviceId !in byId) {
                    byId[s.deviceId] = PhoneConnectDevice(
                        id = s.deviceId,
                        name = s.name,
                        host = s.host,
                        port = s.port,
                        paired = true,
                        online = st.connectedDeviceId == s.deviceId,
                        connecting = st.connectingDeviceId == s.deviceId,
                        connected = st.connectedDeviceId == s.deviceId,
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
