package com.music.bitchord.desktop

import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Direct addon search across all enabled user-added addon sources, plus persisted history.
 */
internal object DesktopAddonSearch {
    private const val KEY_HISTORY = "addon_search_history_v1"
    private const val MAX_HISTORY = 12
    private const val PER_ADDON_LIMIT = 20

    private val persistence = DesktopPersistence()
    private val _history = MutableStateFlow(
        persistence.string(KEY_HISTORY, "")
            .split('\n')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct(),
    )
    val history: StateFlow<List<String>> = _history

    fun record(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val next = (listOf(trimmed) + _history.value.filterNot { it.equals(trimmed, ignoreCase = true) })
            .take(MAX_HISTORY)
        _history.value = next
        persistence.saveString(KEY_HISTORY, next.joinToString("\n"))
    }

    fun remove(query: String) {
        val next = _history.value.filterNot { it == query }
        _history.value = next
        persistence.saveString(KEY_HISTORY, next.joinToString("\n"))
    }

    fun clear() {
        _history.value = emptyList()
        persistence.saveString(KEY_HISTORY, "")
    }

    suspend fun searchAll(
        configs: List<DesktopSourceConfig>,
        query: String,
    ): Result<List<Song>> = runCatching {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@runCatching emptyList()
        val enabledAddons = configs.filter {
            it.enabled && it.isComplete && it.kind == DesktopSourceKind.ADDON
        }
        if (enabledAddons.isEmpty()) return@runCatching emptyList()
        val lists = coroutineScope {
            enabledAddons.map { config ->
                async {
                    DesktopAddonSource.search(config, trimmed, PER_ADDON_LIMIT)
                        .getOrDefault(emptyList())
                        .mapNotNull { (it as? SearchResult.Track)?.song }
                }
            }.awaitAll()
        }
        val merged = mutableListOf<Song>()
        val maxLen = lists.maxOfOrNull { it.size } ?: 0
        val seen = HashSet<String>()
        for (i in 0 until maxLen) {
            for (list in lists) {
                val song = list.getOrNull(i) ?: continue
                if (seen.add(song.videoId)) merged += song
            }
        }
        merged
    }
}
