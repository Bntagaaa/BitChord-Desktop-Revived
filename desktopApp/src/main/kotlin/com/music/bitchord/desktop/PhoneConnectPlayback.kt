package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectConnectionState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectSessionMessage
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class PhoneConnectDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val paired: Boolean,
    val online: Boolean,
    val connecting: Boolean,
    val connected: Boolean,
    val playingOnPhone: Boolean = false,
    val activeTrackTitle: String? = null,
    val connectionState: ConnectConnectionState = when {
        connected -> ConnectConnectionState.CONNECTED
        connecting -> ConnectConnectionState.CONNECTING
        else -> ConnectConnectionState.DISCONNECTED
    },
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
    val rate: Float = 1f,
    val clockOffsetMs: Long = 0L,
    val autoplay: Boolean? = null,
) {
    fun effectiveDurationMs(): Long =
        durationMs.takeIf { it > 0L } ?: track?.durationMs?.takeIf { it > 0L } ?: 0L

    fun estimatedPositionMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (!active) return 0L
        if (!isPlaying || isLoading || buffering) return positionMs.coerceAtLeast(0L)
        val elapsed = if (anchorMs > 0L) (nowMs - anchorMs).coerceAtLeast(0L) else 0L
        val playbackRate = if (rate.isFinite() && rate > 0f) rate.toDouble() else 1.0
        val est = positionMs.coerceAtLeast(0L) + (elapsed * playbackRate).toLong()
        val cap = effectiveDurationMs()
        return if (cap > 0L) est.coerceAtMost(cap) else est
    }
}

/**
 * Playback handoff & remote control facade over [DesktopConnectHost] (BitChord Connect v1.11).
 *
 * When a paired Android phone owns playback:
 * - Local [DesktopPlaybackEngine] is paused so audio plays only on the phone.
 * - Desktop's player UI mirrors the phone's track, queue, and live playhead.
 * - Transport controls on Desktop send encrypted `control` / `load` frames to the phone.
 * - Selecting any local output on Desktop hands playback back to PC and sends `release(stop=true)`.
 */
internal object PhoneConnectController {
    private const val TRANSFER_TIMEOUT_MS = 10_000L

    data class State(
        val devices: List<PhoneConnectDevice> = emptyList(),
        val connectedDeviceId: String? = null,
        val connectedName: String? = null,
        val transferringDeviceId: String? = null,
        val scanning: Boolean = false,
        val error: String? = null,
    ) {
        val connected: Boolean get() = connectedDeviceId != null
    }

