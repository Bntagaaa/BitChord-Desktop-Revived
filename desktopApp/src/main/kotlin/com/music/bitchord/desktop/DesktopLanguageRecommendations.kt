package com.music.bitchord.desktop

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Fetches curated Home shelves for the user's preferred music languages
 * (and curated India Trending in those languages) instead of YouTube's raw
 * unpersonalized Explore/Trending chart.
 */
internal object DesktopLanguageRecommendations {
    private const val CACHE_TTL_MS = 20 * 60 * 1_000L
    private const val FETCH_TIMEOUT_MS = 12_000L
    private const val MAX_SONGS_PER_SHELF = 20

    private data class CacheKey(
        val codes: List<String>,
        val includeIndiaTrending: Boolean,
    )

    private data class CachedShelves(
        val fetchedAtMs: Long,
        val shelves: List<HomeShelf>,
    )

    private val lock = Any()
    private var cached: Pair<CacheKey, CachedShelves>? = null
    private var cachedNewPage: Pair<CacheKey, CachedShelves>? = null

    fun clearCache() {
        synchronized(lock) {
            cached = null
            cachedNewPage = null
        }
    }

    suspend fun loadShelves(
        languages: List<DesktopMusicLanguage>,
        includeIndiaTrending: Boolean,
    ): List<HomeShelf> {
        if (languages.isEmpty()) return emptyList()
        val key = CacheKey(languages.map { it.code }, includeIndiaTrending)
        val now = System.currentTimeMillis()
        synchronized(lock) {
            cached?.let { (existingKey, entry) ->
                if (existingKey == key && now - entry.fetchedAtMs < CACHE_TTL_MS && entry.shelves.isNotEmpty()) {
                    return entry.shelves
                }
            }
        }

        val shelves = withTimeoutOrNull(FETCH_TIMEOUT_MS) {
            coroutineScope {
                val recJob = async {
                    buildShelf(
                        title = recommendationTitle(languages),
                        subtitle = "Curated ${languageSummary(languages)} picks",
                        queriesPerLanguage = languages.map { it.recommendationQueries },
                    )
                }
                val trendingJob = if (includeIndiaTrending) {
                    async {
                        buildShelf(
                            title = indiaTrendingTitle(languages),
                            subtitle = "Popular India hits in ${languageSummary(languages)}",
                            queriesPerLanguage = languages.map { it.indiaTrendingQueries },
                        )
                    }
                } else {
                    null
                }
                listOfNotNull(recJob.await(), trendingJob?.await())
            }
        }.orEmpty()

        if (shelves.isNotEmpty()) {
            synchronized(lock) {
                cached = key to CachedShelves(System.currentTimeMillis(), shelves)
            }
        }
        return shelves
    }

    suspend fun loadNewPageShelves(
        languages: List<DesktopMusicLanguage>,
        includeIndiaTrending: Boolean,
    ): List<HomeShelf> {
        if (languages.isEmpty()) return emptyList()
        val key = CacheKey(languages.map { it.code }, includeIndiaTrending)
        val now = System.currentTimeMillis()
        synchronized(lock) {
            cachedNewPage?.let { (existingKey, entry) ->
                if (existingKey == key && now - entry.fetchedAtMs < CACHE_TTL_MS && entry.shelves.isNotEmpty()) {
                    return entry.shelves
                }
            }
        }

        val shelves = withTimeoutOrNull(FETCH_TIMEOUT_MS) {
            coroutineScope {
                val albumsJob = async { buildAlbumShelf(languages) }
                val songShelvesJob = async { loadShelves(languages, includeIndiaTrending) }
                val albumsShelf = albumsJob.await()
                val songShelves = songShelvesJob.await()
                val trendingShelf = songShelves.firstOrNull {
                    it.title.startsWith(DesktopHomeFeedPolicy.INDIA_TRENDING_PREFIX, ignoreCase = true)
                }
                val recsShelf = songShelves.firstOrNull {
                    it.title.endsWith(DesktopHomeFeedPolicy.LANGUAGE_RECOMMENDATIONS_PREFIX, ignoreCase = true)
                }
                listOfNotNull(albumsShelf, trendingShelf ?: recsShelf, if (trendingShelf != null) recsShelf else null)
            }
        }.orEmpty()

        if (shelves.isNotEmpty()) {
            synchronized(lock) {
                cachedNewPage = key to CachedShelves(System.currentTimeMillis(), shelves)
            }
        }
        return shelves
    }

    internal fun newAlbumsTitle(languages: List<DesktopMusicLanguage>): String = when (languages.size) {
        0 -> "New Albums & Singles"
        1 -> "New ${languages.first().label} Albums & Singles"
        2 -> "New ${languages[0].label} & ${languages[1].label} Albums & Singles"
        else -> "New Preferred Language Albums & Singles"
    }

    private suspend fun buildAlbumShelf(languages: List<DesktopMusicLanguage>): HomeShelf? = coroutineScope {
        val perLanguage = languages.map { lang ->
            async {
                val items = mutableListOf<BrowseItem>()
                for (query in lang.albumQueries) {
                    val found = YtMusicRepository.search(query, SearchFilter.ALBUMS)
                        .getOrNull()
                        .orEmpty()
                        .mapNotNull { (it as? SearchResult.Browse)?.item }
                    items += found
                    if (items.size >= MAX_SONGS_PER_SHELF) break
                }
                items
            }
        }.awaitAll()

        val merged = interleaveDistinctBrowseItems(perLanguage)
            .filterNot { DesktopHomeFeedPolicy.isNoisyTitle(it.title) }
            .take(MAX_SONGS_PER_SHELF)

        if (merged.isEmpty()) return@coroutineScope null
        HomeShelf(
            title = newAlbumsTitle(languages),
            subtitle = "New albums & singles in ${languageSummary(languages)}",
            items = merged.map { album ->
                ShelfItem(
                    title = album.title,
                    subtitle = album.subtitle,
                    thumbnailUrl = album.thumbnailUrl,
                    videoId = null,
                    browseId = album.browseId,
                    isVideo = false,
                )
            },
            layout = ShelfLayout.CARDS,
        )
    }

