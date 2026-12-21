package com.music.bitchord.data.connect

import kotlinx.serialization.Serializable

/**
 * Shared wire contract for BitChord LAN Connect (Spotify Connect-style remote playback).
 *
 * The desktop app runs a lightweight HTTP + WebSocket server on the local network and advertises
 * itself over mDNS (`_bitchord-connect._tcp`). Android discovers it via NsdManager (or manual
 * host/IP for VPNs such as Tailscale), pairs once with a 6-digit PIN to receive a bearer token,
 * and then controls playback over a single persistent WebSocket.
 *
 * Audio is never streamed from phone to PC: only metadata, queue order, transport commands, and
 * playback state travel over the socket. The PC resolves and decodes the audio locally.
 */
object ConnectProtocol {
    const val VERSION = 2
    const val MIN_SUPPORTED_VERSION = 2
    const val DEFAULT_PORT = 17420
    const val DISCOVERY_PORT = 17421
    const val MDNS_SERVICE_TYPE = "_bitchord-connect._tcp"
    const val MDNS_SERVICE_TYPE_LOCAL = "_bitchord-connect._tcp.local."
    const val LINK_SCHEME = "bitchord-connect"
    const val MAX_QUEUE_ITEMS = 100
    const val MIN_PIN_LENGTH = 6
    const val MAX_PIN_LENGTH = 12
    const val WS_V2_PATH = "/connect/v2"

    // Pairing modes
    const val PAIR_MODE_PIN = "pin"
    const val PAIR_MODE_PROMPT = "prompt"

    // V2 auth request kinds
    const val AUTH_KIND_AUTH = "auth"
    const val AUTH_KIND_PAIR = "pair"
    const val AUTH_KIND_PROBE = "probe"

    // UDP discovery packet kinds
    const val DISCOVERY_PROBE = "probe"
    const val DISCOVERY_ANNOUNCE = "announce"

    // Server -> Client frame types
    const val ACTION_PLAY_ON_CONTROLLER = "play_on_controller"
    const val ACTION_CLAIM_OUTPUT = "claim_output"
    const val FRAME_WELCOME = "welcome"
    const val FRAME_STATE = "state"
    const val FRAME_QUEUE = "queue"
    const val FRAME_PAUSED = "paused"
    const val FRAME_PONG = "pong"
    const val FRAME_ERROR = "error"
    const val FRAME_STATUS = "status"

    // Client -> Server frame types
    const val FRAME_PING = "ping"
    const val FRAME_SYNC = "sync"
    const val FRAME_CONTROL = "control"

    // Control actions (Client -> Server)
    const val ACTION_PLAY = "play"
    const val ACTION_PAUSE = "pause"
    const val ACTION_TOGGLE_PLAY_PAUSE = "togglePlayPause"
    const val ACTION_SEEK = "seek"
    const val ACTION_NEXT = "next"
    const val ACTION_PREVIOUS = "previous"
    const val ACTION_SET_VOLUME = "setVolume"
    const val ACTION_SET_REPEAT = "setRepeat"
    const val ACTION_SET_SHUFFLE = "setShuffle"
    const val ACTION_LOAD_QUEUE = "loadQueue"
    const val ACTION_UPDATE_UPCOMING = "updateUpcoming"
    const val ACTION_JUMP_TO = "jumpTo"
    const val ACTION_STOP = "stop"
    const val ACTION_SWAP_VERSION = "swapVersion"
    const val ACTION_SET_KARAOKE = "setKaraoke"
    const val ACTION_SET_AUTOPLAY = "setAutoplay"
    const val ACTION_SET_AUTOMIX = "setAutomix"

    // Karaoke status wire values
    const val KARAOKE_OFF = "OFF"
    const val KARAOKE_PREPARING = "PREPARING"
    const val KARAOKE_SINGING = "SINGING"
    const val KARAOKE_NOT_ON_THIS_OUTPUT = "NOT_ON_THIS_OUTPUT"
    const val KARAOKE_FAILED = "FAILED"

