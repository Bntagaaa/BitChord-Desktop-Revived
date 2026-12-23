package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.innertube.PlayerClient
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.OutputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Downloads resolved audio into the user's own BitChord folder. */
object DesktopDownloadManager {
    private val activeJobs = ConcurrentHashMap<String, Job>()

    /** The folder downloads are written to — and the one folder that is never itself an offline package. */
    fun downloadDirectory(): Path = Path.of(System.getProperty("user.home"), "Music", "BitChord")

    /**
     * Shares [Http.client]'s IPv4-first DNS, connection pool, and HTTP/2 stack so googlevideo
     * sees the same address family and headers (`Origin`, `Referer`, `User-Agent`) that minted
     * the URL — unlike `HttpURLConnection`, which can pick IPv6 and silently drops `Origin`.
     */
    private val downloadClient: OkHttpClient by lazy {
        Http.client.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .build()
    }

    /** Keeps an interrupted transfer in place and resumes it when the user tries again. */
    suspend fun download(
        song: Song,
        quality: String = DesktopPersistence().string("download_quality", "AUTO"),
        onProgress: (downloaded: Long, total: Long?) -> Unit = { _, _ -> },
    ): Result<Song> {
        val job = currentCoroutineContext()[Job]
        if (job != null) activeJobs[song.videoId] = job
        return try {
            require(song.localPath == null) { "This track is already local" }
            val stream = DesktopMusicSources.resolve(song, quality, forDownload = true).getOrThrow()
            val directory = downloadDirectory()
            Files.createDirectories(directory)
            val safeName = buildString {
                append(song.artist)
                append(" - ")
                append(song.title)
            }.replace(ILLEGAL_FILENAME, "_").trim().take(180).ifBlank { song.videoId }
            // A manifest is an index of the audio, not the audio: fetched as a file it saved a few
            // KB of XML as `.flac`. Its segments are fMP4, so it can only become FLAC or M4A.
            val manifest = DesktopManifestDownload.isManifest(stream)
            val extension = stream.format.fileExtension().let { if (manifest && it != "flac") "m4a" else it }
            val target = directory.resolve("$safeName.$extension")
            val temporary = directory.resolve(".$safeName.$extension.part")
            if (Files.isRegularFile(target) && Files.size(target) > 0L) {
                return Result.success(song.copy(localUri = target.toUri().toString(), localPath = target.toString()))
            }

            if (manifest) {
                // Segments are fetched and joined whole, so there is no partial file to resume.
                Files.deleteIfExists(temporary)
                Files.newOutputStream(temporary).buffered().use { output ->
                    DesktopManifestDownload.save(
                        stream,
                        extension,
                        output,
                        tempDir = java.io.File(System.getProperty("java.io.tmpdir")),
                        userAgent = DOWNLOAD_USER_AGENT,
                    ) { done, total -> onProgress(done, total) }
                }
                check(Files.size(temporary) > 0L) { "Download failed: nothing was sent" }
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
                return Result.success(song.copy(localUri = target.toUri().toString(), localPath = target.toString()))
            }

            if (stream.windowedReads) {
                downloadWindowed(
                    initialStream = stream,
                    temporary = temporary,
                    onProgress = onProgress,
                    reResolve = { DesktopMusicSources.resolve(song, quality, forDownload = true).getOrThrow() },
                )
            } else {
                downloadDirect(stream, temporary, onProgress)
            }
            check(Files.size(temporary) > 0L) { "Download failed: nothing was sent" }
            runCatching {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
            Result.success(song.copy(localUri = target.toUri().toString(), localPath = target.toString()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            Result.failure(failure)
        } finally {
            if (job != null) activeJobs.remove(song.videoId, job)
        }
    }

    /**
     * Downloads a windowed stream (YouTube / googlevideo) in bounded `Range` chunks using OkHttp.
     *
     * googlevideo paces a single unbounded GET down to playback speed (~15 KB/s) or rejects it with
     * HTTP 403, whereas bounded ranges transfer at line rate. If a URL is refused (403/404/410),
     * [onRefused] benches the client that minted it and [reResolve] fetches a replacement.
     */
    internal suspend fun downloadWindowed(
        initialStream: DesktopStream,
        temporary: Path,
        onProgress: (downloaded: Long, total: Long?) -> Unit = { _, _ -> },
        client: OkHttpClient = downloadClient,
        onRefused: (url: String, code: Int) -> Unit = StreamResolver::onPlaybackRefused,
        reResolve: suspend () -> DesktopStream,
        maxChunkBytes: Long = CHUNK_BYTES,
    ) {
        var url = initialStream.url
        var headers = effectiveHeaders(url, initialStream.headers)
        var reresolves = 0

        var total: Long = run {
            while (true) {
                currentCoroutineContext().ensureActive()
                when (val length = resolveContentLength(client, url, headers)) {
                    is LengthResult.Known -> return@run length.bytes
                    is LengthResult.Refused -> {
                        onRefused(url, length.code)
                        if (reresolves >= MAX_RERESOLVES) {
                            error("Download refused before start (HTTP ${length.code})")
                        }
                        reresolves++
                        val replacement = reResolve()
                        url = replacement.url
                        headers = effectiveHeaders(url, replacement.headers)
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("Unreachable")
        }

        val existing = if (Files.isRegularFile(temporary)) Files.size(temporary) else 0L
        var position = when {
            existing > total -> {
                Files.deleteIfExists(temporary)
                0L
            }
            existing == total && total > 0L -> {
                onProgress(total, total)
                return
            }
            else -> existing
        }
        var wroteNewBytes = false
        val buffer = ByteArray(BUFFER_BYTES)
        var output: OutputStream? = null

        try {
            onProgress(position, total)
            while (position < total) {
                currentCoroutineContext().ensureActive()
                val chunkSize = minOf(maxChunkBytes, PlayerClient.rangeBytesFor(url), total - position)
                val end = position + chunkSize - 1
                val request = buildRequest(url, headers, "bytes=$position-$end")
                val response = client.newCall(request).execute()

                if (response.code in REFUSAL_CODES) {
                    val code = response.code
                    response.close()
                    onRefused(url, code)
                    if (reresolves >= MAX_RERESOLVES) {
                        error("Download refused after ${position}B (HTTP $code)")
                    }
                    reresolves++
                    val replacement = reResolve()
                    url = replacement.url
                    headers = effectiveHeaders(url, replacement.headers)

                    val newTotal = when (val length = resolveContentLength(client, url, headers)) {
                        is LengthResult.Known -> length.bytes
                        is LengthResult.Refused -> {
                            onRefused(url, length.code)
                            error("Download refused after re-resolve (HTTP ${length.code})")
                        }
                    }
                    when {
                        position == 0L -> total = newTotal
                        !wroteNewBytes && newTotal != total -> {
                            output?.close()
                            output = null
                            Files.deleteIfExists(temporary)
                            position = 0L
                            total = newTotal
                        }
                        wroteNewBytes && newTotal != total -> {
                            error("The stream changed mid-download — try again")
                        }
                    }
                    continue
                }

                response.use {
                    check(it.code in 200..299) { "Download failed (HTTP ${it.code})" }
                    if (it.code == HTTP_OK && position > 0L) {
                        error("Server ignored Range header (HTTP 200)")
                    }
                    val body = it.body ?: error("Download failed: empty response")
                    val sink = output ?: openPart(temporary, append = position > 0L).also { opened -> output = opened }
                    val source = body.byteStream()
                    var readForChunk = 0L
                    while (readForChunk < chunkSize) {
                        currentCoroutineContext().ensureActive()
                        val wanted = minOf(buffer.size.toLong(), chunkSize - readForChunk).toInt()
                        val read = source.read(buffer, 0, wanted)
                        if (read < 0) break
                        if (read == 0) continue
                        sink.write(buffer, 0, read)
                        readForChunk += read
                        position += read
                        wroteNewBytes = true
                        onProgress(position, total)
                    }
                    if (readForChunk == 0L) error("Download stalled at ${position}B")
                }
            }
            output?.flush()
        } finally {
            output?.close()
        }
        check(position == total && Files.size(temporary) > 0L) {
            "Download stopped at ${position}B of $total — try again"
        }
    }

    /** Downloads a non-windowed HTTP stream with a single OkHttp GET and `.part` resume support. */
    internal suspend fun downloadDirect(
        stream: DesktopStream,
        temporary: Path,
        onProgress: (downloaded: Long, total: Long?) -> Unit = { _, _ -> },
        client: OkHttpClient = downloadClient,
    ) {
        val existing = if (Files.isRegularFile(temporary)) Files.size(temporary) else 0L
        val request = buildRequest(
            url = stream.url,
            headers = stream.headers,
            rangeHeader = if (existing > 0L) "bytes=$existing-" else null,
        )
        client.newCall(request).execute().use { response ->
            val status = response.code
            check(status in 200..299) { "Download failed (HTTP $status)" }
            val append = existing > 0L && status == HTTP_PARTIAL
            val offset = if (append) existing else 0L
            val total = response.header("Content-Range")
                ?.substringAfterLast('/')
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?: response.header("Content-Length")
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }
                    ?.let { it + offset }
            if (!append && existing > 0L) Files.deleteIfExists(temporary)
            val body = response.body ?: error("Download failed: empty response")
            var downloaded = offset
            openPart(temporary, append = append).use { output ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    onProgress(downloaded, total)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
                output.flush()
            }
            if (total != null && downloaded < total) {
                error("Download stopped at ${downloaded}B of $total — try again")
            }
        }
    }

    private sealed interface LengthResult {
        data class Known(val bytes: Long) : LengthResult
        data class Refused(val code: Int) : LengthResult
    }

    private fun resolveContentLength(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
    ): LengthResult {
        url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
            ?.takeIf { it > 0L }
            ?.let { return LengthResult.Known(it) }

        val request = buildRequest(url, headers, "bytes=0-0")
        client.newCall(request).execute().use { response ->
            if (response.code in REFUSAL_CODES) {
                return LengthResult.Refused(response.code)
            }
            check(response.code in 200..299) { "Track unavailable (HTTP ${response.code})" }
            val total = response.header("Content-Range")
                ?.substringAfterLast('/')
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?: response.header("Content-Length")
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L && response.code == HTTP_OK }
                ?: error("Track unavailable: no length to fetch")
            return LengthResult.Known(total)
        }
    }

    private fun effectiveHeaders(url: String, headers: Map<String, String>): Map<String, String> =
        when {
            headers.isNotEmpty() -> headers
            url.toHttpUrlOrNull()?.host?.endsWith("googlevideo.com") == true -> StreamResolver.mediaHeadersFor(url)
            else -> emptyMap()
        }

    private fun buildRequest(url: String, headers: Map<String, String>, rangeHeader: String?): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", DOWNLOAD_USER_AGENT)
            .apply {
                headers.forEach { (name, value) -> header(name, value) }
                if (rangeHeader != null) header("Range", rangeHeader)
            }
            .build()

    private fun openPart(temporary: Path, append: Boolean): OutputStream =
        Files.newOutputStream(
            temporary,
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
            if (append) StandardOpenOption.APPEND else StandardOpenOption.TRUNCATE_EXISTING,
        )

    fun cancel(videoId: String) {
        activeJobs[videoId]?.cancel(CancellationException("Download cancelled"))
    }

    /**
     * The file saved for [song], or null when the record has outlived it.
     *
     * A download record is a claim about a folder this app does not own: the listener is expected
     * to manage it with a file manager, so an entry can name a file that has since been moved or
     * deleted. Android checks before it answers for the same reason — without it the player is
     * handed a path that is simply not there and the track refuses to play, saying only "could not
     * open stream".
     */
    fun savedFile(song: Song): Path? =
        recordedFile(song)?.takeIf {
            Files.isRegularFile(it) && runCatching { Files.size(it) > 0 }.getOrDefault(false)
        }

    /** Whether [song] is really on this computer, rather than merely recorded as being. */
    fun isSaved(song: Song): Boolean = savedFile(song) != null

    /**
     * The records that still name a file, with the rest dropped.
     *
     * A claim that has just been shown to be false is not worth keeping to be shown false again on
     * the next play.
     */
    fun verified(downloads: List<Song>): List<Song> = downloads.filter(::isSaved)

    /** The file saved for [song], wherever the record says it was put — whether or not it is there. */
    private fun recordedFile(song: Song): Path? =
        song.localPath?.let { runCatching { Path.of(it) }.getOrNull() }
            ?: song.localUri?.takeIf { it.startsWith("file:") }
                ?.let { runCatching { Path.of(URI(it)) }.getOrNull() }

    /**
     * The files saved beside [song], which only its download brought along.
     *
     * A desktop download is usually one file in the BitChord folder, but a synced-lyrics sidecar
     * can sit next to it (named after the track, or the `lyrics.lrc` an offline package writes) and
     * an offline package is a folder of its own — the playlist, its segments and its lyrics. Left
     * behind, those keep the space spent and put the words on the disk after the song is gone, so
     * deleting a track's file is allowed to take them with it. The shared downloads folder itself
     * is never treated as a package.
     */
    fun sideFilesOf(song: Song): List<Path> {
        val beside = ArrayList<Path>(5)
        recordedFile(song)?.let { audio ->
            val folder = audio.parent
            if (folder != null) {
                listOf("${audio.fileName.toString().substringBeforeLast('.')}.lrc", "lyrics.lrc").forEach { name ->
                    val side = folder.resolve(name)
                    if (side != audio && Files.isRegularFile(side)) beside.add(side)
                }
                if (folder != downloadDirectory() && Files.isRegularFile(folder.resolve("playlist.m3u8"))) {
                    beside.add(folder)
                }
            }
        }
        DesktopDownloadAssets.sideFilesOf(song).forEach { asset ->
            if (asset !in beside) beside.add(asset)
        }
        return beside
    }

    /** Deletes what [sideFilesOf] answers for [song]. Returns how many files came off the disk. */
    fun deleteSideFiles(song: Song): Int = sideFilesOf(song).sumOf { path ->
        if (Files.isDirectory(path)) deleteTree(path) else if (runCatching { Files.deleteIfExists(path) }.getOrDefault(false)) 1 else 0
    }

    /** Every file under [root], deepest first, deleted along with the folder. Returns how many files went. */
    private fun deleteTree(root: Path): Int {
        var deleted = 0
        runCatching {
            root.toFile().walkBottomUp().forEach { file ->
                val path = file.toPath()
                if (path == root) return@forEach
                val track = Files.isRegularFile(path)
                if (runCatching { Files.deleteIfExists(path) }.getOrDefault(false) && track) deleted++
            }
            runCatching { Files.deleteIfExists(root) }
        }.onFailure { DesktopTrackLog.log("could not clear the offline package at $root: ${it.message}") }
        return deleted
    }

    /** Deletes the file saved for [song]. Returns whether there was one to delete. */
    fun delete(song: Song): Boolean {
        val file = savedFile(song) ?: return false
        return runCatching { Files.deleteIfExists(file) }
            .onFailure { DesktopTrackLog.log("could not delete the download of '${song.title}': ${it.message}") }
            .getOrDefault(false)
    }

    private fun DesktopStreamFormat.fileExtension(): String {
        val codec = codec.orEmpty().substringAfterLast('/').substringBefore(';').lowercase()
        return when (codec) {
            "flac" -> "flac"
            "wav", "wave" -> "wav"
            "alac" -> "m4a"
            "aac" -> "m4a"
            "mp3" -> "mp3"
            "ogg", "opus" -> "ogg"
            "webm" -> "webm"
            else -> "m4a"
        }
    }

    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val CHUNK_BYTES = 2L * 1024 * 1024
    private const val BUFFER_BYTES = 64 * 1024
    private const val MAX_RERESOLVES = 2
    private const val HTTP_OK = 200
    private const val HTTP_PARTIAL = 206
    private val REFUSAL_CODES = setOf(403, 404, 410)
    private const val DOWNLOAD_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
    private val ILLEGAL_FILENAME = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
}