    internal fun interleaveDistinctBrowseItems(groups: List<List<BrowseItem>>): List<BrowseItem> {
        if (groups.isEmpty()) return emptyList()
        val seenIds = HashSet<String>()
        val seenTitles = HashSet<String>()
        val iterators = groups.map { it.iterator() }
        val result = mutableListOf<BrowseItem>()
        var progressed = true
        while (progressed) {
            progressed = false
            for (iterator in iterators) {
                while (iterator.hasNext()) {
                    val item = iterator.next()
                    val key = "${item.title.trim().lowercase(Locale.ROOT)}|${item.subtitle.trim().lowercase(Locale.ROOT)}"
                    if (seenIds.add(item.browseId) && seenTitles.add(key)) {
                        result += item
                        progressed = true
                        break
                    }
                }
            }
        }
        return result
    }

    internal fun recommendationTitle(languages: List<DesktopMusicLanguage>): String = when (languages.size) {
        0 -> "Language Recommendations"
        1 -> "${languages.first().label} Recommendations"
        2 -> "${languages[0].label} & ${languages[1].label} Recommendations"
        else -> "Preferred Language Recommendations"
    }

    internal fun indiaTrendingTitle(languages: List<DesktopMusicLanguage>): String = when (languages.size) {
        0 -> DesktopHomeFeedPolicy.INDIA_TRENDING_PREFIX
        1 -> "${DesktopHomeFeedPolicy.INDIA_TRENDING_PREFIX} · ${languages.first().label}"
        2 -> "${DesktopHomeFeedPolicy.INDIA_TRENDING_PREFIX} · ${languages[0].label} & ${languages[1].label}"
        else -> "${DesktopHomeFeedPolicy.INDIA_TRENDING_PREFIX} · Selected Languages"
    }

    private fun languageSummary(languages: List<DesktopMusicLanguage>): String =
        languages.joinToString(", ") { it.label }

    private suspend fun buildShelf(
        title: String,
        subtitle: String,
        queriesPerLanguage: List<List<String>>,
    ): HomeShelf? = coroutineScope {
        val perLanguageLists = queriesPerLanguage.map { queries ->
            async { fetchSongsForQueries(queries) }
        }.awaitAll()

        val merged = interleaveDistinctSongs(perLanguageLists)
            .filterNot { DesktopHomeFeedPolicy.isNoisyTitle(it.title) }
            .take(MAX_SONGS_PER_SHELF)

        if (merged.isEmpty()) return@coroutineScope null
        HomeShelf(
            title = title,
            subtitle = subtitle,
            items = merged.map { song ->
                ShelfItem(
                    title = song.title,
                    subtitle = song.artist,
                    thumbnailUrl = song.thumbnailUrl,
                    videoId = song.videoId,
                    browseId = null,
                    isVideo = false,
                )
            },
            layout = ShelfLayout.LIST,
        )
    }

    private suspend fun fetchSongsForQueries(queries: List<String>): List<Song> {
        val collected = mutableListOf<Song>()
        for (query in queries) {
            val playlistResults = YtMusicRepository.search(query, SearchFilter.PLAYLISTS)
                .getOrNull()
                .orEmpty()
                .mapNotNull { (it as? SearchResult.Browse)?.item?.browseId }
                .take(2)

            for (browseId in playlistResults) {
                val playlistId = browseId.removePrefix("VL")
                val tracks = YtMusicRepository.playlistAsAudio(playlistId)
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?: YtMusicRepository.browseSongs(browseId).getOrNull()?.songs.orEmpty()
                collected += tracks
                if (collected.size >= MAX_SONGS_PER_SHELF) break
            }
            if (collected.size >= MAX_SONGS_PER_SHELF) break
        }

        if (collected.size < 8 && queries.isNotEmpty()) {
            val fallbackSongs = YtMusicRepository.search(queries.first(), SearchFilter.SONGS)
                .getOrNull()
                .orEmpty()
                .mapNotNull { row ->
                    when (row) {
                        is SearchResult.TopTrack -> row.song
                        is SearchResult.Track -> row.song
                        is SearchResult.Browse -> null
                    }
                }
            collected += fallbackSongs
        }
        return collected
    }

    internal fun interleaveDistinctSongs(groups: List<List<Song>>): List<Song> {
        if (groups.isEmpty()) return emptyList()
        val seenIds = HashSet<String>()
        val seenTitleArtist = HashSet<String>()
        val iterators = groups.map { it.iterator() }
        val result = mutableListOf<Song>()
        var progressed = true
        while (progressed) {
            progressed = false
            for (iterator in iterators) {
                while (iterator.hasNext()) {
                    val song = iterator.next()
                    val key = "${song.title.trim().lowercase(Locale.ROOT)}|${song.artist.trim().lowercase(Locale.ROOT)}"
                    if (seenIds.add(song.videoId) && seenTitleArtist.add(key)) {
                        result += song
                        progressed = true
                        break
                    }
                }
            }
        }
        return result
    }
}
