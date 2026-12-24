package com.music.bitchord.desktop

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfLayout
import java.util.Locale

internal data class HomeFeedFilterConfig(
    val zenMode: Boolean = false,
    val hideRecents: Boolean = false,
    val hideHomeVideos: Boolean = false,
    val hideHomeTrending: Boolean = false,
    val hideHomeNewReleases: Boolean = false,
    val replaceRawTrendingWithLanguageTrending: Boolean = false,
)

/**
 * Pure filtering and ordering rules for the desktop Home screen.
 * Keeps Home calm in Zen Mode and suppresses unpersonalized video/chart noise
 * without touching the dedicated New tab or artist/playlist pages.
 */
internal object DesktopHomeFeedPolicy {
    const val LANGUAGE_RECOMMENDATIONS_PREFIX = "Recommendations"
    const val INDIA_TRENDING_PREFIX = "Trending in India"
    const val NEW_LANGUAGE_ALBUMS_PREFIX = "New "
    const val NEW_LANGUAGE_ALBUMS_SUFFIX = "Albums & Singles"

    private val NOISY_TITLE_TOKENS = listOf(
        "title announcement",
        "teaser",
        "trailer",
        "(promo)",
        "promo)",
        "reaction video",
        "#video",
        "#short",
        "shorts",
    )

    fun shouldFetchSupplementBrowseId(browseId: String, config: HomeFeedFilterConfig): Boolean {
        if (config.zenMode) return false
        return when (browseId) {
            "FEmusic_new_releases" -> !(config.hideHomeVideos && config.hideHomeNewReleases)
            "FEmusic_explore" -> !(
                (config.hideHomeTrending || config.replaceRawTrendingWithLanguageTrending) &&
                    config.hideHomeNewReleases
                )
            else -> true
        }
    }

    fun isCuratedNewLanguageAlbumsShelf(shelf: HomeShelf): Boolean =
        !shelf.title.equals("New albums & singles", ignoreCase = true) &&
            shelf.title.startsWith(NEW_LANGUAGE_ALBUMS_PREFIX, ignoreCase = true) &&
            shelf.title.endsWith(" $NEW_LANGUAGE_ALBUMS_SUFFIX", ignoreCase = true)

    fun isCuratedLanguageShelf(shelf: HomeShelf): Boolean =
        shelf.title.endsWith(LANGUAGE_RECOMMENDATIONS_PREFIX, ignoreCase = true) ||
            shelf.title.startsWith(INDIA_TRENDING_PREFIX, ignoreCase = true) ||
            isCuratedNewLanguageAlbumsShelf(shelf)

    fun isNoisyTitle(title: String): Boolean {
        val lower = title.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return true
        return NOISY_TITLE_TOKENS.any { token -> token in lower }
    }

    fun filterShelves(shelves: List<HomeShelf>, config: HomeFeedFilterConfig): List<HomeShelf> {
        val stripVideos = config.zenMode || config.hideHomeVideos
        val stripRawTrending =
            config.zenMode || config.hideHomeTrending || config.replaceRawTrendingWithLanguageTrending
        val stripNewReleases = config.zenMode || config.hideHomeNewReleases

        return shelves.mapNotNull { shelf ->
            val titleLower = shelf.title.trim().lowercase(Locale.ROOT)
            val curated = isCuratedLanguageShelf(shelf)

            if (config.hideRecents && isRecentsTitle(titleLower)) {
                return@mapNotNull null
            }
            if (!curated && stripRawTrending && isRawTrendingShelf(shelf, titleLower)) {
                return@mapNotNull null
            }
            if (!curated && stripNewReleases && (isNewReleaseShelf(shelf, titleLower) || isExploreMoodShelf(titleLower))) {
                return@mapNotNull null
            }
            if (stripVideos && isVideoShelf(shelf, titleLower)) {
                return@mapNotNull null
            }

            val keptItems = if (stripVideos) {
                shelf.items.filterNot { it.isVideo }
            } else {
                shelf.items
            }
            if (keptItems.isEmpty()) null else shelf.copy(items = keptItems)
        }
    }

    /**
     * Places curated preferred-language shelves immediately after Recents / Listen again
     * (or at the top when neither is present) while replacing any older copies.
     */
    fun insertLanguageShelves(
        existing: List<HomeShelf>,
        languageShelves: List<HomeShelf>,
    ): List<HomeShelf> {
        if (languageShelves.isEmpty()) return existing
        val withoutOld = existing.filterNot(::isCuratedLanguageShelf)
        val anchorIndex = withoutOld.indexOfLast { isRecentsTitle(it.title.trim().lowercase(Locale.ROOT)) }
        val insertAt = if (anchorIndex >= 0) anchorIndex + 1 else 0
        return buildList(withoutOld.size + languageShelves.size) {
            addAll(withoutOld.subList(0, insertAt))
            addAll(languageShelves)
            addAll(withoutOld.subList(insertAt, withoutOld.size))
        }
    }

    /**
     * Applies language preferences and content filters to the New tab:
     * replaces raw unpersonalized New Releases / Trending with curated language
     * shelves when preferred languages are chosen, and honors video/trending filters.
     */
    fun filterNewPageShelves(
        shelves: List<HomeShelf>,
        config: HomeFeedFilterConfig,
        hasPreferredLanguages: Boolean,
    ): List<HomeShelf> {
        val stripVideos = config.zenMode || config.hideHomeVideos
        val hasCuratedAlbums = hasPreferredLanguages && shelves.any {
            isCuratedNewLanguageAlbumsShelf(it) && it.items.isNotEmpty()
        }
        val stripRawTrending =
            config.hideHomeTrending || config.replaceRawTrendingWithLanguageTrending || hasPreferredLanguages

        return shelves.mapNotNull { shelf ->
            val titleLower = shelf.title.trim().lowercase(Locale.ROOT)
            val curated = isCuratedLanguageShelf(shelf)

            if (!curated && stripRawTrending && isRawTrendingShelf(shelf, titleLower)) {
                return@mapNotNull null
            }
            if (!curated && (hasCuratedAlbums || config.hideHomeNewReleases) &&
                (isNewReleaseShelf(shelf, titleLower) || isExploreMoodShelf(titleLower))
            ) {
                return@mapNotNull null
            }
            if (stripVideos && isVideoShelf(shelf, titleLower)) {
                return@mapNotNull null
            }

            val keptItems = if (stripVideos) {
                shelf.items.filterNot { it.isVideo }
            } else {
                shelf.items
            }
            if (keptItems.isEmpty()) null else shelf.copy(items = keptItems)
        }
    }

    private fun isRecentsTitle(titleLower: String): Boolean =
        titleLower == "recents" || titleLower == "recently played"

    private fun isVideoShelf(shelf: HomeShelf, titleLower: String): Boolean =
        shelf.layout == ShelfLayout.VIDEO ||
            titleLower == "videos" ||
            titleLower == "music videos" ||
            titleLower.contains("music video")

    private fun isRawTrendingShelf(shelf: HomeShelf, titleLower: String): Boolean =
        titleLower == "trending" ||
            titleLower == "charts" ||
            titleLower == "top music videos" ||
            titleLower == "daily top music videos" ||
            shelf.moreBrowseId == "FEmusic_charts"

    private fun isNewReleaseShelf(shelf: HomeShelf, titleLower: String): Boolean =
        titleLower == "albums & singles" ||
            titleLower == "new albums & singles" ||
            titleLower == "new releases" ||
            shelf.moreBrowseId == "FEmusic_new_releases_albums"

    private fun isExploreMoodShelf(titleLower: String): Boolean =
        titleLower == "moods & genres"
}
