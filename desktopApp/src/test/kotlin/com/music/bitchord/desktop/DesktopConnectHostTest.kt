package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectClientFrame
import com.music.bitchord.data.connect.ConnectCrypto
import com.music.bitchord.data.connect.ConnectHostInfo
import com.music.bitchord.data.connect.ConnectKaraokeState
import com.music.bitchord.data.connect.ConnectPlaybackState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectQueueState
import com.music.bitchord.data.connect.ConnectSecureChannel
import com.music.bitchord.data.connect.ConnectServerFrame
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.connect.ConnectV2AuthRequest
import com.music.bitchord.data.connect.HostIdentityMismatchException
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopConnectHostTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private class FakeDelegate : ConnectPlaybackDelegate {
        val actions = mutableListOf<String>()
        var playbackState = ConnectPlaybackState(
            queueIndex = 0,
            track = ConnectTrack(videoId = "abc12345678", title = "Initial", artist = "Artist", durationMs = 180_000L),
            isPlaying = false,
            positionMs = 12_000L,
            durationMs = 180_000L,
            volume = 0.7f,
        )
        var queueState = ConnectQueueState(
            index = 0,
            items = listOf(
                ConnectTrack(videoId = "abc12345678", title = "Initial", artist = "Artist", durationMs = 180_000L),
            ),
        )

        override fun currentPlaybackState(): ConnectPlaybackState = playbackState
        override fun currentQueueState(): ConnectQueueState = queueState
        override fun play() {
            actions += "play"
            playbackState = playbackState.copy(isPlaying = true)
        }

        override fun pause() {
            actions += "pause"
            playbackState = playbackState.copy(isPlaying = false)
        }

        override fun togglePlayPause() {
            actions += "toggle"
            playbackState = playbackState.copy(isPlaying = !playbackState.isPlaying)
        }

        override fun seek(positionMs: Long) {
            actions += "seek:$positionMs"
            playbackState = playbackState.copy(positionMs = positionMs)
        }

        override fun next() { actions += "next" }
        override fun previous() { actions += "previous" }
        override fun setVolume(volume: Float) {
            actions += "volume:$volume"
            playbackState = playbackState.copy(volume = volume)
        }

        override fun setRepeat(repeatMode: String) {
            actions += "repeat:$repeatMode"
            playbackState = playbackState.copy(repeatMode = repeatMode)
        }

        override fun setShuffle(shuffle: Boolean) {
            actions += "shuffle:$shuffle"
            playbackState = playbackState.copy(shuffle = shuffle)
        }

        override fun loadQueue(
            tracks: List<ConnectTrack>,
            index: Int,
            positionMs: Long,
            play: Boolean,
            repeatMode: String?,
            karaoke: ConnectKaraokeState?,
        ) {
            actions += "loadQueue:${tracks.size}:$index:$positionMs:$play"
            queueState = ConnectQueueState(index = index, items = tracks)
            playbackState = playbackState.copy(
                queueIndex = index,
                track = tracks.getOrNull(index),
                positionMs = positionMs,
                isPlaying = play,
                repeatMode = repeatMode ?: playbackState.repeatMode,
                karaoke = karaoke ?: playbackState.karaoke,
            )
        }

        override fun swapVersion(track: ConnectTrack?, isVideo: Boolean?) {
            actions += "swapVersion:${track?.videoId}:$isVideo"
        }

        override fun setKaraoke(karaoke: ConnectKaraokeState) {
            actions += "setKaraoke:${karaoke.enabled}:${karaoke.vocals}"
            playbackState = playbackState.copy(karaoke = karaoke)
        }

        override fun updateUpcoming(tracks: List<ConnectTrack>) {
            actions += "updateUpcoming:${tracks.size}"
        }

        override fun jumpTo(videoId: String, index: Int?, positionMs: Long, play: Boolean) {
            actions += "jumpTo:$videoId:$index:$positionMs:$play"
        }
    }

    @Test
    fun localResumeRequiresFlushedPauseAndClosedSocket() = kotlinx.coroutines.runBlocking {
        val events = mutableListOf<String>()
        suspend fun transfer(receipt: Boolean) {
            val confirmed = com.music.bitchord.data.connect.confirmHandoff(
                pauseAndFlush = {
                    events += "pause"
                    check(receipt)
                    events += "flushed"
                },
                close = { events += "closed" },
            )
            if (confirmed) events += "local play"
        }
        transfer(false)
        transfer(true)
        assertEquals(listOf("pause", "pause", "flushed", "closed", "local play"), events)
    }

    @Test
    fun infoPairWebsocketAndControlsEndToEnd() = runBlocking {
        val delegate = FakeDelegate()
        delegate.playbackState = delegate.playbackState.copy(isPlaying = true)
        val persisted = mutableListOf<List<ConnectPairedClient>>()
        val hostIdentity = ConnectCrypto.IdentityKeyPair.generate()
        val clientIdentity = ConnectCrypto.IdentityKeyPair.generate()
        val server = DesktopConnectServer(
            deviceId = "test-pc-1",
            initialDeviceName = "Test Desktop",
            appVersion = "1.10.2",
            preferredPort = 0,
            enableMdns = false,
            onPairedClientsChanged = { persisted += it },
            delegate = delegate,
            identity = hostIdentity,
            autoRotatePinOnPair = { true },
        )
        val client = HttpClient(CIO) {
            install(WebSockets)
        }
        try {
            server.start()
            val port = server.snapshot.value.port
            assertTrue(port > 0, "Expected ephemeral bound port")

            // 1. Info endpoint is minimized (no track title, isPlaying, appVersion, or client count)
            val infoResp = client.get("http://127.0.0.1:$port/connect/info")
            assertEquals(HttpStatusCode.OK, infoResp.status)
            val info = json.decodeFromString<ConnectHostInfo>(infoResp.bodyAsText())
            assertEquals("test-pc-1", info.deviceId)
            assertEquals("Test Desktop", info.deviceName)
            assertEquals(hostIdentity.fingerprint, info.identityFingerprint)
            assertFalse(info.isPlaying)
            assertNull(info.activeTrackTitle)
            assertEquals("", info.appVersion)
            assertEquals(0, info.pairedClientsCount)

            // 1b. Browser Origin rejected with 403
            val originResp = client.get("http://127.0.0.1:$port/connect/info") {
                header(HttpHeaders.Origin, "https://evil.example")
            }
            assertEquals(HttpStatusCode.Forbidden, originResp.status)

            // 1c. Legacy v1 /connect/pair returns 426 Upgrade Required
            val legacyPair = client.post("http://127.0.0.1:$port/connect/pair")
            assertEquals(HttpStatusCode.UpgradeRequired, legacyPair.status)

            // 2. Wrong PIN rejected over encrypted /connect/v2
            val initialPin = server.snapshot.value.pin
            val wrongPin = if (initialPin == "000000") "999999" else "000000"
            withTimeout(10_000L) {
                client.webSocket(urlString = "ws://127.0.0.1:$port${ConnectProtocol.WS_V2_PATH}") {
                    val hs = ConnectSecureChannel.performClientHandshake(
                        session = this,
                        clientId = "phone-1",
                        clientIdentity = clientIdentity,
                        expectedHostFingerprint = hostIdentity.fingerprint,
                    ) { transcript ->
                        ConnectV2AuthRequest(
                            kind = ConnectProtocol.AUTH_KIND_PAIR,
                            clientSignature = ConnectCrypto.signTranscript(
                                clientIdentity.privateKey,
                                transcript,
                                ConnectSecureChannel.LABEL_CLIENT_AUTH,
                            ),
                            mode = ConnectProtocol.PAIR_MODE_PIN,
                            pin = wrongPin,
                            clientName = "Pixel",
                            platform = "android",
                        )
                    }
                    assertFalse(hs.authResponse.ok)
                    assertEquals("invalid_pin", hs.authResponse.error)
                }
            }

            // 2b. Host fingerprint mismatch detected before sending secrets
            withTimeout(10_000L) {
                assertFailsWith<HostIdentityMismatchException> {
                    client.webSocket(urlString = "ws://127.0.0.1:$port${ConnectProtocol.WS_V2_PATH}") {
                        ConnectSecureChannel.performClientHandshake(
                            session = this,
                            clientId = "phone-1",
                            clientIdentity = clientIdentity,
                            expectedHostFingerprint = "a".repeat(64),
                        ) { transcript ->
                            ConnectV2AuthRequest(
                                kind = ConnectProtocol.AUTH_KIND_PAIR,
                                clientSignature = ConnectCrypto.signTranscript(
                                    clientIdentity.privateKey,
                                    transcript,
                                    ConnectSecureChannel.LABEL_CLIENT_AUTH,
                                ),
                                mode = ConnectProtocol.PAIR_MODE_PIN,
                                pin = initialPin,
                                clientName = "Pixel",
                                platform = "android",
                            )
                        }
                    }
                }
            }

            // 3. Correct PIN succeeds, persists pinned client, and auto-rotates PIN
            var issuedToken = ""
            withTimeout(10_000L) {
                client.webSocket(urlString = "ws://127.0.0.1:$port${ConnectProtocol.WS_V2_PATH}") {
                    val hs = ConnectSecureChannel.performClientHandshake(
                        session = this,
                        clientId = "phone-1",
                        clientIdentity = clientIdentity,
                        expectedHostFingerprint = hostIdentity.fingerprint,
                    ) { transcript ->
                        ConnectV2AuthRequest(
                            kind = ConnectProtocol.AUTH_KIND_PAIR,
                            clientSignature = ConnectCrypto.signTranscript(
                                clientIdentity.privateKey,
                                transcript,
                                ConnectSecureChannel.LABEL_CLIENT_AUTH,
                            ),
                            mode = ConnectProtocol.PAIR_MODE_PIN,
                            pin = initialPin,
                            clientName = "Pixel",
                            platform = "android",
                        )
                    }
                    assertTrue(hs.authResponse.ok)
                    issuedToken = hs.authResponse.token.orEmpty()
                    assertTrue(issuedToken.length >= 32)
                }
            }
            assertEquals(1, persisted.last().size)
            assertEquals(clientIdentity.fingerprint, persisted.last().first().identityFingerprint)
            assertNotEquals(initialPin, server.snapshot.value.pin)

            // 3b. Authenticated probe returns real playback state
            withTimeout(10_000L) {
                client.webSocket(urlString = "ws://127.0.0.1:$port${ConnectProtocol.WS_V2_PATH}") {
                    val hs = ConnectSecureChannel.performClientHandshake(
                        session = this,
                        clientId = "phone-1",
                        clientIdentity = clientIdentity,
                        expectedHostFingerprint = hostIdentity.fingerprint,
                    ) { transcript ->
                        ConnectV2AuthRequest(
                            kind = ConnectProtocol.AUTH_KIND_PROBE,
                            clientSignature = ConnectCrypto.signTranscript(
                                clientIdentity.privateKey,
                                transcript,
                                ConnectSecureChannel.LABEL_CLIENT_AUTH,
                            ),
                            tokenProof = ConnectCrypto.computeTokenProof(
                                issuedToken,
                                transcript,
                                ConnectSecureChannel.LABEL_TOKEN_PROOF,
                            ),
                        )
                    }
                    assertTrue(hs.authResponse.ok)
                    assertTrue(hs.authResponse.isPlaying)
                    assertEquals("Initial", hs.authResponse.activeTrackTitle)
                }
            }

            // 4. Encrypted WebSocket receives welcome, answers ping, executes controls, receives state broadcast
            withTimeout(10_000L) {
                client.webSocket(urlString = "ws://127.0.0.1:$port${ConnectProtocol.WS_V2_PATH}") {
                    val hs = ConnectSecureChannel.performClientHandshake(
                        session = this,
                        clientId = "phone-1",
                        clientIdentity = clientIdentity,
                        expectedHostFingerprint = hostIdentity.fingerprint,
                    ) { transcript ->
                        ConnectV2AuthRequest(
                            kind = ConnectProtocol.AUTH_KIND_AUTH,
                            clientSignature = ConnectCrypto.signTranscript(
                                clientIdentity.privateKey,
                                transcript,
                                ConnectSecureChannel.LABEL_CLIENT_AUTH,
                            ),
                            tokenProof = ConnectCrypto.computeTokenProof(
                                issuedToken,
                                transcript,
                                ConnectSecureChannel.LABEL_TOKEN_PROOF,
                            ),
                        )
                    }
                    assertTrue(hs.authResponse.ok)
                    val secure = hs.session

                    val welcomeRaw = secure.receiveEncrypted()!!
                    val welcome = json.decodeFromString<ConnectServerFrame>(welcomeRaw)
                    assertEquals(ConnectProtocol.FRAME_WELCOME, welcome.type)
                    assertEquals("abc12345678", welcome.state?.track?.videoId)
                    assertEquals(1, welcome.queue?.items?.size)

                    // Ping -> Pong
                    secure.sendEncrypted(json.encodeToString(ConnectClientFrame.ping(42L)))
                    val pong = json.decodeFromString<ConnectServerFrame>(secure.receiveEncrypted()!!)
                    assertEquals(ConnectProtocol.FRAME_PONG, pong.type)
                    assertEquals(42L, pong.clientMs)

                    // Send loadQueue + volume + sync
                    val newTrack = ConnectTrack(videoId = "xyz98765432", title = "Remote Song", artist = "Band", durationMs = 200_000L)
                    secure.sendEncrypted(
                        json.encodeToString(
                            ConnectClientFrame.control(
                                action = ConnectProtocol.ACTION_LOAD_QUEUE,
                                tracks = listOf(newTrack),
                                index = 0,
                                positionMs = 5_000L,
                                play = true,
                                repeatMode = ConnectProtocol.REPEAT_ALL,
                            ),
                        ),
                    )
                    secure.sendEncrypted(json.encodeToString(ConnectClientFrame.control(ConnectProtocol.ACTION_SET_VOLUME, volume = 0.45f)))
                    secure.sendEncrypted(json.encodeToString(ConnectClientFrame.sync()))

                    // Wait for queue + state frames triggered by sync
                    var sawNewTrack = false
                    repeat(5) {
                        val nextFrame = json.decodeFromString<ConnectServerFrame>(secure.receiveEncrypted()!!)
                        if (nextFrame.type == ConnectProtocol.FRAME_STATE && nextFrame.state?.track?.videoId == "xyz98765432") {
                            assertEquals(0.45f, nextFrame.state?.volume)
                            assertEquals(true, nextFrame.state?.isPlaying)
                            sawNewTrack = true
                            return@repeat
                        }
                    }
                    assertTrue(sawNewTrack, "Expected synced state for newly loaded track")
                }
            }
            assertTrue(delegate.actions.any { it.startsWith("loadQueue:1:0:5000:true") })
            assertTrue(delegate.actions.any { it == "volume:0.45" })

            // 5. Revoke clears client
            server.revokeClient("phone-1")
            assertNotNull(persisted.last())
            assertTrue(server.snapshot.value.pairedClients.isEmpty())
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun customPinPersistsAndAuthenticates() = runBlocking {
        val delegate = FakeDelegate()
        val savedPins = mutableListOf<String>()
        val hostIdentity = ConnectCrypto.IdentityKeyPair.generate()
        val clientIdentity = ConnectCrypto.IdentityKeyPair.generate()
        val server = DesktopConnectServer(
            deviceId = "test-pc-pin",
            initialDeviceName = "Custom Pin PC",
            appVersion = "1.10.2",
            preferredPort = 0,
            enableMdns = false,
            initialPin = "123456",
            onPinChanged = { savedPins += it },
            delegate = delegate,
            identity = hostIdentity,
            autoRotatePinOnPair = { false },
        )
        val client = HttpClient(CIO) {
            install(WebSockets)
        }
        try {
            server.start()
            val port = server.snapshot.value.port
            assertEquals("123456", server.snapshot.value.pin)

            // Reject invalid custom PIN (< 6 digits)
            assertTrue(server.setPin("1234").isFailure)
            assertEquals("123456", server.snapshot.value.pin)

            // Update to custom 6-digit PIN and verify callback + auth
            assertEquals("258014", server.setPin("258014").getOrThrow())
            assertEquals(listOf("258014"), savedPins)

            withTimeout(10_000L) {
                client.webSocket(urlString = "ws://127.0.0.1:$port${ConnectProtocol.WS_V2_PATH}") {
                    val hs = ConnectSecureChannel.performClientHandshake(
                        session = this,
                        clientId = "p2",
                        clientIdentity = clientIdentity,
                        expectedHostFingerprint = hostIdentity.fingerprint,
                    ) { transcript ->
                        ConnectV2AuthRequest(
                            kind = ConnectProtocol.AUTH_KIND_PAIR,
                            clientSignature = ConnectCrypto.signTranscript(
                                clientIdentity.privateKey,
                                transcript,
                                ConnectSecureChannel.LABEL_CLIENT_AUTH,
                            ),
                            mode = ConnectProtocol.PAIR_MODE_PIN,
                            pin = "123456",
                            clientName = "Phone",
                            platform = "android",
                        )
                    }
                    assertFalse(hs.authResponse.ok)
                    assertEquals("invalid_pin", hs.authResponse.error)
                }
            }

            withTimeout(10_000L) {
                client.webSocket(urlString = "ws://127.0.0.1:$port${ConnectProtocol.WS_V2_PATH}") {
                    val hs = ConnectSecureChannel.performClientHandshake(
                        session = this,
                        clientId = "p2",
                        clientIdentity = clientIdentity,
                        expectedHostFingerprint = hostIdentity.fingerprint,
                    ) { transcript ->
                        ConnectV2AuthRequest(
                            kind = ConnectProtocol.AUTH_KIND_PAIR,
                            clientSignature = ConnectCrypto.signTranscript(
                                clientIdentity.privateKey,
                                transcript,
                                ConnectSecureChannel.LABEL_CLIENT_AUTH,
                            ),
                            mode = ConnectProtocol.PAIR_MODE_PIN,
                            pin = "258014",
                            clientName = "Phone",
                            platform = "android",
                        )
                    }
                    assertTrue(hs.authResponse.ok)
                }
            }
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun desktopSecretStoreEncryptsAndRoundTrips() {
        val tempDir = Files.createTempDirectory("bitchord-secret-test")
        try {
            val store = ConnectSecretStore(tempDir)
            store.putString("connect_pairing_pin", "654321")
            assertEquals("654321", store.getString("connect_pairing_pin"))
            val rawOnDisk = Files.readAllBytes(tempDir.resolve("connect_pairing_pin.sec"))
            assertFalse(String(rawOnDisk).contains("654321"), "Secret must not be stored in plaintext on disk")
            store.remove("connect_pairing_pin")
            assertNull(store.getString("connect_pairing_pin"))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun firewalldZoneSanitizerBlocksShellInjection() {
        assertEquals("home", PlatformCrossControlDiagnostics.sanitizeFirewalldZone("home"))
        assertEquals("FedoraWorkstation", PlatformCrossControlDiagnostics.sanitizeFirewalldZone("FedoraWorkstation"))
        assertEquals("public", PlatformCrossControlDiagnostics.sanitizeFirewalldZone("home; rm -rf /"))
        assertEquals("public", PlatformCrossControlDiagnostics.sanitizeFirewalldZone("\$(id)"))
        assertEquals("public", PlatformCrossControlDiagnostics.sanitizeFirewalldZone(null))
    }
}