    // Repeat mode values
    const val REPEAT_OFF = "OFF"
    const val REPEAT_ONE = "ONE"
    const val REPEAT_ALL = "ALL"
}

@Serializable
data class ConnectTrack(
    val videoId: String,
    val title: String = "",
    val artist: String = "",
    val albumName: String? = null,
    val thumbnailUrl: String? = null,
    val durationMs: Long? = null,
    val isVideo: Boolean = false,
    val fromAutoplay: Boolean = false,
) {
    /** Returns a length-bounded, URL-scheme-checked copy safe to display and load. */
    fun sanitized(): ConnectTrack {
        val safeThumb = thumbnailUrl?.trim()?.takeIf { url ->
            url.length <= MAX_URL_LENGTH &&
                url.startsWith("https://", ignoreCase = true) &&
                url.none { it.isISOControl() || it.isWhitespace() }
        }
        return copy(
            videoId = videoId.trim().take(MAX_ID_LENGTH),
            title = title.trim().take(MAX_TEXT_LENGTH),
            artist = artist.trim().take(MAX_TEXT_LENGTH),
            albumName = albumName?.trim()?.take(MAX_TEXT_LENGTH)?.takeIf { it.isNotEmpty() },
            thumbnailUrl = safeThumb,
            durationMs = durationMs?.takeIf { it in 0L..MAX_DURATION_MS },
        )
    }

    companion object {
        private const val MAX_ID_LENGTH = 128
        private const val MAX_TEXT_LENGTH = 256
        private const val MAX_URL_LENGTH = 1024
        private const val MAX_DURATION_MS = 86_400_000L * 7L
    }
}

@Serializable
data class ConnectHostInfo(
    val protocolVersion: Int = ConnectProtocol.VERSION,
    val deviceId: String,
    val deviceName: String,
    val platform: String = "pc",
    val port: Int = ConnectProtocol.DEFAULT_PORT,
    val identityFingerprint: String = "",
    val pairModes: List<String> = listOf(ConnectProtocol.PAIR_MODE_PIN, ConnectProtocol.PAIR_MODE_PROMPT),
    // Kept with benign defaults for backwards-compatible deserialization; unauthenticated /connect/info
    // never populates playback metadata, appVersion, or client counts.
    val appVersion: String = "",
    val pairedClientsCount: Int = 0,
    val isPlaying: Boolean = false,
    val activeTrackTitle: String? = null,
)

@Serializable
data class ConnectPairRequest(
    val pin: String = "",
    val clientId: String,
    val clientName: String,
    val platform: String = "android",
    val mode: String = ConnectProtocol.PAIR_MODE_PIN,
    val clientPort: Int? = null,
)

@Serializable
data class ConnectDiscoveryPacket(
    val kind: String,
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val port: Int = ConnectProtocol.DEFAULT_PORT,
    val protocolVersion: Int = ConnectProtocol.VERSION,
    val identityFingerprint: String = "",
)

@Serializable
data class ConnectPairResponse(
    val token: String,
    val deviceId: String,
    val deviceName: String,
    val protocolVersion: Int = ConnectProtocol.VERSION,
    val identityFingerprint: String = "",
)

@Serializable
data class ConnectApiError(
    val error: String,
    val message: String = "",
    val retryAfterSec: Int? = null,
)

// --- Protocol v2 Secure Handshake & Authenticated Control Models ---

@Serializable
data class ConnectV2ClientHello(
    val protocolVersion: Int = ConnectProtocol.VERSION,
    val clientId: String,
    val clientIdPub: String,
    val clientEphPub: String,
    val clientNonce: String,
)

@Serializable
data class ConnectV2HostHello(
    val protocolVersion: Int = ConnectProtocol.VERSION,
    val deviceId: String,
    val deviceName: String,
    val platform: String = "pc",
    val hostIdPub: String,
    val hostEphPub: String,
    val hostNonce: String,
    val signature: String,
)

