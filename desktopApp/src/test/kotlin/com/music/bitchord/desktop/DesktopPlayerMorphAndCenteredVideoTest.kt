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
    fun modernSheetGeometryInterpolatesRiseAlphaAndScrimCleanly() {
        val start = desktopPlayerModernSheetGeometry(progress = 0f, windowHeightPx = 1000f)
        assertEquals(240f, start.translationYPx, 0.01f)
        assertEquals(0.92f, start.sheetScale, 0.001f)
        assertEquals(28f, start.sheetCornerRadiusDp, 0.01f)
        assertEquals(0f, start.sheetAlpha, 0.01f)
        assertEquals(0f, start.scrimAlpha, 0.01f)
        assertEquals(1f, start.backgroundScale, 0.001f)
        assertEquals(0f, start.backgroundTranslationYDp, 0.01f)
        assertEquals(0f, start.backgroundCornerRadiusDp, 0.01f)

        val mid = desktopPlayerModernSheetGeometry(progress = 0.5f, windowHeightPx = 1000f)
        assertEquals(120f, mid.translationYPx, 0.01f)
        assertEquals(0.96f, mid.sheetScale, 0.001f)
        assertEquals(14f, mid.sheetCornerRadiusDp, 0.01f)
        assertEquals(1f, mid.sheetAlpha, 0.01f)
        assertEquals(0.24f, mid.scrimAlpha, 0.01f)
        assertEquals(0.9625f, mid.backgroundScale, 0.001f)
        assertEquals(-5f, mid.backgroundTranslationYDp, 0.01f)
        assertEquals(8f, mid.backgroundCornerRadiusDp, 0.01f)

        val end = desktopPlayerModernSheetGeometry(progress = 1f, windowHeightPx = 1000f)
        assertEquals(0f, end.translationYPx, 0.01f)
        assertEquals(1f, end.sheetScale, 0.001f)
        assertEquals(0f, end.sheetCornerRadiusDp, 0.01f)
        assertEquals(1f, end.sheetAlpha, 0.01f)
        assertEquals(0.48f, end.scrimAlpha, 0.01f)
        assertEquals(0.925f, end.backgroundScale, 0.001f)
        assertEquals(-10f, end.backgroundTranslationYDp, 0.01f)
        assertEquals(16f, end.backgroundCornerRadiusDp, 0.01f)

        val overshoot = desktopPlayerModernSheetGeometry(progress = 1.0077f, windowHeightPx = 1000f)
        assertEquals(0f, overshoot.sheetCornerRadiusDp, 0.01f)
        assertEquals(0.48f, overshoot.scrimAlpha, 0.01f)
        assertEquals(0.925f, overshoot.backgroundScale, 0.001f)
        assertEquals(16f, overshoot.backgroundCornerRadiusDp, 0.01f)
        assertTrue(overshoot.sheetScale > 1f)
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

    @Test
    fun centeredVideoWaitsForRenderedFrameBeforeMorphing() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val beta = MutableStateFlow(true)
        val layoutFlow = MutableStateFlow(PlayerLayout.CENTERED)
        val videoReadySignal = mutableStateOf(false)
        val host = object : PlayerHost by DesktopPlayerHost {
            override val musicVideoEnabled = beta
            override val settings = object : PlayerSettingsSource by DesktopPlayerSettings {
                override val reduceAnimation = MutableStateFlow(true)
                override val reduceDynamicBlur = MutableStateFlow(false)
                override val syncedLyrics = MutableStateFlow(true)
                override val playerLayout = layoutFlow
            }
            override suspend fun canvasFor(song: Song): com.music.bitchord.data.canvas.CanvasArtwork? = null
            @Composable override fun rememberRemoteArtworkUrl(song: Song?): String? = null
            @Composable override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) {
                LaunchedEffect(videoId, videoReadySignal.value) {
                    onRenderedChanged(videoReadySignal.value)
                }
                Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF1F2A36), Color(0xFF3E352F)))))
            }
        }
        PlayerPlatform.install(host)
        DesktopWindowMode.exit()
        val mounted = mutableStateOf(true)
        val isVideoTrack = mutableStateOf(false)
        val song = Song("vid1", "52 Bars", "Karan Aujla", null, isVideo = true)

        try {
            setContent {
                if (mounted.value) MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) {
                    DesktopPlayerSheet(
                        visible = true,
                        onDismiss = {},
                        onOpenPip = {},
                        dragToDismiss = true,
                        morphAnchor = Rect(260f, 720f, 1020f, 778f),
                    ) { width, height ->
                        NowPlayingScreen(
                            song = song.copy(isVideo = isVideoTrack.value),
                            isPlaying = false,
                            isLoading = false,
                            position = remember { PlaybackPosition().apply { report(28_000) } },
                            durationMs = 240_000,
                            audioVersionSwitching = false,
                            qualityUpgraded = false,
                            queue = listOf(song),
                            queueIndex = 0,
                            hasPrevious = false,
                            hasNext = false,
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
                            lyrics = emptyList(),
                            lyricsSource = null,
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
            onNodeWithTag("centered-landscape-columns").assertIsDisplayed()
            val audioArtworkWidth = onNodeWithTag("landscape-artwork").fetchSemanticsNode().boundsInRoot.width

            // Switch to video while first frame is not yet rendered:
            // stays in centered artwork layout with loading indicator over blurred cover.
            runOnIdle { isVideoTrack.value = true }
            mainClock.advanceTimeBy(400)
            onNodeWithTag("centered-landscape-columns").assertIsDisplayed()
            onNodeWithTag("centered-video-loading").assertIsDisplayed()
            onNodeWithTag("centered-video-layout").assertDoesNotExist()
            assertEquals(
                audioArtworkWidth,
                onNodeWithTag("landscape-artwork").fetchSemanticsNode().boundsInRoot.width,
                1f,
            )

            // Once video renders its first frame, loading overlay clears and morphs to full-bleed video.
            runOnIdle { videoReadySignal.value = true }
            mainClock.advanceTimeBy(600)
            onNodeWithTag("centered-video-loading").assertDoesNotExist()
            onNodeWithTag("centered-video-layout").assertIsDisplayed()
            val root = onRoot().fetchSemanticsNode().boundsInRoot
            val stage = onNodeWithTag("centered-video-stage").fetchSemanticsNode().boundsInRoot
            assertEquals(root.width, stage.width, 2f)
            assertEquals(root.height, stage.height, 2f)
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

    @Test
    fun centeredVideoReopeningAlreadyLiveStreamSkipsLoadingOverlay() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val beta = MutableStateFlow(true)
        val layoutFlow = MutableStateFlow(PlayerLayout.CENTERED)
        val host = object : PlayerHost by DesktopPlayerHost {
            override val musicVideoEnabled = beta
            override val settings = object : PlayerSettingsSource by DesktopPlayerSettings {
                override val reduceAnimation = MutableStateFlow(true)
                override val reduceDynamicBlur = MutableStateFlow(false)
                override val syncedLyrics = MutableStateFlow(true)
                override val playerLayout = layoutFlow
            }
            override suspend fun canvasFor(song: Song): com.music.bitchord.data.canvas.CanvasArtwork? = null
            @Composable override fun rememberRemoteArtworkUrl(song: Song?): String? = song?.thumbnailUrl
            override fun isMusicVideoRendered(videoId: String): Boolean = videoId == "vid-live"
            @Composable override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) {
                Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF1F2A36), Color(0xFF3E352F)))))
            }
        }
        PlayerPlatform.install(host)
        DesktopWindowMode.exit()
        val mounted = mutableStateOf(true)
        val song = Song("vid-live", "52 Bars", "Karan Aujla", null, isVideo = true)

        try {
            setContent {
                if (mounted.value) MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) {
                    DesktopPlayerSheet(
                        visible = true,
                        onDismiss = {},
                        onOpenPip = {},
                        dragToDismiss = true,
                        morphAnchor = Rect(260f, 720f, 1020f, 778f),
                    ) { width, height ->
                        NowPlayingScreen(
                            song = song,
                            isPlaying = true,
                            isLoading = false,
                            position = remember { PlaybackPosition().apply { report(28_000) } },
                            durationMs = 240_000,
                            audioVersionSwitching = false,
                            qualityUpgraded = false,
                            queue = listOf(song),
                            queueIndex = 0,
                            hasPrevious = false,
                            hasNext = false,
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
                            lyrics = listOf(LyricLine(0, "Live video lyric line")),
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

            mainClock.advanceTimeBy(400)
            onNodeWithTag("centered-video-loading").assertDoesNotExist()
            onNodeWithTag("centered-video-layout").assertIsDisplayed()
            onNodeWithTag("centered-lyric-strip").assertIsDisplayed()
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

    @Test
    fun preferMusicOnlyConvertsPlaylistVideosButRespectsManualAndSearchVideos() {
        val playlistVideo = Song(
            videoId = "vid-playlist",
            title = "Playlist Video",
            artist = "Artist",
            thumbnailUrl = null,
            isVideo = true,
            queueEntryId = "entry-1",
            playbackSourceType = com.music.bitchord.data.model.PlaybackSourceType.BROWSE,
        )
        val searchVideo = playlistVideo.copy(
            videoId = "vid-search",
            queueEntryId = "entry-2",
            playbackSourceType = com.music.bitchord.data.model.PlaybackSourceType.SEARCH,
        )
        val audioSong = playlistVideo.copy(videoId = "aud-1", isVideo = false, queueEntryId = "entry-3")

        // Playlist video is auto-converted when preferMusicOnly is enabled.
        assertTrue(shouldAutoPreferMusicAudio(playlistVideo, preferMusicOnly = true, manualVideoKeys = emptySet()))
        // Disabled setting never auto-converts.
        assertFalse(shouldAutoPreferMusicAudio(playlistVideo, preferMusicOnly = false, manualVideoKeys = emptySet()))
        // Audio track never triggers conversion.
        assertFalse(shouldAutoPreferMusicAudio(audioSong, preferMusicOnly = true, manualVideoKeys = emptySet()))
        // Video played directly from Search is respected, not forced to audio.
        assertFalse(shouldAutoPreferMusicAudio(searchVideo, preferMusicOnly = true, manualVideoKeys = emptySet()))
        // Video explicitly switched to by the user is respected, not forced back to audio.
        assertFalse(shouldAutoPreferMusicAudio(playlistVideo, preferMusicOnly = true, manualVideoKeys = setOf("entry-1")))
        // Also respected by videoId even when queueEntryId changes or is absent after sync.
        assertFalse(shouldAutoPreferMusicAudio(playlistVideo.copy(queueEntryId = "entry-changed"), preferMusicOnly = true, manualVideoKeys = setOf("vid-playlist")))
        assertFalse(shouldAutoPreferMusicAudio(playlistVideo.copy(queueEntryId = null), preferMusicOnly = true, manualVideoKeys = setOf("vid-playlist")))
    }
}
