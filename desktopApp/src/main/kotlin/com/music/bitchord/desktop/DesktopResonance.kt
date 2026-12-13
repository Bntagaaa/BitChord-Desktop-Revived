package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant

/**
 * Resonance REST API client (`/api/v1/users/{name}/{listens,nowplaying,profile}`),
 * ported from upstream #2112 (`ResonanceManager`).
 *
 * Uses [Http.transportClient] rather than [Http.client] so WebDAV credentials
 * can never leak onto scrobble requests.
 */
internal object DesktopResonanceClient {
    private const val TAG = "ResonanceManager"

    /** No HTTP answer at all: connection refused, timeout, DNS failure. */
    const val HTTP_TRANSPORT_FAILURE = -1

    private const val MIN_LISTEN_TIMESTAMP = 1_033_430_400L
    private const val MAX_SERVER_LENGTH = 500
    internal const val RETRY_AFTER_RATE_LIMIT_MS = 60_000L
    internal const val RETRY_AFTER_TRANSIENT_MS = 30_000L

    fun normalizeServer(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        var candidate = trimmed.trimEnd('/')
        if (!candidate.contains("://")) candidate = "https://$candidate"
        val schemeEnd = candidate.indexOf("://")
        val scheme = candidate.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return ""
        val rest = candidate.substring(schemeEnd + 3)
        if (rest.isEmpty() || rest.contains(' ') || rest.contains('/')) return ""
        return "$scheme://$rest".take(MAX_SERVER_LENGTH)
    }

    fun isConfigured(server: String, username: String, apiKey: String): Boolean =
        normalizeServer(server).isNotEmpty() && username.trim().isNotEmpty() && apiKey.isNotEmpty()

    internal fun listensUrl(server: String, username: String): String =
        "${normalizeServer(server)}/api/v1/users/${encode(username.trim())}/listens"

    internal fun nowPlayingUrl(server: String, username: String): String =
        "${normalizeServer(server)}/api/v1/users/${encode(username.trim())}/nowplaying"

    internal fun profileUrl(server: String, username: String): String =
        "${normalizeServer(server)}/api/v1/users/${encode(username.trim())}/profile"

    private fun encode(segment: String): String = URLEncoder.encode(segment, Charsets.UTF_8.name())

    fun listenedAtIso(seconds: Long): String {
        val clamped = if (seconds < MIN_LISTEN_TIMESTAMP) System.currentTimeMillis() / 1000L else seconds
        return Instant.ofEpochSecond(clamped).toString()
    }

    fun clampListenedAt(seconds: Long): Long =
        if (seconds < MIN_LISTEN_TIMESTAMP) System.currentTimeMillis() / 1000L else seconds

    fun thresholdMs(durationMs: Long, percent: Int): Long {
        if (durationMs <= 0L) return -1L
        return durationMs * percent.coerceIn(1, 100) / 100L
    }

    suspend fun submitPlayingNow(
        server: String,
        username: String,
        apiKey: String,
        song: Song?,
        positionMs: Long,
        durationMsOverride: Long? = null,
        primaryArtistOnly: Boolean = false,
        httpClient: OkHttpClient = Http.transportClient,
    ): Boolean {
        if (!isConfigured(server, username, apiKey) || song == null) return false
        val artist = if (primaryArtistOnly) song.artist.primaryArtist() else song.artist
        val durationMs = durationMsOverride ?: song.durationMillis()
        val remainingSeconds = ((durationMs - positionMs.coerceAtLeast(0L)) / 1000L).coerceIn(1L, 86400L)
        val expiresIn = if (durationMs > 0) remainingSeconds else 60L
        val bodyJson = buildString {
            append("{\"artist\":\"${escapeJson(artist)}\",")
            append("\"track\":\"${escapeJson(song.title)}\",")
            song.albumName?.takeIf { it.isNotBlank() }?.let { append("\"album\":\"${escapeJson(it)}\",") }
            append("\"expires_in\":$expiresIn}")
        }
        return post(apiKey, nowPlayingUrl(server, username), bodyJson, "nowplaying", httpClient) in 200..299
    }

