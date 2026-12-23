package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Companion assets saved alongside downloaded songs:
 * - Static artwork in [DesktopOfflineArtwork] (always fetched for every download)
 * - Synced lyrics in `~/Music/BitChord/lyrics/<safeName>.lrc`
 * - Animated song art in `~/Music/BitChord/thumbnails/<safeName>.mp4`
 */
internal object DesktopDownloadAssets {

    internal const val KEY_DOWNLOAD_LYRICS = "download_lyrics_with_songs"
    internal const val KEY_DOWNLOAD_ANIMATED_ART = "download_animated_song_art"

    private val ILLEGAL_FILENAME = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")

    /** Folder where downloaded synced lyrics sidecars are saved. */
    fun lyricsDirectory(baseDir: Path = DesktopDownloadManager.downloadDirectory()): Path =
        baseDir.resolve("lyrics")

    /** Folder where downloaded animated song artwork clips are saved. */
    fun thumbnailsDirectory(baseDir: Path = DesktopDownloadManager.downloadDirectory()): Path =
        baseDir.resolve("thumbnails")

    /** Deterministic filename stem shared across audio, lyrics, and animated artwork. */
    fun safeBaseName(song: Song): String = buildString {
        append(song.artist)
        append(" - ")
        append(song.title)
    }.replace(ILLEGAL_FILENAME, "_").trim().take(180).ifBlank { song.videoId }

    fun lyricsFile(song: Song, baseDir: Path = DesktopDownloadManager.downloadDirectory()): Path =
        lyricsDirectory(baseDir).resolve("${safeBaseName(song)}.lrc")

    fun animatedArtFile(song: Song, baseDir: Path = DesktopDownloadManager.downloadDirectory()): Path =
        thumbnailsDirectory(baseDir).resolve("${safeBaseName(song)}.mp4")

    fun hasLyrics(song: Song, baseDir: Path = DesktopDownloadManager.downloadDirectory()): Boolean {
        val file = lyricsFile(song, baseDir)
        if (Files.isRegularFile(file) && runCatching { Files.size(file) > 0L }.getOrDefault(false)) {
            return true
        }
        val audio = DesktopDownloadManager.savedFile(song) ?: return false
        return DesktopEmbeddedLyrics.read(audio) != null
    }

    fun readLyrics(song: Song, baseDir: Path = DesktopDownloadManager.downloadDirectory()): String? {
        val file = lyricsFile(song, baseDir)
        if (!Files.isRegularFile(file)) return null
        return runCatching { Files.readString(file, StandardCharsets.UTF_8) }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
    }

    fun hasAnimatedArt(song: Song, baseDir: Path = DesktopDownloadManager.downloadDirectory()): Boolean {
        val file = animatedArtFile(song, baseDir)
        return Files.isRegularFile(file) && runCatching { Files.size(file) > 0L }.getOrDefault(false)
    }

    /** Companion files sitting under `BitChord/lyrics` or `BitChord/thumbnails` for [song]. */
    fun sideFilesOf(song: Song, baseDir: Path = DesktopDownloadManager.downloadDirectory()): List<Path> {
        val found = ArrayList<Path>(2)
        val lrc = lyricsFile(song, baseDir)
        if (Files.isRegularFile(lrc)) found.add(lrc)
        val art = animatedArtFile(song, baseDir)
        if (Files.isRegularFile(art)) found.add(art)
        return found
    }

    /** Which companion assets are missing for [song] under the current download settings. */
    fun missingFor(
        song: Song,
        requireLyrics: Boolean,
        requireAnimatedArt: Boolean,
        baseDir: Path = DesktopDownloadManager.downloadDirectory(),
    ): MissingDownloadAssets {
        val missingArtwork = !song.thumbnailUrl.isNullOrBlank() &&
            !song.thumbnailUrl!!.startsWith("file:") &&
            !DesktopOfflineArtwork.has(song.thumbnailUrl)
        val missingLyrics = requireLyrics && !hasLyrics(song, baseDir)
        val missingAnimated = requireAnimatedArt && !hasAnimatedArt(song, baseDir)
        return MissingDownloadAssets(
            artwork = missingArtwork,
            lyrics = missingLyrics,
            animatedArt = missingAnimated,
        )
    }

