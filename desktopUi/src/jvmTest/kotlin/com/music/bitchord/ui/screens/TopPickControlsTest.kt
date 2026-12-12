package com.music.bitchord.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TopPickControlsTest {
    @Test fun desktopTopPickHasSeparateRightAlignedPlayAboveCaptionOnHover() =
        runDesktopComposeUiTest(width = 900, height = 500) {
            val pick = TopPick(TopPickKind.PERSONAL_STATION)
            var played: TopPick? = null
            var clicks = 0
            setContent {
                MaterialTheme {
                    CompositionLocalProvider(
                        LocalDesktopCompactHeadings provides true,
                        LocalArtworkMotion provides false,
                    ) {
                        TopPicksShelf(
                            picks = listOf(pick),
                            listenerName = "Test",
                            onClick = { selected, _ -> played = selected; clicks++ },
                            onLongPress = null,
                        )
                    }
                }
            }
            val card = onNodeWithTag("top-pick-PERSONAL_STATION:", useUnmergedTree = true)
            val play = onNodeWithContentDescription("Play", useUnmergedTree = true)
            // The visible station title is localized (including its apostrophe).
            val caption = onNodeWithTag("top-pick-caption", useUnmergedTree = true)
            val captionBeforeHover = caption.fetchSemanticsNode().boundsInRoot
            play.assertDoesNotExist()
            card.performMouseInput { moveTo(center) }
            val cardBounds = card.fetchSemanticsNode().boundsInRoot
            val playBounds = play.fetchSemanticsNode().boundsInRoot
            assertTrue(cardBounds.contains(playBounds.center))
            assertTrue(playBounds.center.x > cardBounds.center.x)
            assertTrue(playBounds.bottom < captionBeforeHover.top)
            assertEquals(captionBeforeHover, caption.fetchSemanticsNode().boundsInRoot)
            play.performMouseInput { click() }
            runOnIdle {
                assertEquals(pick, played)
                assertEquals(1, clicks)
            }
        }
}
