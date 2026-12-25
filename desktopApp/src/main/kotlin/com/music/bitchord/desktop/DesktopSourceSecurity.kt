package com.music.bitchord.desktop

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Security guards for user-added addons, WebDAV and self-hosted servers on Desktop.
 * Mirrors BitChord Original's `BoundedReads.kt` and `CleartextPolicy.kt` without Android APIs.
 */
internal object DesktopSourceSecurity {
    const val DEFAULT_MAX_RESPONSE_BYTES: Long = 16L * 1024 * 1024

    /** Reads at most [maxBytes] from an untrusted HTTP response stream. */
    fun readBounded(input: InputStream, maxBytes: Long = DEFAULT_MAX_RESPONSE_BYTES): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IOException("Response exceeded the $maxBytes byte limit")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** True for loopback, RFC1918 private LAN, Tailscale CGNAT, IPv6 ULA, or `.local` mDNS hosts. */
    fun isLocalNetworkHost(host: String): Boolean {
        val h = host.lowercase().trimEnd('.').removeSurrounding("[", "]")
        if (h == "localhost" || h.endsWith(".localhost")) return true
        if (h.endsWith(".local")) return true
        val addr = runCatching {
            if (h.any { it.isDigit() || it == ':' }) InetAddress.getByName(h) else null
        }.getOrNull() ?: return false
        if (addr.isLinkLocalAddress || addr.isAnyLocalAddress) return false
        if (addr.isLoopbackAddress || addr.isSiteLocalAddress) return true
        if (addr is Inet4Address) {
            val b = addr.address
            val first = b[0].toInt() and 0xFF
            val second = b[1].toInt() and 0xFF
            // Tailscale / CGNAT 100.64.0.0/10
            if (first == 100 && second in 64..127) return true
        }
        if (addr is Inet6Address) {
            val first = addr.address[0].toInt() and 0xFF
            // Unique local address fc00::/7
            if ((first and 0xFE) == 0xFC) return true
        }
        return false
    }

    /** Returns true when a URL is HTTPS or targets a safe local/private-network HTTP host. */
    fun cleartextPermitted(url: String): Boolean {
        val parsed = url.trim().toHttpUrlOrNull() ?: return false
        if (parsed.isHttps) return true
        return isLocalNetworkHost(parsed.host)
    }
}
