package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.PlayerLayout
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.player.PlayerSettingsSource
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopPlayerMorphAndCenteredVideoTest {

    @Test
    fun morphGeometryInterpolatesFromMiniPlayerPillToFullWindow() {
        val anchor = Rect(left = 260f, top = 720f, right = 1020f, bottom = 778f)
        val start = desktopPlayerMorphGeometry(anchor, windowWidthPx = 1280f, windowHeightPx = 800f, progress = 0f)
        assertEquals(260f, start.leftPx, 0.01f)
        assertEquals(720f, start.topPx, 0.01f)
        assertEquals(760f, start.widthPx, 0.01f)
        assertEquals(58f, start.heightPx, 0.01f)
        assertEquals(29f, start.cornerRadiusPx, 0.01f)
        assertEquals(0f, start.contentAlpha, 0.01f)
        assertEquals(0f, start.containerAlpha, 0.01f)

        val mid = desktopPlayerMorphGeometry(anchor, windowWidthPx = 1280f, windowHeightPx = 800f, progress = 0.5f)
        assertEquals(130f, mid.leftPx, 0.01f)
        assertEquals(360f, mid.topPx, 0.01f)
        assertEquals(1020f, mid.widthPx, 0.01f)
        assertEquals(429f, mid.heightPx, 0.01f)
        assertTrue(mid.cornerRadiusPx in 19f..20f)
        assertTrue(mid.contentScale in 0.85f..0.95f)
        assertEquals(1f, mid.contentAlpha, 0.01f)
        assertEquals(1f, mid.containerAlpha, 0.01f)

        val end = desktopPlayerMorphGeometry(anchor, windowWidthPx = 1280f, windowHeightPx = 800f, progress = 1f)
        assertEquals(0f, end.leftPx, 0.01f)
        assertEquals(0f, end.topPx, 0.01f)
        assertEquals(1280f, end.widthPx, 0.01f)
        assertEquals(800f, end.heightPx, 0.01f)
        assertEquals(0f, end.cornerRadiusPx, 0.01f)
        assertEquals(1f, end.contentScale, 0.01f)
        assertEquals(1f, end.contentAlpha, 0.01f)
        assertEquals(1f, end.containerAlpha, 0.01f)
    }

    @Test
    fun floatingPlayerAnchorEnablesMorphWhileOldTopPlayerDisablesIt() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val visible = mutableStateOf(true)
        val anchor = mutableStateOf<Rect?>(Rect(260f, 720f, 1020f, 778f))
        val morphProgress = mutableFloatStateOf(0f)
        var morphActive = false

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) {
                DesktopPlayerSheet(
                    visible = visible.value,
                    onDismiss = { visible.value = false },
                    dragToDismiss = false,
                    morphAnchor = anchor.value,
                    morphProgressOut = morphProgress,
                    onMorphActiveChanged = { morphActive = it },
                ) { _, _ ->
                    Box(Modifier.fillMaxSize().background(Color.Black))
                }
            }
        }
        mainClock.advanceTimeBy(1_200)
        assertTrue(morphActive, "Floating mini-player anchor must activate container morph even when dragToDismiss is false")
        assertTrue(morphProgress.floatValue >= 0.99f, "Morph spring must settle to 1f when open")
        onNodeWithTag("desktop-player-morph-container").assertIsDisplayed()

        // Close and reopen without anchor (old top player style).
        runOnIdle { visible.value = false }
        mainClock.advanceTimeBy(1_200)
        assertFalse(morphActive, "Morph state must clear after sheet unmounts")
        assertEquals(0f, morphProgress.floatValue, 0.01f)

        runOnIdle {
            anchor.value = null
            visible.value = true
        }
        mainClock.advanceTimeBy(600)
        assertFalse(morphActive, "Old top player (null morphAnchor) must not activate container morph")
        assertEquals(0f, morphProgress.floatValue, 0.01f)
        onNodeWithTag("desktop-player-morph-container").assertDoesNotExist()
    }

    @Test
    fun centeredVideoPlayerFullBleedAndSplitViewOnlyForCenteredLayout() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val beta = MutableStateFlow(true)
        val layoutFlow = MutableStateFlow(PlayerLayout.CENTERED)
        val host = object : PlayerHost by DesktopPlayerHost {
            override val musicVideoEnabled = beta
            override val settings = object : PlayerSettingsSource by DesktopPlayerSettings {
                override val reduceAnimation = MutableStateFlow(true)
                override val reduceDynamicBlur = MutableStateFlow(true)
                override val syncedLyrics = MutableStateFlow(true)
                override val playerLayout = layoutFlow
            }
            override suspend fun canvasFor(song: Song): com.music.bitchord.data.canvas.CanvasArtwork? = null
            @Composable override fun rememberRemoteArtworkUrl(song: Song?): String? = null
            @Composable override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) {
                LaunchedEffect(videoId) { onRenderedChanged(true) }
                Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF1F2A36), Color(0xFF3E352F)))))
            }
        }
        PlayerPlatform.install(host)
        DesktopWindowMode.exit()
        val mounted = mutableStateOf(true)
        val isVideoTrack = mutableStateOf(false)
        val song = Song("vid1", "52 Bars", "Karan Aujla", null, isVideo = true)
        val queue = listOf(song, song.copy(videoId = "vid2", title = "On Top"))

        try {
            setContent {
                if (mounted.value) MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) {
                    val activeSong = song.copy(isVideo = isVideoTrack.value)
                    DesktopPlayerSheet(
                        visible = true,
                        onDismiss = {},
                        onOpenPip = {},
                        dragToDismiss = true,
                        morphAnchor = Rect(260f, 720f, 1020f, 778f),
                    ) { width, height ->
                        NowPlayingScreen(
                            song = activeSong,
                            isPlaying = false,
                            isLoading = false,
                            position = remember { PlaybackPosition().apply { report(28_000) } },
                            durationMs = 240_000,
                            audioVersionSwitching = false,
                            qualityUpgraded = false,
                            queue = queue,
                            queueIndex = 0,
                            hasPrevious = false,
                            hasNext = true,
                            repeatMode = 0,
                            shuffleEnabled = false,
                            autoplayEnabled = false,
                            signedIn = true,
                            accountName = null,
                            likeStatus = LikeStatus.INDIFFERENT,
                            onToggleLike = {},
                            onPlayPause = {},
                            onNext = {},
                            onPrevious = {},
                            onBlockedControl = {},
                            onSeek = {},
                            onSeekFraction = {},
                            onToggleShuffle = {},
                            onCycleRepeat = {},
                            onToggleAutoplay = {},
                            onJumpTo = {},
                            onRemoveFromQueue = {},
                            onMoveInQueue = { _, _ -> },
                            onClearQueue = {},
                            onOpenMenu = {},
                            onOpenAlbum = {},
                            onOpenArtist = { _, _ -> },
                            onOpenPlaybackSource = {},
                            onListenTogether = {},
                            lyrics = listOf(
                                LyricLine(0, "Ah-ah, ah-ah, ah-ah, ah-ah"),
                                LyricLine(40_000, "Next lyric line"),
                            ),
                            lyricsSource = LyricsSource.KUGOU,
                            lyricsProviderStates = emptyMap(),
                            onSelectLyricsProvider = {},
                            lyricsUnavailable = false,
                            lyricsOffsetOpen = false,
                            onDismissLyricsOffset = {},
                            windowWidth = width,
                            windowHeight = height,
                        )
                    }
                }
            }

            mainClock.advanceTimeBy(1_200)
            val audioControlsWidth = onNodeWithTag("centered-stack-controls").fetchSemanticsNode().boundsInRoot.width
            onNodeWithTag("centered-lyric-strip").assertIsDisplayed()

            // Switch Audio -> Video: controls widen and lyric strip remains enabled.
            runOnIdle { isVideoTrack.value = true }
            mainClock.advanceTimeBy(600)
            onNodeWithTag("centered-video-layout").assertIsDisplayed()
            onNodeWithTag("centered-lyric-strip").assertIsDisplayed()
            val videoControlsWidth = onNodeWithTag("centered-video-controls").fetchSemanticsNode().boundsInRoot.width
            assertTrue(videoControlsWidth > audioControlsWidth, "Video controls should widen from audio width")
            onNodeWithTag("desktop-video-sidebar").assertDoesNotExist()
            onAllNodesWithContentDescription("Toggle fullscreen").assertCountEquals(1)

            // Full-bleed default: video covers full root.
            val root = onRoot().fetchSemanticsNode().boundsInRoot
            val fullStage = onNodeWithTag("centered-video-stage").fetchSemanticsNode().boundsInRoot
            assertEquals(root.width, fullStage.width, 2f)
            assertEquals(root.height, fullStage.height, 2f)

            // Open Up next -> split view with 16:9 left card + right queue pane.
            onNodeWithContentDescription("Up next").performClick()
            mainClock.advanceTimeBy(600)
            onNodeWithTag("centered-video-queue-pane").assertIsDisplayed()
            val splitStage = onNodeWithTag("centered-video-stage").fetchSemanticsNode().boundsInRoot
            val queuePane = onNodeWithTag("centered-video-queue-pane").fetchSemanticsNode().boundsInRoot
            assertTrue(splitStage.width < root.width * 0.55f, "Video must shrink to left card in split view")
            assertEquals(16f / 9f, splitStage.width / splitStage.height, 0.08f)
            assertTrue(splitStage.right <= queuePane.left + 2f, "Queue pane must not overlap the video card")

            // Switch to Lyrics pane.
            onNodeWithContentDescription("Lyrics").performClick()
            mainClock.advanceTimeBy(600)
            onNodeWithTag("centered-video-lyrics-pane").assertIsDisplayed()

            // Click the video card to collapse back to full-bleed.
            onNodeWithTag("centered-video-stage").performClick()
            mainClock.advanceTimeBy(600)
            val returnedStage = onNodeWithTag("centered-video-stage").fetchSemanticsNode().boundsInRoot
            assertEquals(root.width, returnedStage.width, 2f)
            assertEquals(root.height, returnedStage.height, 2f)

            // Switching to CLASSIC layout falls back to classic DesktopMusicVideoLayout.
            runOnIdle { layoutFlow.value = PlayerLayout.CLASSIC }
            mainClock.advanceTimeBy(500)
            onNodeWithTag("centered-video-layout").assertDoesNotExist()
            onNodeWithTag("desktop-video-sidebar").assertIsDisplayed()
        } finally {
            runOnIdle {
                mounted.value = false
                beta.value = false
                DesktopWindowMode.exit()
            }
            waitForIdle()
            PlayerPlatform.install(DesktopPlayerHost)
        }
    }
}
