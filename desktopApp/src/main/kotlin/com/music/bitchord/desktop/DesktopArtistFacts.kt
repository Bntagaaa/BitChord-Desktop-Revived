package com.music.bitchord.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.Preferences

/**
 * Resolves and caches artist genres via Last.fm's `artist.gettoptags` when
 * "Work out genres" is enabled. Only the artist name is sent.
 */
internal object DesktopArtistFacts {

    private const val PREF_KEY_REPLAY_GENRES = "replay_genres"
    private const val TTL_MILLIS = 30L * 24 * 60 * 60 * 1000
    private const val MAX_GENRES_PER_ARTIST = 3
    private const val MIN_TAG_COUNT = 15

    private val NOISY_TAGS = setOf(
        "seen live", "favorites", "favourite", "my favorite", "awesome", "under 2000 listeners",
        "beautiful", "love", "chill", "spotify", "female vocalists", "male vocalists",
        "american", "british", "canadian", "australian", "japanese", "korean", "indonesian",
        "00s", "90s", "80s", "70s", "2000s", "2010s", "2020s",
    )

    @Serializable
    private data class CachedArtist(
        val genres: List<String> = emptyList(),
        val fetchedAt: Long = 0L,
    )

    private val preferences: Preferences = Preferences.userRoot().node("com.music.bitchord.desktop")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cache = ConcurrentHashMap<String, CachedArtist>()
    private val inflight = ConcurrentHashMap.newKeySet<String>()
    private val httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    private val _enabled = MutableStateFlow(preferences.getBoolean(PREF_KEY_REPLAY_GENRES, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    init {
        loadCache()
    }

    private fun lastfmApiKey(): String =
        System.getProperty("bitchord.lastfm.key")?.takeIf(String::isNotBlank)
            ?: System.getenv("BITCHORD_LASTFM_API_KEY")?.takeIf(String::isNotBlank)
            ?: System.getenv("LASTFM_API_KEY")?.takeIf(String::isNotBlank)
            ?: ""

    val hasApiKey: Boolean get() = lastfmApiKey().isNotBlank()

    val genresAvailable: Boolean get() = _enabled.value && hasApiKey

    fun setEnabled(on: Boolean) {
        preferences.putBoolean(PREF_KEY_REPLAY_GENRES, on)
        runCatching { preferences.flush() }
        _enabled.value = on
        DesktopListeningStats.peersChanged()
    }

    fun reloadFromPrefs() {
        _enabled.value = preferences.getBoolean(PREF_KEY_REPLAY_GENRES, false)
    }

    fun genresFor(artist: String): List<String> {
        if (!genresAvailable) return emptyList()
        val key = normalize(artist)
        if (key.isEmpty() || key == "unknown artist") return emptyList()
        val entry = cache[key]
        if (entry != null && System.currentTimeMillis() - entry.fetchedAt < TTL_MILLIS) {
            return entry.genres
        }
        scheduleFetch(artist)
        return entry?.genres.orEmpty()
    }

    private fun scheduleFetch(artist: String) {
        val key = normalize(artist)
        if (!inflight.add(key)) return
        scope.launch {
            try {
                val genres = fetchGenres(artist)
                if (genres != null) {
                    cache[key] = CachedArtist(genres = genres, fetchedAt = System.currentTimeMillis())
                    saveCache()
                    if (genres.isNotEmpty()) {
                        DesktopListeningStats.peersChanged()
                    }
                }
            } finally {
                inflight.remove(key)
            }
        }
    }

    private fun fetchGenres(artist: String): List<String>? {
        val apiKey = lastfmApiKey().takeIf(String::isNotBlank) ?: return null
        val encodedArtist = URLEncoder.encode(artist, StandardCharsets.UTF_8)
        val encodedKey = URLEncoder.encode(apiKey, StandardCharsets.UTF_8)
        val url = "https://ws.audioscrobbler.com/2.0/?method=artist.gettoptags" +
            "&artist=$encodedArtist&api_key=$encodedKey&autocorrect=1&format=json"
        val request = HttpRequest.newBuilder(URI(url))
            .timeout(Duration.ofSeconds(10))
            .header("User-Agent", "BitChord-Desktop")
            .GET()
            .build()
        val response = runCatching { httpClient.send(request, HttpResponse.BodyHandlers.ofString()) }.getOrNull()
            ?: return null
        if (response.statusCode() !in 200..299) return null
        return runCatching {
            val root = json.parseToJsonElement(response.body()).jsonObject
            val tags = root["toptags"]?.jsonObject?.get("tag")?.jsonArray ?: return@runCatching emptyList()
            tags.mapNotNull { elem ->
                val obj = elem.jsonObject
                val name = obj["name"]?.jsonPrimitive?.content?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                val count = obj["count"]?.jsonPrimitive?.intOrNull ?: 0
                if (count < MIN_TAG_COUNT) return@mapNotNull null
                val lower = name.lowercase(Locale.ROOT)
                if (lower in NOISY_TAGS) return@mapNotNull null
                formatTag(name)
            }.distinct().take(MAX_GENRES_PER_ARTIST)
        }.getOrNull()
    }

    private fun formatTag(tag: String): String =
        tag.split(" ").joinToString(" ") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }

    private fun normalize(name: String): String =
        DesktopListeningStats.primaryArtist(name).trim().lowercase(Locale.ROOT)

    private fun cacheFile(): File = desktopAppDataDir().resolve("artist-facts.json").toFile()

    private fun loadCache() {
        val file = cacheFile()
        if (!file.isFile) return
        runCatching {
            val loaded = json.decodeFromString<Map<String, CachedArtist>>(file.readText())
            cache.putAll(loaded)
        }
    }

    private fun saveCache() {
        val file = cacheFile()
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(cache.toMap()))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }
}
