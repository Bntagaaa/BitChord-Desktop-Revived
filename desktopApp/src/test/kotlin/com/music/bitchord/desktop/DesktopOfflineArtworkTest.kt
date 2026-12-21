package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopOfflineArtworkTest {

    private val scratch = Files.createTempDirectory("bitchord-offline-art")

    @AfterTest
    fun cleanUp() {
        scratch.toFile().deleteRecursively()
    }

    @Test
    fun `canonicalKey normalizes Google and YouTube size variants to one key`() {
        val smallGoogle = "https://lh3.googleusercontent.com/abc123=w120-h120-l90-rj"
        val largeGoogle = "https://lh3.googleusercontent.com/abc123=w720-h720-l90-rj"
        assertEquals(
            DesktopOfflineArtwork.canonicalKey(smallGoogle),
            DesktopOfflineArtwork.canonicalKey(largeGoogle),
        )

        val hqYt = "https://i.ytimg.com/vi/xyz/hqdefault.jpg"
        val maxYt = "https://i.ytimg.com/vi/xyz/maxresdefault.jpg"
        assertEquals(
            DesktopOfflineArtwork.canonicalKey(hqYt),
            DesktopOfflineArtwork.canonicalKey(maxYt),
        )
    }

    @Test
    fun `prefetch caches image to disk and read returns it for different size variants`() = runBlocking {
        val imageBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/cover=w600-h600-l90-rj") { exchange ->
            exchange.sendResponseHeaders(200, imageBytes.size.toLong())
            exchange.responseBody.use { it.write(imageBytes) }
        }
        server.start()
        try {
            val port = server.address.port
            val smallUrl = "http://127.0.0.1:$port/cover=w120-h120-l90-rj"
            val largeUrl = "http://127.0.0.1:$port/cover=w720-h720-l90-rj"

            assertNull(DesktopOfflineArtwork.read(smallUrl, cacheDir = scratch))
            val stored = DesktopOfflineArtwork.prefetch(smallUrl, cacheDir = scratch, client = OkHttpClient())
            assertTrue(stored)
            assertContentEquals(imageBytes, DesktopOfflineArtwork.read(largeUrl, cacheDir = scratch))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `toCollection hydrates offline playlist songs from library downloads`() {
        val snapshotSong = Song(
            videoId = "abc",
            title = "Flowers",
            artist = "Miley Cyrus",
            thumbnailUrl = "https://example.com/flowers.jpg",
        )
        val downloadedSong = snapshotSong.copy(
            localPath = "/home/user/Music/BitChord/Miley Cyrus - Flowers.m4a",
            localUri = "file:///home/user/Music/BitChord/Miley%20Cyrus%20-%20Flowers.m4a",
        )
        val record = DesktopPlaylistDownload(
            id = "VLtest",
            title = "Favorites",
            subtitle = "Playlist",
            thumbnailUrl = "https://example.com/pl.jpg",
            playlist = true,
            songs = listOf(snapshotSong),
            createdAt = 1L,
            updatedAt = 2L,
        )

        val collection = record.toCollection(listOf(downloadedSong))
        assertEquals(downloadedSong.localPath, collection.songs.single().localPath)
        assertEquals(downloadedSong.localUri, collection.songs.single().localUri)
    }
}
