package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectAddon
import com.music.bitchord.data.connect.ConnectConnectionState
import com.music.bitchord.data.connect.ConnectCrypto
import com.music.bitchord.data.connect.ConnectPairingStatus
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectSessionMessage
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@Serializable
internal data class ConnectPairedPhoneRecord(
    val id: String,
    val name: String,
    val platform: String = "android",
    val form: String = "phone",
    val pairedAtMs: Long = 0L,
    val host: String? = null,
    val port: Int? = null,
)

internal data class ConnectPairingUiState(
    val deviceId: String,
    val name: String,
    val code: String? = null,
    val status: ConnectPairingStatus = ConnectPairingStatus.CONNECTING,
    val message: String? = null,
)

internal data class ConnectDeviceSnapshot(
    val id: String,
    val name: String,
    val host: String? = null,
    val port: Int = ConnectProtocol.DEFAULT_PORT,
    val paired: Boolean,
    val connected: Boolean,
    val reachable: Boolean,
    val state: ConnectSessionMessage.State? = null,
    val stateAtMs: Long = 0L,
    val queue: ConnectSessionMessage.Queue? = null,
    val addons: List<ConnectAddon>? = null,
) {
    /** Live playhead position in milliseconds, advancing at `state.rate` while playing. */
    fun positionMsNow(nowMs: Long = System.currentTimeMillis()): Long {
        val s = state ?: return 0L
        if (!s.playing || s.buffering) return s.positionMs.coerceAtLeast(0L)
        val elapsedMs = if (stateAtMs > 0L) (nowMs - stateAtMs).coerceAtLeast(0L) else 0L
        val rate = if (s.rate.isFinite() && s.rate > 0f) s.rate.toDouble() else 1.0
        val advanced = s.positionMs.coerceAtLeast(0L) + (elapsedMs * rate).toLong()
        return if (s.durationMs > 0L) advanced.coerceAtMost(s.durationMs) else advanced
    }
}

internal data class ConnectManagerSnapshot(
    val enabled: Boolean = true,
    val deviceId: String = "",
    val deviceName: String = "BitChord PC",
    val form: String = "desktop",
    val scanning: Boolean = false,
    val lastError: String? = null,
    val devices: List<ConnectDeviceSnapshot> = emptyList(),
    val pairing: ConnectPairingUiState? = null,
) {
    val connectedCount: Int get() = devices.count { it.connected }
}

/**
 * BitChord Connect v1.11 manager for Desktop.
 *
 * Mirrors `bitchord-rust/src/connect/mod.rs` and official `kushagrasinghx/BitChord` Android v1.11+:
 * - Android listens (`_bitchord._tcp`, default port `47231`, WebSocket `/connect`) and Desktop dials it.
 * - Discovery uses one-shot unicast mDNS, OS default gateways (hotspot/USB tether), and remembered IPs.
 * - Pairing uses ephemeral P-256 ECDH + HKDF-SHA256 with a 6-digit verification code.
 * - Every post-handshake message is sealed with AES-256-GCM and a replay-checked counter.
 */
internal object DesktopConnectHost {
    private const val KEY_ENABLED = "connect_v111_enabled"
    private const val KEY_DEVICE_ID = "connect_v111_device_id"
    private const val KEY_DEVICE_NAME = "connect_v111_device_name"
    private const val KEY_DEVICE_FORM = "connect_v111_device_form"
    private const val KEY_PAIRED_PHONES = "connect_v111_paired_phones"
    private const val SECRET_KEY_PREFIX = "connect_v111_key_"

    private const val SCAN_INTERVAL_MS = 12_000L
    private const val NETWORK_POLL_INTERVAL_MS = 4_000L
    private const val PLAYBACK_HEARTBEAT_MS = 3_000L

    private val storageJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val b64Enc = Base64.getEncoder()
    private val b64Dec = Base64.getDecoder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val persistence by lazy { DesktopPersistence() }
    private val secrets by lazy { ConnectSecretStore.shared }

    private val lock = Any()
    private val nextSessionId = AtomicLong(1L)
    private val scanningFlag = AtomicBoolean(false)
    private val diallingAddrs = HashSet<String>()

    private data class LiveEntry(
        var found: ConnectFoundPhone? = null,
        var link: ConnectLinkHandle? = null,
        var peerName: String? = null,
        var state: ConnectSessionMessage.State? = null,
        var stateAtMs: Long = 0L,
        var queue: ConnectSessionMessage.Queue? = null,
        var addons: List<ConnectAddon>? = null,
        var expectState: Boolean = false,
    )

    private val pairedPhones = LinkedHashMap<String, ConnectPairedPhoneRecord>()
    private val live = LinkedHashMap<String, LiveEntry>()

    private var deviceId: String = ""
    private var deviceName: String = "BitChord PC"
    private var deviceForm: String = "desktop"
    private var enabledGen: Long = 0L
    private var pairingAttempt: Long = 0L
    private var pairingState: ConnectPairingUiState? = null
    private var lastError: String? = null

    private var pairingJob: Job? = null
    private var scanJob: Job? = null
    private var backgroundLoopJob: Job? = null
    private var playbackHeartbeatJob: Job? = null
    private var lastNetworkSig: String = ""

