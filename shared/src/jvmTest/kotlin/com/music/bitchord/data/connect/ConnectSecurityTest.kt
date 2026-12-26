package com.music.bitchord.data.connect

import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConnectSecurityTest {
    private fun hexDecode(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private fun hexEncode(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    /**
     * Exact shared test vector from BitChord Android (`ConnectCryptoTest`),
     * BitChord PC (`crypto.test.ts`), and BitChord Rust (`src/connect/crypto.rs`).
     */
    @Test
    fun matchesAndroidAndRustVector() {
        val client = ConnectCrypto.P256KeyPair.fromRawPrivate(ByteArray(32) { 0x11 })
        val server = ConnectCrypto.P256KeyPair.fromRawPrivate(ByteArray(32) { 0x22 })
        val clientNonce = hexDecode("000102030405060708090a0b0c0d0e0f")
        val serverNonce = hexDecode("101112131415161718191a1b1c1d1e1f")

        assertEquals(
            "040217e617f0b6443928278f96999e69a23a4f2c152bdf6d6cdf66e5b80282d4ed194a7debcb97712d2dda3ca85aa8765a56f45fc758599652f2897c65306e5794",
            hexEncode(client.pubBytes),
        )

        val shared = client.agree(server.pubBytes)
        assertContentEquals(shared, server.agree(client.pubBytes))
        assertEquals(
            "ccfc261f58193c98ca4ad4a53bbac6f0ee29bc4d48438090446908622ca79af6",
            hexEncode(shared),
        )

        val script = ConnectCrypto.transcript(
            clientId = "pc-1",
            serverId = "phone-1",
            clientNonce = clientNonce,
            serverNonce = serverNonce,
            clientPub = client.pubBytes,
            serverPub = server.pubBytes,
        )
        assertEquals(
            "917f3df64a233368e3e6fd15c9a0299a88097a7e5f5c85373af37c212eb2cecd",
            hexEncode(script),
        )
        assertEquals("015679", ConnectCrypto.pairingCode(shared, script))

        val key = ConnectCrypto.pairingKey(shared, script)
        assertEquals(
            "4395c41fe2edb50476682d294cc441beb83c3721cb756b86afe3a516db84d6bb",
            hexEncode(key),
        )

        val (c2s, s2c) = ConnectCrypto.sessionKeys(key, clientNonce, serverNonce)
        assertEquals(
            "5a1cc364da8fec0cff7e5e1e14bab99412c950ea5b07f52ebad3144feed8c4cd",
            hexEncode(c2s),
        )
        assertEquals(
            "5e0773202f352971f0ee9669dadf26d312e69dcb487e563f048af3bf45471565",
            hexEncode(s2c),
        )

        val pc = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)
        val readyPlain = """{"t":"ready"}""".toByteArray(StandardCharsets.UTF_8)
        val frame = pc.seal(readyPlain)
        assertEquals(
            "0000000000000001127adc3851297a36a8a24bdb9988b8f379cba30a0503bff86b86cd81b0",
            hexEncode(frame),
        )

        val phone = ConnectCrypto.Channel(sendKey = s2c, receiveKey = c2s)
        assertContentEquals(readyPlain, phone.open(frame))
        // Replay rejected.
        assertNull(phone.open(frame))
    }

    @Test
    fun ephemeralEcdhAndTamperProtectionWork() {
        val a = ConnectCrypto.P256KeyPair.generate()
        val b = ConnectCrypto.P256KeyPair.generate()
        assertEquals(65, a.pubBytes.size)
        assertEquals(0x04.toByte(), a.pubBytes[0])
        assertContentEquals(a.agree(b.pubBytes), b.agree(a.pubBytes))

        val key = ConnectCrypto.randomBytes(32)
        val n1 = ConnectCrypto.nonce()
        val n2 = ConnectCrypto.nonce()
        val (c2s, s2c) = ConnectCrypto.sessionKeys(key, n1, n2)
        assertNotEquals(hexEncode(c2s), hexEncode(s2c))

        val sender = ConnectCrypto.ChannelSender(c2s)
        val receiver = ConnectCrypto.ChannelReceiver(c2s)

        val f1 = sender.seal("first".toByteArray())
        val f2 = sender.seal("second".toByteArray())

        // Tampered ciphertext rejected.
        val tampered = f1.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 0xff).toByte() }
        assertNull(receiver.open(tampered))

        // Valid frames open in order, out-of-order/replay rejected.
        assertEquals("second", String(receiver.open(f2)!!))
        assertNull(receiver.open(f1)) // counter 1 <= 2 rejected
        assertNull(receiver.open(ByteArray(10))) // truncated rejected

        val id = ConnectCrypto.randomId()
        assertEquals(24, id.length)
        assertTrue(id.all { it in '0'..'9' || it in 'a'..'f' })
    }
}
