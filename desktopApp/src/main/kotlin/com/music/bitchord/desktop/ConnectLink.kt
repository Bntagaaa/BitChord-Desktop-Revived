package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectCrypto
import com.music.bitchord.data.connect.ConnectHandshakeFrame
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectSessionMessage
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readReason
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal data class ConnectOwnIdentity(
    val id: String,
    val name: String,
    val platform: String,
    val form: String,
    val app: String,
)

internal sealed class ConnectHandshakeError(message: String) : Exception(message) {
    class Unreachable(detail: String) : ConnectHandshakeError("Could not reach phone: $detail")
    class Timeout : ConnectHandshakeError("Connection timed out")
    class Protocol(detail: String) : ConnectHandshakeError("Protocol error: $detail")
    class Version(detail: String) : ConnectHandshakeError(detail)
    class Unpaired : ConnectHandshakeError("Phone no longer holds this pairing")
    class Declined : ConnectHandshakeError("Pairing declined on phone")
    class Busy : ConnectHandshakeError("Phone is already pairing with another device")
    class Closed(reason: String) : ConnectHandshakeError("Connection closed ($reason)")
    class Cancelled : ConnectHandshakeError("Pairing cancelled")
}

internal class ConnectGreeting(
    val ws: DefaultClientWebSocketSession,
    val hello: ConnectHandshakeFrame.Hello,
    val clientNonce: ByteArray,
    val serverNonce: ByteArray,
) {
    suspend fun closeQuietly() {
        runCatching { ws.close(CloseReason(CloseReason.Codes.NORMAL, "")) }
    }
}

internal sealed interface ConnectLinkIncoming {
    data class Message(val message: ConnectSessionMessage) : ConnectLinkIncoming
    data object Closed : ConnectLinkIncoming
}

/**
 * Handle to one live, AES-256-GCM sealed session with a BitChord Android phone.
 */
internal class ConnectLinkHandle(
    val sessionId: Long,
    val peer: ConnectHandshakeFrame.Hello,
    private val outbox: Channel<ConnectSessionMessage>,
    private val activateSignal: CompletableDeferred<Unit>,
    private val job: Job,
    private val ws: DefaultClientWebSocketSession,
) {
    private val closed = AtomicBoolean(false)

    fun send(msg: ConnectSessionMessage): Boolean {
        if (closed.get()) return false
        return outbox.trySend(msg).isSuccess
    }

    /** Releases the session loop after the manager registers this handle. */
    fun activate() {
        activateSignal.complete(Unit)
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        activateSignal.cancel()
        outbox.close()
        job.cancel()
    }

    suspend fun closeAsync() {
        close()
        runCatching { ws.close(CloseReason(CloseReason.Codes.NORMAL, "local close")) }
    }
}

/**
 * One WebSocket session to a BitChord Android v1.11+ phone (desktop dials, phone listens).
 *
 * Mirrors `bitchord-rust/src/connect/link.rs`:
 * 1. [greet]: open `ws://<host>:<port>/connect`, send cleartext `hello`, read phone's `hello`.
 * 2. [resume]: for paired phones, derive session keys, exchange sealed `ready`.
 * 3. [pair]: for new phones, run ephemeral P-256 ECDH, surface 6-digit code via [onCode],
 *    wait up to 95s for phone's sealed `ready`, then reply with our sealed `ready`.
 */
internal object ConnectLink {
    private val wire = ConnectProtocol.wireJson
    private val b64Enc = Base64.getEncoder()
    private val b64Dec = Base64.getDecoder()

