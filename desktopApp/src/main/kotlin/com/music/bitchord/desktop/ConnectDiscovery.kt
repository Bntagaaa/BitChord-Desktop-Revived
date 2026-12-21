package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets

internal enum class ConnectFoundVia {
    MDNS,
    GATEWAY,
    REMEMBERED,
    MANUAL,
}

internal data class ConnectFoundPhone(
    val id: String?,
    val name: String?,
    val host: String,
    val port: Int,
    val via: ConnectFoundVia,
)

/**
 * Finding BitChord Android v1.11+ phones on local networks without opening any inbound server port.
 *
 * Mirrors `bitchord-rust/src/connect/discovery.rs`:
 * - **One-shot unicast mDNS** (RFC 6762 §6.7 QU bit): sends PTR queries for `_bitchord._tcp.local`
 *   from an ephemeral UDP port on every IPv4 interface so responses arrive unicast straight back
 *   without conflicting with Windows' port 5353 responder or triggering inbound firewall blocks.
 * - **Default gateways:** on a phone hotspot or USB tether, the phone *is* the default gateway
 *   and mDNS is often blocked, so OS default gateways plus each subnet's `.1` are dial candidates.
 */
internal object ConnectDiscovery {
    private val MDNS_GROUP: InetAddress = InetAddress.getByName("224.0.0.251")
    private const val MDNS_PORT = 5353

    private const val TYPE_A = 1
    private const val TYPE_PTR = 12
    private const val TYPE_TXT = 16
    private const val TYPE_SRV = 33
    private const val UNICAST_RESPONSE = 0x8000

