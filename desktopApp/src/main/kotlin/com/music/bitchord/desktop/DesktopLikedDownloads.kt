package com.music.bitchord.desktop

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Download automation preferences for desktop.
 * Cleared automatically on Settings Reset (key is not in PRESERVED_USER_DATA_KEYS).
 */
internal object DesktopDownloadSettings {
    internal const val KEY_DOWNLOAD_LIKED_SONGS = "download_liked_songs"

    private val persistence = DesktopPersistence()
    private val _downloadLikedSongs = MutableStateFlow(persistence.boolean(KEY_DOWNLOAD_LIKED_SONGS, false))
    val downloadLikedSongs: StateFlow<Boolean> = _downloadLikedSongs.asStateFlow()

    fun setDownloadLikedSongs(enabled: Boolean) {
        if (_downloadLikedSongs.value == enabled) return
        persistence.saveBoolean(KEY_DOWNLOAD_LIKED_SONGS, enabled)
        _downloadLikedSongs.value = enabled
    }
}

/**
 * Coordinates keeping the account's Liked Music downloaded as a playlist-download record
 * under [YtMusicRepository.LIKED_MUSIC] (`"VLLM"`).
 */
internal object DesktopLikedDownloadsSync {
    const val LIKED_PLAYLIST_TITLE = "Liked songs"
    const val LIKED_SETTLE_DELAY_MS = 20_000L

    private val mutex = Mutex()

    fun likedBrowseFallback(title: String = LIKED_PLAYLIST_TITLE) = BrowseItem(
        browseId = YtMusicRepository.LIKED_MUSIC,
        title = title,
        subtitle = "Playlist",
        thumbnailUrl = null,
        type = BrowseType.PLAYLIST,
    )

    internal fun buildLikedCollection(
        songs: List<Song>,
        existing: DesktopPlaylistDownload? = null,
        title: String = LIKED_PLAYLIST_TITLE,
        thumbnailUrl: String? = null,
    ): DesktopCollection {
        val eligible = songs
            .asSequence()
            .filter { it.localUri == null && it.localPath == null }
            .filter { it.unresolvedSpotifyTrack() == null }
            .distinctBy(Song::videoId)
            .toList()
        return DesktopCollection(
            browseId = YtMusicRepository.LIKED_MUSIC,
            title = existing?.title?.takeIf { it.isNotBlank() } ?: title,
            subtitle = existing?.subtitle?.takeIf { it.isNotBlank() } ?: "Playlist",
            thumbnailUrl = thumbnailUrl ?: existing?.thumbnailUrl ?: eligible.firstOrNull()?.thumbnailUrl,
            type = BrowseType.PLAYLIST,
            songs = eligible,
            continuation = null,
        )
    }

    internal fun mergeLikedSong(
        song: Song,
        existing: DesktopPlaylistDownload?,
        title: String = LIKED_PLAYLIST_TITLE,
    ): DesktopCollection? {
        if (song.localUri != null || song.localPath != null) return null
        if (song.unresolvedSpotifyTrack() != null) return null
        val combined = buildList {
            add(song)
            existing?.songs?.forEach { add(it) }
        }
        return buildLikedCollection(
            songs = combined,
            existing = existing,
            title = title,
            thumbnailUrl = existing?.thumbnailUrl ?: song.thumbnailUrl,
        )
    }

    internal fun likedSongsMissingOffline(
        songs: List<Song>,
        downloadedIds: Set<String>,
        inProgressIds: Set<String>,
    ): List<Song> =
        songs
            .asSequence()
            .filter { it.localUri == null && it.localPath == null }
            .filter { it.unresolvedSpotifyTrack() == null }
            .distinctBy(Song::videoId)
            .filter { it.videoId !in downloadedIds && it.videoId !in inProgressIds }
            .toList()

    suspend fun fetchLikedCollection(
        newestPageOnly: Boolean = false,
        title: String = LIKED_PLAYLIST_TITLE,
        browseFirstPage: suspend () -> Result<DesktopCollection> = {
            DesktopSearchClient.browse(
                browseId = YtMusicRepository.LIKED_MUSIC,
                fallback = likedBrowseFallback(title),
            )
        },
        browseMore: suspend (token: String, artistHint: String?) -> Result<Pair<List<Song>, String?>> = { token, hint ->
            DesktopSearchClient.moreCollectionSongs(token, hint)
        },
    ): Result<DesktopCollection> = mutex.withLock {
        val first = browseFirstPage().getOrElse { return@withLock Result.failure(it) }
        var listing = first
        if (!newestPageOnly) {
            while (listing.continuation != null) {
                val token = listing.continuation ?: break
                val (moreSongs, nextToken) = browseMore(token, listing.songs.firstOrNull()?.artist)
                    .getOrElse { break }
                listing = listing.copy(
                    songs = (listing.songs + moreSongs).distinctBy(Song::videoId),
                    continuation = nextToken,
                )
            }
        }
        Result.success(
            buildLikedCollection(
                songs = listing.songs,
                title = listing.title.ifBlank { title },
                thumbnailUrl = listing.thumbnailUrl,
            ),
        )
    }
}
