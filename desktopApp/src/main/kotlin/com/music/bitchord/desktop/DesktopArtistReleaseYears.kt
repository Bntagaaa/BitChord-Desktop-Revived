package com.music.bitchord.desktop

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.Song

private val artistReleaseYearPattern = Regex("""(?:18|19|20)\d{2}""")

/** Read a standalone release year, not a number embedded in an artist or album name. */
internal fun desktopArtistReleaseYear(subtitle: String): String? =
    subtitle.split('•', '·').map(String::trim).lastOrNull(artistReleaseYearPattern::matches)

/** Match releases by browse ID rather than title to avoid confusing reissues and compilations. */
internal fun desktopArtistReleaseYears(shelves: List<HomeShelf>): Map<String, String> =
    shelves.asSequence().flatMap { it.items.asSequence() }.mapNotNull { item ->
        val id = item.browseId ?: return@mapNotNull null
        if (browseTypeOf(id) != BrowseType.ALBUM) return@mapNotNull null
        val year = desktopArtistReleaseYear(item.subtitle) ?: return@mapNotNull null
        id to year
    }.toMap()

internal fun desktopArtistMissingReleaseIds(
    songs: List<Song>,
    knownYears: Map<String, String>,
): List<String> =
    songs.asSequence()
        .filter { !it.albumName.isNullOrBlank() }
        .mapNotNull { it.albumId }
        .filter { browseTypeOf(it) == BrowseType.ALBUM && it !in knownYears }
        .distinct()
        .toList()

internal fun desktopArtistTopSongSubtitle(song: Song, albumYears: Map<String, String>): String {
    val album = song.albumName?.takeIf(String::isNotBlank) ?: return song.artist
    val year = song.albumId?.let { albumYears[it] }
    return if (year == null) album else "$album · $year"
}
