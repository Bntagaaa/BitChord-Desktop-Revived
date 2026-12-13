package com.music.bitchord.desktop

import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DesktopArtistPickerTest {
    private fun song(
        artist: String = "Lead",
        artistId: String? = null,
        artists: List<ArtistRef> = emptyList(),
    ) = Song(
        videoId = "video-1",
        title = "Track",
        artist = artist,
        thumbnailUrl = null,
        artistId = artistId,
        artists = artists,
    )

    @Test
    fun singleCreditedArtistOpensDirectly() {
        val decision = resolveArtistOpenDecision(
            song(artist = "A", artistId = "id-a", artists = listOf(ArtistRef("A", "id-a"))),
        )
        val direct = assertIs<DesktopArtistOpenDecision.OpenDirect>(decision)
        assertEquals(ArtistRef("A", "id-a"), direct.artist)
    }

    @Test
    fun multipleCreditedArtistsOpenPickerInBylineOrder() {
        val decision = resolveArtistOpenDecision(
            song(
                artist = "A, B & C",
                artistId = "id-a",
                artists = listOf(
                    ArtistRef("A", "id-a"),
                    ArtistRef("B", "id-b"),
                    ArtistRef("C", "id-c"),
                ),
            ),
        )
        val pick = assertIs<DesktopArtistOpenDecision.PickFromList>(decision)
        assertEquals(listOf("A", "B", "C"), pick.artists.map { it.name })
        assertEquals(listOf("id-a", "id-b", "id-c"), pick.artists.map { it.browseId })
    }

    @Test
    fun missingBrowseIdsFallBackToNameSearchWhenArtistPresent() {
        val decision = resolveArtistOpenDecision(
            song(artist = "Unlinked Artist", artistId = null, artists = listOf(ArtistRef("Unlinked Artist", null))),
        )
        val search = assertIs<DesktopArtistOpenDecision.SearchByName>(decision)
        assertEquals("Unlinked Artist", search.name)
    }

    @Test
    fun blankArtistReturnsNone() {
        val decision = resolveArtistOpenDecision(song(artist = "", artistId = null))
        assertIs<DesktopArtistOpenDecision.None>(decision)
    }
}