@Serializable
data class ConnectV2AuthRequest(
    val kind: String,
    val clientSignature: String,
    val tokenProof: String = "",
    val isReverse: Boolean = false,
    val mode: String = ConnectProtocol.PAIR_MODE_PIN,
    val pin: String = "",
    val clientName: String = "",
    val platform: String = "android",
    val receiverId: String? = null,
    val receiverPort: Int? = null,
)

@Serializable
data class ConnectV2AuthResponse(
    val ok: Boolean,
    val error: String? = null,
    val message: String? = null,
    val retryAfterSec: Int? = null,
    val token: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val hostFingerprint: String? = null,
    val protocolVersion: Int = ConnectProtocol.VERSION,
    val isPlaying: Boolean = false,
    val activeTrackTitle: String? = null,
)

@Serializable
enum class CrossControlConnectionState {
    DISCONNECTED,
    DISCOVERING,
    CONNECTING,
    AUTHENTICATING,
    SYNCHRONIZING,
    CONNECTED,
    RECONNECTING,
    FAILED;

    val isInProgress: Boolean
        get() = this == CONNECTING || this == AUTHENTICATING || this == SYNCHRONIZING || this == RECONNECTING

    fun statusLabel(): String = when (this) {
        DISCONNECTED -> "Disconnected"
        DISCOVERING -> "Searching…"
        CONNECTING -> "Connecting…"
        AUTHENTICATING -> "Authenticating…"
        SYNCHRONIZING -> "Synchronizing…"
        CONNECTED -> "Connected"
        RECONNECTING -> "Reconnecting…"
        FAILED -> "Connection failed"
    }
}

@Serializable
enum class ConnectFailureReason {
    NONE,
    FIREWALL_BLOCKED,
    DEVICE_OFFLINE,
    APP_CLOSED,
    AUTH_FAILED,
    IDENTITY_MISMATCH,
    RATE_LIMITED,
    PROTOCOL_INCOMPATIBLE,
    TIMEOUT,
    BIND_FAILED,
    PORT_IN_USE,
    NETWORK_UNREACHABLE,
    IP_CHANGED,
    CLIENT_ISOLATION_OR_VPN,
    DISCOVERY_FAILED,
    CANCELLED,
    UNKNOWN;

    fun userMessage(deviceName: String? = null): String {
        val target = deviceName?.takeIf { it.isNotBlank() } ?: "Device"
        return when (this) {
            NONE -> ""
            FIREWALL_BLOCKED -> "Firewall may be blocking Cross Control on $target."
            DEVICE_OFFLINE -> "$target is currently unavailable. Make sure it is powered on and connected to the same network."
            APP_CLOSED -> "$target is not running BitChord or Cross Control is disabled."
            AUTH_FAILED -> "Authentication failed for $target. Pair again with the PIN."
            IDENTITY_MISMATCH -> "Security check failed: $target presented a different identity key than expected. Pair again if this device was reinstalled."
            RATE_LIMITED -> "Too many pairing attempts on $target. Wait a moment before trying again."
            PROTOCOL_INCOMPATIBLE -> "Incompatible Cross Control version. Update BitChord on both devices and try connecting again."
            TIMEOUT -> "Cross Control connection timed out. A firewall or network configuration may be preventing the connection."
            BIND_FAILED -> "Could not start the local Cross Control listener."
            PORT_IN_USE -> "The Cross Control port is already in use by another application."
            NETWORK_UNREACHABLE -> "Network is unreachable. Check your Wi-Fi or local network connection."
            IP_CHANGED -> "$target's IP address changed. Re-discovering on the local network."
            CLIENT_ISOLATION_OR_VPN -> "Unable to reach $target. Check for Wi-Fi client isolation, guest network restrictions, or VPN routing."
            DISCOVERY_FAILED -> "Could not discover nearby devices on this network."
            CANCELLED -> "Connection cancelled."
            UNKNOWN -> "Couldn't reach $target. Check that both devices are on the same network."
        }
    }
}

