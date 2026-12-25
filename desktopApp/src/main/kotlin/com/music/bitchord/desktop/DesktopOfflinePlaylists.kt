package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/**
 * Device-only offline playlists and Liked Songs, completely separate from YouTube Music accounts.
 * Mirrors BitChord Original's `OfflinePlaylists`.
 */
@Serializable
internal data class DesktopOfflinePlaylist(
    val id: String,
    val name: String,
    val songKeys: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
)

internal object DesktopOfflinePlaylists {
    const val LIKED_ID = "local:liked"
    const val PREFIX = "local:playlist:"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file: Path get() = DesktopMediaCache.directory.resolve("offline-playlists-v1.json")

    private val _playlists = MutableStateFlow(load())
    val playlists: StateFlow<List<DesktopOfflinePlaylist>> = _playlists.asStateFlow()

    private fun ensureLiked(list: List<DesktopOfflinePlaylist>): List<DesktopOfflinePlaylist> {
        val liked = list.firstOrNull { it.id == LIKED_ID } ?: DesktopOfflinePlaylist(
            id = LIKED_ID,
            name = "Liked on this device",
        )
        return listOf(liked) + list.filterNot { it.id == LIKED_ID }
    }

    private fun load(): List<DesktopOfflinePlaylist> = ensureLiked(
        runCatching {
            if (!Files.isRegularFile(file)) return@runCatching emptyList()
            json.decodeFromString<List<DesktopOfflinePlaylist>>(Files.readString(file))
        }.getOrDefault(emptyList()),
    )

    private fun persist(next: List<DesktopOfflinePlaylist>) {
        val normalized = ensureLiked(next)
        _playlists.value = normalized
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(normalized))
        }
    }

    fun keyOf(song: Song): String = song.localPath ?: song.localUri ?: song.videoId

    fun create(name: String): DesktopOfflinePlaylist {
        val trimmed = name.trim().ifBlank { "Offline playlist" }
        val created = DesktopOfflinePlaylist(id = PREFIX + UUID.randomUUID().toString(), name = trimmed)
        persist(_playlists.value + created)
        return created
    }

    fun delete(id: String) {
        if (id == LIKED_ID) return
        persist(_playlists.value.filterNot { it.id == id })
    }

    fun addSong(playlistId: String, song: Song) {
        val key = keyOf(song)
        persist(
            _playlists.value.map { pl ->
                if (pl.id == playlistId && key !in pl.songKeys) pl.copy(songKeys = pl.songKeys + key) else pl
            },
        )
    }

    fun removeSong(playlistId: String, songKey: String) {
        persist(
            _playlists.value.map { pl ->
                if (pl.id == playlistId) pl.copy(songKeys = pl.songKeys.filterNot { it == songKey }) else pl
            },
        )
    }

    fun toggleLiked(song: Song): Boolean {
        val key = keyOf(song)
        val liked = _playlists.value.firstOrNull { it.id == LIKED_ID } ?: return false
        return if (key in liked.songKeys) {
            removeSong(LIKED_ID, key)
            false
        } else {
            addSong(LIKED_ID, song)
            true
        }
    }

    fun isLiked(song: Song): Boolean {
        val key = keyOf(song)
        return _playlists.value.firstOrNull { it.id == LIKED_ID }?.songKeys?.contains(key) == true
    }
}
