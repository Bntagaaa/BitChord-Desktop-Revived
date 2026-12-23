package com.music.bitchord.desktop

import com.music.bitchord.data.innertube.StreamResolver
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopRangeStreamSwapTest {

    private val body = ByteArray(2048) { (it % 251).toByte() }

    private fun readSequential(stream: DesktopRangeStream, total: Int): ByteArray {
        val out = ByteArray(total)
        val chunk = ByteArray(512)
        var offset = 0
        while (offset < total) {
            val n = stream.read(chunk, minOf(chunk.size, total - offset))
            if (n <= 0) break
            System.arraycopy(chunk, 0, out, offset, n)
            offset += n
        }
        return out.copyOf(offset)
    }

    @Test
    fun `swaps to pre-verified replacement URL on mid-stream 403`() {
        val originalHits = AtomicInteger()
        val replacementHits = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/original") { exchange ->
            originalHits.incrementAndGet()
            val range = exchange.requestHeaders.getFirst("Range").orEmpty()
            val match = Regex("bytes=(\\d+)-(\\d+)").find(range)
            val from = match?.groupValues?.get(1)?.toInt() ?: 0
            val to = minOf(match?.groupValues?.get(2)?.toInt() ?: (body.size - 1), body.size - 1)
            if (from >= 1024) {
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }
            val slice = body.copyOfRange(from, to + 1)
            exchange.responseHeaders.add("Content-Range", "bytes $from-$to/${body.size}")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.createContext("/replacement") { exchange ->
            replacementHits.incrementAndGet()
            val range = exchange.requestHeaders.getFirst("Range").orEmpty()
            val match = Regex("bytes=(\\d+)-(\\d+)").find(range)
            val from = match?.groupValues?.get(1)?.toInt() ?: 0
            val to = minOf(match?.groupValues?.get(2)?.toInt() ?: (body.size - 1), body.size - 1)
            val slice = body.copyOfRange(from, to + 1)
            exchange.responseHeaders.add("Content-Range", "bytes $from-$to/${body.size}")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val originalUrl = "$base/original"
            val replacementUrl = "$base/replacement"
            val allowReplacement = AtomicBoolean(false)
            val stream = DesktopRangeStream(
                url = originalUrl,
                windowBytes = 1024,
                cache = null,
                replacementProvider = { failedUrl ->
                    if (allowReplacement.get() && failedUrl == originalUrl) {
                        StreamResolver.StreamReplacement(replacementUrl, mapOf("X-Swapped" to "1"))
                    } else null
                },
            )

            // Window 0 succeeds from /original.
            val firstWindow = readSequential(stream, 1024)
            assertContentEquals(body.copyOfRange(0, 1024), firstWindow)
            assertEquals(1, originalHits.get())

            // Simulate async boundary probe finishing and registering replacement right as window 1 is needed.
            allowReplacement.set(true)
            val secondWindow = readSequential(stream, 1024)
            assertContentEquals(body.copyOfRange(1024, 2048), secondWindow)
            assertEquals(1, replacementHits.get())
            assertNull(stream.failure)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `proactively swaps before hitting 403 when replacement is already registered`() {
        val originalHits = AtomicInteger()
        val replacementHits = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/original") { exchange ->
            originalHits.incrementAndGet()
            val slice = body.copyOfRange(0, 1024)
            exchange.responseHeaders.add("Content-Range", "bytes 0-1023/${body.size}")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.createContext("/replacement") { exchange ->
            replacementHits.incrementAndGet()
            val slice = body.copyOfRange(1024, 2048)
            exchange.responseHeaders.add("Content-Range", "bytes 1024-2047/${body.size}")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val originalUrl = "$base/original"
            val replacementUrl = "$base/replacement"
            val replacementReady = AtomicBoolean(false)
            val stream = DesktopRangeStream(
                url = originalUrl,
                windowBytes = 1024,
                cache = null,
                replacementProvider = { url ->
                    if (replacementReady.get() && url == originalUrl) {
                        StreamResolver.StreamReplacement(replacementUrl, emptyMap())
                    } else null
                },
            )

            val first = readSequential(stream, 1024)
            assertContentEquals(body.copyOfRange(0, 1024), first)
            replacementReady.set(true)

            val second = readSequential(stream, 1024)
            assertContentEquals(body.copyOfRange(1024, 2048), second)
            // /original was never hit a second time because the swap happened proactively.
            assertEquals(1, originalHits.get())
            assertEquals(1, replacementHits.get())
            assertNull(stream.failure)
        } finally {
            server.stop(0)
        }
    }
}
