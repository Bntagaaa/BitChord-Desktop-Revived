package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.model.Song
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ConnectDiscoveryTest {
    private fun encodeDnsName(name: String): ByteArray {
        val out = ByteArrayOutputStream()
        for (label in name.split('.')) {
            if (label.isEmpty()) continue
            val b = label.toByteArray(StandardCharsets.UTF_8)
            out.write(b.size)
            out.write(b)
        }
        out.write(0)
        return out.toByteArray()
    }

    private fun pushRr(buf: ByteArrayOutputStream, name: String, rtype: Int, rdata: ByteArray) {
        buf.write(encodeDnsName(name))
        buf.write((rtype shr 8) and 0xff)
        buf.write(rtype and 0xff)
        buf.write(0)
        buf.write(1) // IN
        buf.write(byteArrayOf(0, 0, 0, 120)) // TTL
        buf.write((rdata.size shr 8) and 0xff)
        buf.write(rdata.size and 0xff)
        buf.write(rdata)
    }

    @Test
    fun encodesUnicastPtrQuery() {
        val q = ConnectDiscovery.encodeQuery(ConnectProtocol.SERVICE_FQDN)
        assertEquals(1, ((q[4].toInt() and 0xff) shl 8) or (q[5].toInt() and 0xff))
        val tail = q.copyOfRange(q.size - 4, q.size)
        val qtype = ((tail[0].toInt() and 0xff) shl 8) or (tail[1].toInt() and 0xff)
        val qclass = ((tail[2].toInt() and 0xff) shl 8) or (tail[3].toInt() and 0xff)
        assertEquals(12, qtype) // PTR
        assertEquals(0x8001, qclass) // QU | IN
    }

    @Test
    fun parsesMdnsResponseRecords() {
        val instance = "Pixel 9._bitchord._tcp.local"
        val target = "pixel9.local"
        val packet = ByteArrayOutputStream()
        // Header: flags = 0x8400 (response), ancount = 4
        packet.write(byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 0, 0, 4, 0, 0, 0, 0))
        // PTR
        pushRr(packet, "_bitchord._tcp.local", 12, encodeDnsName(instance))
        // SRV: priority=0, weight=0, port=47231, target
        val srv = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, 0))
            write((47231 shr 8) and 0xff)
            write(47231 and 0xff)
            write(encodeDnsName(target))
        }.toByteArray()
        pushRr(packet, instance, 33, srv)
        // A: 192.168.1.42
        pushRr(packet, target, 1, byteArrayOf(192.toByte(), 168.toByte(), 1, 42))
        // TXT: id=phone-abc123
        val txtEntry = "id=phone-abc123".toByteArray(StandardCharsets.UTF_8)
        val txt = ByteArrayOutputStream().apply {
            write(txtEntry.size)
            write(txtEntry)
        }.toByteArray()
        pushRr(packet, instance, 16, txt)

        val found = ConnectDiscovery.parseResponse(packet.toByteArray(), "192.168.1.99")
        assertEquals(1, found.size)
        assertEquals("phone-abc123", found[0].id)
        assertEquals("Pixel 9", found[0].name)
        assertEquals("192.168.1.42", found[0].host)
        assertEquals(47231, found[0].port)
        assertEquals(ConnectFoundVia.MDNS, found[0].via)
    }

    @Test
    fun parsesWindowsAndLinuxGatewayTables() {
        val win = """
            Active Routes:
            Network Destination        Netmask          Gateway       Interface  Metric
                      0.0.0.0          0.0.0.0    192.168.43.1   192.168.43.55     35
        """.trimIndent()
        assertEquals(listOf("192.168.43.1"), ConnectDiscovery.parseGatewayTable(win, isWindows = true))

        val linux = "default via 10.42.0.1 dev wlan0 proto dhcp metric 600\n"
        assertEquals(listOf("10.42.0.1"), ConnectDiscovery.parseGatewayTable(linux, isWindows = false))
    }

    @Test
    fun songAndConnectTrackRoundTrip() {
        val song = Song(
            videoId = "dQw4w9WgXcQ",
            title = "Never Gonna Give You Up",
            artist = "Rick Astley",
            albumName = "Whenever You Need Somebody",
            thumbnailUrl = "https://example.com/thumb.jpg",
            durationText = "3:33",
            isVideo = true,
        )
        val wire = song.toConnectTrack()
        assertEquals("dQw4w9WgXcQ", wire.id)
        assertEquals(213_000L, wire.durationMs)
        assertTrue(wire.video)

        val back = wire.toDesktopConnectSong()
        assertEquals(song.videoId, back.videoId)
        assertEquals(song.title, back.title)
        assertEquals(song.artist, back.artist)
        assertEquals("3:33", back.durationText)
        assertTrue(back.isVideo)
    }

    @Test
    fun portableLoadWindowHandlesNonPortablePrefixAndDeepSelection() {
        val tracks = (0 until 600).map { i ->
            val id = if (i == 0 || i == 1) "local:$i" else "vid_%07d".format(i)
            ConnectTrack(id = id, title = "Track $i")
        }
        // Selection after non-portable prefix maps to exact portable track.
        val early = assertNotNull(PhoneConnectController.buildPortableLoadWindow(tracks, selectedIndex = 3, maxTracks = 500))
        assertTrue(early.matchedSelected)
        assertEquals(500, early.tracks.size)
        assertEquals("vid_0000003", early.tracks[early.index].id)

        // Selection beyond index 500 is preserved inside a 500-track window.
        val deep = assertNotNull(PhoneConnectController.buildPortableLoadWindow(tracks, selectedIndex = 550, maxTracks = 500))
        assertTrue(deep.matchedSelected)
        assertEquals(500, deep.tracks.size)
        assertEquals("vid_0000550", deep.tracks[deep.index].id)

        // Non-portable selected track marks matchedSelected = false.
        val localSel = assertNotNull(PhoneConnectController.buildPortableLoadWindow(tracks, selectedIndex = 0, maxTracks = 500))
        assertFalse(localSel.matchedSelected)
        assertEquals(0, localSel.index)
        assertEquals("vid_0000002", localSel.tracks[0].id)
    }

    @Test
    fun malformedDnsHugeRecordCountStopsImmediately() {
        // Advertises 65535 answers + 65535 authority + 65535 additional but truncates immediately.
        val malformed = byteArrayOf(
            0, 0, 0x84.toByte(), 0,
            0, 0,
            0xff.toByte(), 0xff.toByte(),
            0xff.toByte(), 0xff.toByte(),
            0xff.toByte(), 0xff.toByte(),
            3, 'b'.code.toByte(), 'a'.code.toByte(), 'd'.code.toByte(), 0,
        )
        val found = ConnectDiscovery.parseResponse(malformed, "192.168.1.1")
        assertTrue(found.isEmpty())
    }
}