@Serializable
data class ConnectKaraokeState(
    val enabled: Boolean = false,
    val vocals: Float = 0.2f,
    val drums: Float = 1f,
    val bass: Float = 1f,
    val other: Float = 1f,
    val status: String = ConnectProtocol.KARAOKE_OFF,
    val featureEnabled: Boolean = true,
) {
    fun sanitized(): ConnectKaraokeState = copy(
        vocals = vocals.coerceIn(0f, 1f),
        drums = drums.coerceIn(0f, 1f),
        bass = bass.coerceIn(0f, 1f),
        other = other.coerceIn(0f, 1f),
        status = status.trim().uppercase().take(32).ifBlank { ConnectProtocol.KARAOKE_OFF },
    )
}

@Serializable
data class ConnectAutomixState(
    val enabled: Boolean = false,
    val available: Boolean = true,
    val unavailableReason: String? = null,
) {
    fun sanitized(): ConnectAutomixState = copy(
        unavailableReason = unavailableReason?.trim()?.take(160)?.takeIf { it.isNotEmpty() },
    )
}

@Serializable
data class ConnectPlaybackState(
    val seq: Long = 0L,
    val queueSeq: Long = 0L,
    val queueIndex: Int = -1,
    val track: ConnectTrack? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0L,
    /** Server wall clock (ms) at which [positionMs] was sampled. */
    val anchorMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val repeatMode: String = ConnectProtocol.REPEAT_OFF,
    val shuffle: Boolean = false,
    val sessionId: String? = null,
    val sessionEpoch: Long = 0L,
    val ownerDeviceId: String? = null,
    val isLive: Boolean = false,
    val karaoke: ConnectKaraokeState? = null,
    val autoplay: Boolean? = null,
    val automix: ConnectAutomixState? = null,
) {
    /** Returns [durationMs] if valid, falling back to [track.durationMs] when engine duration is not yet available. */
    fun effectiveDurationMs(): Long =
        durationMs.takeIf { it > 0L } ?: track?.durationMs?.takeIf { it > 0L } ?: 0L

    /** Extrapolates the current playhead on the server clock without requiring continuous polling. */
    fun positionAt(serverNowMs: Long): Long {
        if (!isPlaying || isLoading || buffering) return positionMs.coerceAtLeast(0L)
        val elapsed = (serverNowMs - anchorMs).coerceAtLeast(0L)
        val estimated = positionMs.coerceAtLeast(0L) + elapsed
        val cap = effectiveDurationMs()
        return if (cap > 0L) estimated.coerceAtMost(cap) else estimated
    }
}

@Serializable
data class ConnectQueueState(
    val seq: Long = 0L,
    val index: Int = -1,
    val items: List<ConnectTrack> = emptyList(),
)

@Serializable
data class ConnectServerFrame(
    val type: String,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val serverMs: Long = 0L,
    val clientMs: Long? = null,
    val state: ConnectPlaybackState? = null,
    val queue: ConnectQueueState? = null,
    val error: String? = null,
    val message: String? = null,
    val sessionId: String? = null,
    val sessionEpoch: Long = 0L,
    val protocolVersion: Int = ConnectProtocol.VERSION,
    val commandId: String? = null,
    val canReturnOutput: Boolean = false,
    val controlsPeer: Boolean = false,
)

@Serializable
data class ConnectClientFrame(
    val type: String,
    val clientMs: Long? = null,
    val action: String? = null,
    val positionMs: Long? = null,
    val volume: Float? = null,
    val repeatMode: String? = null,
    val shuffle: Boolean? = null,
    val tracks: List<ConnectTrack>? = null,
    val index: Int? = null,
    val videoId: String? = null,
    val play: Boolean? = null,
    val sessionId: String? = null,
    val sessionEpoch: Long? = null,
    val commandId: String? = null,
    val protocolVersion: Int = ConnectProtocol.VERSION,
    val track: ConnectTrack? = null,
    val isVideo: Boolean? = null,
    val karaoke: ConnectKaraokeState? = null,
    val autoplay: Boolean? = null,
    val automix: ConnectAutomixState? = null,
) {
    companion object {
        fun ping(clientMs: Long) = ConnectClientFrame(type = ConnectProtocol.FRAME_PING, clientMs = clientMs)

        fun sync() = ConnectClientFrame(type = ConnectProtocol.FRAME_SYNC)

        fun control(
            action: String,
            positionMs: Long? = null,
            volume: Float? = null,
            repeatMode: String? = null,
            shuffle: Boolean? = null,
            tracks: List<ConnectTrack>? = null,
            index: Int? = null,
            videoId: String? = null,
            play: Boolean? = null,
            track: ConnectTrack? = null,
            isVideo: Boolean? = null,
            karaoke: ConnectKaraokeState? = null,
            autoplay: Boolean? = null,
            automix: ConnectAutomixState? = null,
        ) = ConnectClientFrame(
            type = ConnectProtocol.FRAME_CONTROL,
            action = action,
            positionMs = positionMs,
            volume = volume,
            repeatMode = repeatMode,
            shuffle = shuffle,
            tracks = tracks,
            index = index,
            videoId = videoId,
            play = play,
            track = track,
            isVideo = isVideo,
            karaoke = karaoke,
            autoplay = autoplay,
            automix = automix,
        )
    }
}

