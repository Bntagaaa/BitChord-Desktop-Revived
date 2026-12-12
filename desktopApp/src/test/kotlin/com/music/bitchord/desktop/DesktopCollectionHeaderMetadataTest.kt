package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopCollectionHeaderMetadataTest {
    @Test
    fun playlistMetadataUsesTypeAndYearOnly() {
        assertEquals("Playlist • 2026", collectionPlaylistMetadata("PL123", listOf("Owner", "Playlist", "2026", "13 songs", "43 min")))
        assertEquals("Private Playlist • 2026", collectionPlaylistMetadata("PL123", listOf("Private", "Playlist", "2026")))
        assertEquals("Auto Playlist • 2026", collectionPlaylistMetadata("PL123", listOf("Auto playlist", "2026")))
        assertEquals("Auto Playlist", collectionPlaylistMetadata("LM", emptyList()))
        assertEquals("Auto Playlist • 2025", collectionPlaylistMetadata("RD123", listOf("2025")))
        assertEquals("Playlist", collectionPlaylistMetadata("PL123", listOf("Private DJ", "100 songs", "5 hr 45 min")))
        assertEquals("Playlist", collectionPlaylistMetadata("PL123", emptyList()))
    }
}
