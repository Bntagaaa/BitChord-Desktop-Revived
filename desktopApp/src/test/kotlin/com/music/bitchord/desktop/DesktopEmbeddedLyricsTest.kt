package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LyricLine
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Reading the words back out of a file.
 *
 * Built from bytes rather than from a real download: the point is that the parser agrees with the
 * layout each container actually uses, which a hand-built header states exactly.
 */
class DesktopEmbeddedLyricsTest {

    private val scratch = Files.createTempDirectory("bitchord-embedded")

    @AfterTest
    fun cleanUp() {
        scratch.toFile().deleteRecursively()
    }

    // ── FLAC ──────────────────────────────────────────────────────────────

    private fun flac(vararg comments: Pair<String, String>): ByteArray {
        val body = ByteArrayOutputStream()
        fun u32le(value: Int) = body.write(
            byteArrayOf(
                (value and 0xFF).toByte(),
                ((value shr 8) and 0xFF).toByte(),
                ((value shr 16) and 0xFF).toByte(),
                ((value shr 24) and 0xFF).toByte(),
            ),
        )
        val vendor = "test".toByteArray()
        u32le(vendor.size)
        body.write(vendor)
        u32le(comments.size)
        comments.forEach { (name, value) ->
            val entry = "$name=$value".toByteArray(StandardCharsets.UTF_8)
            u32le(entry.size)
            body.write(entry)
        }
        val block = body.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(StandardCharsets.US_ASCII))
        // Last-block bit set, type 4 (VORBIS_COMMENT), 24-bit big-endian length.
        out.write(byteArrayOf((0x80 or 4).toByte()))
        out.write(byteArrayOf(((block.size shr 16) and 0xFF).toByte(), ((block.size shr 8) and 0xFF).toByte(), (block.size and 0xFF).toByte()))
        out.write(block)
        return out.toByteArray()
    }

    @Test
    fun `a FLAC's standard lyrics field is read`() {
        val bytes = flac("TITLE" to "Shayar", "LYRICS" to "[00:12.00]a line")
        assertEquals("[00:12.00]a line", DesktopEmbeddedLyrics.fromBytes(bytes))
    }

    @Test
    fun `this app's own word-timed field wins over the standard one`() {
        val bytes = flac(
            "LYRICS" to "[00:12.00]plain",
            DesktopEmbeddedLyrics.WORD_LYRICS_FIELD to "[00:12.00]<00:12.00>word <00:12.50>timed",
        )
        assertEquals("[00:12.00]<00:12.00>word <00:12.50>timed", DesktopEmbeddedLyrics.fromBytes(bytes))
    }

    @Test
    fun `a FLAC with no lyrics comment yields nothing`() {
        assertNull(DesktopEmbeddedLyrics.fromBytes(flac("TITLE" to "Shayar", "ARTIST" to "Someone")))
    }

    @Test
    fun `a blank lyrics value is not lyrics`() {
        assertNull(DesktopEmbeddedLyrics.fromBytes(flac("LYRICS" to "")))
    }

    // ── Containers we do not recognise ────────────────────────────────────

    @Test
    fun `a file that is not one of the three containers yields nothing`() {
        assertNull(DesktopEmbeddedLyrics.fromBytes("just some bytes, not a container".toByteArray()))
        assertNull(DesktopEmbeddedLyrics.fromBytes(ByteArray(0)))
        assertNull(DesktopEmbeddedLyrics.fromBytes(ByteArray(4) { 0 }))
    }

    // ── Offline package sidecar ───────────────────────────────────────────

    @Test
    fun `an offline package's sidecar is read from beside its playlist`() {
        val dir = Files.createDirectory(scratch.resolve("package"))
        val playlist = Files.write(dir.resolve("stream.m3u8"), "#EXTM3U".toByteArray())
        Files.write(dir.resolve("lyrics.lrc"), "[00:01.00]from the sidecar".toByteArray())
        assertEquals("[00:01.00]from the sidecar", DesktopEmbeddedLyrics.sidecar(playlist))
    }

    @Test
    fun `a sidecar is only looked for beside a playlist`() {
        val dir = Files.createDirectory(scratch.resolve("plain"))
        val track = Files.write(dir.resolve("song.flac"), flac("LYRICS" to "x"))
        Files.write(dir.resolve("lyrics.lrc"), "[00:01.00]not this one".toByteArray())
        assertNull(DesktopEmbeddedLyrics.sidecar(track))
    }

    @Test
    fun `a playlist with no sidecar beside it yields nothing`() {
        val dir = Files.createDirectory(scratch.resolve("bare"))
        val playlist = Files.write(dir.resolve("stream.m3u8"), "#EXTM3U".toByteArray())
        assertNull(DesktopEmbeddedLyrics.sidecar(playlist))
    }

    // ── Reading a real file ───────────────────────────────────────────────

    @Test
    fun `the words come back out of a file on disk`() {
        val file = Files.write(scratch.resolve("track.flac"), flac("LYRICS" to "[00:05.00]on disk"))
        assertEquals("[00:05.00]on disk", DesktopEmbeddedLyrics.read(file))
    }

    @Test
    fun `a path that is not a file is not read`() {
        assertNull(DesktopEmbeddedLyrics.read(null))
        assertNull(DesktopEmbeddedLyrics.read(scratch.resolve("nothing-here.flac")))
    }

    // ── MP3 (ID3v2) ───────────────────────────────────────────────────────

    private fun syncsafe(v: Int) = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte(),
    )

    private fun id3UsltFrame(major: Int, encoding: Int, lyrics: String, description: String = ""): ByteArray {
        val charset = when (encoding) {
            1 -> StandardCharsets.UTF_16
            2 -> StandardCharsets.UTF_16BE
            3 -> StandardCharsets.UTF_8
            else -> StandardCharsets.ISO_8859_1
        }
        val terminator = if (encoding == 1 || encoding == 2) byteArrayOf(0, 0) else byteArrayOf(0)
        val frameBody = byteArrayOf(encoding.toByte()) + "eng".toByteArray() +
            description.toByteArray(charset) + terminator + lyrics.toByteArray(charset)
        val size = frameBody.size
        val frameSize = if (major == 4) syncsafe(size) else byteArrayOf(
            (size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte(),
        )
        return "USLT".toByteArray() + frameSize + byteArrayOf(0, 0) + frameBody
    }

    private fun id3TxxxFrame(major: Int, encoding: Int, description: String, value: String): ByteArray {
        val charset = if (encoding == 3) StandardCharsets.UTF_8 else StandardCharsets.ISO_8859_1
        val frameBody = byteArrayOf(encoding.toByte()) +
            description.toByteArray(charset) + byteArrayOf(0) + value.toByteArray(charset)
        val size = frameBody.size
        val frameSize = if (major == 4) syncsafe(size) else byteArrayOf(
            (size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte(),
        )
        return "TXXX".toByteArray() + frameSize + byteArrayOf(0, 0) + frameBody
    }

    private fun wrapId3(major: Int, vararg frames: ByteArray): ByteArray {
        val body = frames.fold(ByteArray(0)) { acc, next -> acc + next }
        val tag = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), major.toByte(), 0, 0) +
            syncsafe(body.size + 16) + body + ByteArray(16)
        return tag + byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00)
    }

    @Test
    fun `an mp3's USLT lyrics are read in every ID3 version and encoding`() {
        val lrc = "[00:01.00]first line\n[00:05.00]second line"
        assertEquals(lrc, DesktopEmbeddedLyrics.fromBytes(wrapId3(3, id3UsltFrame(3, 0, lrc))))
        assertEquals(lrc, DesktopEmbeddedLyrics.fromBytes(wrapId3(4, id3UsltFrame(4, 3, lrc, "desc"))))
        assertEquals("слова песни", DesktopEmbeddedLyrics.fromBytes(wrapId3(3, id3UsltFrame(3, 1, "слова песни"))))
        assertEquals("utf16be text", DesktopEmbeddedLyrics.fromBytes(wrapId3(4, id3UsltFrame(4, 2, "utf16be text"))))
    }

    @Test
    fun `an mp3's BITCHORD_LYRICS TXXX frame wins over USLT`() {
        val wordTimed = "[00:12.00]<00:12.00>word <00:12.50>timed"
        val tagged = wrapId3(
            4,
            id3UsltFrame(4, 3, "[00:12.00]plain"),
            id3TxxxFrame(4, 3, DesktopEmbeddedLyrics.WORD_LYRICS_FIELD, wordTimed),
        )
        assertEquals(wordTimed, DesktopEmbeddedLyrics.fromBytes(tagged))
    }

    @Test
    fun `an mp3 without lyrics has none`() {
        assertNull(
            DesktopEmbeddedLyrics.fromBytes(
                byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 16) + ByteArray(16),
            ),
        )
    }

    @Test
    fun `lyrics with no timestamps show as plain lines`() {
        assertEquals(
            listOf(LyricLine(0L, "first line"), LyricLine(0L, "second line")),
            DesktopEmbeddedLyrics.linesOf("first line\n\nsecond line\n"),
        )
        assertEquals(2, DesktopEmbeddedLyrics.linesOf("[00:01.00]first\n[00:05.00]second")!!.size)
        assertNull(DesktopEmbeddedLyrics.linesOf("  \n"))
    }
}
