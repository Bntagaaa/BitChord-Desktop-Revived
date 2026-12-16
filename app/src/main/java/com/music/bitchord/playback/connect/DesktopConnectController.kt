package com.music.bitchord.playback.connect

import android.content.Context
import android.content.SharedPreferences
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.music.bitchord.auth.EncryptedPrefs
import com.music.bitchord.data.connect.ConnectCrypto
import com.music.bitchord.data.connect.ConnectDiscoveryPacket
import com.music.bitchord.data.connect.ConnectFailureReason
import com.music.bitchord.data.connect.ConnectHostInfo
import com.music.bitchord.data.connect.ConnectPairLink
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectSecureChannel
import com.music.bitchord.data.connect.ConnectV2AuthRequest
import com.music.bitchord.data.connect.HostIdentityMismatchException
import com.music.bitchord.data.connect.ProtocolIncompatibleException
import com.music.bitchord.playback.cast.CastController
import com.music.bitchord.wear.WearBridge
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

@Serializable
data class SavedDesktopDevice(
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

/**
 * Discovery, pairing, and connection state for BitChord PC LAN Connect.
 *
 * Mirrors [CastController]'s role for desktop receivers on the same Wi-Fi (discovered via
 * Android's [NsdManager]) or reached manually by IP/Tailscale.
 */
object DesktopConnectController {
    private const val TAG = "BitChordConnect"
    private const val PREFS_NAME = "bitchord_desktop_connect"
    private const val PREFS_SECURE_NAME = "bitchord_desktop_connect_secure"
    private const val KEY_CLIENT_ID = "client_id"
    private const val KEY_SAVED_DEVICES = "saved_devices_v1"

    data class Device(
        val id: String,
        val name: String,
        val host: String,
        val port: Int,
        val paired: Boolean,
        val online: Boolean,
        val connecting: Boolean,
        val connected: Boolean,
        val requiresRepair: Boolean = false,
        val shortFingerprint: String = "",
    )

    data class State(
        val devices: List<Device> = emptyList(),
        val connectedDeviceId: String? = null,
        val connectedName: String? = null,
        val connectingDeviceId: String? = null,
        val discovering: Boolean = false,
        val initialized: Boolean = false,
        val pairing: Boolean = false,
        val error: String? = null,
    ) {
        val connected: Boolean get() = connectedDeviceId != null
        val connecting: Boolean get() = connectingDeviceId != null
    }

    private data class DiscoveredDesktop(
        val id: String,
        val name: String,
        val host: String,
        val port: Int,
        val serviceName: String,
        val identityFingerprint: String = "",
        val protocolVersion: Int = ConnectProtocol.VERSION,
    )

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
                    writeTimeout(8, TimeUnit.SECONDS)
                }
            }
        }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** The connected PC's volume, 0..1. */
    private val _volume = MutableStateFlow(1f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val lock = Any()
    private val savedDevices = LinkedHashMap<String, SavedDesktopDevice>()
    private val discoveredDevices = LinkedHashMap<String, DiscoveredDesktop>()

    @Volatile private var appContext: Context? = null
    @Volatile private var prefs: SharedPreferences? = null
    @Volatile private var playback: DesktopConnectPlayback? = null
    @Volatile private var started = false

    private val startupLog = java.util.logging.Logger.getLogger(TAG)
    private var startup: Job? = null

    fun ensureStarted(context: Context) {
        if (started) return
        synchronized(lock) {
            if (started || startup?.isActive == true) return
            val app = context.applicationContext
            startup = scope.launch {
                try {
                    val store = EncryptedPrefs.openForConnect(app, PREFS_SECURE_NAME, PREFS_NAME)
                    AndroidConnectHost.ensureIdentity(app)
                    val raw = store.getString(KEY_SAVED_DEVICES, null).orEmpty()
                    synchronized(lock) {
                        loadSavedDevicesLocked(raw)
                        prefs = store
                        appContext = app
                        started = true
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    startupLog.log(java.util.logging.Level.WARNING, "Cross Control client could not initialize", failure)
                    _state.update { it.copy(error = "Cross Control secure setup failed. Reopen settings to retry.") }
                    return@launch
                } catch (failure: LinkageError) {
                    startupLog.log(java.util.logging.Level.WARNING, "Cross Control client is unavailable on this Android runtime", failure)
                    _state.update { it.copy(error = "Cross Control is unavailable on this Android device.") }
                    return@launch
                }

                try {
                    val manager = app.getSystemService(android.net.ConnectivityManager::class.java)
                    manager?.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: android.net.Network) = probeSavedDevices()
                    })
                } catch (failure: Exception) {
                    startupLog.log(java.util.logging.Level.WARNING, "Cross Control network callback registration failed", failure)
                }
                _state.update { it.copy(initialized = true, error = null) }
                publishDevices()
                while (isActive) {
                    if (playback != null && !_state.value.connected) probeSavedDevices()
                    kotlinx.coroutines.delay(4000L)
                }
            }
        }
    }

    fun attach(target: DesktopConnectPlayback) {
        playback = target
        probeSavedDevices()
    }

    fun detach(target: DesktopConnectPlayback) {
        if (playback === target) playback = null
    }

    /**
     * Starts on-demand mDNS + UDP broadcast discovery for BitChord PCs while the picker dialog or
     * Connect settings screen is open. Returns a stop function to release listeners and locks.
     */
    fun discover(): () -> Unit {
        val app = appContext ?: return {}
        val nsd = app.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifi?.createMulticastLock("bitchord-connect-mdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val resolveQueue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val resolverJob = if (nsd != null) {
            scope.launch {
                for (info in resolveQueue) {
                    val resolved = resolveServiceCompat(nsd, info) ?: continue
                    onServiceResolved(resolved)
                }
            }
        } else null

        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "mDNS start discovery failed: $errorCode")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "mDNS stop discovery failed: $errorCode")
            }

            override fun onDiscoveryStarted(serviceType: String) {
                _state.update { it.copy(discovering = true) }
            }

            override fun onDiscoveryStopped(serviceType: String) {}

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.contains(ConnectProtocol.MDNS_SERVICE_TYPE)) {
                    resolveQueue.trySend(serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                synchronized(lock) {
                    val toRemove = discoveredDevices.entries
                        .filter { it.value.serviceName == serviceInfo.serviceName }
                        .map { it.key }
                    toRemove.forEach { discoveredDevices.remove(it) }
                }
                publishDevices()
            }
        }

        if (nsd != null) {
            runCatching {
                nsd.discoverServices(ConnectProtocol.MDNS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            }.onFailure {
                Log.w(TAG, "Unable to start mDNS discovery", it)
            }
        }

        // Fast UDP broadcast discovery fallback (works even when mDNS/NSD is blocked by router/firewall).
        val udpSocket = runCatching {
            DatagramSocket().apply {
                broadcast = true
                soTimeout = 1_500
            }
        }.getOrNull()
        val udpJob = scope.launch {
            _state.update { it.copy(discovering = true) }
            val myId = getOrCreateClientId()
            val myName = deviceDisplayName()
            val probe = ConnectDiscoveryPacket(
                kind = ConnectProtocol.DISCOVERY_PROBE,
                deviceId = myId,
                deviceName = myName,
                platform = "android",
                port = AndroidConnectHost.currentPort(),
            )
            val probeBytes = json.encodeToString(probe).toByteArray(StandardCharsets.UTF_8)
            val sock = udpSocket ?: return@launch
            // Send 2 quick probes spaced 400ms apart for reliability over Wi-Fi.
            launch {
                repeat(2) { attempt ->
                    for (addr in discoverBroadcastAddresses()) {
                        runCatching {
                            sock.send(DatagramPacket(probeBytes, probeBytes.size, addr, ConnectProtocol.DISCOVERY_PORT))
                        }
                    }
                    if (attempt == 0) kotlinx.coroutines.delay(400L)
                }
            }
            val buf = ByteArray(2048)
            while (isActive && !sock.isClosed) {
                val packet = DatagramPacket(buf, buf.size)
                val ok = runCatching { sock.receive(packet) }.isSuccess
                if (!ok) continue
                val text = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                val msg = runCatching { json.decodeFromString<ConnectDiscoveryPacket>(text) }.getOrNull() ?: continue
                if (msg.deviceId == myId) continue
                if (!msg.platform.equals("pc", ignoreCase = true)) continue
                val senderIp = packet.address?.hostAddress ?: continue
                val port = msg.port.takeIf { it in 1..65535 } ?: continue
                registerDiscoveredPeer(
                    id = msg.deviceId,
                    name = msg.deviceName.ifBlank { senderIp },
                    host = senderIp,
                    port = port,
                    serviceName = "udp-${msg.deviceId}",
                    identityFingerprint = ConnectPairLink.normalizeFingerprint(msg.identityFingerprint).orEmpty(),
                    protocolVersion = msg.protocolVersion,
                )
            }
        }

        probeSavedDevices()
        publishDevices()
        return {
            if (nsd != null) runCatching { nsd.stopServiceDiscovery(listener) }
            resolveQueue.close()
            resolverJob?.cancel()
            udpJob.cancel()
            runCatching { udpSocket?.close() }
            runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
            _state.update { it.copy(discovering = false) }
        }
    }

    internal fun localClientId(): String = getOrCreateClientId()

    internal fun localIdentity(): ConnectCrypto.IdentityKeyPair {
        val app = checkNotNull(appContext) { "Cross Control client is unavailable" }
        return AndroidConnectHost.ensureIdentity(app)
    }

    /** Connects to an already-paired PC using its saved v2 pairing secret & pinned identity. */
    fun connect(deviceId: String) {
        val candidate = synchronized(lock) {
            val base = savedDevices[deviceId] ?: return
            val live = discoveredDevices[deviceId]
            val useLive = live != null &&
                (live.identityFingerprint.isBlank() || ConnectCrypto.constantTimeEquals(live.identityFingerprint, base.identityFingerprint))
            if (useLive) {
                base.copy(host = live!!.host, port = live.port, name = live.name.ifBlank { base.name })
            } else {
                base
            }
        }
        if (candidate.requiresRepair) {
            _state.update {
                it.copy(error = ConnectFailureReason.PROTOCOL_INCOMPATIBLE.userMessage(candidate.name))
            }
            return
        }
        val target = playback
        if (target == null) {
            _state.update { it.copy(error = "Playback service is not ready yet. Try again in a moment.") }
            return
        }
        // One remote speaker at a time.
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
        if (WearBridge.watchOutput.value.active) WearBridge.leaveWatchOutput()

        _state.update { it.copy(connectingDeviceId = candidate.deviceId, error = null) }
        publishDevices()
        target.connectTo(candidate)
    }

    /**
     * Requests 1-tap pairing with a discovered PC (shows an Allow/Decline popup on PC).
     */
    fun pairWithPrompt(host: String, port: Int, expectedFingerprint: String? = null) {
        val cleanHost = host.trim()
        if (!ConnectPairLink.isValidHost(cleanHost) || port !in 1..65535) {
            _state.update { it.copy(error = "Invalid PC host or port.") }
            return
        }
        _state.update { it.copy(pairing = true, error = null) }
        scope.launch {
            val result = performPair(
                host = cleanHost,
                port = port,
                pin = "",
                mode = ConnectProtocol.PAIR_MODE_PROMPT,
                expectedFingerprint = expectedFingerprint,
            )
            result.onSuccess { saved ->
                synchronized(lock) {
                    savedDevices[saved.deviceId] = saved
                    persistSavedDevicesLocked()
                }
                _state.update { it.copy(pairing = false, error = null) }
                publishDevices()
                withContext(Dispatchers.Main) {
                    connect(saved.deviceId)
                }
            }.onFailure { err ->
                _state.update { it.copy(pairing = false, error = formatPairError(err)) }
            }
        }
    }

    /**
     * Pairs with a PC at [host]:[port] using its 6-digit [pin], saves its secret & pinned identity,
     * and immediately connects.
     */
    fun pairAndConnect(host: String, port: Int, pin: String, expectedFingerprint: String? = null) {
        val cleanHost = host.trim()
        val cleanPin = pin.filter(Char::isDigit)
        if (!ConnectPairLink.isValidHost(cleanHost)) {
            _state.update { it.copy(error = "Enter a valid PC IP address or pairing link.") }
            return
        }
        if (port !in 1..65535) {
            _state.update { it.copy(error = "Invalid port number.") }
            return
        }
        if (cleanPin.length < ConnectProtocol.MIN_PIN_LENGTH) {
            _state.update { it.copy(error = "Enter the ${ConnectProtocol.MIN_PIN_LENGTH}-digit PIN shown on BitChord PC.") }
            return
        }
        _state.update { it.copy(pairing = true, error = null) }
        scope.launch {
            val result = performPair(
                host = cleanHost,
                port = port,
                pin = cleanPin,
                mode = ConnectProtocol.PAIR_MODE_PIN,
                expectedFingerprint = expectedFingerprint,
            )
            result.onSuccess { saved ->
                synchronized(lock) {
                    savedDevices[saved.deviceId] = saved
                    persistSavedDevicesLocked()
                }
                _state.update { it.copy(pairing = false, error = null) }
                publishDevices()
                withContext(Dispatchers.Main) {
                    connect(saved.deviceId)
                }
            }.onFailure { err ->
                _state.update { it.copy(pairing = false, error = formatPairError(err)) }
            }
        }
    }

    /** Parses a `bitchord-connect://pair?...` URI or `host[:port]` string and pairs with it. */
    fun pairFromManualInput(hostOrLink: String, portText: String, pinText: String) {
        val parsed = ConnectPairLink.parse(hostOrLink)
        if (parsed == null) {
            _state.update { it.copy(error = "Enter a valid IP address (e.g. 192.168.1.50) or pairing link.") }
            return
        }
        val port = if (hostOrLink.trim().startsWith("${ConnectProtocol.LINK_SCHEME}://", ignoreCase = true) ||
            hostOrLink.contains(':')
        ) {
            parsed.port
        } else {
            portText.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: parsed.port
        }
        val pin = pinText.filter(Char::isDigit).ifBlank { parsed.pin.orEmpty() }
        pairAndConnect(parsed.host, port, pin, expectedFingerprint = parsed.fingerprint)
    }

    fun disconnect(resumeHere: Boolean) {
        if (resumeHere && playback?.active == true) {
            playback?.disconnect(true)
            return
        }
        playback?.disconnect(resumeHere)
        _state.update {
            it.copy(
                connectedDeviceId = null,
                connectedName = null,
                connectingDeviceId = null,
                error = null,
            )
        }
        publishDevices()
    }

    fun forgetDevice(deviceId: String) {
        if (_state.value.connectedDeviceId == deviceId || _state.value.connectingDeviceId == deviceId) {
            playback?.disconnect(resumeHere = false)
        }
        synchronized(lock) {
            savedDevices.remove(deviceId)
            persistSavedDevicesLocked()
        }
        _state.update {
            it.copy(
                connectedDeviceId = it.connectedDeviceId?.takeUnless { id -> id == deviceId },
                connectedName = if (it.connectedDeviceId == deviceId) null else it.connectedName,
                connectingDeviceId = it.connectingDeviceId?.takeUnless { id -> id == deviceId },
            )
        }
        publishDevices()
    }

    internal fun authenticateReverseV2(
        clientId: String,
        clientFingerprint: String,
        transcriptHash: ByteArray,
        tokenProof: String,
    ): AndroidPairedPeer? = synchronized(lock) {
        if (clientId.isBlank() || clientFingerprint.isBlank() || tokenProof.isBlank()) return@synchronized null
        val localClientId = getOrCreateClientId()
        savedDevices.values.firstOrNull { saved ->
            saved.pairedClientId == null &&
                !saved.requiresRepair &&
                ConnectCrypto.constantTimeEquals(saved.identityFingerprint, clientFingerprint) &&
                ConnectCrypto.verifyTokenProof(
                    ConnectCrypto.deriveReverseToken(saved.token, saved.deviceId, localClientId),
                    transcriptHash,
                    ConnectSecureChannel.LABEL_TOKEN_PROOF,
                    tokenProof,
                )
        }?.let {
            AndroidPairedPeer(
                clientId = it.deviceId,
                clientName = it.name,
                platform = "pc",
                token = it.token,
                identityFingerprint = it.identityFingerprint,
                protocolVersion = ConnectProtocol.VERSION,
            )
        }
    }

    internal fun returnDevice(
        clientId: String,
        advertised: String?,
        reverse: Boolean,
        peerFingerprint: String? = null,
    ): String? =
        synchronized(lock) {
            savedDevices.values.firstOrNull {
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
            val existing = savedDevices[receiverId]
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
                SavedDesktopDevice(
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
            if (existing?.copy(lastConnectedMs = 0L) == route.copy(lastConnectedMs = 0L)) return
            savedDevices[receiverId] = route
            persistSavedDevicesLocked()
        }
        publishDevices()
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun setVolume(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        _volume.value = clamped
        playback?.setVolume(clamped)
    }

    internal fun onConnected(device: SavedDesktopDevice, liveName: String?) {
        val resolvedName = liveName?.takeIf { it.isNotBlank() } ?: device.name
        synchronized(lock) {
            // Handshake verified pinned identity: safe to persist verified host/port/name.
            savedDevices[device.deviceId] = device.copy(
                name = resolvedName,
                lastConnectedMs = System.currentTimeMillis(),
            )
            persistSavedDevicesLocked()
        }
        _state.update {
            it.copy(
                connectedDeviceId = device.deviceId,
                connectedName = resolvedName,
                connectingDeviceId = null,
                error = null,
            )
        }
        publishDevices()
    }

    internal fun onDisconnected(errorMessage: String? = null, unauthorizedDeviceId: String? = null) {
        if (unauthorizedDeviceId != null) {
            synchronized(lock) {
                savedDevices.remove(unauthorizedDeviceId)
                persistSavedDevicesLocked()
            }
        }
        _state.update {
            it.copy(
                connectedDeviceId = null,
                connectedName = null,
                connectingDeviceId = null,
                error = errorMessage,
            )
        }
        publishDevices()
    }

    internal fun onRemoteVolume(level: Float) {
        _volume.value = level.coerceIn(0f, 1f)
    }

    private fun formatPairError(err: Throwable): String = when (err) {
        is ProtocolIncompatibleException -> ConnectFailureReason.PROTOCOL_INCOMPATIBLE.userMessage("PC")
        is HostIdentityMismatchException -> ConnectFailureReason.IDENTITY_MISMATCH.userMessage("PC")
        else -> err.message ?: "Pairing failed"
    }

    private suspend fun performPair(
        host: String,
        port: Int,
        pin: String,
        mode: String = ConnectProtocol.PAIR_MODE_PIN,
        expectedFingerprint: String? = null,
    ): Result<SavedDesktopDevice> = runCatching {
        val clientId = getOrCreateClientId()
        val clientName = deviceDisplayName()
        val clientIdentity = localIdentity()
        val hostState = AndroidConnectHost.state.value
        var pairedDevice: SavedDesktopDevice? = null
        httpClient.webSocket(urlString = "ws://$host:$port${ConnectProtocol.WS_V2_PATH}") {
            val hs = ConnectSecureChannel.performClientHandshake(
                session = this,
                clientId = clientId,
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
                    clientName = clientName,
                    platform = "android",
                    receiverId = hostState.deviceId.takeIf { hostState.running && it.isNotBlank() },
                    receiverPort = hostState.port.takeIf { hostState.running && it in 1..65535 },
                )
            }
            if (!hs.authResponse.ok || hs.authResponse.token.isNullOrBlank()) {
                val msg = hs.authResponse.message?.takeIf { it.isNotBlank() }
                    ?: hs.authResponse.error
                    ?: "Pairing rejected"
                throw IllegalStateException(msg)
            }
            pairedDevice = SavedDesktopDevice(
                deviceId = hs.authResponse.deviceId ?: hs.hostHello.deviceId,
                name = hs.authResponse.deviceName?.ifBlank { null } ?: hs.hostHello.deviceName.ifBlank { host },
                host = host,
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

    private suspend fun onServiceResolved(info: NsdServiceInfo) {
        val host = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
                ?: info.hostAddresses.firstOrNull { !it.isLoopbackAddress }?.hostAddress
        } else {
            @Suppress("DEPRECATION")
            info.host?.hostAddress
        } ?: return
        val port = info.port.takeIf { it in 1..65535 } ?: return
        val attrs = runCatching { info.attributes }.getOrDefault(emptyMap())
        val platform = attrs["platform"]?.decodeToString()?.trim().orEmpty()
        if (platform.isNotEmpty() && !platform.equals("pc", ignoreCase = true)) return
        var id = attrs["id"]?.decodeToString()?.trim().orEmpty()
        var name = attrs["name"]?.decodeToString()?.trim().orEmpty()
        var fp = ConnectPairLink.normalizeFingerprint(attrs["fp"]?.decodeToString()).orEmpty()
        var version = attrs["v"]?.decodeToString()?.toIntOrNull() ?: ConnectProtocol.VERSION

        // Fallback to HTTP /connect/info if TXT records were stripped by the router.
        if (id.isEmpty() || name.isEmpty() || fp.isEmpty()) {
            val hostInfo = runCatching {
                val res = httpClient.get("http://$host:$port/connect/info")
                if (res.status.isSuccess()) json.decodeFromString<ConnectHostInfo>(res.bodyAsText()) else null
            }.getOrNull()
            if (hostInfo != null) {
                if (!hostInfo.platform.equals("pc", ignoreCase = true)) return
                id = hostInfo.deviceId
                name = hostInfo.deviceName
                fp = ConnectPairLink.normalizeFingerprint(hostInfo.identityFingerprint).orEmpty()
                version = hostInfo.protocolVersion
            }
        }
        if (id.isEmpty()) id = "$host:$port"
        if (name.isEmpty()) name = info.serviceName

        registerDiscoveredPeer(
            id = id,
            name = name,
            host = host,
            port = port,
            serviceName = info.serviceName,
            identityFingerprint = fp,
            protocolVersion = version,
        )
    }

    private fun registerDiscoveredPeer(
        id: String,
        name: String,
        host: String,
        port: Int,
        serviceName: String,
        identityFingerprint: String = "",
        protocolVersion: Int = ConnectProtocol.VERSION,
    ) {
        // Do NOT overwrite savedDevices[id] host/port from unauthenticated discovery;
        // candidate endpoints are verified cryptographically during the v2 handshake.
        synchronized(lock) {
            discoveredDevices[id] = DiscoveredDesktop(
                id = id,
                name = name,
                host = host,
                port = port,
                serviceName = serviceName,
                identityFingerprint = identityFingerprint,
                protocolVersion = protocolVersion,
            )
        }
        publishDevices()
    }

    private val probing = java.util.concurrent.atomic.AtomicBoolean()

    private fun probeSavedDevices() {
        val snapshot = synchronized(lock) { savedDevices.values.toList() }
        if (snapshot.isEmpty() || !probing.compareAndSet(false, true)) return
        scope.launch {
            val clientId = getOrCreateClientId()
            val clientIdentity = localIdentity()
            for (saved in snapshot) {
                if (saved.requiresRepair) continue
                runCatching {
                    // 1. Lightweight reachability + pinned identity check via /connect/info
                    val infoRes = kotlinx.coroutines.withTimeout(2_500L) {
                        httpClient.get("http://${saved.host}:${saved.port}/connect/info")
                    }
                    if (!infoRes.status.isSuccess()) return@runCatching
                    val info = json.decodeFromString<ConnectHostInfo>(infoRes.bodyAsText())
                    if (info.deviceId != saved.deviceId) return@runCatching
                    if (!info.platform.equals("pc", ignoreCase = true)) return@runCatching
                    if (info.protocolVersion < ConnectProtocol.MIN_SUPPORTED_VERSION) return@runCatching
                    val infoFp = ConnectPairLink.normalizeFingerprint(info.identityFingerprint).orEmpty()
                    if (infoFp.isNotBlank() && !ConnectCrypto.constantTimeEquals(infoFp, saved.identityFingerprint)) {
                        return@runCatching
                    }
                    registerDiscoveredPeer(
                        id = saved.deviceId,
                        name = info.deviceName.ifBlank { saved.name },
                        host = saved.host,
                        port = saved.port,
                        serviceName = "saved-${saved.deviceId}",
                        identityFingerprint = saved.identityFingerprint,
                        protocolVersion = info.protocolVersion,
                    )

                    // 2. Only open an authenticated v2 probe session when phone is idle and eligible to auto-attach
                    val eligibleForAutoAttach = withContext(Dispatchers.Main) {
                        playback?.canAutoAttach() == true && !_state.value.connected &&
                            !_state.value.connecting && !CastController.state.value.casting && !WearBridge.watchOutput.value.active
                    }
                    if (!eligibleForAutoAttach) return@runCatching

                    var isPlaying = false
                    kotlinx.coroutines.withTimeout(3_500L) {
                        httpClient.webSocket(urlString = "ws://${saved.host}:${saved.port}${ConnectProtocol.WS_V2_PATH}") {
                            val hs = ConnectSecureChannel.performClientHandshake(
                                session = this,
                                clientId = clientId,
                                clientIdentity = clientIdentity,
                                expectedHostFingerprint = saved.identityFingerprint,
                                expectedHostDeviceId = saved.deviceId,
                                helloTimeoutMs = 2_500L,
                                authTimeoutMs = 2_500L,
                            ) { transcriptHash ->
                                ConnectV2AuthRequest(
                                    kind = ConnectProtocol.AUTH_KIND_PROBE,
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
                                )
                            }
                            if (hs.authResponse.ok) {
                                isPlaying = hs.authResponse.isPlaying
                            }
                            hs.session.close(CloseReason(CloseReason.Codes.NORMAL, "probed"))
                        }
                    }
                    if (isPlaying) withContext(Dispatchers.Main) {
                        if (playback?.canAutoAttach() == true && !_state.value.connected &&
                            !_state.value.connecting && !CastController.state.value.casting && !WearBridge.watchOutput.value.active
                        ) connect(saved.deviceId)
                    }
                }
            }
        }.invokeOnCompletion { probing.set(false) }
    }

    private fun discoverBroadcastAddresses(): List<InetAddress> = runCatching {
        val result = linkedSetOf<InetAddress>()
        val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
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

    private suspend fun resolveServiceCompat(nsd: NsdManager, info: NsdServiceInfo): NsdServiceInfo? =
        withTimeoutOrNull(4_000L) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                suspendCancellableCoroutine { cont ->
                    val executor = Executors.newSingleThreadExecutor()
                    val callback = object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                            runCatching { nsd.unregisterServiceInfoCallback(this) }
                            if (cont.isActive) cont.resume(serviceInfo)
                        }

                        override fun onServiceLost() {}

                        override fun onServiceInfoCallbackUnregistered() {
                            executor.shutdown()
                        }
                    }
                    try {
                        nsd.registerServiceInfoCallback(info, executor, callback)
                        cont.invokeOnCancellation {
                            runCatching { nsd.unregisterServiceInfoCallback(callback) }
                            executor.shutdown()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "registerServiceInfoCallback failed", e)
                        executor.shutdown()
                        if (cont.isActive) cont.resume(null)
                    }
                }
            } else {
                suspendCancellableCoroutine { cont ->
                    try {
                        @Suppress("DEPRECATION")
                        nsd.resolveService(
                            info,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                                    if (cont.isActive) cont.resume(null)
                                }

                                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                                    if (cont.isActive) cont.resume(serviceInfo)
                                }
                            },
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "resolveService failed", e)
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }

    private fun publishDevices() {
        val currentState = _state.value
        val merged = synchronized(lock) {
            val byId = LinkedHashMap<String, Device>()
            for (d in discoveredDevices.values) {
                val saved = savedDevices[d.id]
                val fp = saved?.identityFingerprint?.takeIf { it.isNotBlank() } ?: d.identityFingerprint
                byId[d.id] = Device(
                    id = d.id,
                    name = d.name,
                    host = d.host,
                    port = d.port,
                    paired = saved != null,
                    online = true,
                    connecting = currentState.connectingDeviceId == d.id,
                    connected = currentState.connectedDeviceId == d.id,
                    requiresRepair = saved?.requiresRepair == true,
                    shortFingerprint = if (fp.isNotBlank()) ConnectCrypto.formatShortFingerprint(fp) else "",
                )
            }
            for (s in savedDevices.values) {
                if (s.deviceId !in byId) {
                    byId[s.deviceId] = Device(
                        id = s.deviceId,
                        name = s.name,
                        host = s.host,
                        port = s.port,
                        paired = true,
                        online = currentState.connectedDeviceId == s.deviceId,
                        connecting = currentState.connectingDeviceId == s.deviceId,
                        connected = currentState.connectedDeviceId == s.deviceId,
                        requiresRepair = s.requiresRepair,
                        shortFingerprint = if (s.identityFingerprint.isNotBlank()) {
                            ConnectCrypto.formatShortFingerprint(s.identityFingerprint)
                        } else "",
                    )
                }
            }
            byId.values.sortedWith(
                compareByDescending<Device> { it.connected }
                    .thenByDescending { it.online }
                    .thenByDescending { it.paired }
                    .thenBy { it.name.lowercase() },
            )
        }
        _state.update { it.copy(devices = merged) }
    }

    private fun getOrCreateClientId(): String {
        val store = prefs ?: return UUID.randomUUID().toString()
        val existing = store.getString(KEY_CLIENT_ID, null)?.trim()
        if (!existing.isNullOrEmpty()) return existing
        val created = UUID.randomUUID().toString()
        store.edit().putString(KEY_CLIENT_ID, created).apply()
        return created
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

    private fun loadSavedDevicesLocked(raw: String) {
        if (raw.isBlank()) return
        val list = runCatching { json.decodeFromString<List<SavedDesktopDevice>>(raw) }.getOrDefault(emptyList())
        savedDevices.clear()
        list.forEach { savedDevices[it.deviceId] = it }
    }

    private fun persistSavedDevicesLocked() {
        val store = prefs ?: return
        runCatching {
            store.edit().putString(KEY_SAVED_DEVICES, json.encodeToString(savedDevices.values.toList())).apply()
        }
    }
}
