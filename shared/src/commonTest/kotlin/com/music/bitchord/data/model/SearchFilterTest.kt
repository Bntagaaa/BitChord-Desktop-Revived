package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchFilterTest {

    @Test
    fun librarySearchFilterDefinesCorrectParamsAndRequiresAuth() {
        val filter = SearchFilter.LIBRARY
        assertEquals("Library", filter.label)
        assertEquals("agIYBA==", filter.params)
        assertTrue(filter.requiresAuth)
    }

    @Test
    fun publicCatalogSearchFiltersDoNotRequireAuth() {
        val publicFilters = listOf(
            SearchFilter.ALL,
            SearchFilter.SONGS,
            SearchFilter.VIDEOS,
            SearchFilter.ALBUMS,
            SearchFilter.ARTISTS,
            SearchFilter.PLAYLISTS,
        )
        for (filter in publicFilters) {
            assertFalse(filter.requiresAuth, "${filter.name} should not require auth")
        }
    }

    @Test
    fun allFiltersHaveDistinctNonEmptyLabels() {
        val labels = SearchFilter.entries.map { it.label }
        assertEquals(labels.distinct().size, labels.size)
        assertTrue(labels.all { it.isNotBlank() })
    }
}
