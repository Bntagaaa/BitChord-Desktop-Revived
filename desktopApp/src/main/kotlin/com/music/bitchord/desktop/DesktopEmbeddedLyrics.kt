package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LrcLib
import com.music.bitchord.data.lyrics.LyricLine
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * The lyrics already sitting inside a local file.
 *
 * A track that was downloaded had its lyrics fetched once and written into the file; asking four
 * servers for them again on every play is a network round trip to arrive at a string already on
 * disk, and it is why a downloaded song showed nothing at all with the connection off.
 *
 * Two fields are read, in this order:
 *
 *  - `BITCHORD_LYRICS`, this app's own, holding the enhanced A2 form with the word timings intact.
 *  - the container's standard lyrics field, holding plain `[mm:ss.xx]` LRC.
 *
 * The second is what every other player writes, so it is the fallback rather than the exception —
 * which also means a library tagged by something else is read correctly here.
 *
 * Never throws. A file that is not one of the three containers, or is one and has no lyrics in it,
 * is a null, and the caller falls back to the network.
 */
internal object DesktopEmbeddedLyrics {

    /**
     * Most bytes worth pulling to find a tag.
     *
     * A cap rather than a size: the metadata region is small in all three containers, but its
     * length is stated *by the file*, so a corrupt one could claim any number at all.
     */
    private const val MAX_TAG_BYTES = 8 * 1024 * 1024

    /** The raw LRC text inside [path], or null when it has none. */
    fun read(path: Path?): String? {
        if (path == null || !Files.isRegularFile(path)) return null
        sidecar(path)?.let { return it }
        val head = runCatching {
            Files.newInputStream(path).use { stream ->
                val buffer = ByteArray(MAX_TAG_BYTES)
                var total = 0
                while (total < buffer.size) {
                    val read = stream.read(buffer, total, buffer.size - total)
                    if (read <= 0) break
                    total += read
                }
                buffer.copyOf(total)
            }
        }.getOrNull() ?: return null
        return fromBytes(head)
    }

    /**
     * The `lyrics.lrc` written next to an offline package's playlist.
     *
     * Recognised by the playlist rather than the directory: a local `.m3u8` is only ever one of
     * these packages, since nothing else here saves a playlist to disk.
     */
    internal fun sidecar(path: Path): String? {
        if (!path.fileName.toString().endsWith(".m3u8", ignoreCase = true)) return null
        val file = path.parent?.resolve("lyrics.lrc") ?: return null
        if (!Files.isRegularFile(file)) return null
        val size = runCatching { Files.size(file) }.getOrDefault(0L)
        if (size !in 1..MAX_TAG_BYTES.toLong()) return null
        return runCatching { Files.readString(file) }.getOrNull()?.takeIf(String::isNotBlank)
    }

    /**
     * The raw LRC text in [head], whichever of the three containers it is.
     *
     * Split from [read] so the parsing can be checked against bytes a tagger just produced — the
     * round trip is the only thing that proves a reader and a writer agree.
     */
    internal fun fromBytes(head: ByteArray): String? {
        val found = when {
            head.startsWith(FLAC_MAGIC) -> flac(head)
            head.startsWith(MATROSKA_MAGIC) -> matroska(head)
            head.isMp4() -> mp4(head)
            head.startsWith(ID3_MAGIC) -> id3(head)
            else -> null
        }
        return found?.takeIf(String::isNotBlank)
    }

    /**
     * [raw] as lines: LRC where it is stamped, else the words as plain,
     * unsynced lines — which is how most taggers store lyrics, and what an
     * MP3's `USLT` usually holds (#1020). Null when there is nothing to show.
     */
    internal fun linesOf(raw: String): List<LyricLine>? {
        val synced = LrcLib.parseLrc(raw).takeIf { lines -> lines.any { it.text.isNotBlank() } }
        if (synced != null) return synced
        return raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .map { LyricLine(0L, it) }.toList().ifEmpty { null }
    }

    // ── MP4 / M4A ────────────────────────────────────────────────────────

    private fun mp4(bytes: ByteArray): String? {
        val moov = topLevelBox(bytes, "moov") ?: return null
        // Exclusive, deliberately: the lyrics are the last item written into `ilst`, so their value
        // ends exactly on `moov`'s own end, and an inclusive bound rejects the one atom sought.
        val end = moov.last + 1
        return ilstText(bytes, moov.first, end, freeform = true)
            ?: ilstText(bytes, moov.first, end, freeform = false)
    }