    val httpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            expectSuccess = false
            install(WebSockets)
            engine {
                config {
                    connectTimeout(5, TimeUnit.SECONDS)
                    readTimeout(0, TimeUnit.SECONDS)
                    writeTimeout(10, TimeUnit.SECONDS)
                    pingInterval(15, TimeUnit.SECONDS)
                }
            }
        }
    }

    internal fun wsUrl(host: String, port: Int): String =
        if (host.contains(':') && !host.startsWith('[')) {
            "ws://[$host]:$port${ConnectProtocol.WS_PATH}"
        } else {
            "ws://$host:$port${ConnectProtocol.WS_PATH}"
        }

    private suspend fun nextFrame(ws: DefaultClientWebSocketSession, waitMs: Long): Frame {
        return try {
            withTimeout(waitMs) {
                while (true) {
                    val frame = ws.incoming.receiveCatching().getOrNull()
                        ?: throw ConnectHandshakeError.Closed("eof")
                    when (frame) {
                        is Frame.Ping -> runCatching { ws.send(Frame.Pong(frame.readBytes())) }
                        is Frame.Pong -> Unit
                        is Frame.Close -> {
                            val reason = frame.readReason()?.message?.takeIf { it.isNotBlank() } ?: "closed"
                            throw ConnectHandshakeError.Closed(reason)
                        }
                        else -> return@withTimeout frame
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                throw ConnectHandshakeError.Closed("eof")
            }
        } catch (e: ConnectHandshakeError) {
            throw e
        } catch (e: CancellationException) {
            if (e is kotlinx.coroutines.TimeoutCancellationException) {
                throw ConnectHandshakeError.Timeout()
            }
            throw e
        } catch (e: Exception) {
            throw ConnectHandshakeError.Closed(e.message ?: "io error")
        }
    }

    private fun mapError(code: String, message: String?): ConnectHandshakeError = when (code) {
        "version" -> ConnectHandshakeError.Version(message ?: "Unsupported Connect version")
        "unpaired" -> ConnectHandshakeError.Unpaired()
        "declined" -> ConnectHandshakeError.Declined()
        "busy" -> ConnectHandshakeError.Busy()
        else -> ConnectHandshakeError.Protocol(message ?: code)
    }

    private fun failFromFrame(frame: Frame): ConnectHandshakeError {
        if (frame is Frame.Text) {
            val parsed = runCatching {
                wire.decodeFromString<ConnectHandshakeFrame>(frame.readText())
            }.getOrNull()
            if (parsed is ConnectHandshakeFrame.Error) {
                return mapError(parsed.code, parsed.message)
            }
        }
        return ConnectHandshakeError.Protocol("unexpected handshake frame")
    }

    /** Dials the phone, sends `hello`, and reads its `hello` back. */
    suspend fun greet(
        host: String,
        port: Int,
        own: ConnectOwnIdentity,
        waitMs: Long = 3_500L,
        client: HttpClient = httpClient,
    ): ConnectGreeting {
        val url = wsUrl(host, port)
        val ws = try {
            withTimeout(waitMs) { client.webSocketSession(urlString = url) }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw ConnectHandshakeError.Unreachable("timed out")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ConnectHandshakeError.Unreachable(e.message ?: "connect failed")
        }

        try {
            val clientNonce = ConnectCrypto.nonce()
            val hello: ConnectHandshakeFrame = ConnectHandshakeFrame.Hello(
                v = ConnectProtocol.VERSION,
                id = own.id,
                name = own.name,
                platform = own.platform,
                form = own.form,
                app = own.app,
                nonce = b64Enc.encodeToString(clientNonce),
                known = null,
            )
            ws.send(Frame.Text(wire.encodeToString(hello)))

            val frame = nextFrame(ws, waitMs)
            val back = when (frame) {
                is Frame.Text -> when (
                    val parsed = runCatching { wire.decodeFromString<ConnectHandshakeFrame>(frame.readText()) }.getOrNull()
                ) {
                    is ConnectHandshakeFrame.Hello -> parsed
                    is ConnectHandshakeFrame.Error -> throw mapError(parsed.code, parsed.message)
                    else -> throw ConnectHandshakeError.Protocol("expected hello")
                }
                else -> throw failFromFrame(frame)
            }

            if (back.v != ConnectProtocol.VERSION) {
                throw ConnectHandshakeError.Version("The phone speaks Connect v${back.v}")
            }

            val serverNonce = runCatching { b64Dec.decode(back.nonce) }.getOrNull()
                ?: throw ConnectHandshakeError.Protocol("invalid server nonce base64")
            if (serverNonce.size != ConnectCrypto.NONCE_BYTES) {
                throw ConnectHandshakeError.Protocol("invalid server nonce length")
            }

            return ConnectGreeting(ws, back, clientNonce, serverNonce)
        } catch (e: Exception) {
            runCatching { ws.close() }
            throw e
        }
    }

    /** Resumes a session with an already-paired phone using its stored 32-byte pairing key. */
    suspend fun resume(
        greeting: ConnectGreeting,
        key: ByteArray,
        own: ConnectOwnIdentity,
        sessionId: Long,
        scope: CoroutineScope,
        onIncoming: (peerId: String, sessionId: Long, incoming: ConnectLinkIncoming) -> Unit,
    ): ConnectLinkHandle {
        val ws = greeting.ws
        val hello = greeting.hello
        if (hello.known != true) {
            greeting.closeQuietly()
            throw ConnectHandshakeError.Unpaired()
        }

        try {
            val (c2s, s2c) = ConnectCrypto.sessionKeys(key, greeting.clientNonce, greeting.serverNonce)
            val channel = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)

            val readyBytes = wire.encodeToString<ConnectSessionMessage>(
                ConnectSessionMessage.Ready(name = own.name),
            ).toByteArray(StandardCharsets.UTF_8)
            ws.send(Frame.Binary(true, channel.sender.seal(readyBytes)))

            val frame = nextFrame(ws, 5_000L)
            val bytes = when (frame) {
                is Frame.Binary -> frame.readBytes()
                else -> throw failFromFrame(frame)
            }
            val plain = channel.receiver.open(bytes) ?: throw ConnectHandshakeError.Unpaired()
            val msg = runCatching {
                wire.decodeFromString<ConnectSessionMessage>(String(plain, StandardCharsets.UTF_8))
            }.getOrNull()
            if (msg !is ConnectSessionMessage.Ready) {
                throw ConnectHandshakeError.Unpaired()
            }

            return spawnSession(ws, channel.sender, channel.receiver, hello, sessionId, scope, onIncoming)
        } catch (e: Exception) {
            greeting.closeQuietly()
            throw e
        }
    }

    /** Runs the ephemeral P-256 ECDH pairing flow with a new phone, returning `(LinkHandle, pairingKey)`. */
    suspend fun pair(
        greeting: ConnectGreeting,
        own: ConnectOwnIdentity,
        sessionId: Long,
        scope: CoroutineScope,
        onCode: (String) -> Unit,
        onIncoming: (peerId: String, sessionId: Long, incoming: ConnectLinkIncoming) -> Unit,
    ): Pair<ConnectLinkHandle, ByteArray> {
        val ws = greeting.ws
        val hello = greeting.hello

        try {
            val mine = ConnectCrypto.P256KeyPair.generate()
            val offer: ConnectHandshakeFrame = ConnectHandshakeFrame.PairOffer(
                pubKey = b64Enc.encodeToString(mine.pubBytes),
            )
            ws.send(Frame.Text(wire.encodeToString(offer)))

            val offered = nextFrame(ws, 5_000L)
            val peerPubB64 = when (offered) {
                is Frame.Text -> when (
                    val parsed = runCatching { wire.decodeFromString<ConnectHandshakeFrame>(offered.readText()) }.getOrNull()
                ) {
                    is ConnectHandshakeFrame.PairOffer -> parsed.pubKey
                    is ConnectHandshakeFrame.Error -> throw mapError(parsed.code, parsed.message)
                    else -> throw ConnectHandshakeError.Protocol("expected pair offer")
                }
                else -> throw failFromFrame(offered)
            }

            val serverPub = runCatching { b64Dec.decode(peerPubB64) }.getOrNull()
                ?: throw ConnectHandshakeError.Protocol("invalid peer public key base64")
            val shared = runCatching { mine.agree(serverPub) }.getOrElse {
                throw ConnectHandshakeError.Protocol(it.message ?: "ECDH failed")
            }
            val script = ConnectCrypto.transcript(
                clientId = own.id,
                serverId = hello.id,
                clientNonce = greeting.clientNonce,
                serverNonce = greeting.serverNonce,
                clientPub = mine.pubBytes,
                serverPub = serverPub,
            )
            onCode(ConnectCrypto.pairingCode(shared, script))

            // Phone gives the user 90 seconds to compare codes and tap Accept.
            val decided = try {
                nextFrame(ws, 95_000L)
            } catch (e: CancellationException) {
                throw ConnectHandshakeError.Cancelled()
            }
            val bytes = when (decided) {
                is Frame.Binary -> decided.readBytes()
                else -> throw failFromFrame(decided)
            }

            val key = ConnectCrypto.pairingKey(shared, script)
            val (c2s, s2c) = ConnectCrypto.sessionKeys(key, greeting.clientNonce, greeting.serverNonce)
            val channel = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)

            val plain = channel.receiver.open(bytes)
                ?: throw ConnectHandshakeError.Protocol("failed to open phone's ready frame")
            val msg = runCatching {
                wire.decodeFromString<ConnectSessionMessage>(String(plain, StandardCharsets.UTF_8))
            }.getOrNull()
            if (msg !is ConnectSessionMessage.Ready) {
                throw ConnectHandshakeError.Protocol("expected ready after pairing")
            }

            val readyBytes = wire.encodeToString<ConnectSessionMessage>(
                ConnectSessionMessage.Ready(name = own.name),
            ).toByteArray(StandardCharsets.UTF_8)
            ws.send(Frame.Binary(true, channel.sender.seal(readyBytes)))

            val handle = spawnSession(ws, channel.sender, channel.receiver, hello, sessionId, scope, onIncoming)
            return handle to key
        } catch (e: Exception) {
            greeting.closeQuietly()
            throw e
        }
    }

    private fun spawnSession(
        ws: DefaultClientWebSocketSession,
        sender: ConnectCrypto.ChannelSender,
        receiver: ConnectCrypto.ChannelReceiver,
        peer: ConnectHandshakeFrame.Hello,
        sessionId: Long,
        scope: CoroutineScope,
        onIncoming: (peerId: String, sessionId: Long, incoming: ConnectLinkIncoming) -> Unit,
    ): ConnectLinkHandle {
        val outbox = Channel<ConnectSessionMessage>(capacity = Channel.UNLIMITED)
        val activateSignal = CompletableDeferred<Unit>()
        val peerId = peer.id

        val job = scope.launch(Dispatchers.IO) {
            try {
                activateSignal.await()
            } catch (_: CancellationException) {
                runCatching { ws.close() }
                return@launch
            }

            val writer = launch {
                try {
                    for (msg in outbox) {
                        val plain = wire.encodeToString(msg).toByteArray(StandardCharsets.UTF_8)
                        val sealed = sender.seal(plain)
                        withTimeout(10_000L) {
                            ws.send(Frame.Binary(true, sealed))
                        }
                    }
                } catch (_: Exception) {
                    runCatching { ws.close() }
                }
            }

            try {
                for (frame in ws.incoming) {
                    when (frame) {
                        is Frame.Binary -> {
                            val plain = receiver.open(frame.readBytes()) ?: continue
                            val msg = runCatching {
                                wire.decodeFromString<ConnectSessionMessage>(String(plain, StandardCharsets.UTF_8))
                            }.getOrNull() ?: continue
                            if (msg is ConnectSessionMessage.Ping) {
                                outbox.trySend(ConnectSessionMessage.Pong(at = msg.at))
                                continue
                            }
                            onIncoming(peerId, sessionId, ConnectLinkIncoming.Message(msg))
                        }
                        is Frame.Ping -> {
                            runCatching {
                                withTimeout(10_000L) { ws.send(Frame.Pong(frame.readBytes())) }
                            }
                        }
                        is Frame.Close -> break
                        else -> Unit
                    }
                }
            } catch (_: Exception) {
                // Connection closed or failed.
            } finally {
                writer.cancel()
                outbox.close()
                runCatching { ws.close() }
                onIncoming(peerId, sessionId, ConnectLinkIncoming.Closed)
            }
        }

        return ConnectLinkHandle(
            sessionId = sessionId,
            peer = peer,
            outbox = outbox,
            activateSignal = activateSignal,
            job = job,
            ws = ws,
        )
    }
}
