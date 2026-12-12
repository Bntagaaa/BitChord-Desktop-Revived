package com.music.bitchord.desktop

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.ui.screens.LocalDesktopCompactHeadings
import com.music.bitchord.ui.screens.MoodGridPage
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DesktopMoodCardsTest {
    @Test
    fun moodArtworkHoverShowsOnlyPlay() = runDesktopComposeUiTest(width = 900, height = 500) {
        var playedMood: TopPickMood? = null
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDesktopCompactHeadings provides true) {
                    MoodGridPage(
                        gridState = rememberLazyGridState(),
                        onClick = { mood, _ -> playedMood = mood },
                        contentPadding = PaddingValues(0.dp),
                        artworkMotion = false,
                    )
                }
            }
        }

        val cover = onNodeWithTag("mood-art-ENERGY", useUnmergedTree = true)
        cover.performMouseInput { moveTo(center) }

        onNodeWithContentDescription("More", useUnmergedTree = true).assertDoesNotExist()
        val play = onNodeWithContentDescription("Play", useUnmergedTree = true)
        val artCenter = cover.fetchSemanticsNode().boundsInRoot.center
        val playCenter = play.fetchSemanticsNode().boundsInRoot.center
        assertEquals(artCenter.x, playCenter.x, 1f)
        assertEquals(artCenter.y, playCenter.y, 1f)
        play.performMouseInput { click() }
        runOnIdle { assertEquals(TopPickMood.ENERGY, playedMood) }
    }
}
