package com.music.bitchord.desktop

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DesktopLikedDownloadsTest {
    private fun song(id: String, localUri: String? = null) = Song(
        videoId = id,
        title = "Song $id",
        artist = "Artist",
        thumbnailUrl = "https://art/$id.jpg",
        localUri = localUri,
    )

    @Test
    fun downloadLikedSongsDefaultsToFalseAndPersistsChanges() {
        val initial = DesktopDownloadSettings.downloadLikedSongs.value
        try {
            DesktopDownloadSettings.setDownloadLikedSongs(false)
            assertFalse(DesktopDownloadSettings.downloadLikedSongs.value)

            DesktopDownloadSettings.setDownloadLikedSongs(true)
            assertEquals(true, DesktopDownloadSettings.downloadLikedSongs.value)
        } finally {
            DesktopDownloadSettings.setDownloadLikedSongs(initial)
        }
    }

    @Test
    fun mergeLikedSongPrependsAndExcludesLocalTracks() {
        val existingRecord = DesktopPlaylistDownload(
            id = YtMusicRepository.LIKED_MUSIC,
            title = "Liked songs",
            subtitle = "Playlist",
            thumbnailUrl = "https://art/existing.jpg",
            playlist = true,
            songs = listOf(song("s1"), song("s2")),
            createdAt = 1L,
            updatedAt = 2L,
        )

        assertNull(DesktopLikedDownloadsSync.mergeLikedSong(song("local-1", localUri = "file:///a.mp3"), existingRecord))

        val merged = DesktopLikedDownloadsSync.mergeLikedSong(song("s3"), existingRecord)
        assertNotNull(merged)
        assertEquals(YtMusicRepository.LIKED_MUSIC, merged.browseId)
        assertEquals(listOf("s3", "s1", "s2"), merged.songs.map(Song::videoId))
    }

    @Test
    fun missingOfflineSkipsAlreadyDownloadedAndInProgressSongs() {
        val missing = DesktopLikedDownloadsSync.likedSongsMissingOffline(
            songs = listOf(song("s1"), song("s2"), song("s3"), song("s3"), song("local", localUri = "file:///x.flac")),
            downloadedIds = setOf("s1"),
            inProgressIds = setOf("s2"),
        )
        assertEquals(listOf("s3"), missing.map(Song::videoId))
    }

    @Test
    fun fetchLikedCollectionFollowsContinuationsWhenFullSyncRequested() = runBlocking {
        val first = DesktopCollection(
            browseId = YtMusicRepository.LIKED_MUSIC,
            title = "Liked Music",
            subtitle = "Auto playlist",
            thumbnailUrl = "https://art/cover.jpg",
            type = BrowseType.PLAYLIST,
            songs = listOf(song("s1"), song("s2")),
            continuation = "page-2",
        )
        var continuationCalls = 0
        val result = DesktopLikedDownloadsSync.fetchLikedCollection(
            newestPageOnly = false,
            browseFirstPage = { Result.success(first) },
            browseMore = { token, _ ->
                continuationCalls++
                assertEquals("page-2", token)
                Result.success(listOf(song("s2"), song("s3")) to null)
            },
        ).getOrThrow()

        assertEquals(1, continuationCalls)
        assertEquals(listOf("s1", "s2", "s3"), result.songs.map(Song::videoId))
    }
}
