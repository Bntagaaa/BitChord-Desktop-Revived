package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DesktopResonanceTest {
    private data class RecordedRequest(val path: String, val auth: String?, val body: String)

    @Test
    fun normalizeServerLeavesEmptyUnconfigured() {
        assertEquals("", DesktopResonanceClient.normalizeServer(null))
        assertEquals("", DesktopResonanceClient.normalizeServer(""))
        assertEquals("", DesktopResonanceClient.normalizeServer("   "))
    }

    @Test
    fun normalizeServerAddsHttpsAndStripsTrailingSlash() {
        assertEquals("https://resonance.env.pm", DesktopResonanceClient.normalizeServer("resonance.env.pm"))
        assertEquals("https://resonance.env.pm", DesktopResonanceClient.normalizeServer("https://resonance.env.pm/"))
        assertEquals("http://localhost:8080", DesktopResonanceClient.normalizeServer("http://localhost:8080"))
    }

    @Test
    fun normalizeServerRejectsNonHttpSchemesAndPaths() {
        assertEquals("", DesktopResonanceClient.normalizeServer("ftp://example.com"))
        assertEquals("", DesktopResonanceClient.normalizeServer("https://example.com/api/v1"))
        assertEquals("", DesktopResonanceClient.normalizeServer("https://exa mple.com"))
    }

    @Test
    fun isConfiguredNeedsAllThree() {
        assertFalse(DesktopResonanceClient.isConfigured("", "knucklehead", "key"))
        assertFalse(DesktopResonanceClient.isConfigured("https://resonance.env.pm", "", "key"))
        assertFalse(DesktopResonanceClient.isConfigured("https://resonance.env.pm", "knucklehead", ""))
        assertTrue(DesktopResonanceClient.isConfigured("resonance.env.pm", "knucklehead", "key"))
    }

    @Test
    fun listensUrlCarriesAndEncodesUsername() {
        assertEquals(
            "https://resonance.env.pm/api/v1/users/knucklehead/listens",
            DesktopResonanceClient.listensUrl("https://resonance.env.pm/", "knucklehead"),
        )
        assertEquals(
            "https://resonance.env.pm/api/v1/users/a+b/listens",
            DesktopResonanceClient.listensUrl("resonance.env.pm", "a b"),
        )
    }

    @Test
    fun controlCharactersSurviveJsonEscaping() {
        val value = "line1\rline2\tTabbed\\path\"quoted\"\u0001"
        val parsed = Json.parseToJsonElement(
            "{\"track\":\"${DesktopResonanceClient.escapeJson(value)}\"}",
        ).jsonObject.getValue("track").jsonPrimitive.content
        assertEquals(value, parsed)
    }

    @Test
    fun listenedAtIsRfc3339AndImplausibleTimestampsClampToNow() {
        val iso = DesktopResonanceClient.listenedAtIso(1_767_225_600L)
        assertEquals("2026-01-01T00:00:00Z", iso)
        assertEquals(1_767_225_600L, Instant.parse(iso).epochSecond)

        val before = System.currentTimeMillis() / 1000L
        val clampedIso = DesktopResonanceClient.listenedAtIso(0L)
        val after = System.currentTimeMillis() / 1000L
        val parsed = Instant.parse(clampedIso).epochSecond
        assertTrue(parsed in (before - 1)..(after + 1))
    }

    @Test
    fun thresholdArithmeticAndClampingMatchUpstream() {
        assertEquals(100_800L, DesktopResonanceClient.thresholdMs(224_000L, 45))
        assertEquals(200_000L, DesktopResonanceClient.thresholdMs(200_000L, 100))
        assertEquals(20_000L, DesktopResonanceClient.thresholdMs(200_000L, 10))
        assertEquals(200_000L, DesktopResonanceClient.thresholdMs(200_000L, 150))
        assertEquals(2_000L, DesktopResonanceClient.thresholdMs(200_000L, 0))
        assertEquals(-1L, DesktopResonanceClient.thresholdMs(0L, 45))
        assertEquals(-1L, DesktopResonanceClient.thresholdMs(-5L, 45))
    }

    @Test
    fun classifyResonanceStatusSeparatesRetryableFromPermanent() {
        assertIs<DesktopResonanceDelivery.Sent>(classifyResonanceStatus(200))
        assertIs<DesktopResonanceDelivery.Sent>(classifyResonanceStatus(202))
        assertIs<DesktopResonanceDelivery.Transient>(classifyResonanceStatus(DesktopResonanceClient.HTTP_TRANSPORT_FAILURE))
        assertIs<DesktopResonanceDelivery.Transient>(classifyResonanceStatus(429))
        assertIs<DesktopResonanceDelivery.Transient>(classifyResonanceStatus(503))
        assertIs<DesktopResonanceDelivery.Permanent>(classifyResonanceStatus(401))
        assertIs<DesktopResonanceDelivery.Permanent>(classifyResonanceStatus(403))
        assertIs<DesktopResonanceDelivery.Permanent>(classifyResonanceStatus(404))
        assertIs<DesktopResonanceDelivery.Permanent>(classifyResonanceStatus(400))
    }

    @Test
    fun submitsNowPlayingAndListenWithBearerAuthAndFlushesOutbox() = runBlocking {
        val recorded = CopyOnWriteArrayList<RecordedRequest>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            recorded += RecordedRequest(
                path = exchange.requestURI.path,
                auth = exchange.requestHeaders.getFirst("Authorization"),
                body = body,
            )
            val code = if (exchange.requestURI.path.endsWith("/listens")) 201 else 200
            exchange.sendResponseHeaders(code, 0)
            exchange.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val song = Song(
                videoId = "v1",
                title = "Track One",
                artist = "Artist A, Artist B",
                thumbnailUrl = null,
                albumName = "Album X",
                durationText = "3:20",
            )
            val nowPlayingOk = DesktopResonanceClient.submitPlayingNow(
                server = base,
                username = "laine",
                apiKey = "secret-key",
                song = song,
                positionMs = 10_000L,
                primaryArtistOnly = true,
            )
            assertTrue(nowPlayingOk)

            val nowPlayingReq = recorded[0]
            assertEquals("/api/v1/users/laine/nowplaying", nowPlayingReq.path)
            assertEquals("Bearer secret-key", nowPlayingReq.auth)
            val nowPlayingJson = Json.parseToJsonElement(nowPlayingReq.body).jsonObject
            assertEquals("Artist A", nowPlayingJson.getValue("artist").jsonPrimitive.content)
            assertEquals("Track One", nowPlayingJson.getValue("track").jsonPrimitive.content)

            var stored = ""
            val outbox = DesktopResonanceOutbox(
                readSerialized = { stored },
                writeSerialized = { stored = it },
            )
            val fp = outbox.accountFingerprint(base, "laine", "secret-key")
            val item = PendingResonanceListen(
                account = fp,
                artist = "Artist A",
                track = "Track One",
                album = "Album X",
                durationMs = 200_000L,
                listenedAtSeconds = 1_767_225_600L,
            )
            assertTrue(outbox.enqueue(item))
            assertFalse(outbox.enqueue(item))
            outbox.enqueue(item.copy(account = "resonance:stale-other"))

            outbox.flush(server = base, username = "laine", apiKey = "secret-key", enabled = true)

            val listenReq = recorded[1]
            assertEquals("/api/v1/users/laine/listens", listenReq.path)
            assertEquals("Bearer secret-key", listenReq.auth)
            val listenJson = Json.parseToJsonElement(listenReq.body).jsonObject
            assertEquals("2026-01-01T00:00:00Z", listenJson.getValue("listened_at").jsonPrimitive.content)
            assertTrue(outbox.snapshot().isEmpty())
        } finally {
            server.stop(0)
        }
    }
}
