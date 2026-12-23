package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The asking that comes before a downloaded collection is thrown away: which songs a removal
 * would take, which it must not, and what each rung of the dialog promises in words.
 *
 * The store itself is kept out of it — [removalOutlineOf] is the rule the store reads — so the
 * arithmetic of a shared song can be checked without a Preferences tree behind it.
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
        // The listing repeated a track; the dialog counts it once.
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
    fun `nothing on disk leaves only the safe answer to give`() {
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
    fun `a song another download lists is what earns the fourth answer`() {
        val shared = removalOutlineOf(
            listOf(record("one", listOf(song("only"), song("shared"))), record("two", listOf(song("shared")))),
            "one",
        )
        val unshared = removalOutlineOf(listOf(record("one", listOf(song("only")))), "one")

        assertEquals(
            listOf(
                DesktopPlaylistRemovalChoice.KeepFiles,
                DesktopPlaylistRemovalChoice.DeleteSongs,
                DesktopPlaylistRemovalChoice.DeleteSongsWithSideFiles,
                DesktopPlaylistRemovalChoice.DeleteEverything,
            ),
            playlistRemovalOptions(shared),
        )
        assertEquals(
            listOf(
                DesktopPlaylistRemovalChoice.KeepFiles,
                DesktopPlaylistRemovalChoice.DeleteSongs,
                DesktopPlaylistRemovalChoice.DeleteSongsWithSideFiles,
            ),
            playlistRemovalOptions(unshared),
        )
    }

    @Test
    fun `each rung decides what comes off the device`() {
        assertTrue(!DesktopPlaylistRemovalChoice.KeepFiles.deletesSongs)
        assertTrue(!DesktopPlaylistRemovalChoice.KeepFiles.deletesSharedSongs)
        assertTrue(DesktopPlaylistRemovalChoice.DeleteSongs.deletesSongs)
        assertTrue(!DesktopPlaylistRemovalChoice.DeleteSongs.deletesSharedSongs)
        assertTrue(!DesktopPlaylistRemovalChoice.DeleteSongs.deletesSideFiles)
        assertTrue(DesktopPlaylistRemovalChoice.DeleteSongsWithSideFiles.deletesSideFiles)
        assertTrue(DesktopPlaylistRemovalChoice.DeleteEverything.deletesSharedSongs)
        assertTrue(DesktopPlaylistRemovalChoice.DeleteEverything.deletesSideFiles)
    }

    @Test
    fun `the dialog calls a downloaded album an album`() {
        val playlist = record("one", listOf(song("a")))
        val album = record("two", listOf(song("a")), playlist = false)

        assertEquals("playlist", playlist.noun())
        assertEquals("album", album.noun())
        assertEquals(
            "Only remove the album",
            DesktopPlaylistRemovalChoice.KeepFiles.title(album.noun()),
        )
    }

    @Test
    fun `the counts a row offers are of the songs on this computer, not of the listing`() {
        val outline = removalOutlineOf(
            listOf(
                record(
                    "one",
                    listOf(song("a"), song("b"), song("c", onDisk = false), song("shared"), song("shared-missing", onDisk = false)),
                ),
                record("two", listOf(song("shared"))),
            ),
            "one",
        )

        // Two of the three it alone holds have landed, and one of the two shared ones has.
        assertEquals(
            "Deletes 2 songs; 1 song another download also lists is kept.",
            DesktopPlaylistRemovalChoice.DeleteSongs.subtitle(outline),
        )
        assertEquals(
            "Deletes all 3 songs, including 1 song another download lists; " +
                "those collections go partly offline.",
            DesktopPlaylistRemovalChoice.DeleteEverything.subtitle(outline),
        )
        assertEquals(
            "The record goes; every song stays on this computer.",
            DesktopPlaylistRemovalChoice.KeepFiles.subtitle(outline),
        )
    }

    @Test
    fun `a record that never shared a song says so without a clause about ones that did`() {
        val outline = removalOutlineOf(
            listOf(record("one", listOf(song("a")))),
            "one",
        )

        assertEquals("Deletes the 1 song on this computer.", DesktopPlaylistRemovalChoice.DeleteSongs.subtitle(outline))
        assertEquals(
            "Deletes 1 song with its lyric files and cached artwork.",
            DesktopPlaylistRemovalChoice.DeleteSongsWithSideFiles.subtitle(outline),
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
        // The listing itself is kept: the song is still part of the collection, it just has to be had again.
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

        assertEquals(listOf(folder.resolve("Track.lrc")), side)
        assertEquals(1, DesktopDownloadManager.deleteSideFiles(songAt(audio)))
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

    private fun songAt(path: Path) = Song(
        videoId = path.fileName.toString(),
        title = path.fileName.toString(),
        artist = "Test Artist",
        thumbnailUrl = null,
        localPath = path.toString(),
    )
}
