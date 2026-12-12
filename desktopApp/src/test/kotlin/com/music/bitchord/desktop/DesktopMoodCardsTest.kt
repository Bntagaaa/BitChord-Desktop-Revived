package com.music.bitchord.desktop

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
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

        val caption = onNodeWithText("Energy", useUnmergedTree = true)
        val captionCenter = caption.fetchSemanticsNode().boundsInRoot.center
        onRoot().performMouseInput { moveTo(Offset(captionCenter.x, captionCenter.y - 50f)) }

        onNodeWithContentDescription("More", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithContentDescription("Play", useUnmergedTree = true).performMouseInput { click() }
        runOnIdle { assertEquals(TopPickMood.ENERGY, playedMood) }
    }
}