    /** Fetches and saves synced lyrics for [song] to `BitChord/lyrics/<name>.lrc`. */
    suspend fun downloadLyrics(
        song: Song,
        baseDir: Path = DesktopDownloadManager.downloadDirectory(),
    ): Boolean = withContext(Dispatchers.IO) {
        val target = lyricsFile(song, baseDir)
        if (Files.isRegularFile(target) && runCatching { Files.size(target) > 0L }.getOrDefault(false)) {
            return@withContext true
        }
        val persistence = DesktopPersistence()
        val configured = DesktopLyricsClient.enabledSources(
            persistence.lyricsSourceOrder(),
            persistence.lyricsEnabledSources(),
        ).mapNotNull(::lyricsSourceNamed)
        if (configured.isEmpty()) return@withContext false
        val found = try {
            LyricsRepository.lyrics(
                videoId = song.videoId,
                title = song.title,
                artist = song.artist,
                durationMs = song.durationMillis(),
                album = song.albumName,
                sources = configured.toSet(),
                order = configured,
                prioritizeSyllableSync = persistence.boolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            DesktopTrackLog.log("download lyrics failed for '${song.title}': ${e.message}")
            null
        } ?: return@withContext false

        val lrcText = formatLrc(found.lines)
        if (lrcText.isBlank()) return@withContext false
        writeAtomically(target, lrcText.toByteArray(StandardCharsets.UTF_8))
    }

    /** Fetches and saves motion artwork for [song] to `BitChord/thumbnails/<name>.mp4`. */
    suspend fun downloadAnimatedArt(
        song: Song,
        baseDir: Path = DesktopDownloadManager.downloadDirectory(),
        client: OkHttpClient = Http.client,
    ): Boolean = withContext(Dispatchers.IO) {
        val target = animatedArtFile(song, baseDir)
        if (Files.isRegularFile(target) && runCatching { Files.size(target) > 0L }.getOrDefault(false)) {
            return@withContext true
        }
        val clip = try {
            DesktopCanvasClient.lookup(song) ?: DesktopCanvasClient.lookupSpotify(song)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            DesktopTrackLog.log("download animated art lookup failed for '${song.title}': ${e.message}")
            null
        } ?: return@withContext false

        val candidates = listOfNotNull(clip.url, clip.fallbackUrl)
            .filter { it.isNotBlank() && !isManifest(it) }
        for (url in candidates) {
            currentCoroutineContext().ensureActive()
            val bytes = try {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (response.isSuccessful) response.body.bytes().takeIf { it.isNotEmpty() } else null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (bytes != null && writeAtomically(target, bytes)) return@withContext true
        }
        false
    }

    /**
     * Downloads whichever assets are currently missing for [song].
     * Static artwork is always ensured even when animated song art is disabled.
     */
    suspend fun syncAssets(
        song: Song,
        requireLyrics: Boolean,
        requireAnimatedArt: Boolean,
        baseDir: Path = DesktopDownloadManager.downloadDirectory(),
    ): MissingDownloadAssets {
        val missing = missingFor(song, requireLyrics, requireAnimatedArt, baseDir)
        if (missing.artwork) {
            DesktopOfflineArtwork.prefetch(song.thumbnailUrl)
        }
        if (missing.lyrics) {
            downloadLyrics(song, baseDir)
        }
        if (missing.animatedArt) {
            downloadAnimatedArt(song, baseDir)
        }
        return missingFor(song, requireLyrics, requireAnimatedArt, baseDir)
    }

    internal fun formatLrc(lines: List<LyricLine>): String = lines.joinToString("\n") { line ->
        val totalMs = line.timeMs.coerceAtLeast(0L)
        val minutes = totalMs / 60_000L
        val seconds = (totalMs % 60_000L) / 1_000L
        val hundredths = (totalMs % 1_000L) / 10L
        String.format(Locale.US, "[%02d:%02d.%02d]%s", minutes, seconds, hundredths, line.text)
    }

    private fun writeAtomically(destination: Path, bytes: ByteArray): Boolean = runCatching {
        destination.parent?.let { Files.createDirectories(it) }
        val temp = Files.createTempFile(destination.parent, destination.fileName.toString() + "-", ".tmp")
        try {
            Files.write(temp, bytes)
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
    }.onFailure {
        DesktopTrackLog.log("could not save download asset '${destination.fileName}': ${it.message}")
    }.getOrDefault(false)
}

/** Which companion assets a downloaded song is still missing. */
internal data class MissingDownloadAssets(
    val artwork: Boolean,
    val lyrics: Boolean,
    val animatedArt: Boolean,
) {
    val anyMissing: Boolean get() = artwork || lyrics || animatedArt

    fun summary(): String = buildList {
        if (artwork) add("artwork")
        if (lyrics) add("lyrics")
        if (animatedArt) add("animated art")
    }.joinToString(", ")
}
