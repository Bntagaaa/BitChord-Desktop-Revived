package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest
import kotlin.math.min

/**
 * Scrobbling to Last.fm, ListenBrainz, and a custom ListenBrainz-compatible server.
 *
 * The API key and shared secret are baked in at build time from
 * `local.properties`, as on Android; the session key and the ListenBrainz token
 * come from [DesktopScrobbleSettings], which is what signing in writes.
 */
object DesktopScrobbling {
    private const val LAST_FM_ENDPOINT = "https://ws.audioscrobbler.com/2.0/"
    private const val LISTENBRAINZ_ENDPOINT = "https://api.listenbrainz.org/1/submit-listens"

    private val client = HttpClient(CIO) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeSongId: String? = null
    private var activeStartedAtMs = 0L
    private var timerStartedAtMs = 0L
    private var remainingMs = 0L
    private var scrobbleJob: Job? = null
    private var lastFmScrobbled = false

    /**
     * The track ListenBrainz currently considers playing, and when it started.
     *
     * This is deliberately separate from [activeSongId]: the engine publishes the
     * incoming track before the outgoing one ends, so the state flow is already
     * on the next song by the time a finished listen is submitted. Android keeps
     * the same pair in PlaybackService and books the *previous* song on a handoff.
     */
    private var listenBrainzSong: Song? = null
    private var listenBrainzStartMs = 0L
    private var listenBrainzDurationMs = 0L

    private var resonanceThresholdJob: Job? = null
    private var resonanceThresholdFiredKey: Any? = null
    private var lastResonancePlayingNowKey: Any? = null
    private var currentPlaybackPositionMs = 0L
    private var currentPlaybackDurationMs = 0L
    private var livePositionProvider: (() -> Long)? = null

    private const val MIN_LISTEN_TIMESTAMP = 1_033_430_400L

    /** Whether this build can sign in at all — no key, no login. */
    val canSignInToLastFm: Boolean
        get() = apiKey != null && apiSecret != null

    val lastFmConfigured: Boolean
        get() = apiKey != null && apiSecret != null && sessionKey() != null &&
            DesktopScrobbleSettings.lastfmEnabled.value

    val listenBrainzConfigured: Boolean
        get() = listenBrainzToken() != null && DesktopScrobbleSettings.listenBrainzEnabled.value

    val resonanceConfigured: Boolean
        get() = DesktopScrobbleSettings.resonanceEnabled.value &&
            DesktopResonanceClient.isConfigured(
                DesktopScrobbleSettings.resonanceServer.value,
                DesktopScrobbleSettings.resonanceUsername.value,
                DesktopScrobbleSettings.resonanceApiKey.value,
            )

    fun flushPendingResonance() {
        if (!resonanceConfigured) return
        scope.launch { DesktopResonanceOutbox.shared.flush() }
    }

    private val apiKey: String?
        get() = property("bitchord.lastfm.key") ?: env("BITCHORD_LASTFM_API_KEY")

    private val apiSecret: String?
        get() = property("bitchord.lastfm.secret") ?: env("BITCHORD_LASTFM_API_SECRET")

    private fun sessionKey(): String? =
        DesktopScrobbleSettings.lastfmSessionKey.value.takeIf(String::isNotBlank)
            ?: env("BITCHORD_LASTFM_SESSION_KEY")

    val customConfigured: Boolean
        get() = customEndpoint() != null

    private fun customEndpoint(): String? =
        if (DesktopScrobbleSettings.customEnabled.value) {
            DesktopScrobbleSettings.customUrl.value.trim().takeIf(String::isNotBlank)
                ?: env("BITCHORD_SCROBBLE_URL")
        } else null

    private fun customToken(): String? =
        DesktopScrobbleSettings.customToken.value.trim().takeIf(String::isNotBlank)
            ?: env("BITCHORD_SCROBBLE_TOKEN")

    private fun listenBrainzToken(): String? =
        DesktopScrobbleSettings.listenBrainzToken.value.takeIf(String::isNotBlank)
            ?: env("BITCHORD_LISTENBRAINZ_TOKEN")

