package com.music.bitchord.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.screens.LocalDesktopCompactHeadings
import com.music.bitchord.ui.screens.VideoShelfCard
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class DesktopVideoCardsTest {
    @Test fun homeAndArtistCardsStayWidescreenWhileBetaIsOffAndClicksKeepIdentity() = runDesktopComposeUiTest(width = 1200, height = 700) {
        val previous = DesktopVideoBeta.enabled.value
        DesktopVideoBeta.enabled.value = false
        val video = ShelfItem("Music video", "Adrian Khalif · 70K views", null, "video", null, isVideo = true)
        val audio = video.copy(title = "Audio", videoId = "audio", isVideo = false)
        var clicked: Song? = null
        try {
            setContent {
                MaterialTheme {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        DesktopShelfCard(video) { clicked = it.toSong() }
                        DesktopShelfCard(audio) { clicked = it.toSong() }
                        VideoShelfCard(video, onClick = { clicked = video.toSong() })
                    }
                }
            }
            val artistVideo = onNodeWithTag("shelf-art-video", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val artistAudio = onNodeWithTag("shelf-art-audio", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val homeVideo = onNodeWithTag("home-video-art-video", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals(16f / 9, artistVideo.width / artistVideo.height, .02f)
            assertEquals(16f / 9, homeVideo.width / homeVideo.height, .02f)
            assertEquals(1f, artistAudio.width / artistAudio.height, .01f)
            onNodeWithTag("shelf-art-video", useUnmergedTree = true).performMouseInput { click() }
            runOnIdle { assertTrue(assertNotNull(clicked).isVideo); assertTrue(assertNotNull(clicked).isVideoOrigin) }
            onNodeWithTag("home-video-art-video", useUnmergedTree = true).performMouseInput { click() }
            runOnIdle { assertTrue(assertNotNull(clicked).isVideo); assertEquals("video", clicked?.videoId) }
        } finally { DesktopVideoBeta.enabled.value = previous }
    }

    @Test fun videoActionsAppearInsideArtworkAndHideOverCaption() = runDesktopComposeUiTest(width = 900, height = 500) {
        val video = ShelfItem("Music video", "Artist · 10 views", null, "video", null, isVideo = true)
        var playCount = 0
        var menuCount = 0
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDesktopCompactHeadings provides true) {
                    VideoShelfCard(video, onClick = { playCount++ }, onLongPress = { menuCount++ })
                }
            }
        }

        val cover = onNodeWithTag("home-video-art-video", useUnmergedTree = true)
        val play = onNodeWithContentDescription("Play", useUnmergedTree = true)
        val more = onNodeWithContentDescription("More", useUnmergedTree = true)
        play.assertDoesNotExist()
        more.assertDoesNotExist()

        cover.performMouseInput { moveTo(center) }
        val artworkBounds = cover.fetchSemanticsNode().boundsInRoot
        val playBounds = play.fetchSemanticsNode().boundsInRoot
        val moreBounds = more.fetchSemanticsNode().boundsInRoot
        assertTrue(artworkBounds.contains(playBounds.center))
        assertTrue(artworkBounds.contains(moreBounds.center))
        assertTrue(playBounds.center.x < artworkBounds.center.x && playBounds.center.y > artworkBounds.center.y)
        assertTrue(moreBounds.center.x > artworkBounds.center.x && moreBounds.center.y > artworkBounds.center.y)
        assertEquals(playBounds.center.y, moreBounds.center.y, 1f)
        play.performMouseInput { click() }
        more.performMouseInput { click() }
        runOnIdle {
            assertEquals(1, playCount)
            assertEquals(1, menuCount)
        }

        onNodeWithText("Music video", useUnmergedTree = true).performMouseInput { moveTo(center) }
        play.assertDoesNotExist()
        more.assertDoesNotExist()
    }
}
