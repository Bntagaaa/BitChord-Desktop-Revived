package com.music.bitchord.data.connect

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ConnectModelsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun oldConnectionCannotRestartLocalAudioWhileNewControllerIsActive() {
        val old = IncomingOutputHandoff()
        repeat(20) {
            val incoming = IncomingOutputHandoff()
            incoming.begin(controlsConnectingPeer = true)
            assertFalse(old.accepts(ConnectProtocol.ACTION_PLAY, controllingRemote = true))
            assertFalse(old.accepts(ConnectProtocol.ACTION_LOAD_QUEUE, controllingRemote = true))
            assertTrue(incoming.accepts(ConnectProtocol.ACTION_LOAD_QUEUE, controllingRemote = true))
            assertFalse(incoming.accepts(ConnectProtocol.ACTION_CLAIM_OUTPUT, controllingRemote = true))
            assertTrue(incoming.accepts(ConnectProtocol.ACTION_PLAY, controllingRemote = false))
        }
    }

    @Test
    fun hostInfoReadsLegacyAndRoundTripsPlayingTrack() {
        val idle = json.decodeFromString<ConnectHostInfo>("""{"deviceId":"pc","deviceName":"Desk"}""")
        assertEquals(false, idle.isPlaying)
        assertNull(idle.activeTrackTitle)
        val playing = idle.copy(isPlaying = true, activeTrackTitle = "Song")
        assertEquals(playing, json.decodeFromString<ConnectHostInfo>(json.encodeToString(playing)))
    }

    @Test
    fun pairLinkRoundTripsUriAndPlainHost() {
        val link = ConnectPairLink(
            host = "192.168.1.42",
            port = 17420,
            pin = "482910",
            deviceId = "pc-abc-123",
            deviceName = "Living Room PC",
        )
        val uri = link.toUriString()
        val parsed = ConnectPairLink.parse(uri)
        assertEquals(link, parsed)

        assertEquals(
            ConnectPairLink(host = "100.64.0.10", port = 17420),
            ConnectPairLink.parse("100.64.0.10"),
        )
        assertEquals(
            ConnectPairLink(host = "192.168.1.8", port = 18000),
            ConnectPairLink.parse("http://192.168.1.8:18000/connect/info"),
        )
        assertNull(ConnectPairLink.parse("   "))
    }

    @Test
    fun playbackStateExtrapolatesPlayheadAndClamps() {
        val playing = ConnectPlaybackState(
            isPlaying = true,
            positionMs = 10_000L,
            anchorMs = 1_000_000L,
            durationMs = 15_000L,
        )
        assertEquals(12_500L, playing.positionAt(1_002_500L))
        assertEquals(15_000L, playing.positionAt(1_020_000L))
        assertEquals(10_000L, playing.positionAt(999_000L))

        val paused = playing.copy(isPlaying = false)
        assertEquals(10_000L, paused.positionAt(1_005_000L))

        val buffering = playing.copy(buffering = true)
        assertEquals(10_000L, buffering.positionAt(1_005_000L))
    }

    @Test
    fun framesSerializeAndDeserialize() {
        val track = ConnectTrack(videoId = "dQw4w9WgXcQ", title = "Song", artist = "Artist", durationMs = 213_000L)
        val cmd = ConnectClientFrame.control(
            action = ConnectProtocol.ACTION_LOAD_QUEUE,
            tracks = listOf(track),
            index = 0,
            positionMs = 5_000L,
            play = true,
            repeatMode = ConnectProtocol.REPEAT_ALL,
        )
        val decodedCmd = json.decodeFromString<ConnectClientFrame>(json.encodeToString(cmd))
        assertEquals(cmd, decodedCmd)

        val server = ConnectServerFrame(
            type = ConnectProtocol.FRAME_WELCOME,
            deviceId = "pc-1",
            deviceName = "My PC",
            serverMs = 123456789L,
            state = ConnectPlaybackState(seq = 2L, queueSeq = 1L, queueIndex = 0, track = track, isPlaying = true),
            queue = ConnectQueueState(seq = 1L, index = 0, items = listOf(track)),
        )
        val decodedServer = json.decodeFromString<ConnectServerFrame>(json.encodeToString(server))
        assertNotNull(decodedServer.state)
        assertEquals(server, decodedServer)
    }

    @Test
    fun effectiveDurationFallsBackToTrackMetadata() {
        val track = ConnectTrack(videoId = "vid1", title = "Song", artist = "Artist", durationMs = 245_000L)
        val unready = ConnectPlaybackState(track = track, durationMs = 0L, isPlaying = true)
        assertEquals(245_000L, unready.effectiveDurationMs())

        val ready = unready.copy(durationMs = 246_000L)
        assertEquals(246_000L, ready.effectiveDurationMs())

        val unknown = ConnectPlaybackState(track = track.copy(durationMs = null), durationMs = 0L)
        assertEquals(0L, unknown.effectiveDurationMs())
    }

    @Test
    fun connectionStateAndFailureReasonHaveLabels() {
        assertEquals("Disconnected", CrossControlConnectionState.DISCONNECTED.statusLabel())
        assertEquals("Connecting…", CrossControlConnectionState.CONNECTING.statusLabel())
        assertEquals("Reconnecting…", CrossControlConnectionState.RECONNECTING.statusLabel())
        assertEquals("Connection failed", CrossControlConnectionState.FAILED.statusLabel())
        assertEquals(true, CrossControlConnectionState.SYNCHRONIZING.isInProgress)
        assertEquals(false, CrossControlConnectionState.CONNECTED.isInProgress)
        assertNotNull(ConnectFailureReason.TIMEOUT.userMessage("Pixel 7").takeIf { it.isNotBlank() })
    }

    @Test
    fun crossControlLogRedactsSecretsAndBoundsBuffer() {
        CrossControlLog.clear()
        CrossControlLog.record(
            CrossControlLog.CAT_AUTH,
            "Auth failed token=supersecret123 pin=482910 Bearer abc.def.ghi",
            sessionId = "12345678-90ab",
        )
        val recent = CrossControlLog.recentEvents(10)
        assertEquals(1, recent.size)
        val line = recent.first()
        assertEquals(false, "supersecret123" in line)
        assertEquals(false, "482910" in line)
        assertEquals(false, "abc.def.ghi" in line)
        assertEquals(true, "[CrossControl][Authentication]" in line)
    }

    @Test
    fun pairLinkValidatesHostAndFingerprint() {
        val fp = "0123456789abcdef".repeat(4)
        val link = ConnectPairLink(
            host = "192.168.1.42",
            port = 17420,
            pin = "482910",
            deviceId = "pc-1",
            deviceName = "PC",
            fingerprint = fp,
        )
        assertEquals(link, ConnectPairLink.parse(link.toUriString()))

        assertNull(ConnectPairLink.parse("bitchord-connect://pair?host=evil.com@192.168.1.1&port=17420"))
        assertNull(ConnectPairLink.parse("bitchord-connect://pair?host=192.168.1.1/evil&port=17420"))
        assertNull(ConnectPairLink.parse("bitchord-connect://pair?host=bad host&port=17420"))
        assertNull(ConnectPairLink.parse("192.168.1.1:99999"))
        assertNull(ConnectPairLink.parse("evil.com@127.0.0.1:17420"))
    }

    @Test
    fun trackSanitizationBoundsFieldsAndRejectsUnsafeThumbnails() {
        val dirty = ConnectTrack(
            videoId = "  vid123  ",
            title = "A".repeat(400),
            artist = "B".repeat(400),
            albumName = "C".repeat(400),
            thumbnailUrl = "javascript:alert(1)",
            durationMs = -50L,
        )
        val clean = dirty.sanitized()
        assertEquals("vid123", clean.videoId)
        assertEquals(256, clean.title.length)
        assertEquals(256, clean.artist.length)
        assertEquals(256, clean.albumName?.length)
        assertNull(clean.thumbnailUrl)
        assertNull(clean.durationMs)

        val validThumb = dirty.copy(thumbnailUrl = "https://i.ytimg.com/vi/abc/hqdefault.jpg").sanitized()
        assertEquals("https://i.ytimg.com/vi/abc/hqdefault.jpg", validThumb.thumbnailUrl)
    }

    @Test
    fun karaokeStateSanitizesLevelsAndStatus() {
        val raw = ConnectKaraokeState(
            enabled = true,
            vocals = -0.5f,
            drums = 1.8f,
            bass = 0.4f,
            other = 2.0f,
            status = "  singing  ",
        )
        val clean = raw.sanitized()
        assertTrue(clean.enabled)
        assertEquals(0f, clean.vocals)
        assertEquals(1f, clean.drums)
        assertEquals(0.4f, clean.bass)
        assertEquals(1f, clean.other)
        assertEquals(ConnectProtocol.KARAOKE_SINGING, clean.status)

        val blankStatus = raw.copy(status = "   ").sanitized()
        assertEquals(ConnectProtocol.KARAOKE_OFF, blankStatus.status)
    }

    @Test
    fun videoSwapAndKaraokeFramesRoundTripAndStayBackwardCompatible() {
        val swapFrame = ConnectClientFrame.control(
            action = ConnectProtocol.ACTION_SWAP_VERSION,
            track = ConnectTrack(videoId = "mv-1", title = "Song MV", artist = "Artist", isVideo = true),
            videoId = "mv-1",
            isVideo = true,
            positionMs = 12_345L,
            play = true,
        )
        val decodedSwap = json.decodeFromString<ConnectClientFrame>(json.encodeToString(swapFrame))
        assertEquals(ConnectProtocol.ACTION_SWAP_VERSION, decodedSwap.action)
        assertEquals("mv-1", decodedSwap.videoId)
        assertEquals(true, decodedSwap.isVideo)
        assertEquals(true, decodedSwap.track?.isVideo)
        assertEquals(12_345L, decodedSwap.positionMs)

        val karaoke = ConnectKaraokeState(
            enabled = true,
            vocals = 0.1f,
            drums = 0.9f,
            bass = 0.8f,
            other = 0.7f,
            status = ConnectProtocol.KARAOKE_SINGING,
            featureEnabled = false,
        )
        val karaokeFrame = ConnectClientFrame.control(
            action = ConnectProtocol.ACTION_SET_KARAOKE,
            karaoke = karaoke,
        )
        val decodedKaraoke = json.decodeFromString<ConnectClientFrame>(json.encodeToString(karaokeFrame))
        assertEquals(ConnectProtocol.ACTION_SET_KARAOKE, decodedKaraoke.action)
        assertEquals(karaoke, decodedKaraoke.karaoke)
        assertFalse(decodedKaraoke.karaoke!!.featureEnabled)

        val stateWithKaraoke = ConnectPlaybackState(seq = 4L, isPlaying = true, karaoke = karaoke)
        val decodedState = json.decodeFromString<ConnectPlaybackState>(json.encodeToString(stateWithKaraoke))
        assertEquals(karaoke, decodedState.karaoke)

        // Legacy karaoke payloads omitting featureEnabled default to true for backwards compatibility.
        val legacyKaraoke = json.decodeFromString<ConnectKaraokeState>("""{"enabled":false,"status":"OFF"}""")
        assertTrue(legacyKaraoke.featureEnabled)

        // Legacy payloads missing the new optional fields decode cleanly with null defaults.
        val legacyState = json.decodeFromString<ConnectPlaybackState>("""{"seq":1,"isPlaying":true}""")
        assertNull(legacyState.karaoke)
        val legacyControl = json.decodeFromString<ConnectClientFrame>("""{"type":"control","action":"play"}""")
        assertNull(legacyControl.track)
        assertNull(legacyControl.isVideo)
        assertNull(legacyControl.karaoke)
        assertNull(legacyControl.autoplay)
        assertNull(legacyControl.automix)

        val automix = ConnectAutomixState(enabled = true, available = false, unavailableReason = "Bit-perfect mode")
        val automixFrame = ConnectClientFrame.control(
            action = ConnectProtocol.ACTION_SET_AUTOMIX,
            automix = automix,
        )
        assertEquals(automix, json.decodeFromString<ConnectClientFrame>(json.encodeToString(automixFrame)).automix)
        val autoplayFrame = ConnectClientFrame.control(
            action = ConnectProtocol.ACTION_SET_AUTOPLAY,
            autoplay = false,
        )
        assertEquals(false, json.decodeFromString<ConnectClientFrame>(json.encodeToString(autoplayFrame)).autoplay)
        val modeState = ConnectPlaybackState(seq = 5L, autoplay = true, automix = automix)
        val decodedModeState = json.decodeFromString<ConnectPlaybackState>(json.encodeToString(modeState))
        assertEquals(true, decodedModeState.autoplay)
        assertEquals(automix, decodedModeState.automix)
    }
}
