package com.music.bitchord.desktop

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopHomeFeedPolicyTest {
    private fun track(id: String, title: String = "Track $id", isVideo: Boolean = false) = ShelfItem(
        title = title,
        subtitle = "Artist $id",
        thumbnailUrl = null,
        videoId = id,
        browseId = null,
        isVideo = isVideo,
    )

    @Test
    fun `zen mode strips video, raw trending, new releases, and moods while keeping personal and language shelves`() {
        val shelves = listOf(
            HomeShelf("Recents", listOf(track("1")), layout = ShelfLayout.LIST),
            HomeShelf("Hindi Recommendations", listOf(track("2")), layout = ShelfLayout.LIST),
            HomeShelf("Trending in India · Hindi", listOf(track("3")), layout = ShelfLayout.LIST),
            HomeShelf("Albums & singles", listOf(track("4")), layout = ShelfLayout.CARDS),
            HomeShelf("Music videos", listOf(track("5", isVideo = true)), layout = ShelfLayout.VIDEO),
            HomeShelf("Trending", listOf(track("6")), layout = ShelfLayout.LIST),
            HomeShelf("Moods & genres", listOf(track("7")), layout = ShelfLayout.CARDS),
            HomeShelf("Mixed for you", listOf(track("8"), track("9", isVideo = true)), layout = ShelfLayout.CARDS),
        )

        val filtered = DesktopHomeFeedPolicy.filterShelves(
            shelves,
            HomeFeedFilterConfig(zenMode = true, replaceRawTrendingWithLanguageTrending = true),
        )

        assertEquals(
            listOf("Recents", "Hindi Recommendations", "Trending in India · Hindi", "Mixed for you"),
            filtered.map { it.title },
        )
        assertEquals(listOf("8"), filtered.last().items.map { it.videoId })
    }

    @Test
    fun `language trending replaces raw generic trending without hiding curated india trending`() {
        val shelves = listOf(
            HomeShelf("Recents", listOf(track("1")), layout = ShelfLayout.LIST),
            HomeShelf("Trending", listOf(track("2")), layout = ShelfLayout.LIST),
            HomeShelf("Trending in India · Tamil", listOf(track("3")), layout = ShelfLayout.LIST),
        )

        val filtered = DesktopHomeFeedPolicy.filterShelves(
            shelves,
            HomeFeedFilterConfig(replaceRawTrendingWithLanguageTrending = true),
        )

        assertEquals(listOf("Recents", "Trending in India · Tamil"), filtered.map { it.title })
    }

    @Test
    fun `insertLanguageShelves places curated shelves right after Recents and replaces old ones`() {
        val existing = listOf(
            HomeShelf("Recents", listOf(track("1")), layout = ShelfLayout.LIST),
            HomeShelf("Tamil Recommendations", listOf(track("old")), layout = ShelfLayout.LIST),
            HomeShelf("Listen again", listOf(track("2")), layout = ShelfLayout.LIST),
        )
        val fresh = listOf(
            HomeShelf("Hindi Recommendations", listOf(track("3")), layout = ShelfLayout.LIST),
            HomeShelf("Trending in India · Hindi", listOf(track("4")), layout = ShelfLayout.LIST),
        )

        val merged = DesktopHomeFeedPolicy.insertLanguageShelves(existing, fresh)
        assertEquals(
            listOf("Recents", "Hindi Recommendations", "Trending in India · Hindi", "Listen again"),
            merged.map { it.title },
        )
    }

    @Test
    fun `shouldFetchSupplementBrowseId skips explore and new releases in zen mode`() {
        val zen = HomeFeedFilterConfig(zenMode = true)
        assertFalse(DesktopHomeFeedPolicy.shouldFetchSupplementBrowseId("FEmusic_new_releases", zen))
        assertFalse(DesktopHomeFeedPolicy.shouldFetchSupplementBrowseId("FEmusic_explore", zen))
        assertTrue(DesktopHomeFeedPolicy.shouldFetchSupplementBrowseId("FEmusic_explore", HomeFeedFilterConfig()))
    }

    @Test
    fun `noisy promo and hashtag titles are filtered out`() {
        assertTrue(DesktopHomeFeedPolicy.isNoisyTitle("Rajan Vagaiyaraa Title Announcement"))
        assertTrue(DesktopHomeFeedPolicy.isNoisyTitle("Daddy Cool - KING Version (Promo)"))
        assertTrue(DesktopHomeFeedPolicy.isNoisyTitle("#Video | #Raushan Rohi | Song"))
        assertFalse(DesktopHomeFeedPolicy.isNoisyTitle("Golden Sparrow"))
    }

    @Test
    fun `filterNewPageShelves replaces raw albums and trending when preferred languages are set`() {
        val shelves = listOf(
            HomeShelf("New Hindi Albums & Singles", listOf(track("1")), layout = ShelfLayout.CARDS),
            HomeShelf("Trending in India · Hindi", listOf(track("2")), layout = ShelfLayout.LIST),
            HomeShelf("New albums & singles", listOf(track("3")), layout = ShelfLayout.CARDS),
            HomeShelf("Trending", listOf(track("4")), layout = ShelfLayout.LIST),
            HomeShelf("New music videos", listOf(track("5", isVideo = true)), layout = ShelfLayout.VIDEO),
        )

        val filtered = DesktopHomeFeedPolicy.filterNewPageShelves(
            shelves,
            HomeFeedFilterConfig(hideHomeVideos = true, replaceRawTrendingWithLanguageTrending = true),
            hasPreferredLanguages = true,
        )

        assertEquals(
            listOf("New Hindi Albums & Singles", "Trending in India · Hindi"),
            filtered.map { it.title },
        )
    }

    @Test
    fun `music language csv roundtrip and interleaving preserve order and uniqueness`() {
        val parsed = DesktopMusicLanguage.parseCsv("hi, ta, invalid, hi")
        assertEquals(listOf(DesktopMusicLanguage.HINDI, DesktopMusicLanguage.TAMIL), parsed)
        assertEquals("hi,ta", DesktopMusicLanguage.toCsv(parsed))

        val interleaved = DesktopLanguageRecommendations.interleaveDistinctSongs(
            listOf(
                listOf(Song("1", "A", "X", null), Song("2", "B", "Y", null)),
                listOf(Song("3", "C", "Z", null), Song("1", "A", "X", null)),
            ),
        )
        assertEquals(listOf("1", "3", "2"), interleaved.map { it.videoId })
    }
}
