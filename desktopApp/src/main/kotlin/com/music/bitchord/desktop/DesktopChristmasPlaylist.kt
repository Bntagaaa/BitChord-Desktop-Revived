package com.music.bitchord.desktop

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Desktop's Santa cap: which playlists it plays, and how far through each of
 * the in-order ones the listener has got.
 */
internal object DesktopChristmasProgress {

    data class Playlist(val browseId: String, val shuffle: Boolean)

    /** In the order tried: the first that loads is played. */
    val PLAYLISTS = listOf(
        Playlist("VLPLyORnIW1xT6zGkZuHOleCkyUdTIlSQkS9", shuffle = false),
        // YouTube Music's own Christmas playlist stands in, shuffled.
        Playlist("VLRDCLAK5uy_kOeihDkxwRjMxrIyvzrY3K-iUiWeaxZhY", shuffle = true),
    )

    /** The most of a playlist read to find where it got to and queue round to the start. */
    const val CHRISTMAS_MAX_TRACKS = 2_000

    private const val PREF_PREFIX = "christmas_progress_"

    private val ordered = PLAYLISTS.filterNot { it.shuffle }.map { it.browseId }.toSet()

    /** Books [song] as where its in-order playlist has got to, if it is one of that playlist's own tracks. */
    fun onTrackBecameCurrent(persistence: DesktopPersistence, song: Song?) {
        song ?: return
        if (song.queueTier != QueueTier.CONTEXT) return
        val playlist = song.playbackSourceId?.takeIf { it in ordered } ?: return
        if (song.videoId.isBlank()) return
        persistence.saveString(PREF_PREFIX + playlist, song.videoId)
    }

    /** The video id of the last of [browseId]'s tracks played, or null if none has been. */
    fun lastPlayed(persistence: DesktopPersistence, browseId: String): String? =
        persistence.string(PREF_PREFIX + browseId, "").takeIf { it.isNotBlank() }

    /**
     * Rotates [songs] so the track after [lastVideoId] is first and earlier
     * tracks follow at the end. Returns [songs] unchanged if none was played,
     * [lastVideoId] is missing, or it was already the last track.
     */
    fun rotateAfterLastPlayed(songs: List<Song>, lastVideoId: String?): List<Song> {
        if (lastVideoId == null || songs.isEmpty()) return songs
        val at = songs.indexOfFirst { it.videoId == lastVideoId }
        if (at < 0 || at + 1 >= songs.size) return songs
        val start = at + 1
        return songs.drop(start) + songs.take(start)
    }
}

internal data class DesktopChristmasPlaylist(
    val browseId: String,
    val songs: List<Song>,
    val continuation: String?,
    val shuffle: Boolean,
    val start: Int,
)

/**
 * Loads and caches the Christmas playlist for the Santa cap, resuming in-order
 * playlists after the last track played and falling back to YouTube Music's
 * shuffled Christmas playlist if needed.
 */
internal class DesktopChristmasSession(
    private val persistence: DesktopPersistence,
) {
    private var cached: DesktopChristmasPlaylist? = null
    private var activeLoad: Job? = null

    fun load(scope: CoroutineScope, onResult: (Result<DesktopChristmasPlaylist>) -> Unit) {
        if (activeLoad?.isActive == true) return
        activeLoad = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val loaded = cached ?: loadFirstAvailable()
                    cached = loaded
                    if (loaded.shuffle) {
                        loaded.copy(start = loaded.songs.indices.random())
                    } else {
                        resumeOrdered(loaded)
                    }
                }
            }
            onResult(result)
        }
    }

    private suspend fun loadFirstAvailable(): DesktopChristmasPlaylist {
        var failure: Throwable = IllegalStateException("No Christmas tracks available")
        for (candidate in DesktopChristmasProgress.PLAYLISTS) {
            YtMusicRepository.browseSongs(candidate.browseId).fold(
                onSuccess = { page ->
                    val songs = page.songs.filter { it.videoId.isNotBlank() }
                    if (songs.isNotEmpty()) {
                        return DesktopChristmasPlaylist(
                            browseId = candidate.browseId,
                            songs = songs,
                            continuation = page.continuation,
                            shuffle = candidate.shuffle,
                            start = 0,
                        )
                    }
                },
                onFailure = { failure = it },
            )
        }
        throw failure
    }

    private suspend fun resumeOrdered(playlist: DesktopChristmasPlaylist): DesktopChristmasPlaylist {
        val last = DesktopChristmasProgress.lastPlayed(persistence, playlist.browseId)
            ?: return playlist.copy(start = 0)
        var full = playlist
        while (full.continuation != null && full.songs.none { it.videoId == last } ||
            full.continuation != null && full.songs.last().videoId == last
        ) {
            full = readOn(full) ?: break
        }
        cached = full
        val at = full.songs.indexOfFirst { it.videoId == last }
        if (at < 0 || at + 1 >= full.songs.size) return full.copy(start = 0)
        while (full.continuation != null) {
            full = readOn(full) ?: break
        }
        cached = full
        return full.copy(
            songs = DesktopChristmasProgress.rotateAfterLastPlayed(full.songs, last),
            continuation = null,
            start = 0,
        )
    }

    private suspend fun readOn(playlist: DesktopChristmasPlaylist): DesktopChristmasPlaylist? {
        val token = playlist.continuation ?: return null
        if (playlist.songs.size >= DesktopChristmasProgress.CHRISTMAS_MAX_TRACKS) return null
        val page = YtMusicRepository.moreSongs(token).getOrNull() ?: return null
        return playlist.copy(
            songs = (playlist.songs + page.songs.filter { it.videoId.isNotBlank() }).distinctBy { it.videoId },
            continuation = page.continuation,
        )
    }
}