    private fun topLevelBox(bytes: ByteArray, type: String): IntRange? {
        var pos = 0
        while (pos + 8 <= bytes.size) {
            val declared = readU32(bytes, pos)
            var headerLen = 8
            var size = declared
            if (declared == 1L) {
                if (pos + 16 > bytes.size) return null
                size = readU64(bytes, pos + 8)
                headerLen = 16
            } else if (declared == 0L) {
                size = (bytes.size - pos).toLong()
            }
            if (size < headerLen || size > Int.MAX_VALUE) return null
            val end = (pos + size).toInt().coerceAtMost(bytes.size)
            if (String(bytes, pos + 4, 4, StandardCharsets.ISO_8859_1) == type) return pos until end
            pos += size.toInt()
        }
        return null
    }

    private fun ilstText(bytes: ByteArray, from: Int, endExclusive: Int, freeform: Boolean): String? {
        val marker = if (freeform) WORD_LYRICS_FIELD.toByteArray(StandardCharsets.UTF_8) else LYR_ATOM
        var at = from
        while (true) {
            val found = bytes.indexOf(marker, at, endExclusive) ?: return null
            // The value is the first `data` box after the name in both layouts: a freeform item is
            // mean/name/data, a standard one is type/data.
            val data = bytes.indexOf(DATA_ATOM, found, endExclusive) ?: return null
            dataText(bytes, data, endExclusive)?.let { return it }
            at = found + marker.size
        }
    }

    private fun dataText(bytes: ByteArray, dataAt: Int, endExclusive: Int): String? {
        val start = dataAt - 4
        if (start < 0 || dataAt + 12 > endExclusive) return null
        val size = readU32(bytes, start).toInt()
        if (size <= 16 || start + size > endExclusive) return null
        // Type indicator 1 is UTF-8 text; a cover's 13/14 is the other thing a `data` box holds,
        // and decoding a JPEG as a string is not a lyric.
        if (readU32(bytes, dataAt + 4).toInt() != 1) return null
        return String(bytes, dataAt + 12, start + size - (dataAt + 12), StandardCharsets.UTF_8)
    }

    // ── FLAC ─────────────────────────────────────────────────────────────

    private fun flac(bytes: ByteArray): String? {
        var pos = FLAC_MAGIC.size
        while (pos + 4 <= bytes.size) {
            val flags = bytes[pos].toInt() and 0xFF
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            val start = pos + 4
            if (start + length > bytes.size) return null
            if (flags and 0x7F == FLAC_VORBIS_COMMENT) return vorbisComment(bytes, start, start + length)
            if (flags and 0x80 != 0) return null
            pos = start + length
        }
        return null
    }

    private fun vorbisComment(bytes: ByteArray, start: Int, end: Int): String? {
        var pos = start
        fun u32(): Int? {
            if (pos + 4 > end) return null
            val value = (bytes[pos].toInt() and 0xFF) or
                ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return value
        }
        val vendor = u32() ?: return null
        pos += vendor
        val count = u32() ?: return null
        var plain: String? = null
        repeat(count.coerceAtMost(4_096)) {
            val length = u32() ?: return plain
            if (length < 0 || pos + length > end) return plain
            val entry = String(bytes, pos, length, StandardCharsets.UTF_8)
            pos += length
            val name = entry.substringBefore('=').uppercase()
            val value = entry.substringAfter('=', "")
            // This app's own field wins outright; the standard one is held in case it is the only
            // one there.
            if (name == WORD_LYRICS_FIELD && value.isNotBlank()) return value
            if (name == "LYRICS" && plain == null && value.isNotBlank()) plain = value
        }
        return plain
    }

    // ── Matroska / WebM ──────────────────────────────────────────────────

    private fun matroska(bytes: ByteArray): String? {
        var plain: String? = null
        for (name in listOf(WORD_LYRICS_FIELD, "LYRICS")) {
            val needle = name.toByteArray(StandardCharsets.US_ASCII)
            var from = 0
            while (true) {
                val at = bytes.indexOf(needle, from, bytes.size) ?: break
                from = at + needle.size
                // The name element's own header sits immediately in front of it: id(2) plus a
                // one-byte length for a name this short.
                if (at < 3 || bytes[at - 3] != ID_TAGNAME[0] || bytes[at - 2] != ID_TAGNAME[1]) continue
                if ((bytes[at - 1].toInt() and 0x7F) != needle.size) continue
                val string = bytes.indexOf(ID_TAGSTRING, from, bytes.size) ?: continue
                val size = readVint(bytes, string + 2) ?: continue
                val valueAt = string + 2 + size.width
                if (size.value <= 0 || valueAt + size.value > bytes.size) continue
                val value = String(bytes, valueAt, size.value.toInt(), StandardCharsets.UTF_8)
                if (value.isBlank()) continue
                if (name == WORD_LYRICS_FIELD) return value
                if (plain == null) plain = value
            }
        }
        return plain
    }

