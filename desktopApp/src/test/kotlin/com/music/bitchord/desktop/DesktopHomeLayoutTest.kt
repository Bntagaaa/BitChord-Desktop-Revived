package com.music.bitchord.desktop

import com.music.bitchord.data.TopPicks
import com.music.bitchord.data.model.HomeLayout
import com.music.bitchord.data.model.HomeSectionPref
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopHomeLayoutTest {
    @Test
    fun naturalHomeSectionsOrderTopPicksLeadShelfMoodsThenRemainingShelves() {
        val shelves = listOf(
            HomeShelf(title = "Recents", items = emptyList(), layout = ShelfLayout.LIST),
            HomeShelf(title = "Mixed for you", items = emptyList(), layout = ShelfLayout.CARDS),
            HomeShelf(title = "New releases", items = emptyList(), layout = ShelfLayout.CARDS),
        )
        val sections = naturalHomeSections(shelves, includeTopPicks = true, includeMoods = true)
        assertEquals(
            listOf(
                HomeLayout.TOP_PICKS,
                HomeLayout.RECENTS,
                HomeLayout.FIND_YOUR_MOOD,
                HomeLayout.shelfKey("Mixed for you"),
                HomeLayout.shelfKey("New releases"),
            ),
            sections.map(HomeSectionPref::key),
        )
    }

    @Test
    fun naturalHomeSectionsPlacesSpeedDialFirstWithoutDuplicatingSourceShelf() {
        val shelves = listOf(
            HomeShelf(title = "Listen again", items = emptyList(), layout = ShelfLayout.CARDS),
            HomeShelf(title = "Mixed for you", items = emptyList(), layout = ShelfLayout.CARDS),
        )
        val sections = naturalHomeSections(
            shelves = shelves,
            includeTopPicks = true,
            includeMoods = true,
            includeSpeedDial = true,
        )
        assertEquals(
            listOf(
                HomeLayout.keyForShelf("Listen again", "Recents"),
                HomeLayout.TOP_PICKS,
                HomeLayout.FIND_YOUR_MOOD,
                HomeLayout.shelfKey("Mixed for you"),
            ),
            sections.map(HomeSectionPref::key),
        )
    }

    @Test
    fun moveHomeSectionReordersWithinBounds() {
        val initial = listOf(
            HomeSectionPref("a", "A"),
            HomeSectionPref("b", "B"),
            HomeSectionPref("c", "C"),
        )
        assertEquals(listOf("b", "a", "c"), moveHomeSection(initial, 1, -1).map(HomeSectionPref::key))
        assertEquals(listOf("a", "c", "b"), moveHomeSection(initial, 1, 1).map(HomeSectionPref::key))
        assertEquals(listOf("a", "b", "c"), moveHomeSection(initial, 0, -1).map(HomeSectionPref::key))
    }

    @Test
    fun desktopTopPicksCachePersistsAffinityAndRecentMemory() {
        val dir = Files.createTempDirectory("top-picks-cache-test")
        try {
            val cache = DesktopTopPicksCache(dir.resolve("top-picks-v1.json"))
            val id = DesktopHomeCache.Identity(accountId = "acc-1", profileId = null)
            val picks = listOf(
                TopPick(
                    kind = TopPickKind.PERSONAL_STATION,
                    title = "My Station",
                    watch = WatchTarget("RDAMVM123"),
                ),
            )
            cache.write(
                identity = id,
                picks = picks,
                photos = mapOf("Artist" to "https://img/artist.jpg"),
                affinity = mapOf("UC_artist" to 12.5),
                recent = listOf("artist:UC_artist"),
            )
            val read = cache.read(id)
            assertEquals(picks, read?.picks)
            assertEquals(12.5, read?.affinity?.get("UC_artist"))
            assertEquals(listOf("artist:UC_artist"), read?.recent)

            val memory = cache.readMemory(id)
            assertEquals(12.5, memory.affinity["UC_artist"])
            assertEquals(listOf("artist:UC_artist"), memory.recent)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun homeLayoutPreferencesSyncLegacyVisibilityFlags() {
        val initialLayout = DesktopContentPreferences.homeLayout
        val initialRecents = DesktopContentPreferences.hideRecents
        val initialTopPicks = DesktopContentPreferences.hideTopPicks
        val initialMoods = DesktopContentPreferences.hideHomeMoods
        try {
            DesktopContentPreferences.updateHomeLayout(
                HomeLayout(
                    listOf(
                        HomeSectionPref(HomeLayout.TOP_PICKS, "Top Picks", visible = false),
                        HomeSectionPref(HomeLayout.RECENTS, "Recents", visible = false),
                        HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood", visible = true),
                    ),
                ),
            )
            assertTrue(DesktopContentPreferences.hideTopPicks)
            assertTrue(DesktopContentPreferences.hideRecents)
            assertFalse(DesktopContentPreferences.hideHomeMoods)

            DesktopContentPreferences.updateHomeLayout(HomeLayout.Default)
            assertFalse(DesktopContentPreferences.hideTopPicks)
            assertFalse(DesktopContentPreferences.hideRecents)
            assertFalse(DesktopContentPreferences.hideHomeMoods)
        } finally {
            DesktopContentPreferences.updateHideRecents(initialRecents)
            DesktopContentPreferences.updateHideTopPicks(initialTopPicks)
            DesktopContentPreferences.updateHideHomeMoods(initialMoods)
            DesktopContentPreferences.updateHomeLayout(initialLayout)
        }
    }
}