    /**
     * Signs in with a username and password, the way Android's login alert
     * does: `auth.getMobileSession` trades them for a session key, and the
     * password is never stored.
     */
    suspend fun signInToLastFm(username: String, password: String): Result<String> = runCatching {
        val key = apiKey ?: error("This build has no Last.fm API key")
        val values = linkedMapOf(
            "api_key" to key,
            "method" to "auth.getMobileSession",
            "password" to password,
            "username" to username,
        )
        val body = postLastFm(values)
        val session = Json { ignoreUnknownKeys = true }
            .parseToJsonElement(body).jsonObject["session"]?.jsonObject
            ?: error("Last.fm did not return a session")
        val name = session["name"]?.jsonPrimitive?.contentOrNull ?: username
        val sessionKey = session["key"]?.jsonPrimitive?.contentOrNull
            ?: error("Last.fm did not return a session key")
        DesktopScrobbleSettings.signedInToLastfm(name, sessionKey)
        name
    }

    suspend fun updateNowPlaying(song: Song): Result<Unit> = runCatching {
        val durationMs = rememberListen(song)
        submitIndependently(
            { if (lastFmConfigured) updateLastFm(song) },
            { submitListens(song, "playing_now", 0L, 0L, durationMs) },
            { submitResonancePlayingNow(song, 0L, durationMs) },
        )
    }

    suspend fun scrobble(song: Song): Result<Unit> = runCatching {
        val startedAt = synchronized(this) {
            if (listenBrainzSong?.sameListen(song) == true) listenBrainzStartMs
            else activeStartedAtMs.takeIf { activeSongId == song.videoId } ?: System.currentTimeMillis()
        }
        val endMs = System.currentTimeMillis()
        submitIndependently(
            { if (lastFmConfigured) submitLastFm(song, endMs / 1_000L) },
            { submitListens(song, "single", startedAt, endMs, song.durationMillis()) },
            { submitResonanceFinished(song, startedAt, song.durationMillis()) },
        )
    }

    /**
     * Books the track that just finished when the engine hands over to the next
     * one. The engine has already published the incoming song, so neither the
     * selected song nor the playback-state start can be used here.
     */
    fun onTrackHandoff() {
        val pending = synchronized(this) {
            val song = listenBrainzSong ?: return
            val startedAt = listenBrainzStartMs
            val durationMs = listenBrainzDurationMs.takeIf { it > 0L } ?: song.durationMillis()
            listenBrainzSong = null
            listenBrainzStartMs = 0L
            listenBrainzDurationMs = 0L
            resonanceThresholdJob?.cancel()
            resonanceThresholdJob = null
            resonanceThresholdFiredKey = null
            lastResonancePlayingNowKey = null
            Triple(song, startedAt, durationMs)
        }
        if (!listenBrainzConfigured && !customConfigured && !resonanceConfigured) return
        val endMs = System.currentTimeMillis()
        scope.launch {
            try {
                if (listenBrainzConfigured || customConfigured) {
                    submitListens(pending.first, "single", pending.second, endMs, pending.third)
                }
            } catch (_: CancellationException) {
                throw CancellationException()
            } catch (_: Exception) {
                // A failed submit is not allowed to take the playback scope down.
            }
            if (resonanceConfigured) {
                submitResonanceFinished(pending.first, pending.second, pending.third)
            }
        }
    }

    /**
     * A video and its catalogue audio are one listened-to song, so switching
     * versions must not reset the Last.fm threshold or report a duplicate.
     */
    @Synchronized
    fun onVersionSwapped(fromVideoId: String, toVideoId: String) {
        if (activeSongId == fromVideoId) {
            pauseTimerLocked()
            activeSongId = toVideoId
        }
        if (resonanceThresholdFiredKey == fromVideoId) {
            resonanceThresholdFiredKey = toVideoId
        }
        val tracked = listenBrainzSong
        if (tracked?.videoId == fromVideoId) {
            listenBrainzSong = tracked.copy(videoId = toVideoId)
        }
    }

