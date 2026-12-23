package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Tests for the simplified 2-option playlist removal dialog and download companion asset
 * detection/cleanup (lyrics + animated artwork).
 */
class DesktopPlaylistRemovalTest {

    private val scratch: Path = Files.createTempDirectory("bitchord-removal-test")

    @AfterTest
    fun cleanUp() {
        scratch.toFile().deleteRecursively()
    }

    private fun song(id: String, onDisk: Boolean = true) = Song(
        videoId = id,
        title = "Track $id",
        artist = "Test Artist",
        thumbnailUrl = null,
        localUri = if (onDisk) "file:///music/BitChord/$id.flac" else null,
        localPath = if (onDisk) "/music/BitChord/$id.flac" else null,
    )

    private fun record(
        id: String,
        songs: List<Song>,
        playlist: Boolean = true,
    ) = DesktopPlaylistDownload(
        id = id,
        title = "Collection $id",
        subtitle = "Playlist",
        thumbnailUrl = null,
        playlist = playlist,
        songs = songs,
        createdAt = 100L,
        updatedAt = 200L,
    )

    @Test
    fun `a removal tells the songs only it asked for from the ones another download lists`() {
        val records = listOf(
            record("one", listOf(song("only"), song("shared"), song("shared"))),
            record("two", listOf(song("shared"))),
        )

        val outline = removalOutlineOf(records, "one")

        assertEquals(listOf("only"), outline.own.map(Song::videoId))
        assertEquals(listOf("shared"), outline.shared.map(Song::videoId))
        assertEquals(2, outline.total)
    }

    @Test
    fun `the last record holding a song owns its deletion`() {
        val outline = removalOutlineOf(listOf(record("one", listOf(song("a"), song("b")))), "one")

        assertEquals(listOf("a", "b"), outline.own.map(Song::videoId))
        assertTrue(outline.shared.isEmpty())
    }

    @Test
    fun `a record that is not there has nothing to be asked about`() {
        val outline = removalOutlineOf(emptyList(), "gone")

        assertEquals(0, outline.total)
    }

    @Test
    fun `nothing on disk leaves only the keep-files option`() {
        val outline = removalOutlineOf(
            listOf(record("one", listOf(song("a", onDisk = false), song("b", onDisk = false)))),
            "one",
        )

        assertEquals(
            listOf(DesktopPlaylistRemovalChoice.KeepFiles),
            playlistRemovalOptions(outline),
        )
    }

    @Test
    fun `playlist removal always shows at most two options`() {
        val shared = removalOutlineOf(
            listOf(record("one", listOf(song("only"), song("shared"))), record("two", listOf(song("shared")))),
            "one",
        )
        val unshared = removalOutlineOf(listOf(record("one", listOf(song("only")))), "one")

        val expected = listOf(
            DesktopPlaylistRemovalChoice.KeepFiles,
            DesktopPlaylistRemovalChoice.DeleteWithSongs,
        )
        assertEquals(expected, playlistRemovalOptions(shared))
        assertEquals(expected, playlistRemovalOptions(unshared))
    }

    @Test
    fun `delete-with-songs also removes side files including lyrics and animated artwork`() {
        assertFalse(DesktopPlaylistRemovalChoice.KeepFiles.deletesSongs)
        assertFalse(DesktopPlaylistRemovalChoice.KeepFiles.deletesSideFiles)
        assertTrue(DesktopPlaylistRemovalChoice.DeleteWithSongs.deletesSongs)
        assertFalse(DesktopPlaylistRemovalChoice.DeleteWithSongs.deletesSharedSongs)
        assertTrue(DesktopPlaylistRemovalChoice.DeleteWithSongs.deletesSideFiles)
    }

    @Test
    fun `the dialog calls a downloaded album an album`() {
        val playlist = record("one", listOf(song("a")))
        val album = record("two", listOf(song("a")), playlist = false)

        assertEquals("playlist", playlist.noun())
        assertEquals("album", album.noun())
        assertEquals(
            "Delete album only",
            DesktopPlaylistRemovalChoice.KeepFiles.title(album.noun()),
        )
        assertEquals(
            "Delete album and songs from local disk",
            DesktopPlaylistRemovalChoice.DeleteWithSongs.title(album.noun()),
        )
    }

