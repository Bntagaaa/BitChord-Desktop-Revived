package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.model.artworkAt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Persistent disk cache for artwork belonging to downloaded songs and playlists.
 *
 * Keeps covers and fullscreen backdrop palette colours working when the listener
 * is offline or when a remote thumbnail URL fails to load. Size variants of the
 * same Google / YouTube thumbnail URL collapse to a single [canonicalKey], so a
 * row asking for `160px` and the fullscreen player asking for `720px` both hit
 * the same cached file.
 */
internal object DesktopOfflineArtwork {

    internal const val OFFLINE_ART_PX = 600

    private val SIZE_PARAM = Regex("""=w\d+-h\d+[^/?#]*""")
    private val YT_THUMB_FILE = Regex("""/(default|mqdefault|hqdefault|sddefault|maxresdefault)\.(jpg|jpeg|webp|png)(\?.*)?$""", RegexOption.IGNORE_CASE)

    /** Where cached offline covers live, created lazily on first write. */
    private val directory: Path by lazy {
        val isWindows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        val base = if (isWindows) {
            val localAppData = System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)
                ?: (System.getProperty("user.home") + "/AppData/Local")
            Path.of(localAppData, "BitChord")
        } else {
            val xdgCache = System.getenv("XDG_CACHE_HOME")?.takeIf(String::isNotBlank)
                ?: (System.getProperty("user.home") + "/.cache")
            Path.of(xdgCache, "bitchord")
        }
        base.resolve("offline-artwork").also {
            runCatching { Files.createDirectories(it) }
        }
    }

    /** Normalizes size variants of the same thumbnail URL to a stable SHA-256 hex key. */
    internal fun canonicalKey(url: String): String {
        val normalized = url.trim()
            .replace(SIZE_PARAM, "")
            .replace(YT_THUMB_FILE) { match -> "/thumb.${match.groupValues[2].lowercase()}" }
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val value = byte.toInt() and 0xFF
                append(HEX[value ushr 4])
                append(HEX[value and 0x0F])
            }
        }
    }

    /** Returns true when a non-empty cached cover for [url] is already present on disk. */
    fun has(url: String?, cacheDir: Path = directory): Boolean {
        val target = url?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("file:") } ?: return false
        return runCatching {
            val file = cacheDir.resolve(canonicalKey(target) + ".img")
            Files.isRegularFile(file) && Files.size(file) > 0L
        }.getOrDefault(false)
    }

    /** Reads cached bytes for [url], or returns null when not yet cached on disk. */
    fun read(url: String?, cacheDir: Path = directory): ByteArray? {
        val target = url?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("file:") } ?: return null
        return runCatching {
            val file = cacheDir.resolve(canonicalKey(target) + ".img")
            if (Files.isRegularFile(file) && Files.size(file) > 0L) Files.readAllBytes(file) else null
        }.getOrNull()
    }

    /** Downloads and caches [url] atomically. Returns true when bytes are present on disk afterwards. */
    suspend fun prefetch(
        url: String?,
        cacheDir: Path = directory,
        client: OkHttpClient = Http.imageClient,
    ): Boolean {
        val raw = url?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("file:") } ?: return false
        return withContext(Dispatchers.IO) {
            val key = canonicalKey(raw)
            val destination = cacheDir.resolve("$key.img")
            if (Files.isRegularFile(destination) && runCatching { Files.size(destination) > 0L }.getOrDefault(false)) {
                return@withContext true
            }
            val preferred = raw.artworkAt(OFFLINE_ART_PX) ?: raw
            val candidates = if (preferred == raw) listOf(raw) else listOf(preferred, raw)
            var bytes: ByteArray? = null
            for (candidate in candidates) {
                currentCoroutineContext().ensureActive()
                bytes = try {
                    val request = Request.Builder().url(candidate).build()
                    client.newCall(request).execute().use { response ->
                        if (response.isSuccessful) response.body.bytes().takeIf { it.isNotEmpty() } else null
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (bytes != null) break
            }
            val data = bytes ?: return@withContext false
            runCatching {
                Files.createDirectories(cacheDir)
                val temp = Files.createTempFile(cacheDir, "$key-", ".tmp")
                try {
                    Files.write(temp, data)
                    runCatching {
                        Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    }.getOrElse {
                        Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING)
                    }
                    true
                } catch (e: Exception) {
                    runCatching { Files.deleteIfExists(temp) }
                    false
                }
            }.getOrDefault(false)
        }
    }

    /**
     * Takes the cached cover for [url] off the disk, answering whether there was one to take.
     *
     * The cache is keyed by URL rather than by song, so a cover some other listing still asks for
     * is simply fetched again the next time it is looked at. That is why this is only ever called
     * for a song whose file the listener agreed to delete: the artwork is the download's own, and
     * it should not outlive the track it was saved for.
     */
    fun evict(url: String?, cacheDir: Path = directory): Boolean {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("file:") } ?: return false
        val target = cacheDir.resolve("${canonicalKey(trimmed)}.img")
        return runCatching { Files.deleteIfExists(target) }
            .onFailure { DesktopTrackLog.log("could not clear the cached cover for $url: ${it.message}") }
            .getOrDefault(false)
    }

    /** Deduplicates [urls] by [canonicalKey] and prefetches each missing cover on [Dispatchers.IO]. */
    suspend fun prefetchAll(
        urls: Collection<String?>,
        cacheDir: Path = directory,
        client: OkHttpClient = Http.imageClient,
    ) {
        val unique = LinkedHashMap<String, String>()
        for (url in urls) {
            val trimmed = url?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("file:") } ?: continue
            unique.putIfAbsent(canonicalKey(trimmed), trimmed)
        }
        if (unique.isEmpty()) return
        withContext(Dispatchers.IO) {
            for (target in unique.values) {
                currentCoroutineContext().ensureActive()
                prefetch(target, cacheDir = cacheDir, client = client)
            }
        }
    }

    private const val HEX = "0123456789abcdef"
}