    suspend fun submitListen(
        server: String,
        username: String,
        apiKey: String,
        artist: String,
        track: String,
        album: String?,
        durationMs: Long?,
        listenedAtSeconds: Long,
        httpClient: OkHttpClient = Http.transportClient,
    ): Int {
        if (!isConfigured(server, username, apiKey)) return 401
        val bodyJson = buildString {
            append("{\"artist\":\"${escapeJson(artist)}\",")
            append("\"track\":\"${escapeJson(track)}\",")
            album?.takeIf { it.isNotBlank() }?.let { append("\"album\":\"${escapeJson(it)}\",") }
            val ms = (durationMs ?: 0L).coerceAtLeast(0L)
            if (ms > 0) append("\"duration_ms\":$ms,")
            append("\"listened_at\":\"${listenedAtIso(listenedAtSeconds)}\"}")
        }
        return post(apiKey, listensUrl(server, username), bodyJson, "listen", httpClient)
    }

    suspend fun checkCredentials(
        server: String,
        username: String,
        apiKey: String,
        httpClient: OkHttpClient = Http.transportClient,
    ): Boolean {
        if (!isConfigured(server, username, apiKey)) return false
        return get(apiKey, profileUrl(server, username), httpClient) in 200..299
    }

    private suspend fun post(
        apiKey: String,
        url: String,
        bodyJson: String,
        label: String,
        httpClient: OkHttpClient,
    ): Int = withContext(Dispatchers.IO) {
        try {
            TrackLog.d(TAG, "resonance $label: $url")
            val body = bodyJson.toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url(url)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer $apiKey")
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val bodyText = runCatching { resp.body.string() }.getOrDefault("")
                    TrackLog.w(TAG, "resonance $label failed: ${resp.code} - $bodyText")
                }
                resp.code
            }
        } catch (ex: Exception) {
            TrackLog.e(TAG, "resonance $label failed", ex)
            HTTP_TRANSPORT_FAILURE
        }
    }

    private suspend fun get(
        apiKey: String,
        url: String,
        httpClient: OkHttpClient,
    ): Int = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .get()
                .addHeader("Authorization", "Bearer $apiKey")
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    TrackLog.w(TAG, "resonance credential check failed: ${resp.code}")
                }
                resp.code
            }
        } catch (ex: Exception) {
            TrackLog.e(TAG, "resonance credential check failed", ex)
            HTTP_TRANSPORT_FAILURE
        }
    }

    internal fun escapeJson(s: String): String =
        buildString {
            for (c in s) {
                when (c) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    '\b' -> append("\\b")
                    '\u000C' -> append("\\f")
                    else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
                }
            }
        }
}

internal sealed interface DesktopResonanceDelivery {
    data object Sent : DesktopResonanceDelivery
    data class Transient(val reason: String, val delayMs: Long = DesktopResonanceClient.RETRY_AFTER_TRANSIENT_MS) : DesktopResonanceDelivery
    data class Permanent(val reason: String) : DesktopResonanceDelivery
}

internal fun classifyResonanceStatus(code: Int): DesktopResonanceDelivery = when {
    code in 200..299 -> DesktopResonanceDelivery.Sent
    code == DesktopResonanceClient.HTTP_TRANSPORT_FAILURE -> DesktopResonanceDelivery.Transient("no response")
    code == 429 -> DesktopResonanceDelivery.Transient("rate limited", DesktopResonanceClient.RETRY_AFTER_RATE_LIMIT_MS)
    code == 401 || code == 403 || code == 404 -> DesktopResonanceDelivery.Permanent("credential rejected")
    code == 408 || code in 500..599 -> DesktopResonanceDelivery.Transient("HTTP $code")
    code in 400..499 -> DesktopResonanceDelivery.Permanent("HTTP $code")
    else -> DesktopResonanceDelivery.Transient("HTTP $code")
}

