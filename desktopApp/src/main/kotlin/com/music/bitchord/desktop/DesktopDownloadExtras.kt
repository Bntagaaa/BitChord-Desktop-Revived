package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Offline sync and unlimited cache preferences ported from Original.
 */
internal object DesktopDownloadExtras {
    /** Playlists adding more than this many tracks ask before downloading automatically. */
    const val PLAYLIST_SYNC_ASK_ABOVE = 50

    private val persistence = DesktopPersistence()

    private const val KEY_SYNC_PLAYLISTS = "sync_downloaded_playlists"
    private const val KEY_DOWNLOAD_LIKED = "download_liked_songs"
    private const val KEY_UNLIMITED_CACHE = "unlimited_song_cache"

    private val _syncDownloadedPlaylists = MutableStateFlow(persistence.boolean(KEY_SYNC_PLAYLISTS, false))
    private val _downloadLikedSongs = MutableStateFlow(persistence.boolean(KEY_DOWNLOAD_LIKED, false))
    private val _unlimitedSongCache = MutableStateFlow(persistence.boolean(KEY_UNLIMITED_CACHE, false))

    val syncDownloadedPlaylists: StateFlow<Boolean> = _syncDownloadedPlaylists.asStateFlow()
    val downloadLikedSongs: StateFlow<Boolean> = _downloadLikedSongs.asStateFlow()
    val unlimitedSongCache: StateFlow<Boolean> = _unlimitedSongCache.asStateFlow()

    fun setSyncDownloadedPlaylists(value: Boolean) = write(KEY_SYNC_PLAYLISTS, value, _syncDownloadedPlaylists)
    fun setDownloadLikedSongs(value: Boolean) = write(KEY_DOWNLOAD_LIKED, value, _downloadLikedSongs)
    fun setUnlimitedSongCache(value: Boolean) = write(KEY_UNLIMITED_CACHE, value, _unlimitedSongCache)

    private fun write(key: String, value: Boolean, target: MutableStateFlow<Boolean>) {
        persistence.saveBoolean(key, value)
        target.value = value
    }
}