    private class Vint(val value: Long, val width: Int)

    private fun readVint(bytes: ByteArray, offset: Int): Vint? {
        if (offset >= bytes.size) return null
        val first = bytes[offset].toInt() and 0xFF
        if (first == 0) return null
        var width = 1
        var mask = 0x80
        while (first and mask == 0) {
            mask = mask shr 1
            width++
        }
        if (offset + width > bytes.size) return null
        var value = (first and mask.inv() and 0xFF).toLong()
        for (i in 1 until width) value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
        return Vint(value, width)
    }

    // ── MP3 (ID3v2) ──────────────────────────────────────────────────────

    private fun id3(head: ByteArray): String? {
        if (head.size < 10) return null
        val major = head[3].toInt()
        if (major !in 2..4) return null
        val flags = head[5].toInt()
        val tagEnd = minOf(head.size, 10 + syncsafe(head, 6))
        // v2.2 and v2.3 may unsynchronise the whole tag: FF 00 stands for FF.
        val bytes = if (flags and 0x80 != 0 && major < 4) deUnsync(head, 10, tagEnd) else head.copyOfRange(10, tagEnd)
        var at = 0
        if (flags and 0x40 != 0 && major >= 3 && bytes.size >= 4) {
            at += if (major == 4) syncsafe(bytes, 0) else readU32(bytes, 0).toInt() + 4
        }
        val idLength = if (major == 2) 3 else 4
        val headerLength = if (major == 2) 6 else 10
        val usltId = if (major == 2) "ULT" else "USLT"
        val txxxId = if (major == 2) "TXX" else "TXXX"
        val syltId = if (major == 2) "SLT" else "SYLT"
        var usltFallback: String? = null
        var syltFallback: String? = null
        while (at in 0..bytes.size - headerLength) {
            if (bytes[at] == 0.toByte()) break // padding
            val id = String(bytes, at, idLength, StandardCharsets.ISO_8859_1)
            val size = when (major) {
                2 -> ((bytes[at + 3].toInt() and 0xFF) shl 16) or ((bytes[at + 4].toInt() and 0xFF) shl 8) or
                    (bytes[at + 5].toInt() and 0xFF)
                4 -> syncsafe(bytes, at + 4)
                else -> readU32(bytes, at + 4).toInt()
            }
            val body = at + headerLength
            if (size <= 0 || body + size > bytes.size) break
            when (id) {
                txxxId -> id3DescribedText(bytes, body, body + size, hasLanguage = false)?.let { (desc, value) ->
                    if (desc.equals(WORD_LYRICS_FIELD, ignoreCase = true)) return value
                }
                usltId -> if (usltFallback == null) {
                    usltFallback = id3DescribedText(bytes, body, body + size, hasLanguage = true)?.second
                }
                syltId -> if (syltFallback == null) {
                    syltFallback = syltText(bytes, body, body + size)
                }
            }
            at = body + size
        }
        return usltFallback ?: syltFallback
    }

    private fun id3Charset(encodingByte: Int): Charset? = when (encodingByte) {
        0 -> StandardCharsets.ISO_8859_1
        1 -> StandardCharsets.UTF_16
        2 -> StandardCharsets.UTF_16BE
        3 -> StandardCharsets.UTF_8
        else -> null
    }

    private fun id3DescribedText(
        bytes: ByteArray,
        from: Int,
        until: Int,
        hasLanguage: Boolean,
    ): Pair<String, String>? {
        val headerMin = if (hasLanguage) 5 else 2
        if (until - from < headerMin) return null
        val charset = id3Charset(bytes[from].toInt() and 0xFF) ?: return null
        val wide = charset == StandardCharsets.UTF_16 || charset == StandardCharsets.UTF_16BE
        val descStart = from + if (hasLanguage) 4 else 1
        var at = descStart
        while (at < until) {
            if (!wide && bytes[at] == 0.toByte()) {
                val desc = String(bytes, descStart, at - descStart, charset).trimEnd('\u0000')
                at += 1
                if (at >= until) return null
                val value = String(bytes, at, until - at, charset).trimEnd('\u0000').takeIf(String::isNotBlank) ?: return null
                return desc to value
            }
            if (wide && at + 1 < until && bytes[at] == 0.toByte() && bytes[at + 1] == 0.toByte()) {
                val desc = String(bytes, descStart, at - descStart, charset).trimEnd('\u0000')
                at += 2
                if (at >= until) return null
                val value = String(bytes, at, until - at, charset).trimEnd('\u0000').takeIf(String::isNotBlank) ?: return null
                return desc to value
            }
            at += if (wide) 2 else 1
        }
        return null
    }