    private data class PendingTransfer(
        val peerId: String,
        val wasPlayingDesktop: Boolean,
        val prevPhoneId: String?,
        val expectedTrackId: String?,
        val expectedPositionMs: Long,
        val startedAtMs: Long,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    @Volatile private var serviceRef: DesktopPlaybackService? = null
    @Volatile private var activeRemotePeerId: String? = null
    @Volatile private var pendingTransfer: PendingTransfer? = null
    private var transferTimeoutJob: Job? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _remote = MutableStateFlow(PhoneRemotePlaybackState())
    val remote: StateFlow<PhoneRemotePlaybackState> = _remote.asStateFlow()

    internal fun attachService(service: DesktopPlaybackService) {
        serviceRef = service
    }

    internal fun detachService() {
        serviceRef = null
    }

    fun onForeground() {
        if (DesktopConnectHost.enabled.value && !DesktopConnectHost.hasConnected()) {
            DesktopConnectHost.rescan()
        }
    }

    /** Triggers a LAN/gateway scan while the Audio Output menu or Connect page is open. */
    fun discover(): () -> Unit {
        if (DesktopConnectHost.enabled.value) {
            DesktopConnectHost.rescan()
        }
        return {}
    }

    internal fun syncFromManager(snap: ConnectManagerSnapshot) {
        val activePeer = activeRemotePeerId
        val transferringPeer = pendingTransfer?.peerId
        val mapped = snap.devices.map { dev ->
            val isActiveOutput = activePeer == dev.id && dev.connected
            val isTransferring = transferringPeer == dev.id
            PhoneConnectDevice(
                id = dev.id,
                name = dev.name,
                host = dev.host.orEmpty(),
                port = dev.port,
                paired = dev.paired,
                online = dev.reachable,
                connecting = isTransferring,
                connected = dev.connected,
                playingOnPhone = isActiveOutput || (dev.connected && dev.state?.active == true && dev.state.playing),
                activeTrackTitle = dev.state?.track?.title?.takeIf { it.isNotBlank() },
                connectionState = when {
                    isTransferring -> ConnectConnectionState.CONNECTING
                    dev.connected -> ConnectConnectionState.CONNECTED
                    else -> ConnectConnectionState.DISCONNECTED
                },
            )
        }
        val activeDev = mapped.firstOrNull { it.id == activePeer && it.connected }
        _state.update {
            it.copy(
                devices = mapped,
                connectedDeviceId = activeDev?.id,
                connectedName = activeDev?.name,
                transferringDeviceId = transferringPeer,
                scanning = snap.scanning,
                error = snap.lastError ?: it.error,
            )
        }
    }

    /**
     * Selects [deviceId] as the active playback speaker.
     *
     * - If the phone is connected and Desktop has a queue/track, transfers playback via `Load`.
     * - If the phone is connected and already playing on its own while Desktop is idle, mirrors it immediately.
     * - If the phone is offline, attempts to reconnect/pair via [DesktopConnectHost.pairDevice].
     */
    fun connect(deviceId: String) {
        _state.update { it.copy(error = null) }
        val dev = DesktopConnectHost.deviceSnapshot(deviceId)
        if (dev == null) {
            DesktopConnectHost.rescan()
            return
        }
        if (!dev.connected) {
            DesktopConnectHost.pairDevice(deviceId)
            return
        }
        if (activeRemotePeerId == deviceId && _remote.value.active) {
            return
        }
        // Serialize handoffs so an in-flight transfer's timeout & desktop-resume state can never be orphaned.
        val inFlight = synchronized(lock) { pendingTransfer }
        if (inFlight != null) {
            if (inFlight.peerId != deviceId) {
                DesktopPlayerHost.showMessage("Wait for the current device switch to finish")
            }
            return
        }

        val service = serviceRef
        val prevPhone = activeRemotePeerId?.takeIf { it != deviceId }
        val localState = service?.engine?.state?.value
        val wasPlayingLocal = prevPhone == null && (localState?.isPlaying == true)

        // If Desktop has nothing loaded (or is idle) and the phone already has active playback,
        // just mirror the phone directly instead of overwriting its queue.
        val phoneHasActive = dev.state?.active == true && dev.state.track != null
        val desktopQueue = service?.liveQueue?.value
        val desktopSongs = desktopQueue?.songs.orEmpty()
        val hasAnyPortableDesktop = desktopSongs.any {
            it.localPath == null && it.localUri == null && ConnectProtocol.isPortableVideoId(it.videoId)
        }

        if (prevPhone == null && !wasPlayingLocal && phoneHasActive && (!hasAnyPortableDesktop || localState?.song == null)) {
            activateRemoteMirror(dev)
            return
        }

        // Build Load payload ensuring the transmitted track index and positionMs always refer to the same track.
        val loadBuild = if (prevPhone != null && _remote.value.active) {
            val r = _remote.value
            val rawTracks = r.queue.ifEmpty { listOfNotNull(r.track) }
            val rawIdx = r.queueIndex.coerceIn(0, (rawTracks.size - 1).coerceAtLeast(0))
            val windowed = buildPortableLoadWindow(rawTracks, rawIdx)
            if (windowed != null) {
                LoadBuild(
                    tracks = windowed.tracks,
                    index = windowed.index,
                    positionMs = if (windowed.matchedSelected) r.estimatedPositionMs() else 0L,
                    playing = r.isPlaying,
                    repeat = normalizeWireRepeat(r.repeatMode),
                    shuffle = r.shuffle,
                )
            } else {
                null
            }
        } else {
            val selectedIdx = desktopQueue?.index?.takeIf { it in desktopSongs.indices }
                ?: desktopSongs.indexOfFirst { it.videoId == (service?.selectedSong?.value?.videoId ?: localState?.song?.videoId) }
                    .takeIf { it >= 0 }
                ?: 0
            val portableFlags = desktopSongs.map {
                it.localPath == null && it.localUri == null && ConnectProtocol.isPortableVideoId(it.videoId)
            }
            val windowed = buildPortableLoadWindow(
                tracks = desktopSongs.map { it.toConnectTrack() },
                selectedIndex = selectedIdx,
                isPortable = { i, _ -> portableFlags[i] },
            )
            if (windowed != null) {
                val repeatWire = normalizeWireRepeat(service?.repeatState?.value ?: "OFF")
                LoadBuild(
                    tracks = windowed.tracks,
                    index = windowed.index,
                    positionMs = if (windowed.matchedSelected) (localState?.positionMs?.coerceAtLeast(0L) ?: 0L) else 0L,
                    playing = wasPlayingLocal,
                    repeat = repeatWire,
                    shuffle = service?.shuffleState?.value ?: false,
                )
            } else {
                null
            }
        }

        if (loadBuild == null || loadBuild.tracks.isEmpty()) {
            // Nothing portable to hand off; mirror phone's state so user can control or play onto phone.
            activateRemoteMirror(dev)
            return
        }
        val (tracks, index, positionMs, playing, repeat, shuffle) = loadBuild

        val targetTrack = tracks.getOrNull(index)
        val loadMsg = ConnectSessionMessage.Load(
            tracks = tracks,
            index = index,
            positionMs = positionMs,
            playing = playing,
            repeat = repeat,
            shuffle = shuffle,
        )

        if (!DesktopConnectHost.send(deviceId, loadMsg)) {
            _state.update { it.copy(error = "Could not send playback to ${dev.name}.") }
            return
        }

        val now = System.currentTimeMillis()
        synchronized(lock) {
            pendingTransfer = PendingTransfer(
                peerId = deviceId,
                wasPlayingDesktop = wasPlayingLocal,
                prevPhoneId = prevPhone,
                expectedTrackId = targetTrack?.id,
                expectedPositionMs = positionMs,
                startedAtMs = now,
            )
        }

        // Pause local PC audio while the phone takes over.
        if (wasPlayingLocal) {
            service.engine.pause()
        }

        // Optimistically show the target phone in remote mode while waiting for confirmation.
        activeRemotePeerId = deviceId
        _remote.value = PhoneRemotePlaybackState(
            active = true,
            deviceId = deviceId,
            deviceName = dev.name,
            track = targetTrack,
            queue = tracks,
            queueIndex = index,
            isPlaying = playing,
            isLoading = true,
            buffering = true,
            positionMs = positionMs,
            anchorMs = now,
            durationMs = targetTrack?.durationMs ?: 0L,
            volume = dev.state?.volume ?: 1f,
            repeatMode = repeat,
            shuffle = shuffle,
            rate = 1f,
        )
        syncFromManager(DesktopConnectHost.snapshot.value)

        transferTimeoutJob?.cancel()
        transferTimeoutJob = scope.launch {
            delay(TRANSFER_TIMEOUT_MS)
            val timedOut = synchronized(lock) {
                val p = pendingTransfer
                if (p != null && p.peerId == deviceId) {
                    pendingTransfer = null
                    p
                } else {
                    null
                }
            }
            if (timedOut != null) {
                DesktopConnectHost.send(deviceId, ConnectSessionMessage.Release(stop = true))
                rollbackTransfer(timedOut, "Didn't hear back from ${dev.name}.")
            }
        }
    }

    /** Switches playback back to this PC, adopting the phone's current queue & position locally. */
    fun selectLocalOutput() {
        val currentRemote = _remote.value
        val peerId = activeRemotePeerId
        cancelPendingTransfer()
        activeRemotePeerId = null
        _remote.value = PhoneRemotePlaybackState()

        if (peerId != null) {
            val service = serviceRef
            if (service != null && currentRemote.active) {
                val tracks = currentRemote.queue.ifEmpty { listOfNotNull(currentRemote.track) }
                if (tracks.isNotEmpty()) {
                    val idx = currentRemote.queueIndex.coerceIn(0, tracks.lastIndex)
                    val posMs = currentRemote.estimatedPositionMs()
                    val repeat = when (currentRemote.repeatMode.lowercase()) {
                        ConnectProtocol.REPEAT_ONE -> "ONE"
                        ConnectProtocol.REPEAT_ALL -> "ALL"
                        else -> "OFF"
                    }
                    service.shuffle(currentRemote.shuffle)
                    service.loadRemoteQueue(
                        tracks = tracks,
                        index = idx,
                        positionMs = posMs,
                        play = currentRemote.isPlaying,
                        repeatMode = repeat,
                    )
                }
            }
            DesktopConnectHost.send(peerId, ConnectSessionMessage.Release(stop = true))
            DesktopConnectHost.onPlaybackChanged()
            DesktopConnectHost.onQueueChanged()
        }
        syncFromManager(DesktopConnectHost.snapshot.value)
    }

    internal fun exitRemoteModeSilently() {
        cancelPendingTransfer()
        activeRemotePeerId = null
        _remote.value = PhoneRemotePlaybackState()
        syncFromManager(DesktopConnectHost.snapshot.value)
    }

    internal fun onConnectDisabled() {
        exitRemoteModeSilently()
    }

    internal fun onPeerConnected(peerId: String) {
        val dev = DesktopConnectHost.deviceSnapshot(peerId) ?: return
        if (activeRemotePeerId == null && dev.state?.active == true && dev.state.playing) {
            val localPlaying = serviceRef?.engine?.state?.value?.isPlaying == true
            if (!localPlaying) {
                activateRemoteMirror(dev)
            }
        }
    }

    internal fun onPeerDisconnected(peerId: String) {
        val pending = synchronized(lock) {
            val p = pendingTransfer
            if (p != null && p.peerId == peerId) {
                pendingTransfer = null
                p
            } else {
                null
            }
        }
        if (pending != null) {
            transferTimeoutJob?.cancel()
            transferTimeoutJob = null
            rollbackTransfer(pending, "Disconnected from phone during handoff.")
            return
        }
        if (activeRemotePeerId == peerId) {
            activeRemotePeerId = null
            _remote.value = PhoneRemotePlaybackState()
            syncFromManager(DesktopConnectHost.snapshot.value)
        }
    }

    internal fun onPeerError(peerId: String, code: String, message: String?) {
        val pending = synchronized(lock) {
            val p = pendingTransfer
            if (p != null && p.peerId == peerId) {
                pendingTransfer = null
                p
            } else {
                null
            }
        }
        val detail = message?.takeIf { it.isNotBlank() } ?: code
        if (pending != null) {
            transferTimeoutJob?.cancel()
            transferTimeoutJob = null
            rollbackTransfer(pending, "Phone rejected playback: $detail")
        } else if (activeRemotePeerId == peerId) {
            _state.update { it.copy(error = detail) }
            DesktopPlayerHost.showMessage(detail)
        }
    }

    internal fun onPeerState(peerId: String, @Suppress("UNUSED_PARAMETER") sessionId: Long, msg: ConnectSessionMessage.State, receivedAtMs: Long) {
        // Confirm an in-flight handoff only when the target phone reports the requested track/position
        // so stale pre-Load state frames from phone B cannot prematurely release phone A.
        val confirmed = synchronized(lock) {
            val p = pendingTransfer
            val trackMatches = p != null && (p.expectedTrackId == null || msg.track?.id == p.expectedTrackId)
            val posMatches = p != null && kotlin.math.abs(msg.positionMs - p.expectedPositionMs) <= 15_000L
            if (p != null && p.peerId == peerId && msg.active && !msg.buffering &&
                receivedAtMs >= p.startedAtMs && trackMatches && posMatches
            ) {
                pendingTransfer = null
                p
            } else {
                null
            }
        }
        if (confirmed != null) {
            transferTimeoutJob?.cancel()
            transferTimeoutJob = null
            confirmed.prevPhoneId?.let { prev ->
                DesktopConnectHost.send(prev, ConnectSessionMessage.Release(stop = true))
            }
        }

        // If no remote is active and PC isn't playing locally, mirror a phone that starts playing!
        if (activeRemotePeerId == null && msg.active && msg.playing && msg.track != null) {
            val localPlaying = serviceRef?.engine?.state?.value?.isPlaying == true
            if (!localPlaying) {
                activeRemotePeerId = peerId
            }
        }

        if (activeRemotePeerId != peerId) return

        val dev = DesktopConnectHost.deviceSnapshot(peerId)
        val msgTrack = msg.track
        val queue = dev?.queue
        val queueTracks = queue?.tracks.orEmpty().ifEmpty { _remote.value.queue }
        val queueIndex = when {
            queue != null && queue.index in queueTracks.indices -> queue.index
            msgTrack != null -> queueTracks.indexOfFirst { it.id == msgTrack.id }.takeIf { it >= 0 } ?: _remote.value.queueIndex
            else -> _remote.value.queueIndex
        }

        _remote.value = _remote.value.copy(
            active = true,
            deviceId = peerId,
            deviceName = dev?.name ?: _remote.value.deviceName,
            track = msgTrack ?: _remote.value.track,
            queue = queueTracks,
            queueIndex = queueIndex,
            isPlaying = msg.playing,
            isLoading = false,
            buffering = msg.buffering,
            positionMs = msg.positionMs.coerceAtLeast(0L),
            anchorMs = receivedAtMs,
            durationMs = msg.durationMs.coerceAtLeast(0L),
            volume = msg.volume.coerceIn(0f, 1f),
            repeatMode = normalizeWireRepeat(msg.repeat),
            shuffle = msg.shuffle,
            rate = msg.rate.takeIf { it.isFinite() && it > 0f } ?: 1f,
        )
        syncFromManager(DesktopConnectHost.snapshot.value)
    }

    internal fun onPeerQueue(peerId: String, queue: ConnectSessionMessage.Queue) {
        if (activeRemotePeerId != peerId) return
        _remote.update { cur ->
            val nextIdx = queue.index.coerceIn(-1, queue.tracks.lastIndex)
            val nextTrack = queue.tracks.getOrNull(nextIdx) ?: cur.track
            cur.copy(
                queue = queue.tracks,
                queueIndex = nextIdx,
                track = nextTrack,
            )
        }
    }

    private fun activateRemoteMirror(dev: ConnectDeviceSnapshot) {
        cancelPendingTransfer()
        activeRemotePeerId = dev.id
        val s = dev.state
        val q = dev.queue
        _remote.value = PhoneRemotePlaybackState(
            active = true,
            deviceId = dev.id,
            deviceName = dev.name,
            track = s?.track ?: q?.tracks?.getOrNull(q.index),
            queue = q?.tracks.orEmpty(),
            queueIndex = q?.index ?: -1,
            isPlaying = s?.playing ?: false,
            isLoading = false,
            buffering = s?.buffering ?: false,
            positionMs = s?.positionMs?.coerceAtLeast(0L) ?: 0L,
            anchorMs = dev.stateAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
            durationMs = s?.durationMs?.coerceAtLeast(0L) ?: 0L,
            volume = s?.volume?.coerceIn(0f, 1f) ?: 1f,
            repeatMode = normalizeWireRepeat(s?.repeat ?: ConnectProtocol.REPEAT_OFF),
            shuffle = s?.shuffle ?: false,
            rate = s?.rate?.takeIf { it.isFinite() && it > 0f } ?: 1f,
        )
        syncFromManager(DesktopConnectHost.snapshot.value)
    }

    private fun rollbackTransfer(pending: PendingTransfer, message: String) {
        val prevId = pending.prevPhoneId
        if (prevId != null) {
            val prevDev = DesktopConnectHost.deviceSnapshot(prevId)
            if (prevDev != null && prevDev.connected) {
                activateRemoteMirror(prevDev)
            } else {
                activeRemotePeerId = null
                _remote.value = PhoneRemotePlaybackState()
            }
        } else {
            activeRemotePeerId = null
            _remote.value = PhoneRemotePlaybackState()
            if (pending.wasPlayingDesktop) {
                serviceRef?.engine?.play()
            }
        }
        _state.update { it.copy(error = message, transferringDeviceId = null) }
        DesktopPlayerHost.showMessage(message)
        syncFromManager(DesktopConnectHost.snapshot.value)
    }

    private fun cancelPendingTransfer() {
        transferTimeoutJob?.cancel()
        transferTimeoutJob = null
        synchronized(lock) { pendingTransfer = null }
    }

    // ---- Remote transport controls (Desktop -> Phone) ----

    private fun sendControl(control: ConnectSessionMessage.Control) {
        val peerId = activeRemotePeerId ?: return
        DesktopConnectHost.send(peerId, control)
    }

    fun play() {
        _remote.update { it.copy(isPlaying = true, anchorMs = System.currentTimeMillis(), positionMs = it.estimatedPositionMs()) }
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_PLAY))
    }

    fun pause() {
        val pos = _remote.value.estimatedPositionMs()
        _remote.update { it.copy(isPlaying = false, positionMs = pos, anchorMs = System.currentTimeMillis()) }
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_PAUSE))
    }

    fun togglePlayPause() {
        if (_remote.value.isPlaying) pause() else play()
    }

    fun seek(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        _remote.update { it.copy(positionMs = clamped, anchorMs = System.currentTimeMillis()) }
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_SEEK, positionMs = clamped))
    }

    fun next() {
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_NEXT))
    }

    fun previous() {
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_PREVIOUS))
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _remote.update { it.copy(volume = clamped) }
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_VOLUME, volume = clamped))
    }

    fun setRepeat(repeatMode: String) {
        val wire = normalizeWireRepeat(repeatMode)
        _remote.update { it.copy(repeatMode = wire) }
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_REPEAT, repeat = wire))
    }

    fun setShuffle(shuffle: Boolean) {
        _remote.update { it.copy(shuffle = shuffle) }
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_SHUFFLE, shuffle = shuffle))
    }

    fun setAutoplay(enabled: Boolean) {
        _remote.update { it.copy(autoplay = enabled) }
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_AUTOPLAY, autoplay = enabled))
    }

    fun jumpTo(videoId: String, index: Int? = null) {
        sendControl(ConnectSessionMessage.Control(action = ConnectProtocol.ACTION_JUMP, id = videoId, index = index))
    }

    fun loadQueue(
        tracks: List<ConnectTrack>,
        index: Int,
        positionMs: Long = 0L,
        play: Boolean = true,
        repeatMode: String? = null,
        shuffle: Boolean? = null,
    ) {
        val peerId = activeRemotePeerId ?: return
        val windowed = buildPortableLoadWindow(tracks, index)
        if (windowed == null || !windowed.matchedSelected) {
            DesktopPlayerHost.showMessage("This track can't be played on the phone")
            return
        }
        val portable = windowed.tracks
        val safeIdx = windowed.index
        val wireRepeat = normalizeWireRepeat(repeatMode ?: _remote.value.repeatMode)
        val effShuffle = shuffle ?: _remote.value.shuffle
        val target = portable[safeIdx]
        _remote.update {
            it.copy(
                track = target,
                queue = portable,
                queueIndex = safeIdx,
                positionMs = positionMs.coerceAtLeast(0L),
                anchorMs = System.currentTimeMillis(),
                isPlaying = play,
                buffering = true,
                repeatMode = wireRepeat,
                shuffle = effShuffle,
            )
        }
        DesktopConnectHost.send(
            peerId,
            ConnectSessionMessage.Load(
                tracks = portable,
                index = safeIdx,
                positionMs = positionMs.coerceAtLeast(0L),
                playing = play,
                repeat = wireRepeat,
                shuffle = effShuffle,
            ),
        )
    }

    fun swapTrackVersion(song: Song) {
        val r = _remote.value
        if (!r.active) return
        val replacement = song.toConnectTrack(r.effectiveDurationMs())
        val updatedQueue = if (r.queueIndex in r.queue.indices) {
            r.queue.toMutableList().apply { set(r.queueIndex, replacement) }
        } else {
            listOf(replacement)
        }
        val idx = if (r.queueIndex in updatedQueue.indices) r.queueIndex else 0
        loadQueue(
            tracks = updatedQueue,
            index = idx,
            positionMs = r.estimatedPositionMs(),
            play = r.isPlaying,
            repeatMode = r.repeatMode,
            shuffle = r.shuffle,
        )
    }

    internal data class PortableLoadWindow(
        val tracks: List<ConnectTrack>,
        val index: Int,
        val matchedSelected: Boolean,
    )

    /**
     * Filters [tracks] to portable entries and builds a window of at most [maxTracks] items
     * containing the originally selected track (at [selectedIndex]), returning the track's
     * index relative to the window and whether the originally selected track itself was portable.
     */
    internal fun buildPortableLoadWindow(
        tracks: List<ConnectTrack>,
        selectedIndex: Int,
        maxTracks: Int = ConnectProtocol.MAX_LOAD_TRACKS,
        isPortable: (Int, ConnectTrack) -> Boolean = { _, t -> ConnectProtocol.isPortableVideoId(t.id) },
    ): PortableLoadWindow? {
        if (tracks.isEmpty() || maxTracks <= 0) return null
        val portable = ArrayList<ConnectTrack>()
        var portableSelectedIdx = -1
        for (i in tracks.indices) {
            val track = tracks[i]
            if (!isPortable(i, track)) continue
            if (i == selectedIndex) portableSelectedIdx = portable.size
            portable.add(track)
        }
        if (portable.isEmpty()) return null
        val matched = portableSelectedIdx >= 0
        val anchor = if (matched) portableSelectedIdx else 0
        if (portable.size <= maxTracks) {
            return PortableLoadWindow(portable, anchor, matched)
        }
        val maxStart = portable.size - maxTracks
        val start = (anchor - ConnectProtocol.QUEUE_BEHIND).coerceIn(0, maxStart)
        val window = portable.subList(start, start + maxTracks).toList()
        return PortableLoadWindow(window, anchor - start, matched)
    }

    private data class LoadBuild(
        val tracks: List<ConnectTrack>,
        val index: Int,
        val positionMs: Long,
        val playing: Boolean,
        val repeat: String,
        val shuffle: Boolean,
    )

    private fun normalizeWireRepeat(raw: String): String = when (raw.trim().lowercase()) {
        "one", "track" -> ConnectProtocol.REPEAT_ONE
        "all", "playlist" -> ConnectProtocol.REPEAT_ALL
        else -> ConnectProtocol.REPEAT_OFF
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
