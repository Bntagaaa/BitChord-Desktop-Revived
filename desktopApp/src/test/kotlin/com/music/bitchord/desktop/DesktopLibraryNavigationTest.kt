package com.music.bitchord.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLibraryNavigationTest {
    @Test
    fun `isLibrarySectionDestination includes all library section routes`() {
        val libraryDestinations = listOf(
            DesktopDestination.LIBRARY,
            DesktopDestination.LIBRARY_ARTISTS,
            DesktopDestination.LIBRARY_ALBUMS,
            DesktopDestination.LIBRARY_SONGS,
            DesktopDestination.LIBRARY_MADE_FOR_YOU,
            DesktopDestination.PLAYLISTS,
        )
        libraryDestinations.forEach { destination ->
            assertTrue("Expected $destination to be a library section destination", destination.isLibrarySectionDestination())
        }
    }

    @Test
    fun `isLibrarySectionDestination excludes non-library routes`() {
        val nonLibraryDestinations = listOf(
            DesktopDestination.LISTEN_NOW,
            DesktopDestination.NEW,
            DesktopDestination.SEARCH,
            DesktopDestination.RADIO,
            DesktopDestination.SETTINGS,
        )
        nonLibraryDestinations.forEach { destination ->
            assertFalse("Expected $destination not to be a library section destination", destination.isLibrarySectionDestination())
        }
    }

    @Test
    fun `library destination ids and labels match BitChord PC layout`() {
        assertEquals("Recently Played", DesktopDestination.HISTORY.label)
        assertEquals("history", DesktopDestination.HISTORY.id)
        assertEquals("Artists", DesktopDestination.LIBRARY_ARTISTS.label)
        assertEquals("library-artists", DesktopDestination.LIBRARY_ARTISTS.id)
        assertEquals("Albums", DesktopDestination.LIBRARY_ALBUMS.label)
        assertEquals("library-albums", DesktopDestination.LIBRARY_ALBUMS.id)
        assertEquals("Songs", DesktopDestination.LIBRARY_SONGS.label)
        assertEquals("library-songs", DesktopDestination.LIBRARY_SONGS.id)
        assertEquals("Made for You", DesktopDestination.LIBRARY_MADE_FOR_YOU.label)
        assertEquals("library-made-for-you", DesktopDestination.LIBRARY_MADE_FOR_YOU.id)
    }
}
