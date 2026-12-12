package com.music.bitchord.desktop

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopArtistReleaseYearsTest {
    private fun song(albumId: String? = "MPREb_first", albumName: String? = "Bintang Lima") =
        Song(videoId = "track", title = "Risalah Hati", artist = "Dewa 19",
            thumbnailUrl = null, albumId = albumId, albumName = albumName)

    @Test
    fun readsStandaloneReleaseYear() {
        assertEquals("2000", desktopArtistReleaseYear("Album • 2000"))
        assertEquals("2021", desktopArtistReleaseYear("Dewa 19 · Single · 2021"))
        assertNull(desktopArtistReleaseYear("The 2000's Greatest"))
        assertNull(desktopArtistReleaseYear("Album • 12 songs"))
    }

    @Test
    fun usesExactReleaseIdAndOnlyRequestsMissingAlbumsOnce() {
        val shelf = HomeShelf("Albums", listOf(
            ShelfItem("Bintang Lima", "Album • 2000", null, null, "MPREb_first"),
            ShelfItem("Bintang Lima", "Album • 2020", null, null, "MPREb_reissue"),
            ShelfItem("Playlist", "2026", null, null, "VLplaylist"),
        ))
        val known = desktopArtistReleaseYears(listOf(shelf))
        assertEquals(mapOf("MPREb_first" to "2000", "MPREb_reissue" to "2020"), known)
        assertEquals(listOf("MPREb_missing"), desktopArtistMissingReleaseIds(
            listOf(song(), song("MPREb_missing"), song("MPREb_missing"), song(null), song("VLplaylist")),
            known,
        ))
        assertEquals("Bintang Lima · 2000", desktopArtistTopSongSubtitle(song(), known))
        assertEquals("Bintang Lima · 2020", desktopArtistTopSongSubtitle(song("MPREb_reissue"), known))
        assertEquals("Bintang Lima", desktopArtistTopSongSubtitle(song("MPREb_missing"), known))
        assertEquals("Dewa 19", desktopArtistTopSongSubtitle(song(albumName = null), known))
    }
}