    @Volatile private var serviceRef: DesktopPlaybackService? = null
    @Volatile private var lastPublishedState: ConnectSessionMessage.State? = null
    @Volatile private var lastPublishedStateAtMs: Long = 0L
    @Volatile private var lastPublishedQueueKey: String? = null
    @Volatile private var publishedTrackIds: List<String> = emptyList()

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _snapshot = MutableStateFlow(ConnectManagerSnapshot())
    val snapshot: StateFlow<ConnectManagerSnapshot> = _snapshot.asStateFlow()

    init {
        loadConfig()
        publishSnapshot()
    }

    private fun loadConfig() {
        val loadedEnabled = persistence.boolean(KEY_ENABLED, true)
        var loadedId = persistence.string(KEY_DEVICE_ID, "").trim()
        if (loadedId.isEmpty()) {
            loadedId = ConnectCrypto.randomId()
            persistence.saveString(KEY_DEVICE_ID, loadedId)
        }
        var loadedName = persistence.string(KEY_DEVICE_NAME, "").trim()
        if (loadedName.isEmpty()) {
            loadedName = defaultDeviceName()
            persistence.saveString(KEY_DEVICE_NAME, loadedName)
        }
        val loadedForm = persistence.string(KEY_DEVICE_FORM, "desktop").let {
            if (it == "laptop" || it == "desktop") it else "desktop"
        }
        val rawPhones = persistence.string(KEY_PAIRED_PHONES, "")
        val decodedPhones = if (rawPhones.isNotBlank()) {
            runCatching {
                storageJson.decodeFromString<List<ConnectPairedPhoneRecord>>(rawPhones)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        synchronized(lock) {
            deviceId = loadedId
            deviceName = loadedName
            deviceForm = loadedForm
            pairedPhones.clear()
            for (phone in decodedPhones) {
                if (phone.id.isNotBlank() && loadPhoneKey(phone.id) != null) {
                    pairedPhones[phone.id] = phone
                }
            }
        }
        _enabled.value = loadedEnabled
    }

    private fun persistPairedPhonesLocked() {
        val encoded = storageJson.encodeToString(pairedPhones.values.toList())
        persistence.saveString(KEY_PAIRED_PHONES, encoded)
    }

    private fun secretKeyName(peerId: String): String =
        "$SECRET_KEY_PREFIX${peerId.replace(Regex("[^A-Za-z0-9_.-]"), "_")}"

    private fun savePhoneKey(peerId: String, key: ByteArray) {
        secrets.putString(secretKeyName(peerId), b64Enc.encodeToString(key))
    }

    private fun loadPhoneKey(peerId: String): ByteArray? {
        val raw = secrets.getString(secretKeyName(peerId)) ?: return null
        val bytes = runCatching { b64Dec.decode(raw) }.getOrNull() ?: return null
        return bytes.takeIf { it.size == ConnectCrypto.KEY_BYTES }
    }

    private fun removePhoneKey(peerId: String) {
        secrets.remove(secretKeyName(peerId))
    }

    private fun currentPlatform(): String = when {
        DesktopPlatform.isWindows -> "windows"
        System.getProperty("os.name").orEmpty().lowercase().contains("mac") -> "macos"
        else -> "linux"
    }

    private fun defaultDeviceName(): String {
        val raw = System.getenv("COMPUTERNAME")
            ?: System.getenv("HOSTNAME")
            ?: runCatching { InetAddress.getLocalHost().hostName }.getOrNull()
            ?: ""
        val trimmed = raw.trim().removeSuffix(".local").trim()
        return if (trimmed.isEmpty()) "BitChord PC" else trimmed.take(64)
    }

    private fun ownIdentityLocked(): ConnectOwnIdentity = ConnectOwnIdentity(
        id = deviceId,
        name = deviceName,
        platform = currentPlatform(),
        form = deviceForm,
        app = System.getProperty("bitchord.version")?.takeIf { it.isNotBlank() } ?: "1.11.0",
    )

    internal fun attach(service: DesktopPlaybackService) {
        serviceRef = service
        PhoneConnectController.attachService(service)
        startLoops()
    }

    internal fun detach(service: DesktopPlaybackService) {
        if (serviceRef === service) {
            serviceRef = null
        }
        PhoneConnectController.detachService()
        stopLoops()
        haltAll()
    }

    private fun startLoops() {
        if (backgroundLoopJob?.isActive == true) return
        lastNetworkSig = ConnectDiscovery.networkSignature()
        if (_enabled.value) {
            rescan()
        }
        backgroundLoopJob = scope.launch {
            var lastScanAt = System.currentTimeMillis()
            while (isActive) {
                delay(NETWORK_POLL_INTERVAL_MS)
                if (!_enabled.value) continue
                val nowSig = ConnectDiscovery.networkSignature()
                if (nowSig != lastNetworkSig) {
                    lastNetworkSig = nowSig
                    synchronized(lock) {
                        live.entries.removeAll { it.value.link == null }
                    }
                    publishSnapshot()
                    rescan()
                    lastScanAt = System.currentTimeMillis()
                    continue
                }
                val now = System.currentTimeMillis()
                if (now - lastScanAt >= SCAN_INTERVAL_MS) {
                    val needScan = synchronized(lock) {
                        pairedPhones.keys.any { id -> live[id]?.link == null }
                    }
                    if (needScan) {
                        rescan()
                        lastScanAt = now
                    }
                }
            }
        }
        playbackHeartbeatJob = scope.launch {
            while (isActive) {
                delay(PLAYBACK_HEARTBEAT_MS)
                if (!_enabled.value || !hasConnected()) continue
                if (PhoneConnectController.remote.value.active) continue
                val service = serviceRef ?: continue
                if (service.engine.state.value.isPlaying) {
                    broadcastLocalPlayback(force = true)
                }
            }
        }
    }

    private fun stopLoops() {
        backgroundLoopJob?.cancel()
        backgroundLoopJob = null
        playbackHeartbeatJob?.cancel()
        playbackHeartbeatJob = null
    }

    fun setEnabled(on: Boolean) {
        if (_enabled.value == on) return
        _enabled.value = on
        persistence.saveBoolean(KEY_ENABLED, on)
        if (on) {
            lastNetworkSig = ConnectDiscovery.networkSignature()
            publishSnapshot()
            rescan()
        } else {
            haltAll()
            PhoneConnectController.onConnectDisabled()
            publishSnapshot()
        }
    }

    fun setDeviceName(name: String) {
        val clean = name.trim().ifEmpty { defaultDeviceName() }.take(64)
        val links = synchronized(lock) {
            deviceName = clean
            persistence.saveString(KEY_DEVICE_NAME, clean)
            live.values.mapNotNull { it.link }
        }
        for (link in links) {
            link.send(ConnectSessionMessage.Device(name = clean))
        }
        publishSnapshot()
    }

    fun setDeviceForm(form: String) {
        val normalized = if (form == "laptop") "laptop" else "desktop"
        synchronized(lock) {
            if (deviceForm == normalized) return
            deviceForm = normalized
            persistence.saveString(KEY_DEVICE_FORM, normalized)
        }
        publishSnapshot()
    }

    fun hasConnected(): Boolean = synchronized(lock) {
        live.values.any { it.link != null }
    }

    fun isConnected(peerId: String): Boolean = synchronized(lock) {
        live[peerId]?.link != null
    }

    fun deviceSnapshot(peerId: String): ConnectDeviceSnapshot? = synchronized(lock) {
        buildDeviceSnapshotLocked(peerId)
    }

    fun send(peerId: String, message: ConnectSessionMessage): Boolean {
        val link = synchronized(lock) {
            val entry = live[peerId]
            if (entry?.link != null && message is ConnectSessionMessage.Load) {
                entry.expectState = true
            }
            entry?.link
        } ?: return false
        return link.send(message)
    }

    fun broadcast(message: ConnectSessionMessage, exceptPeerId: String? = null) {
        val links = synchronized(lock) {
            live.entries
                .filter { (id, _) -> exceptPeerId == null || id != exceptPeerId }
                .mapNotNull { (_, entry) -> entry.link }
        }
        for (link in links) {
            link.send(message)
        }
    }

    fun rescan() {
        if (!_enabled.value) return
        if (!scanningFlag.compareAndSet(false, true)) return
        publishSnapshot()

        val expectedGen = synchronized(lock) { enabledGen }
        scanJob = scope.launch {
            try {
                if (!isScanStillValid(expectedGen)) return@launch
                val (own, remembered, connectedIds) = synchronized(lock) {
                    val rem = pairedPhones.values
                        .filter { live[it.id]?.link == null && !it.host.isNullOrBlank() }
                        .map { p ->
                            ConnectFoundPhone(
                                id = p.id,
                                name = p.name,
                                host = p.host!!,
                                port = p.port ?: ConnectProtocol.DEFAULT_PORT,
                                via = ConnectFoundVia.REMEMBERED,
                            )
                        }
                    val conn = live.entries.filter { it.value.link != null }.map { it.key }.toHashSet()
                    Triple(ownIdentityLocked(), rem, conn)
                }

                val (mdnsFound, gwIps) = coroutineScope {
                    val m = async { ConnectDiscovery.browse(1_500L) }
                    val g = async { ConnectDiscovery.gateways() }
                    m.await() to g.await()
                }
                if (!isScanStillValid(expectedGen)) return@launch

                val candidates = ArrayList<ConnectFoundPhone>()
                val seenAddr = HashSet<String>()
                for (item in remembered + mdnsFound) {
                    if (item.id != null && item.id in connectedIds) continue
                    val key = "${item.host}:${item.port}"
                    if (seenAddr.add(key)) candidates.add(item)
                }
                for (gw in gwIps) {
                    val key = "$gw:${ConnectProtocol.DEFAULT_PORT}"
                    if (seenAddr.add(key)) {
                        candidates.add(
                            ConnectFoundPhone(
                                id = null,
                                name = null,
                                host = gw,
                                port = ConnectProtocol.DEFAULT_PORT,
                                via = ConnectFoundVia.GATEWAY,
                            ),
                        )
                    }
                }

                coroutineScope {
                    candidates.mapNotNull { cand ->
                        if (!isScanStillValid(expectedGen)) return@mapNotNull null
                        val addrKey = "${cand.host}:${cand.port}"
                        val claimed = synchronized(lock) { diallingAddrs.add(addrKey) }
                        if (!claimed) return@mapNotNull null
                        async {
                            try {
                                probeCandidate(cand, own, expectedGen)
                            } finally {
                                synchronized(lock) { diallingAddrs.remove(addrKey) }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                scanningFlag.set(false)
                publishSnapshot()
            }
        }
    }

    private fun isScanStillValid(expectedGen: Long): Boolean = synchronized(lock) {
        _enabled.value && enabledGen == expectedGen
    }

    private suspend fun probeCandidate(found: ConnectFoundPhone, own: ConnectOwnIdentity, expectedGen: Long) {
        if (!isScanStillValid(expectedGen)) return
        val greeting = runCatching { ConnectLink.greet(found.host, found.port, own, waitMs = 3_000L) }
            .getOrNull() ?: return
        val peer = greeting.hello

        val pairedKey = synchronized(lock) {
            if (!_enabled.value || enabledGen != expectedGen) {
                return@synchronized Pair<ByteArray?, Boolean>(null, true)
            }
            val entry = live.getOrPut(peer.id) { LiveEntry() }
            if (entry.link != null) {
                return@synchronized Pair<ByteArray?, Boolean>(null, true)
            }
            entry.found = found.copy(id = peer.id, name = peer.name)
            entry.peerName = peer.name
            val key = if (peer.known == true && pairedPhones.containsKey(peer.id)) {
                loadPhoneKey(peer.id)
            } else {
                null
            }
            key to false
        }

        if (pairedKey.second) {
            greeting.closeQuietly()
            return
        }
        publishSnapshot()

        val keyBytes = pairedKey.first
        if (keyBytes != null) {
            val sessionId = nextSessionId.getAndIncrement()
            val handle = runCatching {
                ConnectLink.resume(greeting, keyBytes, own, sessionId, scope, ::onLinkIncoming)
            }.getOrNull()
            if (handle != null) {
                attachSession(found, handle, newKey = null, expectedEnabledGen = expectedGen, expectedPairingAttempt = null)
            }
        } else {
            greeting.closeQuietly()
        }
    }

    /** Starts P-256 ECDH pairing (or resumes if already paired) with a discovered phone. */
    fun pairDevice(peerId: String) {
        val target = synchronized(lock) {
            val entry = live[peerId]
            val found = entry?.found ?: pairedPhones[peerId]?.let { p ->
                p.host?.let { h ->
                    ConnectFoundPhone(
                        id = p.id,
                        name = p.name,
                        host = h,
                        port = p.port ?: ConnectProtocol.DEFAULT_PORT,
                        via = ConnectFoundVia.REMEMBERED,
                    )
                }
            }
            val displayName = entry?.peerName
                ?: pairedPhones[peerId]?.name
                ?: found?.name
                ?: "Phone"
            found?.let { it to displayName }
        }
        if (target == null) {
            synchronized(lock) {
                pairingState = ConnectPairingUiState(
                    deviceId = peerId,
                    name = "Phone",
                    status = ConnectPairingStatus.FAILED,
                    message = "Phone is no longer reachable. Rescan and try again.",
                )
            }
            publishSnapshot()
            return
        }
        startPairing(target.first, knownId = peerId, displayName = target.second)
    }

    fun cancelPairing() {
        pairingJob?.cancel()
        pairingJob = null
        synchronized(lock) {
            pairingAttempt++
            pairingState = null
        }
        publishSnapshot()
    }

    fun dismissPairingNotice() {
        synchronized(lock) {
            if (pairingState?.status != ConnectPairingStatus.CONNECTING &&
                pairingState?.status != ConnectPairingStatus.WAITING
            ) {
                pairingState = null
            }
        }
        publishSnapshot()
    }

    private fun startPairing(found: ConnectFoundPhone, knownId: String?, displayName: String) {
        if (!_enabled.value) {
            setEnabled(true)
        }
        pairingJob?.cancel()

        val (own, attempt, expectedGen) = synchronized(lock) {
            pairingAttempt++
            val att = pairingAttempt
            pairingState = ConnectPairingUiState(
                deviceId = knownId.orEmpty(),
                name = displayName,
                code = null,
                status = ConnectPairingStatus.CONNECTING,
                message = "Connecting to $displayName…",
            )
            Triple(ownIdentityLocked(), att, enabledGen)
        }
        publishSnapshot()

        pairingJob = scope.launch {
            val greeting = try {
                ConnectLink.greet(found.host, found.port, own, waitMs = 4_000L)
            } catch (e: CancellationException) {
                clearPairingIfAttempt(attempt)
                return@launch
            } catch (e: Exception) {
                failPairing(attempt, e.message ?: "Could not reach phone")
                return@launch
            }

            val peer = greeting.hello
            val existingKey = synchronized(lock) {
                if (pairingAttempt != attempt || !_enabled.value || enabledGen != expectedGen) {
                    return@synchronized Pair<ByteArray?, Boolean>(null, true)
                }
                pairingState = pairingState?.copy(deviceId = peer.id, name = peer.name)
                val key = if (peer.known == true && pairedPhones.containsKey(peer.id)) {
                    loadPhoneKey(peer.id)
                } else {
                    null
                }
                key to false
            }
            if (existingKey.second) {
                greeting.closeQuietly()
                return@launch
            }
            publishSnapshot()

            val sessionId = nextSessionId.getAndIncrement()
            if (existingKey.first != null) {
                try {
                    val handle = ConnectLink.resume(greeting, existingKey.first!!, own, sessionId, scope, ::onLinkIncoming)
                    val err = attachSession(found, handle, newKey = null, expectedEnabledGen = expectedGen, expectedPairingAttempt = attempt)
                    synchronized(lock) {
                        if (pairingAttempt == attempt) {
                            pairingState = if (err == null) {
                                pairingState?.copy(
                                    status = ConnectPairingStatus.PAIRED,
                                    message = "Connected to ${peer.name}",
                                )
                            } else {
                                pairingState?.copy(status = ConnectPairingStatus.FAILED, message = err)
                            }
                        }
                    }
                    publishSnapshot()
                } catch (e: CancellationException) {
                    clearPairingIfAttempt(attempt)
                } catch (e: Exception) {
                    failPairing(attempt, e.message ?: "Could not reconnect")
                }
                return@launch
            }

            try {
                val (handle, newKey) = ConnectLink.pair(
                    greeting = greeting,
                    own = own,
                    sessionId = sessionId,
                    scope = scope,
                    onCode = { code ->
                        synchronized(lock) {
                            if (pairingAttempt == attempt) {
                                pairingState = pairingState?.copy(
                                    code = code,
                                    status = ConnectPairingStatus.WAITING,
                                    message = "Confirm this code on ${peer.name}.",
                                )
                            }
                        }
                        publishSnapshot()
                    },
                    onIncoming = ::onLinkIncoming,
                )
                val err = attachSession(found, handle, newKey = newKey, expectedEnabledGen = expectedGen, expectedPairingAttempt = attempt)
                synchronized(lock) {
                    if (pairingAttempt == attempt) {
                        pairingState = if (err == null) {
                            pairingState?.copy(
                                status = ConnectPairingStatus.PAIRED,
                                message = "Paired with ${peer.name}",
                            )
                        } else {
                            pairingState?.copy(status = ConnectPairingStatus.FAILED, message = err)
                        }
                    }
                }
                publishSnapshot()
            } catch (_: ConnectHandshakeError.Cancelled) {
                clearPairingIfAttempt(attempt)
            } catch (_: CancellationException) {
                clearPairingIfAttempt(attempt)
            } catch (_: ConnectHandshakeError.Declined) {
                synchronized(lock) {
                    if (pairingAttempt == attempt) {
                        pairingState = pairingState?.copy(
                            status = ConnectPairingStatus.DECLINED,
                            message = "Pairing was declined on ${peer.name}.",
                        )
                    }
                }
                publishSnapshot()
            } catch (e: Exception) {
                failPairing(attempt, e.message ?: "Pairing failed")
            }
        }
    }

    private fun clearPairingIfAttempt(attempt: Long) {
        synchronized(lock) {
            if (pairingAttempt == attempt) pairingState = null
        }
        publishSnapshot()
    }

    private fun failPairing(attempt: Long, message: String) {
        synchronized(lock) {
            if (pairingAttempt == attempt) {
                pairingState = pairingState?.copy(
                    status = ConnectPairingStatus.FAILED,
                    message = message,
                )
            }
        }
        publishSnapshot()
    }

    fun forget(peerId: String) {
        val (oldLink, cancelMatchingPairJob) = synchronized(lock) {
            val matchesPairing = pairingState?.deviceId == peerId
            val pairJobToCancel = if (matchesPairing) {
                pairingAttempt++
                pairingState = null
                val j = pairingJob
                pairingJob = null
                j
            } else {
                null
            }
            pairedPhones.remove(peerId)
            removePhoneKey(peerId)
            persistPairedPhonesLocked()
            val entry = live[peerId]
            val link = entry?.link
            if (entry != null) {
                entry.link = null
                entry.state = null
                entry.stateAtMs = 0L
                entry.queue = null
                entry.addons = null
                entry.expectState = false
            }
            link to pairJobToCancel
        }
        cancelMatchingPairJob?.cancel()
        oldLink?.close()
        PhoneConnectController.onPeerDisconnected(peerId)
        publishSnapshot()
    }

    private fun attachSession(
        found: ConnectFoundPhone,
        handle: ConnectLinkHandle,
        newKey: ByteArray?,
        expectedEnabledGen: Long,
        expectedPairingAttempt: Long?,
    ): String? {
        val peer = handle.peer
        val peerId = peer.id

        val oldLink = synchronized(lock) {
            if (!_enabled.value || enabledGen != expectedEnabledGen) {
                handle.close()
                return "Connect was disabled before the session completed."
            }
            if (expectedPairingAttempt != null && pairingAttempt != expectedPairingAttempt) {
                handle.close()
                return "Pairing was cancelled before the session completed."
            }
            if (newKey == null && !pairedPhones.containsKey(peerId)) {
                handle.close()
                return "Phone was forgotten before reconnect completed."
            }
            if (newKey != null) {
                savePhoneKey(peerId, newKey)
                pairedPhones[peerId] = ConnectPairedPhoneRecord(
                    id = peerId,
                    name = peer.name,
                    platform = peer.platform,
                    form = peer.form,
                    pairedAtMs = System.currentTimeMillis(),
                    host = found.host,
                    port = found.port,
                )
                persistPairedPhonesLocked()
            } else {
                val existing = pairedPhones[peerId]
                if (existing != null && (existing.host != found.host || existing.port != found.port || existing.name != peer.name)) {
                    pairedPhones[peerId] = existing.copy(
                        name = peer.name,
                        host = found.host,
                        port = found.port,
                    )
                    persistPairedPhonesLocked()
                }
            }

            val entry = live.getOrPut(peerId) { LiveEntry() }
            val replaced = entry.link
            entry.link = handle
            entry.found = found.copy(id = peerId, name = peer.name)
            entry.peerName = peer.name
            handle.activate()
            replaced
        }

        oldLink?.close()
        handle.send(ConnectSessionMessage.AddonsRequest)
        publishSnapshot()
        PhoneConnectController.onPeerConnected(peerId)
        if (!PhoneConnectController.remote.value.active) {
            sendCurrentPlaybackTo(handle)
        }
        return null
    }

    private fun haltAll() {
        val (links, pairJobToCancel, scanJobToCancel) = synchronized(lock) {
            enabledGen++
            pairingAttempt++
            pairingState = null
            val pJob = pairingJob
            pairingJob = null
            val sJob = scanJob
            scanJob = null
            val all = live.values.mapNotNull { it.link }
            live.clear()
            Triple(all, pJob, sJob)
        }
        pairJobToCancel?.cancel()
        scanJobToCancel?.cancel()
        scanningFlag.set(false)
        for (link in links) link.close()
        lastPublishedState = null
        lastPublishedQueueKey = null
        publishedTrackIds = emptyList()
    }

    private fun onLinkIncoming(peerId: String, sessionId: Long, incoming: ConnectLinkIncoming) {
        when (incoming) {
            is ConnectLinkIncoming.Closed -> {
                val wasActive = synchronized(lock) {
                    val entry = live[peerId]
                    if (entry != null && entry.link?.sessionId == sessionId) {
                        entry.link = null
                        entry.state = null
                        entry.stateAtMs = 0L
                        entry.queue = null
                        entry.expectState = false
                        true
                    } else {
                        false
                    }
                }
                if (wasActive) {
                    publishSnapshot()
                    PhoneConnectController.onPeerDisconnected(peerId)
                    // Quick rescan in case the drop was a brief Wi-Fi blip.
                    if (_enabled.value) {
                        scope.launch {
                            delay(2_000L)
                            if (_enabled.value) rescan()
                        }
                    }
                }
            }

            is ConnectLinkIncoming.Message -> {
                handleSessionMessage(peerId, sessionId, incoming.message)
            }
        }
    }

    private fun handleSessionMessage(peerId: String, sessionId: Long, msg: ConnectSessionMessage) {
        val nowMs = System.currentTimeMillis()
        val isCurrent = synchronized(lock) {
            val entry = live[peerId]
            if (entry?.link?.sessionId != sessionId) return
            when (msg) {
                is ConnectSessionMessage.State -> {
                    entry.state = msg
                    entry.stateAtMs = nowMs
                    if (msg.active) entry.expectState = false
                }
                is ConnectSessionMessage.Queue -> {
                    entry.queue = msg
                }
                is ConnectSessionMessage.Addons -> {
                    entry.addons = msg.addons
                }
                is ConnectSessionMessage.Device -> {
                    entry.peerName = msg.name
                    val existing = pairedPhones[peerId]
                    if (existing != null && existing.name != msg.name) {
                        pairedPhones[peerId] = existing.copy(name = msg.name)
                        persistPairedPhonesLocked()
                    }
                }
                else -> Unit
            }
            true
        }
        if (!isCurrent) return

        when (msg) {
            is ConnectSessionMessage.State -> {
                publishSnapshot()
                PhoneConnectController.onPeerState(peerId, sessionId, msg, nowMs)
            }
            is ConnectSessionMessage.Queue -> {
                publishSnapshot()
                PhoneConnectController.onPeerQueue(peerId, msg)
            }
            is ConnectSessionMessage.Device, is ConnectSessionMessage.Addons -> {
                publishSnapshot()
            }
            is ConnectSessionMessage.AddonsRequest -> {
                send(peerId, ConnectSessionMessage.Addons(emptyList()))
            }
            is ConnectSessionMessage.Control -> {
                applyIncomingControl(msg)
            }
            is ConnectSessionMessage.Load -> {
                applyIncomingLoad(peerId, msg)
            }
            is ConnectSessionMessage.Release -> {
                if (msg.stop) {
                    serviceRef?.pause()
                }
                broadcastLocalPlayback(force = true)
            }
            is ConnectSessionMessage.Error -> {
                PhoneConnectController.onPeerError(peerId, msg.code, msg.message)
            }
            is ConnectSessionMessage.Ready,
            is ConnectSessionMessage.Ping,
            is ConnectSessionMessage.Pong,
            is ConnectSessionMessage.Favorite,
            is ConnectSessionMessage.LyricsRequest,
            is ConnectSessionMessage.Lyrics,
            -> Unit
        }
    }

    private fun applyIncomingControl(ctrl: ConnectSessionMessage.Control) {
        val service = serviceRef ?: return
        // If Desktop is currently mirroring a phone, forward local control only when PC is active.
        if (PhoneConnectController.remote.value.active) return
        when (ctrl.action.lowercase()) {
            ConnectProtocol.ACTION_PLAY -> service.play()
            ConnectProtocol.ACTION_PAUSE -> service.pause()
            ConnectProtocol.ACTION_STOP -> service.pause()
            ConnectProtocol.ACTION_SEEK -> ctrl.positionMs?.let { service.seek(it.coerceAtLeast(0L)) }
            ConnectProtocol.ACTION_NEXT -> service.next()
            ConnectProtocol.ACTION_PREVIOUS -> service.previous()
            ConnectProtocol.ACTION_VOLUME -> ctrl.volume?.let { service.volume(it.coerceIn(0f, 1f).toDouble()) }
            ConnectProtocol.ACTION_SHUFFLE -> ctrl.shuffle?.let { service.shuffle(it) }
            ConnectProtocol.ACTION_AUTOPLAY -> ctrl.autoplay?.let { service.setAutoplay(it) }
            ConnectProtocol.ACTION_REPEAT -> ctrl.repeat?.let { mode ->
                val loop = when (mode.lowercase()) {
                    ConnectProtocol.REPEAT_ONE -> "Track"
                    ConnectProtocol.REPEAT_ALL -> "Playlist"
                    else -> "None"
                }
                service.loopStatus(loop)
            }
            ConnectProtocol.ACTION_JUMP -> {
                val publishedId = ctrl.index?.let { publishedTrackIds.getOrNull(it) }
                val targetId = ctrl.id?.takeIf { it.isNotBlank() } ?: publishedId
                if (targetId != null) {
                    val idxInQueue = service.liveQueue.value.songs.indexOfFirst { it.videoId == targetId }
                        .takeIf { it >= 0 }
                    service.jumpToRemote(targetId, idxInQueue, 0L, true)
                }
            }
        }
    }

    private fun applyIncomingLoad(fromPeerId: String, load: ConnectSessionMessage.Load) {
        val service = serviceRef ?: return
        if (load.tracks.isEmpty()) return
        // Phone handed playback to this PC: exit remote mirror mode without stopping the phone again.
        PhoneConnectController.exitRemoteModeSilently()
        val repeatMode = when (load.repeat.lowercase()) {
            ConnectProtocol.REPEAT_ONE -> "ONE"
            ConnectProtocol.REPEAT_ALL -> "ALL"
            else -> "OFF"
        }
        service.shuffle(load.shuffle)
        service.loadRemoteQueue(
            tracks = load.tracks,
            index = load.index.coerceIn(0, load.tracks.lastIndex),
            positionMs = load.positionMs.coerceAtLeast(0L),
            play = load.playing,
            repeatMode = repeatMode,
        )
        broadcastLocalPlayback(force = true)
        broadcastLocalQueue(force = true)
        // Release any other connected phone that might still be holding playback.
        broadcast(ConnectSessionMessage.Release(stop = true), exceptPeerId = fromPeerId)
    }

    /** Called by DesktopPlaybackService / DesktopApp whenever local playback state changes. */
    fun onPlaybackChanged() {
        if (!_enabled.value || !hasConnected()) return
        if (PhoneConnectController.remote.value.active) return
        broadcastLocalPlayback(force = false)
    }

    /** Called by DesktopPlaybackService / DesktopApp whenever local queue changes. */
    fun onQueueChanged() {
        if (!_enabled.value || !hasConnected()) return
        if (PhoneConnectController.remote.value.active) return
        broadcastLocalQueue(force = false)
    }

    private fun buildLocalState(service: DesktopPlaybackService): ConnectSessionMessage.State {
        val pb = service.engine.state.value
        val currentSong = service.selectedSong.value ?: pb.song
        val hasSong = currentSong != null
        val durationMs = pb.durationMs.takeIf { it > 0L } ?: currentSong?.toConnectTrack()?.durationMs ?: 0L
        val posMs = pb.positionMs.coerceAtLeast(0L)
        val repeat = when (service.repeatState.value.uppercase()) {
            "ONE" -> ConnectProtocol.REPEAT_ONE
            "ALL" -> ConnectProtocol.REPEAT_ALL
            else -> ConnectProtocol.REPEAT_OFF
        }
        return ConnectSessionMessage.State(
            active = hasSong && !PhoneConnectController.remote.value.active,
            playing = pb.isPlaying,
            buffering = pb.isLoading || (pb.isPlaying && pb.awaitingAudio),
            ended = false,
            track = currentSong?.toConnectTrack(durationMs),
            positionMs = posMs,
            durationMs = durationMs,
            volume = DesktopPlayerHost.volumeLevel.value.coerceIn(0f, 1f),
            repeat = repeat,
            shuffle = service.shuffleState.value,
            rate = service.rateState.value.takeIf { it.isFinite() && it > 0f } ?: 1f,
        )
    }

    private fun buildLocalQueueWindow(service: DesktopPlaybackService): Pair<ConnectSessionMessage.Queue, List<String>> {
        val queue = service.liveQueue.value
        val songs = queue.songs
        if (songs.isEmpty()) {
            return ConnectSessionMessage.Queue(emptyList(), -1) to emptyList()
        }
        val curIdx = queue.index.coerceIn(0, songs.lastIndex)
        val start = (curIdx - ConnectProtocol.QUEUE_BEHIND).coerceAtLeast(0)
        val end = (curIdx + ConnectProtocol.QUEUE_AHEAD + 1).coerceAtMost(songs.size)
        val tracks = ArrayList<ConnectTrack>(end - start)
        val ids = ArrayList<String>(end - start)
        var mappedIdx = -1
        for (i in start until end) {
            val s = songs[i]
            if (s.localPath != null || s.localUri != null) continue
            if (!ConnectProtocol.isPortableVideoId(s.videoId)) continue
            if (i == curIdx) mappedIdx = tracks.size
            tracks.add(s.toConnectTrack())
            ids.add(s.videoId)
        }
        return ConnectSessionMessage.Queue(tracks = tracks, index = mappedIdx) to ids
    }

    private fun broadcastLocalPlayback(force: Boolean) {
        val service = serviceRef ?: return
        val state = buildLocalState(service)
        val now = System.currentTimeMillis()
        val prev = lastPublishedState
        val structuralChange = prev == null ||
            prev.active != state.active ||
            prev.playing != state.playing ||
            prev.buffering != state.buffering ||
            prev.track?.id != state.track?.id ||
            prev.repeat != state.repeat ||
            prev.shuffle != state.shuffle ||
            kotlin.math.abs(prev.volume - state.volume) > 0.01f ||
            kotlin.math.abs(prev.rate - state.rate) > 0.01f ||
            kotlin.math.abs(prev.positionMs - state.positionMs) > 2_000L
        if (!force && !structuralChange && now - lastPublishedStateAtMs < 1_000L) return
        lastPublishedState = state
        lastPublishedStateAtMs = now
        broadcast(state)
    }

    private fun broadcastLocalQueue(force: Boolean) {
        val service = serviceRef ?: return
        val (queueMsg, ids) = buildLocalQueueWindow(service)
        val key = "${queueMsg.index}:${ids.joinToString(",")}"
        if (!force && key == lastPublishedQueueKey) return
        lastPublishedQueueKey = key
        publishedTrackIds = ids
        broadcast(queueMsg)
    }

    private fun sendCurrentPlaybackTo(handle: ConnectLinkHandle) {
        val service = serviceRef ?: return
        val state = buildLocalState(service)
        val (queueMsg, ids) = buildLocalQueueWindow(service)
        publishedTrackIds = ids
        handle.send(state)
        if (queueMsg.tracks.isNotEmpty()) {
            handle.send(queueMsg)
        }
    }

    private fun buildDeviceSnapshotLocked(id: String): ConnectDeviceSnapshot? {
        val paired = pairedPhones[id]
        val entry = live[id]
        if (paired == null && entry == null) return null
        val liveName = if (entry?.link != null) entry.peerName else null
        val name = liveName
            ?: paired?.name
            ?: entry?.peerName
            ?: entry?.found?.name
            ?: "Phone"
        val host = entry?.found?.host ?: paired?.host
        val port = entry?.found?.port ?: paired?.port ?: ConnectProtocol.DEFAULT_PORT
        return ConnectDeviceSnapshot(
            id = id,
            name = name,
            host = host,
            port = port,
            paired = paired != null,
            connected = entry?.link != null,
            reachable = entry?.link != null || entry?.found != null,
            state = entry?.state,
            stateAtMs = entry?.stateAtMs ?: 0L,
            queue = entry?.queue,
            addons = entry?.addons,
        )
    }

    private fun publishSnapshot() {
        val snap = synchronized(lock) {
            val ids = LinkedHashSet<String>()
            ids.addAll(pairedPhones.keys)
            live.keys.sorted().forEach(ids::add)
            val devices = ids.mapNotNull(::buildDeviceSnapshotLocked)
            ConnectManagerSnapshot(
                enabled = _enabled.value,
                deviceId = deviceId,
                deviceName = deviceName,
                form = deviceForm,
                scanning = scanningFlag.get(),
                lastError = lastError,
                devices = devices,
                pairing = pairingState,
            )
        }
        _snapshot.value = snap
        PhoneConnectController.syncFromManager(snap)
    }
}

internal fun Song.toConnectTrack(durationMs: Long = 0L): ConnectTrack = ConnectTrack(
    id = videoId,
    title = title,
    artist = artist,
    album = albumName?.takeIf { it.isNotBlank() },
    durationMs = durationMs.takeIf { it > 0L } ?: parseConnectDurationTextMs(durationText),
    thumbnail = thumbnailUrl?.takeIf { it.isNotBlank() },
    explicit = false,
    video = isVideo,
)

internal fun ConnectTrack.toDesktopConnectSong(): Song = Song(
    videoId = id,
    title = title,
    artist = artist,
    albumName = album,
    thumbnailUrl = thumbnail,
    durationText = durationMs?.takeIf { it > 0L }?.let { ms ->
        val total = ms / 1000L
        "%d:%02d".format(total / 60L, total % 60L)
    },
    isVideo = video,
    isVideoOrigin = video,
    queueTier = QueueTier.USER_QUEUE,
)

private fun parseConnectDurationTextMs(text: String?): Long? {
    val parts = text?.trim()?.split(':')?.mapNotNull(String::toLongOrNull) ?: return null
    return when (parts.size) {
        2 -> (parts[0] * 60L + parts[1]) * 1000L
        3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
        else -> null
    }?.takeIf { it > 0L }
}
