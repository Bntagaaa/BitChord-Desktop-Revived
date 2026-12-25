package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.time.Instant

/**
 * Self-hosted Resonance scrobbler client & encrypted credential storage for Desktop.
 * Wire shape matches BitChord Original's `ResonanceManager`.
 */
internal object DesktopResonanceManager {
    private const val KEY_SERVER = "resonance_server"
    private const val KEY_USERNAME = "resonance_username"
    private const val KEY_THRESHOLD = "resonance_threshold_pct"
    private const val KEY_TOKEN_FALLBACK = "resonance_api_key_fallback"
    private val SECRET_ATTRS = mapOf("application" to "bitchord", "credential" to "resonance_api_key")
    private val persistence = DesktopPersistence()

    data class Config(
        val server: String = "",
        val username: String = "",
        val apiKey: String = "",
        val thresholdPercent: Int = 50,
    ) {
        val isConfigured: Boolean
            get() = normalizeServer(server).isNotEmpty() && username.trim().isNotEmpty() && apiKey.isNotEmpty()
    }

    private val _config = MutableStateFlow(load())
    val config: StateFlow<Config> = _config.asStateFlow()

    private fun load(): Config {
        val key = DesktopSecretStore.lookup(SECRET_ATTRS)?.toString(Charsets.UTF_8)
            ?: persistence.string(KEY_TOKEN_FALLBACK, "")
        return Config(
            server = persistence.string(KEY_SERVER, ""),
            username = persistence.string(KEY_USERNAME, ""),
            apiKey = key,
            thresholdPercent = persistence.string(KEY_THRESHOLD, "50").toIntOrNull()?.coerceIn(1, 100) ?: 50,
        )
    }

    fun save(updated: Config) {
        val normalized = normalizeServer(updated.server)
        persistence.saveString(KEY_SERVER, normalized)
        persistence.saveString(KEY_USERNAME, updated.username.trim())
        persistence.saveString(KEY_THRESHOLD, updated.thresholdPercent.coerceIn(1, 100).toString())
        if (updated.apiKey.isEmpty()) {
            DesktopSecretStore.remove(SECRET_ATTRS)
            persistence.saveString(KEY_TOKEN_FALLBACK, "")
        } else {
            val stored = DesktopSecretStore.store(
                label = "BitChord — Resonance API key",
                attributes = SECRET_ATTRS,
                secret = updated.apiKey.toByteArray(Charsets.UTF_8),
            )
            persistence.saveString(KEY_TOKEN_FALLBACK, if (stored) "" else updated.apiKey)
        }
        _config.value = updated.copy(server = normalized, username = updated.username.trim())
    }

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
        return "$scheme://$rest".take(500)
    }

    private fun encode(s: String): String = URLEncoder.encode(s, Charsets.UTF_8.name())

    suspend fun checkCredentials(cfg: Config): Boolean = withContext(Dispatchers.IO) {
        if (!cfg.isConfigured) return@withContext false
        val url = "${normalizeServer(cfg.server)}/api/v1/users/${encode(cfg.username)}/profile"
        runCatching {
            val req = Request.Builder().url(url).get().addHeader("Authorization", "Bearer ${cfg.apiKey}").build()
            Http.transportClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun submitNowPlaying(song: Song, durationMs: Long, positionMs: Long): Boolean =
        withContext(Dispatchers.IO) {
            val cfg = _config.value
            if (!cfg.isConfigured) return@withContext false
            val remaining = ((durationMs - positionMs.coerceAtLeast(0L)) / 1000L).coerceIn(1L, 86_400L)
            val expiresIn = if (durationMs > 0L) remaining else 60L
            val json = buildString {
                append("""{"artist":"${esc(song.artist)}","track":"${esc(song.title)}",""")
                song.albumName?.takeIf { it.isNotBlank() }?.let { append(""""album":"${esc(it)}",""") }
                append(""""expires_in":$expiresIn}""")
            }
            val url = "${normalizeServer(cfg.server)}/api/v1/users/${encode(cfg.username)}/nowplaying"
            post(cfg.apiKey, url, json) in 200..299
        }

    suspend fun submitListen(
        artist: String,
        track: String,
        album: String?,
        durationMs: Long?,
        listenedAtSeconds: Long,
    ): Int = withContext(Dispatchers.IO) {
        val cfg = _config.value
        if (!cfg.isConfigured) return@withContext 401
        val iso = Instant.ofEpochSecond(listenedAtSeconds.coerceAtLeast(1_033_430_400L)).toString()
        val json = buildString {
            append("""{"artist":"${esc(artist)}","track":"${esc(track)}",""")
            album?.takeIf { it.isNotBlank() }?.let { append(""""album":"${esc(it)}",""") }
            val ms = (durationMs ?: 0L).coerceAtLeast(0L)
            if (ms > 0L) append(""""duration_ms":$ms,""")
            append(""""listened_at":"$iso"}""")
        }
        val url = "${normalizeServer(cfg.server)}/api/v1/users/${encode(cfg.username)}/listens"
        post(cfg.apiKey, url, json)
    }

    private fun post(apiKey: String, url: String, json: String): Int = runCatching {
        val body = json.toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url(url)
            .post(body)
            .addHeader("Content-Type", "application/json")
            .addHeader("Authorization", "Bearer $apiKey")
            .build()
        Http.transportClient.newCall(req).execute().use { it.code }
    }.getOrDefault(-1)

    private fun esc(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(c)
        }
    }
}
