package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopAddonUrlCodecTest {

    @Test
    fun `encode then decode round-trips the base url`() {
        val base = "https://addon.example.com/abc123"
        val blob = DesktopAddonUrlCodec.encode(base)

        assertEquals(base, DesktopAddonUrlCodec.decode(blob))
        assertFalse(blob.contains('+') || blob.contains('/') || blob.contains('='))
    }

    @Test
    fun `plain json pasted directly decodes too`() {
        assertEquals(
            "https://addon.example.com/tok",
            DesktopAddonUrlCodec.decode("""{"url":"https://addon.example.com/tok"}"""),
        )
    }

    @Test
    fun `standard base64 with padding and whitespace decodes`() {
        val plain = """{"url":"https://addon.example.com/x"}"""
        val standard = Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        val spaced = standard.chunked(8).joinToString("\n  ")

        assertEquals("https://addon.example.com/x", DesktopAddonUrlCodec.decode(spaced))
    }

    @Test
    fun `normalizeBase and canonicalSourceUrl resolve encoded shares identically`() {
        val base = "https://addon.example.com/abc123"
        val blob = DesktopAddonUrlCodec.encode("$base/manifest.json")

        assertEquals(base, DesktopAddonClient.normalizeBase(blob))
        assertEquals(base, DesktopAddonClient.normalizeBase("  $base/  "))
        assertEquals(canonicalSourceUrl(base), canonicalSourceUrl(DesktopAddonUrlCodec.encode(base)))
    }

    @Test
    fun `resolve leaves plain urls and garbage untouched`() {
        val plain = "https://addon.example.com/abc123"
        assertEquals(plain, DesktopAddonUrlCodec.resolve(plain))
        assertEquals("not a share", DesktopAddonUrlCodec.resolve("not a share"))
        assertNull(DesktopAddonUrlCodec.decode("not a share"))
        assertNull(DesktopAddonUrlCodec.decode("https://addon.example.com/x"))
    }

    @Test
    fun `matching a known track sends its title and artist apart from q`() = runBlocking {
        val searchQueries = java.util.Collections.synchronizedList(mutableListOf<String>())
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/search") { exchange ->
            searchQueries += exchange.requestURI.rawQuery.orEmpty()
            val body = """{"tracks":[]}""".toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val config = DesktopSourceConfig("addon-meta", DesktopSourceKind.ADDON, baseUrl = base)

            DesktopAddonSource.matches(
                config,
                Song(videoId = "yt1", title = "It Might Be You", artist = "Ian Kiong", thumbnailUrl = null),
            )
            val matchedQuery = searchQueries.first()
            assertTrue(matchedQuery.contains("q=it+might+be+you+ian+kiong"), matchedQuery)
            assertTrue(matchedQuery.contains("title=It+Might+Be+You"), matchedQuery)
            assertTrue(matchedQuery.contains("artist=Ian+Kiong"), matchedQuery)

            searchQueries.clear()
            DesktopAddonSource.search(config, "it might be you", limit = 5)
            val typedQuery = searchQueries.single()
            assertTrue(typedQuery.contains("q=it+might+be+you"), typedQuery)
            assertFalse(typedQuery.contains("title="), typedQuery)
            assertFalse(typedQuery.contains("artist="), typedQuery)
        } finally {
            DesktopAddonSource.forget("addon-meta")
            server.stop(0)
        }
    }
}
