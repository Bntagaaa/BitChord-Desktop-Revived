package com.music.bitchord.desktop

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import java.nio.file.Path
import java.util.Locale

/**
 * Groups local/offline music rows into structured Album, Artist, and Folder pages,
 * mirroring BitChord Original's `LocalGroups`.
 */
internal data class DesktopLocalGroup(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val type: BrowseType,
    val songs: List<Song>,
)

internal object DesktopLocalGroups {
    const val PREFIX = "local:group:"
    private const val UNKNOWN_ALBUM = "Unknown album"
    private const val UNKNOWN_ARTIST = "Unknown artist"

    fun albums(songs: List<Song>): List<DesktopLocalGroup> = songs
        .groupBy { it.albumName?.trim()?.takeIf(String::isNotBlank) ?: UNKNOWN_ALBUM }
        .entries
        .sortedBy { it.key.lowercase(Locale.ROOT) }
        .map { (album, tracks) ->
            val artist = tracks.map { it.artist }.filter(String::isNotBlank).distinct()
                .takeIf { it.size == 1 }?.first().orEmpty()
            DesktopLocalGroup(
                id = "${PREFIX}album:$album",
                title = album,
                subtitle = artist.ifBlank { "${tracks.size} songs" },
                thumbnailUrl = tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                type = BrowseType.ALBUM,
                songs = tracks.sortedBy { it.title.lowercase(Locale.ROOT) },
            )
        }

    fun artists(songs: List<Song>): List<DesktopLocalGroup> = songs
        .groupBy { it.artist.trim().ifBlank { UNKNOWN_ARTIST } }
        .entries
        .sortedBy { it.key.lowercase(Locale.ROOT) }
        .map { (artist, tracks) ->
            DesktopLocalGroup(
                id = "${PREFIX}artist:$artist",
                title = artist,
                subtitle = if (tracks.size == 1) "1 song" else "${tracks.size} songs",
                thumbnailUrl = tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                type = BrowseType.OTHER,
                songs = tracks.sortedBy { it.title.lowercase(Locale.ROOT) },
            )
        }

    fun folders(songs: List<Song>): List<DesktopLocalGroup> = songs
        .groupBy { song ->
            song.localPath?.let { path ->
                runCatching { Path.of(path).parent?.toAbsolutePath()?.toString() }.getOrNull()
            }.orEmpty().ifBlank { "Local" }
        }
        .entries
        .sortedBy { it.key.lowercase(Locale.ROOT) }
        .map { (folder, tracks) ->
            val name = runCatching { Path.of(folder).fileName?.toString() }.getOrNull()?.takeIf(String::isNotBlank) ?: folder
            DesktopLocalGroup(
                id = "${PREFIX}folder:$folder",
                title = name,
                subtitle = if (tracks.size == 1) "1 song · $folder" else "${tracks.size} songs · $folder",
                thumbnailUrl = tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                type = BrowseType.PLAYLIST,
                songs = tracks.sortedBy { it.title.lowercase(Locale.ROOT) },
            )
        }
}
