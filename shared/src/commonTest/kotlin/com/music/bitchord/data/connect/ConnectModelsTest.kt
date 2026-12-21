package com.music.bitchord.data.connect

import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConnectModelsTest {
    private val wire = ConnectProtocol.wireJson

    @Test
    fun portableVideoIdValidationMatchesRust() {
        assertTrue(ConnectProtocol.isPortableVideoId("dQw4w9WgXcQ"))
        assertTrue(ConnectProtocol.isPortableVideoId("ab_CD-01239"))
        assertFalse(ConnectProtocol.isPortableVideoId("local:12345"))
        assertFalse(ConnectProtocol.isPortableVideoId("short"))
        assertFalse(ConnectProtocol.isPortableVideoId("too_long_video_id"))
    }

    @Test
    fun pairOfferUsesPubField() {
        val msg: ConnectHandshakeFrame = ConnectHandshakeFrame.PairOffer(pubKey = "AAAA")
        val json = wire.encodeToString(msg)
        assertEquals("""{"t":"pair","pub":"AAAA"}""", json)
        val decoded = wire.decodeFromString<ConnectHandshakeFrame>(json)
        assertEquals(msg, decoded)
    }

    @Test
    fun helloRoundTripsWithVersionField() {
        val hello: ConnectHandshakeFrame = ConnectHandshakeFrame.Hello(
            id = "pc-1",
            name = "My PC",
            platform = "windows",
            form = "desktop",
            app = "1.11.0",
            nonce = "AAAAAAAAAAAAAAAAAAAAAA==",
        )
        val json = wire.encodeToString(hello)
        assertTrue(json.contains(""""t":"hello""""))
        assertTrue(json.contains(""""v":1"""))
        assertFalse(json.contains(""""known""""))
        assertEquals(hello, wire.decodeFromString<ConnectHandshakeFrame>(json))
    }

    @Test
    fun sessionMessagesRoundTrip() {
        val state: ConnectSessionMessage = ConnectSessionMessage.State(
            active = true,
            playing = true,
            buffering = false,
            ended = false,
            track = ConnectTrack(
                id = "dQw4w9WgXcQ",
                title = "Song",
                artist = "Artist",
                durationMs = 180_000L,
            ),
            positionMs = 42_000L,
            durationMs = 180_000L,
            volume = 0.75f,
            repeat = ConnectProtocol.REPEAT_ALL,
            shuffle = true,
            rate = 1.0f,
        )
        val raw = wire.encodeToString(state)
        assertTrue(raw.contains(""""t":"state""""))
        assertTrue(raw.contains(""""positionMs":42000"""))
        assertTrue(raw.contains(""""repeat":"all""""))
        assertEquals(state, wire.decodeFromString<ConnectSessionMessage>(raw))

        val reqJson = wire.encodeToString<ConnectSessionMessage>(ConnectSessionMessage.AddonsRequest)
        assertEquals("""{"t":"addonsRequest"}""", reqJson)
        assertEquals(ConnectSessionMessage.AddonsRequest, wire.decodeFromString<ConnectSessionMessage>(reqJson))

        val ctrl: ConnectSessionMessage = ConnectSessionMessage.Control(
            action = ConnectProtocol.ACTION_SEEK,
            positionMs = 15_000L,
        )
        val ctrlJson = wire.encodeToString(ctrl)
        assertTrue(ctrlJson.contains(""""t":"control""""))
        assertTrue(ctrlJson.contains(""""action":"seek""""))
        assertFalse(ctrlJson.contains(""""volume""""))
        assertEquals(ctrl, wire.decodeFromString<ConnectSessionMessage>(ctrlJson))
    }

    @Test
    fun parseManualEndpointHandlesIpv4Ipv6AndPorts() {
        assertEquals("192.168.1.25" to 47231, ConnectProtocol.parseManualEndpoint("192.168.1.25"))
        assertEquals("100.64.0.10" to 48000, ConnectProtocol.parseManualEndpoint("100.64.0.10:48000"))
        assertEquals("192.168.1.5" to 47231, ConnectProtocol.parseManualEndpoint("ws://192.168.1.5:47231/connect"))
        assertEquals("fd7a:115c::1" to 47231, ConnectProtocol.parseManualEndpoint("[fd7a:115c::1]"))
        assertEquals("fd7a:115c::1" to 49000, ConnectProtocol.parseManualEndpoint("[fd7a:115c::1]:49000"))
        assertNull(ConnectProtocol.parseManualEndpoint(""))
        assertNull(ConnectProtocol.parseManualEndpoint("192.168.1.1:99999"))
        assertNull(ConnectProtocol.parseManualEndpoint("bad host"))
    }
}