    @Test
    fun `subtitles report on-disk song counts and mention lyrics and artwork`() {
        val outline = removalOutlineOf(
            listOf(
                record(
                    "one",
                    listOf(song("a"), song("b"), song("c", onDisk = false), song("shared")),
                ),
                record("two", listOf(song("shared"))),
            ),
            "one",
        )

        assertEquals(
            "Removes only the record. Songs, lyrics, and artwork stay on your computer.",
            DesktopPlaylistRemovalChoice.KeepFiles.subtitle(outline),
        )
        assertEquals(
            "Deletes 2 songs with their lyrics and artwork; 1 shared song is kept.",
            DesktopPlaylistRemovalChoice.DeleteWithSongs.subtitle(outline),
        )
    }

    @Test
    fun `a record untouched by a deletion is handed straight back`() {
        val untouched = record("one", listOf(song("a")))

        assertSame(untouched, untouched.withoutFiles(setOf("b")))
    }

    @Test
    fun `a record whose song went off the disk stops claiming it`() {
        val held = record("one", listOf(song("a"), song("b")))

        val released = held.withoutFiles(setOf("a"))

        assertEquals(listOf("b"), released.songs.filter { it.savedOffline }.map(Song::videoId))
        assertTrue(released.songs.first { it.videoId == "a" }.localPath == null)
        assertEquals(2, released.songs.size)
    }

    @Test
    fun `a plain download takes its lyric sidecar with it and nothing else`() {
        val folder = Files.createDirectories(scratch.resolve("plain"))
        val audio = folder.resolve("Track.flac")
        Files.write(audio, ByteArray(16))
        Files.write(folder.resolve("Track.lrc"), "[00:01.00]word".toByteArray())
        Files.write(folder.resolve("Neighbour.mp3"), ByteArray(16))

        val side = DesktopDownloadManager.sideFilesOf(songAt(audio))

        assertTrue(folder.resolve("Track.lrc") in side)
        assertTrue(DesktopDownloadManager.deleteSideFiles(songAt(audio)) >= 1)
        assertTrue(Files.notExists(folder.resolve("Track.lrc")))
        assertTrue(Files.isRegularFile(folder.resolve("Neighbour.mp3")))
    }

    @Test
    fun `an offline package goes whole, segments and playlist and all`() {
        val root = Files.createDirectories(scratch.resolve("offline-hls"))
        val packageDir = Files.createDirectories(root.resolve("Track"))
        val audio = packageDir.resolve("playlist.m3u8")
        Files.write(audio, "#EXTM3U".toByteArray())
        Files.write(packageDir.resolve("lyrics.lrc"), "[00:01.00]word".toByteArray())
        Files.write(packageDir.resolve("segment-1.ts"), ByteArray(8))
        Files.write(root.resolve("Somebody else.flac"), ByteArray(8))

        val side = DesktopDownloadManager.sideFilesOf(songAt(audio))

        assertTrue(packageDir in side, "the package folder itself should be listed: $side")
        assertTrue(DesktopDownloadManager.deleteSideFiles(songAt(audio)) >= 3)
        assertTrue(Files.notExists(packageDir), "the package should be gone with its segments")
        assertTrue(Files.isRegularFile(root.resolve("Somebody else.flac")))
    }

    @Test
    fun `download assets detect missing lyrics and animated art and clean up sidecars`() {
        val base = Files.createDirectories(scratch.resolve("assets"))
        val target = song("s1", onDisk = false)
        val missingBefore = DesktopDownloadAssets.missingFor(
            target,
            requireLyrics = true,
            requireAnimatedArt = true,
            baseDir = base,
        )
        assertTrue(missingBefore.lyrics)
        assertTrue(missingBefore.animatedArt)
        assertTrue(missingBefore.anyMissing)

        val lrc = DesktopDownloadAssets.lyricsFile(target, base)
        val art = DesktopDownloadAssets.animatedArtFile(target, base)
        Files.createDirectories(lrc.parent)
        Files.createDirectories(art.parent)
        Files.writeString(lrc, DesktopDownloadAssets.formatLrc(listOf(LyricLine(1250L, "Hello"))))
        Files.write(art, ByteArray(16))

        val missingAfter = DesktopDownloadAssets.missingFor(
            target,
            requireLyrics = true,
            requireAnimatedArt = true,
            baseDir = base,
        )
        assertFalse(missingAfter.lyrics)
        assertFalse(missingAfter.animatedArt)
        assertEquals(listOf(lrc, art), DesktopDownloadAssets.sideFilesOf(target, base))
    }

    private fun songAt(path: Path) = Song(
        videoId = path.fileName.toString(),
        title = path.fileName.toString(),
        artist = "Test Artist",
        thumbnailUrl = null,
        localPath = path.toString(),
    )
}