    /** Mirrors Android's thresholded scrobble timer and pause/resume semantics. */
    @Synchronized
    fun onPlaybackStateChanged(state: DesktopPlaybackState, positionProvider: (() -> Long)? = null) {
        val song = state.song ?: return
        livePositionProvider = positionProvider ?: livePositionProvider
        currentPlaybackPositionMs = state.positionMs.coerceAtLeast(0L)
        currentPlaybackDurationMs = state.durationMs.takeIf { it > 0L } ?: song.durationMillis()
        if (song.videoId != activeSongId) {
            scrobbleJob?.cancel()
            activeSongId = song.videoId
            activeStartedAtMs = System.currentTimeMillis()
            timerStartedAtMs = 0L
            remainingMs = 0L
            lastFmScrobbled = false
            resonanceThresholdJob?.cancel()
            resonanceThresholdJob = null
            resonanceThresholdFiredKey = null
            lastResonancePlayingNowKey = null
        }
        if (!state.isPlaying) {
            pauseTimerLocked()
            resonanceThresholdJob?.cancel()
            resonanceThresholdJob = null
            lastResonancePlayingNowKey = null
            return
        }
        if (resonanceConfigured) {
            val listenKey = song.resonanceListenKey()
            if (lastResonancePlayingNowKey != listenKey) {
                lastResonancePlayingNowKey = listenKey
                val pos = currentPlaybackPositionMs
                val dur = currentPlaybackDurationMs
                scope.launch { submitResonancePlayingNow(song, pos, dur) }
            }
            scheduleResonanceThresholdLocked(song, currentPlaybackPositionMs, currentPlaybackDurationMs)
        }
        if (remainingMs == 0L && !lastFmScrobbled) {
            val durationMs = state.durationMs.takeIf { it > 0 } ?: song.durationMillis()
            if (durationMs > DesktopScrobbleSettings.minDuration.value * 1_000L) {
                remainingMs = min(
                    (durationMs * DesktopScrobbleSettings.delayPercent.value).toLong(),
                    DesktopScrobbleSettings.delaySeconds.value * 1_000L,
                )
            }
        }
        if (remainingMs > 0L && scrobbleJob?.isActive != true) {
            timerStartedAtMs = System.currentTimeMillis()
            val id = song.videoId
            scrobbleJob = scope.launch {
                delay(remainingMs)
                val shouldSend = synchronized(this@DesktopScrobbling) {
                    if (activeSongId != id || lastFmScrobbled) false
                    else {
                        lastFmScrobbled = true
                        remainingMs = 0L
                        timerStartedAtMs = 0L
                        true
                    }
                }
                if (shouldSend && lastFmConfigured) {
                    submitLastFm(song, activeStartedAtMs / 1_000L)
                }
            }
        }
    }