@Serializable
internal data class PendingResonanceListen(
    val account: String,
    val artist: String,
    val track: String,
    val album: String? = null,
    val durationMs: Long? = null,
    val listenedAtSeconds: Long,
)

/**
 * Durable outbox for Resonance listens so transient network outages retry instead
 * of dropping plays, while credential/server changes prune stale items.
 */
internal class DesktopResonanceOutbox(
    private val readSerialized: () -> String? = { DesktopPersistence().string(KEY_OUTBOX, "").ifBlank { null } },
    private val writeSerialized: (String) -> Unit = { DesktopPersistence().saveString(KEY_OUTBOX, it) },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val flushMutex = Mutex()
    private val retryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var retryJob: Job? = null

    fun accountFingerprint(server: String, username: String, apiKey: String): String {
        val norm = DesktopResonanceClient.normalizeServer(server)
        val user = username.trim()
        if (norm.isEmpty() || user.isEmpty() || apiKey.isBlank()) return ""
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$norm\u0000$user\u0000$apiKey".toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return "resonance:$digest"
    }

    fun enqueue(item: PendingResonanceListen): Boolean = synchronized(lock) {
        val current = readList().toMutableList()
        val duplicate = current.any {
            it.account == item.account &&
                it.artist == item.artist &&
                it.track == item.track &&
                it.listenedAtSeconds == item.listenedAtSeconds
        }
        if (duplicate) return false
        current += item
        val trimmed = if (current.size > MAX_ITEMS) current.takeLast(MAX_ITEMS) else current
        writeList(trimmed)
        true
    }

    fun snapshot(): List<PendingResonanceListen> = synchronized(lock) { readList() }

    fun clear() = synchronized(lock) {
        retryJob?.cancel()
        retryJob = null
        writeList(emptyList())
    }

    suspend fun flush(
        server: String = DesktopScrobbleSettings.resonanceServer.value,
        username: String = DesktopScrobbleSettings.resonanceUsername.value,
        apiKey: String = DesktopScrobbleSettings.resonanceApiKey.value,
        enabled: Boolean = DesktopScrobbleSettings.resonanceEnabled.value,
        httpClient: OkHttpClient = Http.transportClient,
    ) = flushMutex.withLock {
        val activeAccount = if (enabled) accountFingerprint(server, username, apiKey) else ""
        if (activeAccount.isBlank()) return@withLock

        synchronized(lock) {
            val pruned = readList().filter { it.account == activeAccount }
            writeList(pruned)
        }

        while (true) {
            val next = synchronized(lock) { readList().firstOrNull { it.account == activeAccount } } ?: break
            val code = DesktopResonanceClient.submitListen(
                server = server,
                username = username,
                apiKey = apiKey,
                artist = next.artist,
                track = next.track,
                album = next.album,
                durationMs = next.durationMs,
                listenedAtSeconds = next.listenedAtSeconds,
                httpClient = httpClient,
            )
            when (val verdict = classifyResonanceStatus(code)) {
                DesktopResonanceDelivery.Sent,
                is DesktopResonanceDelivery.Permanent,
                -> synchronized(lock) {
                    writeList(readList().filterNot { it == next })
                }
                is DesktopResonanceDelivery.Transient -> {
                    scheduleRetry(verdict.delayMs)
                    break
                }
            }
        }
    }

    private fun scheduleRetry(delayMs: Long) {
        retryJob?.cancel()
        retryJob = retryScope.launch {
            delay(delayMs.coerceAtLeast(1_000L))
            flush()
        }
    }

    private fun readList(): List<PendingResonanceListen> {
        val raw = readSerialized()?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching { json.decodeFromString<List<PendingResonanceListen>>(raw) }.getOrDefault(emptyList())
    }

    private fun writeList(items: List<PendingResonanceListen>) {
        writeSerialized(if (items.isEmpty()) "" else json.encodeToString(items))
    }

    companion object {
        internal const val KEY_OUTBOX = "resonance_outbox_v1"
        private const val MAX_ITEMS = 200
        val shared = DesktopResonanceOutbox()
    }
}
