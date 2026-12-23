package com.music.bitchord.desktop

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The reader exists because Google's media servers will not hand over a whole file, so the server
 * here behaves the way theirs does.
 */
class DesktopRangeStreamTest {

    private val body = ByteArray(300_000) { (it % 251).toByte() }

    /** The largest span this server will serve at once, as googlevideo has one. */
    private val allowance = 64 * 1024

    private fun serve(
        block: (url: String, requested: MutableList<String>) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requested = mutableListOf<String>()
        server.createContext("/media") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            requested += range ?: "(none)"
            val match = Regex("bytes=(\\d+)-(\\d+)").find(range.orEmpty())
            if (match == null) {
                // No range at all: the whole file, which is what is refused.
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }
            val from = match.groupValues[1].toInt()
            val to = minOf(match.groupValues[2].toInt(), body.size - 1)
            if (to - from + 1 > allowance || from >= body.size) {
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }
            val slice = body.copyOfRange(from, to + 1)
            exchange.responseHeaders.add("Cache-Control", "public, max-age=3600")
            exchange.responseHeaders.add("Content-Range", "bytes $from-$to/${body.size}")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}/media", requested)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `stalled response body retries the same range`() {
        val requests = AtomicInteger()
        val executor = Executors.newCachedThreadPool()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { this.executor = executor }
        server.createContext("/audio") { exchange ->
            try {
                val attempt = requests.incrementAndGet()
                val slice = body.copyOfRange(0, 4096)
                exchange.responseHeaders.add("Content-Range", "bytes 0-4095/${body.size}")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                if (attempt == 1) {
                    exchange.responseBody.write(slice, 0, 1)
                    exchange.responseBody.flush()
                    Thread.sleep(3_000)
                } else exchange.responseBody.use { it.write(slice) }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                exchange.close()
            }
        }
        server.start()
        try {
            val stream = DesktopRangeStream("http://127.0.0.1:${server.address.port}/audio",
                windowBytes = 4096, requestTimeoutMs = 800)
            val buffer = ByteArray(16)
            assertEquals(buffer.size, stream.read(buffer, buffer.size))
            assertContentEquals(body.copyOf(16), buffer)
            assertEquals(2, requests.get())
            assertNull(stream.failure)
        } finally {
            server.stop(0)
            executor.shutdownNow()
        }
    }

    @Test
    fun `persistent gateway errors are retained as read failures`() {
        val requests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/audio") { exchange ->
            requests.incrementAndGet()
            exchange.sendResponseHeaders(503, -1)
            exchange.close()
        }
        server.start()
        try {
            val stream = DesktopRangeStream("http://127.0.0.1:${server.address.port}/audio")
            assertEquals(-1, stream.read(ByteArray(16), 16))
            assertEquals(2, requests.get())
            assertEquals("Audio range request returned HTTP 503", stream.failure?.message)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `reads a whole file a window at a time`() = serve { url, requested ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024)
        val collected = ArrayList<Byte>(body.size)
        val buffer = ByteArray(8192)
        while (true) {
            val taken = stream.read(buffer, buffer.size)
            if (taken <= 0) break
            repeat(taken) { collected += buffer[it] }
        }
        assertContentEquals(body, collected.toByteArray())
        assertEquals(body.size.toLong(), stream.length)
        // Every request was bounded: this server, like Google's, refuses anything else, and a
        // reader that asked for the file in one go would have collected nothing at all.
        assertTrue(requested.all { it.startsWith("bytes=") })
    }

    @Test
    fun `a seek forward fetches the window it lands in`() = serve { url, requested ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024)
        val buffer = ByteArray(16)
        stream.read(buffer, buffer.size)
        requested.clear()

        stream.seek(200_000)
        val taken = stream.read(buffer, buffer.size)
        assertEquals(16, taken)
        assertContentEquals(body.copyOfRange(200_000, 200_016), buffer)
        // One request, for the window containing the target rather than for everything between here
        // and there.
        assertEquals(1, requested.size)
    }

    @Test
    fun `a read inside the window already held costs no request`() = serve { url, requested ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024)
        val buffer = ByteArray(1024)
        stream.read(buffer, buffer.size)
        val after = requested.size
        repeat(8) { stream.read(buffer, buffer.size) }
        assertEquals(after, requested.size)
    }

    @Test
    fun `the end of the file is the end of the stream`() = serve { url, _ ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024)
        stream.seek(body.size.toLong())
        assertEquals(-1, stream.read(ByteArray(16), 16))
    }

    @Test
    fun `reopening and seeking reuse only requested cached spans`() = serve { url, requested ->
        val first = DesktopRangeStream(url, windowBytes = 32 * 1024)
        val buffer = ByteArray(16)
        first.read(buffer, buffer.size)
        first.seek(200_000); first.read(buffer, buffer.size)
        val count = requested.size
        val replay = DesktopRangeStream(url, windowBytes = 32 * 1024)
        replay.read(buffer, buffer.size)
        replay.seek(200_000); replay.read(buffer, buffer.size)
        assertContentEquals(body.copyOfRange(200_000, 200_016), buffer)
        assertEquals(count, requested.size)
        replay.seek(100_000); replay.read(buffer, buffer.size)
        assertEquals(count + 1, requested.size)
    }

    @Test
    fun `authenticated requests and expired signed URLs bypass disk reuse`() = serve { url, requested ->
        repeat(2) {
            DesktopRangeStream(url, headers = mapOf("Authorization" to "Bearer test-only"), windowBytes = 32 * 1024)
                .read(ByteArray(16), 16)
        }
        assertEquals(2, requested.size)
        repeat(2) { DesktopRangeStream("$url?expire=1", windowBytes = 32 * 1024).read(ByteArray(16), 16) }
        assertEquals(4, requested.size)
    }

    @Test
    fun `rendition namespace changes never reuse older bytes`() = serve { url, requested ->
        DesktopRangeStream(url, windowBytes = 32 * 1024, cacheIdentity = "song|opus").read(ByteArray(16), 16)
        DesktopRangeStream(url, windowBytes = 32 * 1024, cacheIdentity = "song|flac").read(ByteArray(16), 16)
        assertEquals(2, requested.size)
    }

    @Test
    fun `a server that ignores ranges is still read`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val whole = ByteArray(4_096) { (it % 97).toByte() }
        server.createContext("/media") { exchange ->
            // No Content-Range, the whole body: an ordinary source that does not do partial
            // responses.
            exchange.sendResponseHeaders(200, whole.size.toLong())
            exchange.responseBody.use { it.write(whole) }
        }
        server.start()
        val seen = AtomicReference<ByteArray>()
        try {
            val stream = DesktopRangeStream("http://127.0.0.1:${server.address.port}/media")
            val buffer = ByteArray(whole.size)
            val taken = stream.read(buffer, buffer.size)
            seen.set(buffer.copyOf(taken))
        } finally {
            server.stop(0)
        }
        assertContentEquals(whole, seen.get())
    }

    @Test
    fun `null cache streams bounded windows without disk reuse`() = serve { url, requested ->
        val first = DesktopRangeStream(url, windowBytes = 32 * 1024, cache = null)
        val buffer = ByteArray(16)
        assertEquals(16, first.read(buffer, buffer.size))
        assertContentEquals(body.copyOf(16), buffer)

        val second = DesktopRangeStream(url, windowBytes = 32 * 1024, cache = null)
        assertEquals(16, second.read(buffer, buffer.size))
        assertEquals(2, requested.size)
        assertTrue(requested.all { it.startsWith("bytes=") })
    }

    @Test
    fun `prefetchNext reads across multiple windows cleanly`() = serve { url, requested ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024, cache = null, prefetchNext = true)
        try {
            val collected = ArrayList<Byte>(body.size)
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val taken = stream.read(buffer, buffer.size)
                if (taken <= 0) break
                repeat(taken) { collected += buffer[it] }
            }
            assertContentEquals(body, collected.toByteArray())
            assertTrue(requested.isNotEmpty())
        } finally {
            stream.close()
        }
    }

    @Test
    fun `null cache accepts 1 MiB video window`() {
        val stream = DesktopRangeStream(
            "http://127.0.0.1:1/video",
            windowBytes = DesktopWindowedAvio.VIDEO_WINDOW_BYTES,
            cache = null,
            prefetchNext = true,
        )
        stream.close()
    }

    @Test
    fun `read after close returns -1 cleanly`() = serve { url, _ ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024, cache = null)
        val buffer = ByteArray(16)
        assertEquals(16, stream.read(buffer, buffer.size))
        stream.close()
        assertEquals(-1, stream.read(buffer, buffer.size))
    }

    @Test
    fun `concurrent backward seeks and reads never throw out of bounds`() = serve { url, _ ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024, cache = null)
        val buffer = ByteArray(4096)
        assertEquals(4096, stream.read(buffer, buffer.size))
        stream.seek(200_000)
        assertEquals(4096, stream.read(buffer, buffer.size))

        val executor = Executors.newFixedThreadPool(2)
        val error = AtomicReference<Throwable?>()
        try {
            val reader = executor.submit {
                try {
                    repeat(200) {
                        stream.read(buffer, buffer.size)
                    }
                } catch (t: Throwable) {
                    error.compareAndSet(null, t)
                }
            }
            val seeker = executor.submit {
                try {
                    repeat(200) { i ->
                        stream.seek(if (i % 2 == 0) 0L else 196_608L)
                    }
                } catch (t: Throwable) {
                    error.compareAndSet(null, t)
                }
            }
            reader.get()
            seeker.get()
        } finally {
            stream.close()
            executor.shutdownNow()
        }
        assertNull(error.get())
    }
}
