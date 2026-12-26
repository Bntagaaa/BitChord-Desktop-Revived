package com.music.bitchord.data.connect

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wire protocol definitions for BitChord Connect v1.11.
 *
 * Kept field-for-field compatible with `ConnectProtocol.kt` (BitChord Android v1.11+),
 * `shared/src/connect/protocol.ts` (BitChord PC), and `bitchord-rust/src/connect/protocol.rs`.
 */
object ConnectProtocol {
    const val VERSION = 1
    const val SERVICE_TYPE = "_bitchord._tcp"
    const val SERVICE_FQDN = "_bitchord._tcp.local"
    const val DEFAULT_PORT = 47231
    const val WS_PATH = "/connect"

    const val QUEUE_AHEAD = 150
    const val QUEUE_BEHIND = 20
    const val MAX_LOAD_TRACKS = 500

    const val REPEAT_OFF = "off"
    const val REPEAT_ALL = "all"
    const val REPEAT_ONE = "one"

    // Control actions (bidirectional over encrypted session)
    const val ACTION_PLAY = "play"
    const val ACTION_PAUSE = "pause"
    const val ACTION_SEEK = "seek"
    const val ACTION_NEXT = "next"
    const val ACTION_PREVIOUS = "previous"
    const val ACTION_JUMP = "jump"
    const val ACTION_VOLUME = "volume"
    const val ACTION_REPEAT = "repeat"
    const val ACTION_SHUFFLE = "shuffle"
    const val ACTION_AUTOPLAY = "autoplay"
    const val ACTION_STOP = "stop"

    val wireJson: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = true
        classDiscriminator = "t"
    }

    /**
     * Whether [id] is a portable YouTube video ID (11 URL-safe base64 characters).
     */
    fun isPortableVideoId(id: String): Boolean {
        if (id.length != 11) return false
        for (ch in id) {
            val ok = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch == '_' || ch == '-'
            if (!ok) return false
        }
        return true
    }

    /**
     * Parses a manual `host` or `host:port` (including bracketed IPv6 `[::1]:47231`) input.
     */
    fun parseManualEndpoint(raw: String, defaultPort: Int = DEFAULT_PORT): Pair<String, Int>? {
        val trimmed = raw.trim()
            .removePrefix("ws://")
            .removePrefix("http://")
            .substringBefore('/')
            .trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith('[')) {
            val close = trimmed.indexOf(']')
            if (close <= 1) return null
            val host = trimmed.substring(1, close).trim()
            if (host.isEmpty()) return null
            val rest = trimmed.substring(close + 1)
            val port = if (rest.startsWith(':')) {
                rest.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            } else if (rest.isEmpty()) {
                defaultPort
            } else {
                return null
            }
            return host to port
        }
        val firstColon = trimmed.indexOf(':')
        val lastColon = trimmed.lastIndexOf(':')
        if (firstColon > 0 && firstColon == lastColon) {
            val host = trimmed.substring(0, lastColon).trim()
            val port = trimmed.substring(lastColon + 1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            if (host.isEmpty() || host.any(Char::isWhitespace)) return null
            return host to port
        }
        if (trimmed.any(Char::isWhitespace)) return null
        return trimmed to defaultPort
    }
}

/** High-level connection state for UI presentation. */
enum class ConnectConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    FAILED,
}

/** Status of an in-flight P-256 ECDH pairing attempt. */
enum class ConnectPairingStatus {
    CONNECTING,
    WAITING,
    PAIRED,
    DECLINED,
    FAILED,
}

/**
 * Unencrypted handshake messages exchanged on `ws://<host>:<port>/connect` before the
 * AES-256-GCM session channel is established.
 */
@Serializable
sealed class ConnectHandshakeFrame {
    @Serializable
    @SerialName("hello")
    data class Hello(
        val v: Int = ConnectProtocol.VERSION,
        val id: String,
        val name: String,
        val platform: String,
        val form: String,
        val app: String = "",
        val nonce: String,
        val known: Boolean? = null,
    ) : ConnectHandshakeFrame()

    @Serializable
    @SerialName("pair")
    data class PairOffer(
        @SerialName("pub")
        val pubKey: String,
    ) : ConnectHandshakeFrame()

    @Serializable
    @SerialName("error")
    data class Error(
        val code: String,
        val message: String? = null,
    ) : ConnectHandshakeFrame()
}

@Serializable
data class ConnectTrack(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val artistId: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val durationMs: Long? = null,
    val thumbnail: String? = null,
    val explicit: Boolean = false,
    val video: Boolean = false,
) {
    /** Convenience alias matching desktop Song terminology. */
    val videoId: String get() = id

    /** Convenience alias matching desktop Song terminology. */
    val isVideo: Boolean get() = video
}

@Serializable
data class ConnectAddon(
    val url: String,
    val name: String,
    val kind: String = "addon",
)

@Serializable
data class WireSyllable(
    val startMs: Long,
    val endMs: Long,
    val startChar: Int,
    val endChar: Int,
)

@Serializable
data class WireLyricWord(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val syllables: List<WireSyllable> = emptyList(),
)

@Serializable
data class WireLyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<WireLyricWord> = emptyList(),
    val sungUntilMs: Long? = null,
    val background: WireLyricLine? = null,
    val alignment: String = "start",
)

/**
 * Encrypted session frames exchanged once the AES-256-GCM channel is established.
 * Uses `t` as the JSON discriminator to match Android's `ConnectProtocol.kt` and Rust's `SessionMessage`.
 */
@Serializable
sealed class ConnectSessionMessage {
    @Serializable
    @SerialName("ready")
    data class Ready(
        val name: String? = null,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("error")
    data class Error(
        val code: String,
        val message: String? = null,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("ping")
    data class Ping(
        val at: Long,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("pong")
    data class Pong(
        val at: Long,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("state")
    data class State(
        val active: Boolean,
        val playing: Boolean,
        val buffering: Boolean = false,
        val ended: Boolean = false,
        val track: ConnectTrack? = null,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val volume: Float = 1f,
        val repeat: String = ConnectProtocol.REPEAT_OFF,
        val shuffle: Boolean = false,
        val rate: Float = 1f,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("queue")
    data class Queue(
        val tracks: List<ConnectTrack>,
        val index: Int,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("load")
    data class Load(
        val tracks: List<ConnectTrack>,
        val index: Int,
        val positionMs: Long,
        val playing: Boolean,
        val repeat: String = ConnectProtocol.REPEAT_OFF,
        val shuffle: Boolean = false,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("control")
    data class Control(
        val action: String,
        val positionMs: Long? = null,
        val id: String? = null,
        val index: Int? = null,
        val volume: Float? = null,
        val repeat: String? = null,
        val shuffle: Boolean? = null,
        val autoplay: Boolean? = null,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("release")
    data class Release(
        val stop: Boolean = true,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("device")
    data class Device(
        val name: String,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("addonsRequest")
    data object AddonsRequest : ConnectSessionMessage()

    @Serializable
    @SerialName("addons")
    data class Addons(
        val addons: List<ConnectAddon> = emptyList(),
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("favorite")
    data class Favorite(
        val id: String,
        val liked: Boolean,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("lyricsRequest")
    data class LyricsRequest(
        val id: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val album: String? = null,
    ) : ConnectSessionMessage()

    @Serializable
    @SerialName("lyrics")
    data class Lyrics(
        val id: String,
        val found: Boolean,
        val source: String? = null,
        val label: String? = null,
        val lines: List<WireLyricLine> = emptyList(),
    ) : ConnectSessionMessage()
}