    /** Non-loopback, non-link-local IPv4 addresses on this computer. */
    fun ipv4Interfaces(): List<Inet4Address> {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<Inet4Address>()
        val ifaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return out
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            val usable = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
            if (!usable) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr !is Inet4Address) continue
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress) continue
                val ip = addr.hostAddress ?: continue
                if (seen.add(ip)) out.add(addr)
            }
        }
        return out
    }

    /** Short fingerprint of active IPv4 interfaces to detect Wi-Fi / hotspot / VPN changes. */
    fun networkSignature(): String =
        ipv4Interfaces().mapNotNull { it.hostAddress }.sorted().joinToString(",")

    /** Queries `_bitchord._tcp.local` across every IPv4 interface and collects replies within [waitMs]. */
    suspend fun browse(waitMs: Long = 1500L): List<ConnectFoundPhone> = coroutineScope {
        val ifaces = ipv4Interfaces()
        if (ifaces.isEmpty()) return@coroutineScope emptyList()
        val query = encodeQuery(ConnectProtocol.SERVICE_FQDN)
        val perInterface = ifaces.map { addr ->
            async(Dispatchers.IO) { browseInterface(addr, query, waitMs) }
        }.awaitAll()

        val found = LinkedHashMap<String, ConnectFoundPhone>()
        for (entries in perInterface) {
            for (entry in entries) {
                val key = entry.id ?: "${entry.host}:${entry.port}"
                found.putIfAbsent(key, entry)
            }
        }
        found.values.toList()
    }

    private fun browseInterface(addr: Inet4Address, query: ByteArray, waitMs: Long): List<ConnectFoundPhone> {
        val out = ArrayList<ConnectFoundPhone>()
        val socket = runCatching { DatagramSocket(InetSocketAddress(addr, 0)) }.getOrNull() ?: return out
        try {
            val dest = InetSocketAddress(MDNS_GROUP, MDNS_PORT)
            val sendPacket = DatagramPacket(query, query.size, dest)
            socket.send(sendPacket)

            val deadline = System.nanoTime() + waitMs * 1_000_000L
            val resendAt = System.nanoTime() + 300_000_000L
            var resent = false
            val buf = ByteArray(4096)

            while (true) {
                val now = System.nanoTime()
                if (now >= deadline) break
                val nextWake = if (!resent && resendAt < deadline) resendAt else deadline
                val remainingMs = ((nextWake - now) / 1_000_000L).coerceAtLeast(1L).toInt()
                socket.soTimeout = remainingMs
                val recv = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(recv)
                    val fromIp = recv.address?.hostAddress.orEmpty()
                    out.addAll(parseResponse(buf.copyOf(recv.length), fromIp))
                } catch (_: SocketTimeoutException) {
                    if (!resent && System.nanoTime() < deadline) {
                        resent = true
                        runCatching { socket.send(sendPacket) }
                    } else {
                        break
                    }
                }
            }
        } catch (_: Exception) {
            // Best-effort discovery on this interface.
        } finally {
            runCatching { socket.close() }
        }
        return out
    }

    /** Default gateways from the OS routing table plus each local IPv4 subnet's `.1`. */
    suspend fun gateways(): List<String> = withContext(Dispatchers.IO) {
        val table = readRouteTable().orEmpty()
        val ifaces = ipv4Interfaces()
        val own = ifaces.mapNotNull { it.hostAddress }.toHashSet()
        val seen = LinkedHashSet<String>()
        val out = ArrayList<String>()

        for (ip in parseGatewayTable(table)) {
            if (ip !in own && isValidGatewayIp(ip) && seen.add(ip)) {
                out.add(ip)
            }
        }
        for (addr in ifaces) {
            val oct = addr.address
            if (oct.size == 4) {
                val dot1 = "${oct[0].toInt() and 0xff}.${oct[1].toInt() and 0xff}.${oct[2].toInt() and 0xff}.1"
                if (dot1 !in own && isValidGatewayIp(dot1) && seen.add(dot1)) {
                    out.add(dot1)
                }
            }
        }
        out
    }

    internal fun isValidGatewayIp(ip: String): Boolean {
        val parts = ip.split('.')
        if (parts.size != 4) return false
        val nums = parts.map { it.toIntOrNull() ?: return false }
        if (nums.any { it !in 0..255 }) return false
        val first = nums[0]
        return first != 0 && first != 127 && first != 255
    }

    private fun readRouteTable(): String? {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val cmd = when {
            os.contains("win") -> listOf("route", "print", "-4", "0.0.0.0")
            os.contains("mac") -> listOf("netstat", "-rn", "-f", "inet")
            else -> listOf("ip", "-4", "route", "show", "default")
        }
        return runCatching {
            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val text = proc.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            if (proc.waitFor() == 0) text else null
        }.getOrNull()
    }

    internal fun parseGatewayTable(table: String, isWindows: Boolean = DesktopPlatform.isWindows): List<String> {
        val out = ArrayList<String>()
        for (line in table.lineSequence()) {
            val cols = line.trim().split(Regex("\\s+"))
            if (isWindows) {
                if (cols.size >= 3 && cols[0] == "0.0.0.0" && cols[1] == "0.0.0.0") {
                    out.add(cols[2])
                }
            } else {
                if (cols.size >= 3 && cols[0] == "default" && cols[1] == "via") {
                    out.add(cols[2])
                } else if (cols.size >= 2 && cols[0] == "default") {
                    out.add(cols[1])
                }
            }
        }
        return out
    }

    // ---- Minimal DNS wire codec for one-shot mDNS ----

    private fun encodeName(name: String): ByteArray {
        val out = ByteArrayOutputStream()
        for (label in name.split('.')) {
            if (label.isEmpty()) continue
            val bytes = label.toByteArray(StandardCharsets.UTF_8)
            val len = minOf(bytes.size, 63)
            out.write(len)
            out.write(bytes, 0, len)
        }
        out.write(0)
        return out.toByteArray()
    }

    internal fun encodeQuery(name: String): ByteArray {
        val out = ByteArrayOutputStream()
        val header = ByteArray(12)
        header[4] = 0
        header[5] = 1 // QDCOUNT = 1
        out.write(header)
        out.write(encodeName(name))
        out.write((TYPE_PTR shr 8) and 0xff)
        out.write(TYPE_PTR and 0xff)
        val qclass = UNICAST_RESPONSE or 1 // QU | IN
        out.write((qclass shr 8) and 0xff)
        out.write(qclass and 0xff)
        return out.toByteArray()
    }

    private fun u16(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xff) shl 8) or (buf[offset + 1].toInt() and 0xff)

    private fun readName(packet: ByteArray, offset: Int, depth: Int = 0): Pair<String, Int>? {
        val labels = ArrayList<String>()
        var at = offset
        var end: Int? = null
        while (at < packet.size) {
            val len = packet[at].toInt() and 0xff
            if (len == 0) {
                at++
                break
            }
            if ((len and 0xc0) == 0xc0) {
                if (depth > 10 || at + 1 >= packet.size) return null
                val ptr = ((len and 0x3f) shl 8) or (packet[at + 1].toInt() and 0xff)
                if (end == null) end = at + 2
                val (rest, _) = readName(packet, ptr, depth + 1) ?: return null
                if (rest.isNotEmpty()) labels.add(rest)
                break
            }
            val start = at + 1
            val stop = start + len
            if (stop > packet.size) return null
            labels.add(String(packet, start, len, StandardCharsets.UTF_8))
            at = stop
        }
        return labels.joinToString(".") to (end ?: at)
    }

    private data class DnsRecord(
        val name: String,
        val rtype: Int,
        val dataStart: Int,
        val dataLen: Int,
    )

    internal fun parseResponse(packet: ByteArray, from: String): List<ConnectFoundPhone> {
        if (packet.size < 12) return emptyList()
        val flags = u16(packet, 2)
        if ((flags and 0x8000) == 0) return emptyList() // Not a response
        val qdcount = u16(packet, 4)
        val ancount = u16(packet, 6)
        val nscount = u16(packet, 8)
        val arcount = u16(packet, 10)

        var at = 12
        repeat(qdcount) {
            val (_, next) = readName(packet, at) ?: return emptyList()
            at = next + 4
            if (at > packet.size) return emptyList()
        }

        val total = ancount + nscount + arcount
        val records = ArrayList<DnsRecord>(minOf(total, 64))
        for (i in 0 until total) {
            if (at >= packet.size) break
            val (name, next) = readName(packet, at) ?: break
            if (next + 10 > packet.size) break
            val rtype = u16(packet, next)
            val rdlen = u16(packet, next + 8)
            val dataStart = next + 10
            val dataEnd = dataStart + rdlen
            if (dataEnd > packet.size) break
            records.add(DnsRecord(name.lowercase(), rtype, dataStart, rdlen))
            at = dataEnd
        }

        val service = ConnectProtocol.SERVICE_FQDN.lowercase()
        val suffix = ".$service"
        val out = ArrayList<ConnectFoundPhone>()

        for (rec in records) {
            if (rec.rtype != TYPE_PTR || rec.name != service) continue
            val (instance, _) = readName(packet, rec.dataStart) ?: continue
            val key = instance.lowercase()
            val srv = records.firstOrNull { it.rtype == TYPE_SRV && it.name == key && it.dataLen >= 6 } ?: continue
            val port = u16(packet, srv.dataStart + 4)
            if (port !in 1..65535) continue
            val target = readName(packet, srv.dataStart + 6)?.first?.lowercase().orEmpty()
            val aRec = records.firstOrNull { it.rtype == TYPE_A && it.name == target && it.dataLen == 4 }
            val host = if (aRec != null) {
                "${packet[aRec.dataStart].toInt() and 0xff}." +
                    "${packet[aRec.dataStart + 1].toInt() and 0xff}." +
                    "${packet[aRec.dataStart + 2].toInt() and 0xff}." +
                    "${packet[aRec.dataStart + 3].toInt() and 0xff}"
            } else {
                from
            }
            if (host.isBlank()) continue
            val attrs = records.firstOrNull { it.rtype == TYPE_TXT && it.name == key }
                ?.let { parseTxt(packet, it.dataStart, it.dataLen) }
                .orEmpty()
            val displayName = if (instance.endsWith(suffix, ignoreCase = true)) {
                instance.dropLast(suffix.length)
            } else {
                instance
            }
            out.add(
                ConnectFoundPhone(
                    id = attrs["id"],
                    name = displayName.ifBlank { null },
                    host = host,
                    port = port,
                    via = ConnectFoundVia.MDNS,
                ),
            )
        }
        return out
    }

    private fun parseTxt(packet: ByteArray, start: Int, len: Int): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var at = start
        val end = start + len
        while (at < end) {
            val itemLen = packet[at].toInt() and 0xff
            at++
            if (at + itemLen > end) break
            val entry = String(packet, at, itemLen, StandardCharsets.UTF_8)
            val eq = entry.indexOf('=')
            if (eq > 0) {
                out[entry.substring(0, eq).lowercase()] = entry.substring(eq + 1)
            }
            at += itemLen
        }
        return out
    }
}