    /** Sends the finished listen for a track that actually reached its end. */
    fun onPlaybackEnded(song: Song) {
        val (startedAt, lastFmSubmitted) = synchronized(this) {
            val isActive = activeSongId == song.videoId
            if (isActive) {
                scrobbleJob?.cancel()
                timerStartedAtMs = 0L
                resonanceThresholdJob?.cancel()
                resonanceThresholdJob = null
            }
            val trackedStart = listenBrainzStartMs.takeIf { listenBrainzSong?.sameListen(song) == true }
            if (trackedStart != null) {
                listenBrainzSong = null
                listenBrainzStartMs = 0L
                listenBrainzDurationMs = 0L
            }
            val start = trackedStart ?: activeStartedAtMs.takeIf { isActive } ?: System.currentTimeMillis()
            start to (isActive && lastFmScrobbled)
        }
        val endMs = System.currentTimeMillis()
        val durationMs = song.durationMillis()
        scope.launch {
            try {
                val minDurationMs = DesktopScrobbleSettings.minDuration.value * 1_000L
                submitIndependently(
                    {
                        if (!lastFmSubmitted && lastFmConfigured && durationMs > minDurationMs) {
                            submitLastFm(song, startedAt / 1_000L)
                        }
                    },
                    { submitListens(song, "single", startedAt, endMs, durationMs) },
                    { submitResonanceFinished(song, startedAt, durationMs) },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failed: Exception) {
                System.err.println("Listen submission failed: ${failed.javaClass.simpleName}")
            }
        }
    }

    @Synchronized
    private fun rememberListen(song: Song): Long {
        if (listenBrainzSong?.sameListen(song) != true || listenBrainzStartMs == 0L) {
            listenBrainzSong = song
            listenBrainzStartMs = System.currentTimeMillis()
            listenBrainzDurationMs = song.durationMillis()
        } else if (listenBrainzDurationMs <= 0L) {
            listenBrainzDurationMs = song.durationMillis()
        }
        return listenBrainzDurationMs
    }

    /**
     * The same queue entry can change its video id on a video/audio version
     * swap; the same video id can also appear twice in one queue. Entry id is
     * the listen's identity, video id the fallback.
     */
    private fun Song.sameListen(other: Song): Boolean =
        if (queueEntryId != null && other.queueEntryId != null) {
            queueEntryId == other.queueEntryId
        } else {
            videoId == other.videoId
        }

    @Synchronized
    private fun pauseTimerLocked() {
        scrobbleJob?.cancel()
        scrobbleJob = null
        if (timerStartedAtMs != 0L) {
            remainingMs = (remainingMs - (System.currentTimeMillis() - timerStartedAtMs)).coerceAtLeast(0L)
            timerStartedAtMs = 0L
        }
    }

    private suspend fun updateLastFm(song: Song) {
        if (!DesktopScrobbleSettings.lastfmNowPlaying.value) return
        val values = linkedMapOf(
            "api_key" to apiKey!!,
            "artist" to song.artist.forLastFm(),
            "method" to "track.updateNowPlaying",
            "sk" to sessionKey()!!,
            "track" to song.title,
        )
        postLastFm(values)
    }

    private suspend fun submitLastFm(song: Song, timestamp: Long) {
        if (!DesktopScrobbleSettings.lastfmScrobble.value) return
        val values = linkedMapOf(
            "api_key" to apiKey!!,
            "artist" to song.artist.forLastFm(),
            "method" to "track.scrobble",
            "sk" to sessionKey()!!,
            "timestamp" to timestamp.toString(),
            "track" to song.title,
        )
        postLastFm(values)
    }

    private fun String.forLastFm(): String =
        if (DesktopScrobbleSettings.lastfmPrimaryArtistOnly.value) primaryArtist() else this

    private fun Song.resonanceListenKey(): Any = queueEntryId ?: videoId

    private suspend fun submitResonancePlayingNow(song: Song, positionMs: Long, durationMs: Long) {
        if (!resonanceConfigured) return
        DesktopResonanceClient.submitPlayingNow(
            server = DesktopScrobbleSettings.resonanceServer.value,
            username = DesktopScrobbleSettings.resonanceUsername.value,
            apiKey = DesktopScrobbleSettings.resonanceApiKey.value,
            song = song,
            positionMs = positionMs,
            durationMsOverride = durationMs.takeIf { it > 0L },
            primaryArtistOnly = DesktopScrobbleSettings.resonancePrimaryArtistOnly.value,
        )
    }

    private suspend fun submitResonanceFinished(song: Song, startMs: Long, durationMs: Long?) {
        if (!resonanceConfigured) return
        val server = DesktopScrobbleSettings.resonanceServer.value
        val username = DesktopScrobbleSettings.resonanceUsername.value
        val apiKey = DesktopScrobbleSettings.resonanceApiKey.value
        val account = DesktopResonanceOutbox.shared.accountFingerprint(server, username, apiKey)
        if (account.isBlank()) return
        val artist = if (DesktopScrobbleSettings.resonancePrimaryArtistOnly.value) {
            song.artist.primaryArtist()
        } else {
            song.artist
        }
        val item = PendingResonanceListen(
            account = account,
            artist = artist,
            track = song.title,
            album = song.albumName,
            durationMs = durationMs?.takeIf { it > 0L },
            listenedAtSeconds = DesktopResonanceClient.clampListenedAt(startMs / 1_000L),
        )
        if (DesktopResonanceOutbox.shared.enqueue(item)) {
            DesktopResonanceOutbox.shared.flush(server, username, apiKey, enabled = true)
        }
    }

    private fun scheduleResonanceThresholdLocked(song: Song, positionMs: Long, durationMs: Long) {
        if (!resonanceConfigured) return
        val key = song.resonanceListenKey()
        if (resonanceThresholdFiredKey == key) return
        if (resonanceThresholdJob?.isActive == true) return
        val thresholdMs = DesktopResonanceClient.thresholdMs(
            durationMs,
            DesktopScrobbleSettings.resonanceThresholdPercent.value,
        )
        if (thresholdMs < 0L) return
        val remaining = thresholdMs - positionMs.coerceAtLeast(0L)
        if (remaining <= 0L) {
            fireResonanceThresholdLocked(song)
            return
        }
        resonanceThresholdJob = scope.launch {
            delay(remaining)
            val fire = synchronized(this@DesktopScrobbling) {
                val livePos = (livePositionProvider?.invoke() ?: currentPlaybackPositionMs).coerceAtLeast(0L)
                if (!resonanceConfigured || activeSongId != song.videoId || resonanceThresholdFiredKey == key) {
                    false
                } else if (livePos >= thresholdMs) {
                    resonanceThresholdFiredKey = key
                    true
                } else {
                    false
                }
            }
            if (fire) {
                val startedAt = synchronized(this@DesktopScrobbling) {
                    listenBrainzStartMs.takeIf { listenBrainzSong?.sameListen(song) == true }
                        ?: activeStartedAtMs
                }
                submitResonanceFinished(song, startedAt, durationMs)
            }
        }
    }

    private fun fireResonanceThresholdLocked(song: Song) {
        val key = song.resonanceListenKey()
        if (resonanceThresholdFiredKey == key) return
        resonanceThresholdFiredKey = key
        val startedAt = listenBrainzStartMs.takeIf { listenBrainzSong?.sameListen(song) == true }
            ?: activeStartedAtMs
        val dur = currentPlaybackDurationMs
        scope.launch { submitResonanceFinished(song, startedAt, dur) }
    }

    private fun String.forListenBrainz(): String =
        if (DesktopScrobbleSettings.listenBrainzPrimaryArtistOnly.value) primaryArtist() else this

    private suspend fun postLastFm(values: Map<String, String>): String {
        val signed = values + ("api_sig" to sign(values)) + ("format" to "json")
        val response = client.submitForm(
            url = LAST_FM_ENDPOINT,
            formParameters = Parameters.build {
                signed.forEach { (key, value) -> append(key, value) }
            },
        )
        val body = response.bodyAsText()
        check(response.status.value in 200..299) {
            // Last.fm answers a wrong password with a 403 and a message worth
            // showing, so the body is what the login dialog reports.
            runCatching {
                Json { ignoreUnknownKeys = true }
                    .parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: "Last.fm returned HTTP ${response.status.value}"
        }
        return body
    }

    internal fun listenBrainzPayload(
        song: Song,
        listenType: String,
        startMs: Long,
        endMs: Long,
        durationMs: Long,
        artist: String,
    ) = buildJsonObject {
        val isPlayingNow = listenType == "playing_now"
        val listenedAt = (startMs / 1_000L).takeIf { it >= MIN_LISTEN_TIMESTAMP }
            ?: (System.currentTimeMillis() / 1_000L)
        put("listen_type", listenType)
        putJsonArray("payload") {
            add(
                buildJsonObject {
                    if (!isPlayingNow) put("listened_at", listenedAt)
                    putJsonObject("track_metadata") {
                        put("artist_name", artist)
                        put("track_name", song.title)
                        song.albumName?.let { put("release_name", it) }
                        putJsonObject("additional_info") {
                            put("submission_client", "BitChord")
                            if (isPlayingNow) {
                                put("position_ms", 0L)
                                if (durationMs > 0) put("duration_ms", durationMs)
                            } else {
                                put("start_ms", startMs)
                                put("end_ms", endMs)
                                if (durationMs > 0) put("duration_ms", durationMs)
                            }
                        }
                    }
                },
            )
        }
    }

    private suspend fun submitListens(song: Song, listenType: String, startMs: Long, endMs: Long, durationMs: Long) {
        val officialToken = listenBrainzToken()?.takeIf { DesktopScrobbleSettings.listenBrainzEnabled.value }
        val custom = customEndpoint()
        submitIndependently(
            {
                if (officialToken != null) {
                    postListen(LISTENBRAINZ_ENDPOINT, officialToken, listenBrainzPayload(
                        song, listenType, startMs, endMs, durationMs, song.artist.forListenBrainz(),
                    ))
                }
            },
            {
                if (custom != null) {
                    postListen(custom, customToken(), listenBrainzPayload(
                        song, listenType, startMs, endMs, durationMs, song.artist,
                    ))
                }
            },
        )
    }

    private suspend fun postListen(endpoint: String, token: String?, payload: JsonObject) {
        val response = client.post(endpoint) {
            if (token != null) header("Authorization", "Token $token")
            contentType(ContentType.Application.Json)
            setBody(payload)
        }
        check(response.status.value in 200..299) { "Listen submission returned HTTP ${response.status.value}" }
    }

    private suspend fun submitIndependently(vararg submissions: suspend () -> Unit) {
        var failure: Exception? = null
        for (submit in submissions) {
            try {
                submit()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failed: Exception) {
                if (failure == null) failure = failed
            }
        }
        failure?.let { throw it }
    }

    private fun sign(values: Map<String, String>): String {
        val input = values.toSortedMap().entries.joinToString(separator = "") { (key, value) -> "$key$value" }
        val digest = MessageDigest.getInstance("MD5")
            .digest((input + apiSecret!!).toByteArray())
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    private fun env(name: String): String? = System.getenv(name)?.trim()?.takeIf(String::isNotBlank)

    private fun property(name: String): String? =
        System.getProperty(name)?.trim()?.takeIf(String::isNotBlank)

}
