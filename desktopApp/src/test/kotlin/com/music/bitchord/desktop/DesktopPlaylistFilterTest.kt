package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

/** Add to playlist's Find a playlist box. */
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
}
