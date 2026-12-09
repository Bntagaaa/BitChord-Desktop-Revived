package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.music.bitchord.data.model.SearchResult
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

class DesktopQuickSearchBackdropTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun quickSearchFrostsThePlayerAndReturnsToThePageAfterDismissal() {
        val showPlayer = mutableStateOf(false)
        compose.setContent {
            val page = remember { HazeState() }
            val player = remember { HazeState() }
            val search = remember { DesktopQuickSearchState<SearchResult>(::quickSearchEntryKey) }
            val focus = remember { FocusRequester() }
            Box(Modifier.fillMaxSize().testTag("scene")) {
                Box(Modifier.fillMaxSize().hazeSource(page).background(Color.Red))
                DesktopPlayerSheet(
                    visible = showPlayer.value,
                    onDismiss = { showPlayer.value = false },
                    dragToDismiss = false,
                    modifier = Modifier.hazeSource(player),
                ) { _, _ ->
                    Box(Modifier.fillMaxSize().background(Color.Blue))
                }
                CompositionLocalProvider(LocalDesktopHaze provides if (showPlayer.value) player else page) {
                    DesktopQuickSearch(search, focus, onSelect = {}, onSearchAll = {}, onDismiss = {})
                }
            }
        }

        fun cardPixel(): Color {
            val image = compose.onNodeWithTag("scene").captureToImage().toPixelMap()
            val top = (image.height * 0.08f).toInt().coerceIn(16, 72)
            return image[image.width / 2, top + 7]
        }

        val home = cardPixel()
        assertTrue(home.red > home.blue + 0.12f, "Home color should contribute to Quick Search: $home")
        compose.runOnIdle { showPlayer.value = true }
        val player = cardPixel()
        assertTrue(player.blue > player.red + 0.12f, "Player color should contribute to Quick Search: $player")
        compose.runOnIdle { showPlayer.value = false }
        val restored = cardPixel()
        assertTrue(restored.red > restored.blue + 0.12f, "Home color should return to Quick Search: $restored")
    }
}