    private fun syltText(bytes: ByteArray, from: Int, until: Int): String? {
        if (until - from < 7) return null
        val charset = id3Charset(bytes[from].toInt() and 0xFF) ?: return null
        val timestampFormat = bytes[from + 4].toInt() and 0xFF
        if (timestampFormat != 2) return null // milliseconds only
        val wide = charset == StandardCharsets.UTF_16 || charset == StandardCharsets.UTF_16BE
        var at = from + 6 // encoding(1) + lang(3) + format(1) + contentType(1)
        // Skip description terminator
        var descDone = false
        while (at < until) {
            if (!wide && bytes[at] == 0.toByte()) { at += 1; descDone = true; break }
            if (wide && at + 1 < until && bytes[at] == 0.toByte() && bytes[at + 1] == 0.toByte()) { at += 2; descDone = true; break }
            at += if (wide) 2 else 1
        }
        if (!descDone) return null
        val out = StringBuilder()
        while (at < until) {
            val textStart = at
            var foundNull = false
            while (at < until) {
                if (!wide && bytes[at] == 0.toByte()) { foundNull = true; break }
                if (wide && at + 1 < until && bytes[at] == 0.toByte() && bytes[at + 1] == 0.toByte()) { foundNull = true; break }
                at += if (wide) 2 else 1
            }
            if (!foundNull) break
            val lineText = String(bytes, textStart, at - textStart, charset).trim('\r', '\n', '\u0000')
            at += if (wide) 2 else 1
            if (at + 4 > until) break
            val ms = readU32(bytes, at)
            at += 4
            if (lineText.isNotBlank()) {
                val mins = ms / 60_000L
                val secs = (ms % 60_000L) / 1_000L
                val centis = (ms % 1_000L) / 10L
                out.append("[%02d:%02d.%02d]%s\n".format(java.util.Locale.ROOT, mins, secs, centis, lineText))
            }
        }
        return out.toString().trimEnd().takeIf(String::isNotBlank)
    }

    private fun syncsafe(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0x7F) shl 21) or ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or (b[off + 3].toInt() and 0x7F)

    private fun deUnsync(b: ByteArray, from: Int, until: Int): ByteArray {
        val out = ByteArrayOutputStream(until - from)
        var i = from
        while (i < until) {
            out.write(b[i].toInt())
            i += if (b[i] == 0xFF.toByte() && i + 1 < until && b[i + 1] == 0.toByte()) 2 else 1
        }
        return out.toByteArray()
    }

    // ── Bytes ────────────────────────────────────────────────────────────

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun ByteArray.isMp4(): Boolean =
        size > 12 && this[4] == 'f'.code.toByte() && this[5] == 't'.code.toByte() &&
            this[6] == 'y'.code.toByte() && this[7] == 'p'.code.toByte()

    private fun ByteArray.indexOf(needle: ByteArray, from: Int, until: Int): Int? {
        if (needle.isEmpty()) return null
        val last = minOf(until, size) - needle.size
        var i = from.coerceAtLeast(0)
        outer@ while (i <= last) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) {
                    i++
                    continue@outer
                }
            }
            return i
        }
        return null
    }

    private fun readU32(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFF) shl 24) or ((b[off + 1].toLong() and 0xFF) shl 16) or
            ((b[off + 2].toLong() and 0xFF) shl 8) or (b[off + 3].toLong() and 0xFF)

    private fun readU64(b: ByteArray, off: Int): Long {
        var value = 0L
        for (i in 0 until 8) value = (value shl 8) or (b[off + i].toLong() and 0xFF)
        return value
    }

    /** This app's own field, holding the word-timed form other players have no place for. */
    internal const val WORD_LYRICS_FIELD = "BITCHORD_LYRICS"

    private const val FLAC_VORBIS_COMMENT = 4
    private val FLAC_MAGIC = "fLaC".toByteArray(StandardCharsets.US_ASCII)
    private val ID3_MAGIC = "ID3".toByteArray(StandardCharsets.US_ASCII)
    private val MATROSKA_MAGIC = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
    private val DATA_ATOM = "data".toByteArray(StandardCharsets.ISO_8859_1)
    private val LYR_ATOM = byteArrayOf(0xA9.toByte()) + "lyr".toByteArray(StandardCharsets.ISO_8859_1)
    private val ID_TAGNAME = byteArrayOf(0x45, 0xA3.toByte())
    private val ID_TAGSTRING = byteArrayOf(0x44, 0x87.toByte())
}
