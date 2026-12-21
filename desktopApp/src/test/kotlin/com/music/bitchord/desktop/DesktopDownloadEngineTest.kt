package com.music.bitchord.desktop

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopDownloadEngineTest {

    private val scratch = Files.createTempDirectory("bitchord-dl-engine")

    @AfterTest
    fun cleanUp() {
        scratch.toFile().deleteRecursively()
    }

    private suspend fun serveRange(
        payload: ByteArray,
        expectedOrigin: String? = null,
        failAtOffset: Int? = null,
        failCode: Int = 403,
        maxWindow: Int = 64 * 1024,
        block: suspend (url: String, ranges: MutableList<String>, origins: MutableList<String?>) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val ranges = Collections.synchronizedList(mutableListOf<String>())
        val origins = Collections.synchronizedList(mutableListOf<String?>())
        val failedOnce = AtomicInteger(0)

        server.createContext("/media") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            val origin = exchange.requestHeaders.getFirst("Origin")
            ranges += range ?: "(none)"
            origins += origin

            if (expectedOrigin != null && origin != expectedOrigin) {
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }

            val match = Regex("bytes=(\\d+)-(\\d+)").find(range.orEmpty())
            if (match == null) {
                // Reject unbounded GETs the way googlevideo does.
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }

            val from = match.groupValues[1].toInt()
            val to = minOf(match.groupValues[2].toInt(), payload.size - 1)
            if (to - from + 1 > maxWindow || from >= payload.size) {
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }

            if (failAtOffset != null && from >= failAtOffset && failedOnce.incrementAndGet() == 1) {
                exchange.sendResponseHeaders(failCode, -1)
                exchange.close()
                return@createContext
            }

            val slice = payload.copyOfRange(from, to + 1)
            exchange.responseHeaders.add("Content-Range", "bytes $from-$to/${payload.size}")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}/media", ranges, origins)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `windowed download uses bounded ranges and preserves Origin header`() = runBlocking {
        val payload = ByteArray(180_000) { (it % 251).toByte() }
        val part = scratch.resolve("bounded.part")
        val lastProgress = AtomicLong(0L)
        val lastTotal = AtomicLong(0L)

        serveRange(payload, expectedOrigin = "https://www.youtube.com") { url, ranges, origins ->
            val stream = DesktopStream(
                url = "$url?clen=${payload.size}",
                headers = mapOf("Origin" to "https://www.youtube.com", "Referer" to "https://www.youtube.com/"),
                windowedReads = true,
            )
            DesktopDownloadManager.downloadWindowed(
                initialStream = stream,
                temporary = part,
                maxChunkBytes = 64 * 1024,
                onProgress = { done, total ->
                    lastProgress.set(done)
                    if (total != null) lastTotal.set(total)
                },
                onRefused = { _, _ -> error("Should not be refused") },
                reResolve = { error("Should not re-resolve") },
            )
            assertTrue(ranges.size >= 3, "Expected multiple bounded ranges, got $ranges")
            assertTrue(origins.all { it == "https://www.youtube.com" }, "Missing Origin header: $origins")
        }

        assertContentEquals(payload, Files.readAllBytes(part))
        assertEquals(payload.size.toLong(), lastProgress.get())
        assertEquals(payload.size.toLong(), lastTotal.get())
    }

    @Test
    fun `windowed download resumes existing partial file`() = runBlocking {
        val payload = ByteArray(150_000) { (it % 241).toByte() }
        val split = 65_536
        val part = scratch.resolve("resume.part")
        Files.write(part, payload.copyOfRange(0, split))

        serveRange(payload) { url, ranges, _ ->
            val stream = DesktopStream(url = "$url?clen=${payload.size}", windowedReads = true)
            DesktopDownloadManager.downloadWindowed(
                initialStream = stream,
                temporary = part,
                maxChunkBytes = 64 * 1024,
                onRefused = { _, _ -> error("Should not be refused") },
                reResolve = { error("Should not re-resolve") },
            )
            assertTrue(ranges.isNotEmpty())
            assertTrue(ranges.first().startsWith("bytes=$split-"), "Expected resume at $split, got ${ranges.first()}")
        }

        assertContentEquals(payload, Files.readAllBytes(part))
    }

    @Test
    fun `windowed download re-resolves on 403 refusal at start`() = runBlocking {
        val payload = ByteArray(120_000) { (it % 239).toByte() }
        val part = scratch.resolve("refused-start.part")
        val refusedCalls = mutableListOf<Pair<String, Int>>()
        var resolveCount = 0

        serveRange(payload, failAtOffset = 0, failCode = 403) { url, _, _ ->
            val badStream = DesktopStream(url = "$url?clen=${payload.size}&attempt=1", windowedReads = true)
            val goodStream = DesktopStream(url = "$url?clen=${payload.size}&attempt=2", windowedReads = true)
            DesktopDownloadManager.downloadWindowed(
                initialStream = badStream,
                temporary = part,
                maxChunkBytes = 64 * 1024,
                onRefused = { refusedUrl, code -> refusedCalls += refusedUrl to code },
                reResolve = {
                    resolveCount++
                    goodStream
                },
            )
        }

        assertEquals(1, resolveCount)
        assertEquals(1, refusedCalls.size)
        assertEquals(403, refusedCalls.first().second)
        assertContentEquals(payload, Files.readAllBytes(part))
    }

    @Test
    fun `windowed download re-resolves on 403 refusal mid-stream`() = runBlocking {
        val payload = ByteArray(160_000) { (it % 233).toByte() }
        val part = scratch.resolve("refused-mid.part")
        val refusedCalls = mutableListOf<Pair<String, Int>>()
        var resolveCount = 0

        serveRange(payload, failAtOffset = 64 * 1024, failCode = 403) { url, _, _ ->
            val badStream = DesktopStream(url = "$url?clen=${payload.size}&attempt=1", windowedReads = true)
            val goodStream = DesktopStream(url = "$url?clen=${payload.size}&attempt=2", windowedReads = true)
            DesktopDownloadManager.downloadWindowed(
                initialStream = badStream,
                temporary = part,
                maxChunkBytes = 64 * 1024,
                onRefused = { refusedUrl, code -> refusedCalls += refusedUrl to code },
                reResolve = {
                    resolveCount++
                    goodStream
                },
            )
        }

        assertEquals(1, resolveCount)
        assertEquals(1, refusedCalls.size)
        assertEquals(403, refusedCalls.first().second)
        assertContentEquals(payload, Files.readAllBytes(part))
    }

    @Test
    fun `direct download uses OkHttp and preserves Origin header and resume`() = runBlocking {
        val payload = ByteArray(80_000) { (it % 229).toByte() }
        val split = 20_000
        val part = scratch.resolve("direct.part")
        Files.write(part, payload.copyOfRange(0, split))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val receivedOrigins = Collections.synchronizedList(mutableListOf<String?>())
        server.createContext("/direct") { exchange ->
            val origin = exchange.requestHeaders.getFirst("Origin")
            receivedOrigins += origin
            val range = exchange.requestHeaders.getFirst("Range")
            val match = Regex("bytes=(\\d+)-").find(range.orEmpty())
            if (match != null) {
                val from = match.groupValues[1].toInt()
                val slice = payload.copyOfRange(from, payload.size)
                exchange.responseHeaders.add("Content-Range", "bytes $from-${payload.size - 1}/${payload.size}")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                exchange.responseBody.use { it.write(slice) }
            } else {
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { it.write(payload) }
            }
        }
        server.start()
        try {
            val stream = DesktopStream(
                url = "http://127.0.0.1:${server.address.port}/direct",
                headers = mapOf("Origin" to "https://music.youtube.com"),
                windowedReads = false,
            )
            DesktopDownloadManager.downloadDirect(stream, part)
        } finally {
            server.stop(0)
        }

        assertEquals(listOf("https://music.youtube.com"), receivedOrigins)
        assertContentEquals(payload, Files.readAllBytes(part))
    }

    @Test
    fun `manifest download fetches HLS segments in parallel and preserves exact order`() = runBlocking {
        fun freeBox(tag: String): ByteArray {
            val body = tag.toByteArray(Charsets.UTF_8)
            val buffer = ByteBuffer.allocate(8 + body.size)
            buffer.putInt(8 + body.size)
            buffer.put("free".toByteArray(Charsets.ISO_8859_1))
            buffer.put(body)
            return buffer.array()
        }

        val init = freeBox("INIT")
        val segments = (1..4).map { freeBox("SEG-$it") }
        val playlist = buildString {
            appendLine("#EXTM3U")
            appendLine("#EXT-X-MAP:URI=\"init.mp4\"")
            for (i in 1..4) {
                appendLine("#EXTINF:2.0,")
                appendLine("seg-$i.m4s")
            }
            appendLine("#EXT-X-ENDLIST")
        }.toByteArray(Charsets.UTF_8)

        val executor = Executors.newCachedThreadPool()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            this.executor = executor
        }
        server.createContext("/index.m3u8") { exchange ->
            exchange.sendResponseHeaders(200, playlist.size.toLong())
            exchange.responseBody.use { it.write(playlist) }
        }
        server.createContext("/init.mp4") { exchange ->
            exchange.sendResponseHeaders(200, init.size.toLong())
            exchange.responseBody.use { it.write(init) }
        }
        for (i in 1..4) {
            server.createContext("/seg-$i.m4s") { exchange ->
                // Delay earlier segments so out-of-order completion would corrupt assembly if unsorted.
                if (i == 1) Thread.sleep(150)
                if (i == 2) Thread.sleep(50)
                val data = segments[i - 1]
                exchange.sendResponseHeaders(200, data.size.toLong())
                exchange.responseBody.use { it.write(data) }
            }
        }
        server.start()
        val out = ByteArrayOutputStream()
        val lastDone = AtomicLong(0L)
        val lastTotal = AtomicLong(0L)
        try {
            val stream = DesktopStream(
                url = "http://127.0.0.1:${server.address.port}/index.m3u8",
                transport = "hls",
            )
            DesktopManifestDownload.save(
                stream = stream,
                extension = "m4a",
                sink = out,
                tempDir = scratch.toFile(),
                userAgent = "BitChord-Test",
            ) { done, total ->
                lastDone.set(done)
                lastTotal.set(total)
            }
        } finally {
            server.stop(0)
            executor.shutdownNow()
        }

        val expected = ByteArrayOutputStream().apply {
            write(init)
            segments.forEach(::write)
        }.toByteArray()
        assertContentEquals(expected, out.toByteArray())
        assertEquals(5L, lastDone.get())
        assertEquals(5L, lastTotal.get())
    }
}
