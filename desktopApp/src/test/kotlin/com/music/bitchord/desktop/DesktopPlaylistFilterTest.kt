package com.music.bitchord.desktop

import com.music.bitchord.data.innertube.InnertubeParser
import com.music.bitchord.data.model.ShelfItem
import kotlin.test.Test
import kotlin.test.assertEquals

/** Add to playlist's Find a playlist box and editable-playlist filtering. */
class DesktopPlaylistFilterTest {
    private val names = listOf("Nepali Rock", "Road Trip", "rock classics", "Beyoncé mix")
    private fun find(query: String) = filterPlaylists(names, query) { it }

    @Test
    fun `blank query returns every playlist in order`() {
        assertEquals(names, find("  "))
    }

    @Test
    fun `matches every word regardless of order and case while preserving list order`() {
        assertEquals(listOf("Nepali Rock", "rock classics"), find("ROCK"))
        assertEquals(listOf("Nepali Rock"), find("rock nep"))
        assertEquals(emptyList(), find("jazz"))
    }

    @Test
    fun `ignores accents via NFKD folding`() {
        assertEquals(listOf("Beyoncé mix"), find("beyonce"))
    }

    @Test
    fun `excludes auto playlists and other owners saved playlists`() {
        val items = listOf(
            ShelfItem("design", "Bintang Arkananta • 7 tracks", null, null, "VLPLdesign"),
            ShelfItem("Test", "Playlist • Bintang Arkananta • 6 tracks", null, null, "VLPLtest"),
            ShelfItem("Newly Created", "1 song", null, null, "VLPLnew1"),
            ShelfItem("Empty Created", "", null, null, "VLPLnew2"),
            ShelfItem("Sounds from Shorts", "Auto playlist • Bintang Arkananta", null, null, "VLSS"),
            ShelfItem("Auto Mix", "Auto playlist • Bintang Arkananta", null, null, "VLPLauto"),
            ShelfItem("chill songs everyone knows", "Lyndon Jepson • 100 tracks", null, null, "VLPLother1"),
            ShelfItem("Di motor", "Zul Fahmi • 75 tracks", null, null, "VLPLother2"),
            ShelfItem("kinda vibin'", "ais safitri • 75 tracks", null, null, "VLPLother3"),
        )

        val result = InnertubeParser.parseUserPlaylists(items, ownerNames = setOf("Bintang Arkananta"))
        assertEquals(listOf("design", "Test", "Newly Created", "Empty Created"), result.map { it.title })
    }
}