/**
 * Compact pairing link encoded into the desktop QR code and copyable into Android's manual setup:
 * `bitchord-connect://pair?host=192.168.1.50&port=17420&pin=482910&id=...&name=My+PC`
 */
data class ConnectPairLink(
    val host: String,
    val port: Int = ConnectProtocol.DEFAULT_PORT,
    val pin: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val fingerprint: String? = null,
) {
    fun toUriString(): String = buildString {
        append(ConnectProtocol.LINK_SCHEME)
        append("://pair?host=")
        append(percentEncode(host))
        append("&port=")
        append(port)
        pin?.takeIf { it.isNotBlank() }?.let {
            append("&pin=")
            append(percentEncode(it))
        }
        deviceId?.takeIf { it.isNotBlank() }?.let {
            append("&id=")
            append(percentEncode(it))
        }
        deviceName?.takeIf { it.isNotBlank() }?.let {
            append("&name=")
            append(percentEncode(it))
        }
        fingerprint?.takeIf { it.isNotBlank() }?.let {
            append("&fp=")
            append(percentEncode(it.lowercase()))
        }
    }

    companion object {
        fun isValidHost(raw: String): Boolean {
            val host = raw.trim()
            if (host.isEmpty() || host.length > 253) return false
            if (host.any { it.isISOControl() || it.isWhitespace() || it in "@/?#\\'" || it == '"' }) {
                return false
            }
            // IPv6 literal (without brackets)
            if (host.contains(':')) {
                return host.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
            }
            // IPv4 or hostname
            if (host.startsWith('.') || host.endsWith('.') || host.contains("..")) return false
            return host.all {
                it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '-'
            }
        }

        fun normalizeFingerprint(raw: String?): String? {
            val cleaned = raw?.trim()?.lowercase()?.replace(":", "")?.replace("-", "") ?: return null
            if (cleaned.length != 64) return null
            return cleaned.takeIf { fp -> fp.all { it in '0'..'9' || it in 'a'..'f' } }
        }

        fun parse(raw: String): ConnectPairLink? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.length > 2048) return null
            if (trimmed.startsWith("${ConnectProtocol.LINK_SCHEME}://", ignoreCase = true)) {
                val query = trimmed.substringAfter('?', "")
                if (query.isEmpty()) return null
                val params = query.split('&').mapNotNull { part ->
                    val eq = part.indexOf('=')
                    if (eq <= 0) return@mapNotNull null
                    val key = percentDecode(part.substring(0, eq))
                    val value = percentDecode(part.substring(eq + 1))
                    key to value
                }.toMap()
                val host = params["host"]?.trim()?.takeIf(::isValidHost) ?: return null
                val port = params["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: ConnectProtocol.DEFAULT_PORT
                val pin = params["pin"]?.filter(Char::isDigit)?.takeIf { it.isNotEmpty() }
                val deviceId = params["id"]?.trim()?.take(128)?.takeIf { it.isNotEmpty() }
                val deviceName = params["name"]?.trim()?.take(80)?.takeIf { it.isNotEmpty() }
                val fingerprint = normalizeFingerprint(params["fp"])
                return ConnectPairLink(
                    host = host,
                    port = port,
                    pin = pin,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    fingerprint = fingerprint,
                )
            }
            // Fallback: plain `host:port` or `http://host:port` or bare IP/hostname.
            val stripped = trimmed
                .removePrefix("http://")
                .removePrefix("https://")
                .removePrefix("ws://")
                .removePrefix("wss://")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .trim()
            if (stripped.isEmpty()) return null
            val (host, port) = if (stripped.startsWith("[")) {
                val endBracket = stripped.indexOf(']')
                if (endBracket <= 1) return null
                val h = stripped.substring(1, endBracket)
                val rest = stripped.substring(endBracket + 1)
                val p = if (rest.startsWith(":")) rest.substring(1).toIntOrNull() else ConnectProtocol.DEFAULT_PORT
                h to (p ?: return null)
            } else {
                val colon = stripped.lastIndexOf(':')
                if (colon > 0 && stripped.indexOf(':') == colon) {
                    val h = stripped.substring(0, colon).trim()
                    val p = stripped.substring(colon + 1).trim().toIntOrNull() ?: return null
                    h to p
                } else {
                    stripped to ConnectProtocol.DEFAULT_PORT
                }
            }
            if (!isValidHost(host) || port !in 1..65535) return null
            return ConnectPairLink(host = host, port = port)
        }

        private fun percentEncode(value: String): String {
            val bytes = value.encodeToByteArray()
            val out = StringBuilder(bytes.size)
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                val unreserved = (c in 'A'.code..'Z'.code) ||
                    (c in 'a'.code..'z'.code) ||
                    (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
                if (unreserved) {
                    out.append(c.toChar())
                } else {
                    out.append('%')
                    out.append(HEX[c ushr 4])
                    out.append(HEX[c and 0x0F])
                }
            }
            return out.toString()
        }

        private fun percentDecode(value: String): String {
            val out = ByteArray(value.length)
            var outLen = 0
            var i = 0
            while (i < value.length) {
                val ch = value[i]
                if (ch == '%' && i + 2 < value.length) {
                    val hi = hexDigit(value[i + 1])
                    val lo = hexDigit(value[i + 2])
                    if (hi >= 0 && lo >= 0) {
                        out[outLen++] = ((hi shl 4) or lo).toByte()
                        i += 3
                        continue
                    }
                }
                if (ch == '+') {
                    out[outLen++] = ' '.code.toByte()
                    i++
                } else {
                    val encoded = ch.toString().encodeToByteArray()
                    for (b in encoded) {
                        if (outLen < out.size) out[outLen++] = b
                    }
                    i++
                }
            }
            return out.decodeToString(0, outLen)
        }

        private fun hexDigit(c: Char): Int = when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> c - 'a' + 10
            in 'A'..'F' -> c - 'A' + 10
            else -> -1
        }

        private const val HEX = "0123456789ABCDEF"
    }
}

/** Resume only the output the user selected before the controller went away. */
fun canRestoreRemoteOutput(
    savedOutputId: String?, autoReconnect: Boolean, connectionState: CrossControlConnectionState,
    locallyBusy: Boolean, hasIncomingController: Boolean,
): Boolean = !savedOutputId.isNullOrBlank() && autoReconnect && !locallyBusy && !hasIncomingController &&
    (connectionState == CrossControlConnectionState.DISCONNECTED || connectionState == CrossControlConnectionState.FAILED)

/** An old inbound socket can overlap a new controller socket during an output move. */
class IncomingOutputHandoff {
    var pending: Boolean = false
        private set

    fun begin(controlsConnectingPeer: Boolean) { pending = controlsConnectingPeer }

    fun accepts(action: String?, controllingRemote: Boolean): Boolean {
        val transfer = action == ConnectProtocol.ACTION_LOAD_QUEUE || action == ConnectProtocol.ACTION_CLAIM_OUTPUT
        if (controllingRemote && !(pending && transfer)) return false
        if (transfer) pending = false
        return true
    }
}
