package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.PlayerLayout
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Exercise the real slot contents; a one-box control placeholder missed the overlap. */
@OptIn(ExperimentalTestApi::class)
class DesktopLandscapePlayerTest {
    @Test fun actualLandscapePlayerAnimatesBetweenItsMainAndLyricsLayouts() = verify(1360, 800)
    @Test fun actualCompactLandscapePlayerKeepsItsOutputCaptionBelowTheButtons() = verify(900, 420)
    @Test fun scaledDesktopWindowCentersVisibleButtonsAndKeepsLyricsControlsUnclipped() =
        verify(1920, 1010, density = 1.25f, reduceBlur = false, verifyScroll = false)

    @Test fun changingTracksWithLyricsOpenRevealsTheRealMetadataForTwoSeconds() =
        verify(1000, 600, verifyTrackChange = true)

    @Test fun expandedOutputPillAndCaptionOpenTheDesktopPortal() = verify(1360, 800, verifyOutputMenu = true)

    @Test fun bestPartSeeksOnceAndDoesNotCarryTheOldTargetToTheNextSong() =
        verify(1360, 800, verifyBestPart = true)

    @Test fun classicFullBleedUsesLiquidGlassChromeCenteredTransportAndWideLyrics() =
        verifyFullBleed(layout = PlayerLayout.CLASSIC, expectFullBleed = true)

    @Test fun centeredLayoutIgnoresClassicFullBleedArtwork() =
        verifyFullBleed(layout = PlayerLayout.CENTERED, expectFullBleed = false)

    @Test fun classicFullBleedVideoUsesCenteredMusicVideoLayout() =
        kotlinx.coroutines.test.runTest(timeout = 3.minutes) {
            val width = 1600
            val height = 900
            val uiTest = createDesktopComposeUiTest(width = width, height = height)
            uiTest.runTest {
                with(uiTest) {
                    mainClock.autoAdvance = false
                    val lastScreen = MutableStateFlow(LastPlayerScreen.MAIN)
                    val videoReadyState = mutableStateOf(false)
                    val host = object : PlayerHost by DesktopPlayerHost {
                        override val musicVideoEnabled = MutableStateFlow(true)
                        override val musicVideoQuality = MutableStateFlow(
                            MusicVideoQualityUi(heights = listOf(1080, 720), activeHeight = 1080),
                        )
                        override val settings = object : PlayerSettingsSource by DesktopPlayerSettings {
                            override val lastPlayerScreen = lastScreen
                            override val playerLayout = MutableStateFlow(PlayerLayout.CLASSIC)
                            override val fullBleedArtwork = MutableStateFlow(true)
                            override val reduceAnimation = MutableStateFlow(false)
                            override val reduceDynamicBlur = MutableStateFlow(true)
                            override val animatedCanvas = MutableStateFlow(false)
                            override val hideSongStatus = MutableStateFlow(false)
                            override val hideVolumeBar = MutableStateFlow(false)
                            override val syncedLyrics = MutableStateFlow(true)
                            override fun setLastPlayerScreen(value: LastPlayerScreen) { lastScreen.value = value }
                        }
                        override suspend fun canvasFor(song: Song): com.music.bitchord.data.canvas.CanvasArtwork? = null
                        @Composable override fun rememberRemoteArtworkUrl(song: Song?): String? = null
                        @Composable override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) {
                            LaunchedEffect(videoId, videoReadyState.value) { onRenderedChanged(videoReadyState.value) }
                            Box(modifier)
                        }
                    }
                    PlayerPlatform.install(host)
                    DesktopWindowMode.exit()
                    val mounted = mutableStateOf(true)
                    val song = Song("video-a", "Classic Full Bleed Video", "Test Artist", null, isVideo = true)
                    val playhead = PlaybackPosition().apply { report(28_000) }
                    try {
                        setContent {
                            if (mounted.value) MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) {
                                DesktopPlayerSheet(true, onDismiss = {}, dragToDismiss = false) { windowWidth, windowHeight ->
                                    NowPlayingScreen(song = song, isPlaying = false, isLoading = false,
                                        position = playhead, durationMs = 400_000,
                                        audioVersionSwitching = false, qualityUpgraded = false,
                                        queue = listOf(song), queueIndex = 0, hasPrevious = true, hasNext = true,
                                        repeatMode = 0, shuffleEnabled = false, autoplayEnabled = false,
                                        signedIn = true, accountName = null, likeStatus = LikeStatus.INDIFFERENT,
                                        onToggleLike = {}, onPlayPause = {}, onNext = {}, onPrevious = {},
                                        onBlockedControl = {}, onSeek = {}, onSeekFraction = {}, onToggleShuffle = {},
                                        onCycleRepeat = {}, onToggleAutoplay = {}, onJumpTo = {}, onRemoveFromQueue = {},
                                        onMoveInQueue = { _, _ -> }, onClearQueue = {}, onOpenMenu = {}, onOpenAlbum = {},
                                        onOpenArtist = { _, _ -> }, onOpenPlaybackSource = {}, onListenTogether = {},
                                        lyrics = listOf(LyricLine(0, "First lyric"), LyricLine(20_000, "Current lyric")),
                                        lyricsSource = LyricsSource.KUGOU, lyricsProviderStates = emptyMap(),
                                        onSelectLyricsProvider = {}, lyricsUnavailable = false, lyricsOffsetOpen = false,
                                        onDismissLyricsOffset = {}, windowWidth = windowWidth, windowHeight = windowHeight)
                                }
                            }
                        }
                        mainClock.advanceTimeBy(800)
                        waitForIdle()
                        // While loading, stays natively in Classic full-bleed with blurred left cover + spinner.
                        onNodeWithTag("desktop-video-sidebar").assertDoesNotExist()
                        onNodeWithTag("classic-fullbleed-layout").assertIsDisplayed()
                        onNodeWithTag("landscape-fullbleed-artwork").assertIsDisplayed()
                        onNodeWithTag("classic-video-loading").assertIsDisplayed()
                        val loadingControls = onNodeWithTag("landscape-main-controls").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertTrue(loadingControls.left.value > width / 2f,
                            "Loading controls should stay in Classic's right pane: $loadingControls")

                        // Opening Lyrics while video loads keeps Classic's full-bleed cover and wide lyrics pane.
                        onNodeWithContentDescription("Lyrics").performClick()
                        mainClock.advanceTimeBy(800)
                        waitForIdle()
                        onNodeWithTag("landscape-lyrics-body").assertIsDisplayed()
                        onNodeWithTag("landscape-fullbleed-artwork").assertIsDisplayed()
                        onNodeWithTag("landscape-fullbleed-artwork").performMouseInput { click(Offset(100f, 250f)) }
                        mainClock.advanceTimeBy(800)
                        waitForIdle()

                        // Once the video frame renders, morph to 100% full-bleed cinema with Centered HUD.
                        runOnIdle { videoReadyState.value = true }
                        mainClock.advanceTimeBy(1200)
                        waitForIdle()
                        onNodeWithTag("centered-video-layout").assertIsDisplayed()
                        val cinemaStage = onNodeWithTag("centered-video-stage").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertEquals(0f, cinemaStage.left.value, 1f)
                        assertEquals(0f, cinemaStage.top.value, 1f)
                        assertEquals(width.toFloat(), cinemaStage.right.value, 1f)
                        assertEquals(height.toFloat(), cinemaStage.bottom.value, 1f)
                        onNodeWithTag("centered-video-controls").assertIsDisplayed()
                        onNodeWithTag("centered-video-quality").assertIsDisplayed()
                        onNodeWithTag("centered-apple-top-right-pill").assertIsDisplayed()
                        onNodeWithTag("centered-apple-bottom-right-pill").assertIsDisplayed()

                        onNodeWithContentDescription("Lyrics").performClick()
                        mainClock.advanceTimeBy(800)
                        waitForIdle()
                        val videoLyrics = onNodeWithTag("centered-video-lyrics-pane").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertTrue(videoLyrics.right.value > 1400f, "Video split lyrics should use Classic wide right pane: $videoLyrics")
                        val splitStage = onNodeWithTag("centered-video-stage").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertTrue(splitStage.right.value < width / 2f + 40f, "Split video card should sit on the left: $splitStage")

                        onNodeWithContentDescription("Up next").performClick()
                        mainClock.advanceTimeBy(800)
                        waitForIdle()
                        onNodeWithTag("centered-video-queue-pane").assertIsDisplayed()

                        // Clicking the split video card returns to full-bleed cinema.
                        onNodeWithTag("centered-video-stage").performClick()
                        mainClock.advanceTimeBy(800)
                        waitForIdle()
                        val restoredCinema = onNodeWithTag("centered-video-stage").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertEquals(width.toFloat(), restoredCinema.right.value, 1f)
                    } finally {
                        runOnIdle { mounted.value = false; DesktopWindowMode.exit() }
                        waitForIdle()
                        PlayerPlatform.install(DesktopPlayerHost)
                    }
                }
            }
        }

    private fun verifyFullBleed(layout: PlayerLayout, expectFullBleed: Boolean) =
        kotlinx.coroutines.test.runTest(timeout = 3.minutes) {
            val width = 1600
            val height = 900
            val uiTest = createDesktopComposeUiTest(width = width, height = height)
            uiTest.runTest {
                with(uiTest) {
                    mainClock.autoAdvance = false
                    val lastScreen = MutableStateFlow(LastPlayerScreen.MAIN)
                    val host = object : PlayerHost by DesktopPlayerHost {
                        override val settings = object : PlayerSettingsSource by DesktopPlayerSettings {
                            override val lastPlayerScreen = lastScreen
                            override val playerLayout = MutableStateFlow(layout)
                            override val fullBleedArtwork = MutableStateFlow(true)
                            override val reduceAnimation = MutableStateFlow(false)
                            override val reduceDynamicBlur = MutableStateFlow(true)
                            override val animatedCanvas = MutableStateFlow(false)
                            override val hideSongStatus = MutableStateFlow(false)
                            override val hideVolumeBar = MutableStateFlow(false)
                            override val syncedLyrics = MutableStateFlow(true)
                            override fun setLastPlayerScreen(value: LastPlayerScreen) { lastScreen.value = value }
                        }
                        override suspend fun canvasFor(song: Song): com.music.bitchord.data.canvas.CanvasArtwork? = null
                        @Composable override fun rememberRemoteArtworkUrl(song: Song?): String? = song?.thumbnailUrl
                    }
                    PlayerPlatform.install(host)
                    DesktopWindowMode.exit()
                    val mounted = mutableStateOf(true)
                    val previewArtwork = DesktopPipUiTest.fixtureArtwork()
                    val song = Song("fullbleed-a", "Full Bleed Track", "Test Artist", previewArtwork.toURI().toString())
                    val playhead = PlaybackPosition().apply { report(28_000) }
                    try {
                        setContent {
                            if (mounted.value) MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) {
                                DesktopPlayerSheet(true, onDismiss = {}, dragToDismiss = false) { windowWidth, windowHeight ->
                                    NowPlayingScreen(song = song, isPlaying = false, isLoading = false,
                                        position = playhead, durationMs = 400_000,
                                        audioVersionSwitching = false, qualityUpgraded = false,
                                        queue = listOf(song), queueIndex = 0, hasPrevious = true, hasNext = true,
                                        repeatMode = 0, shuffleEnabled = false, autoplayEnabled = false,
                                        signedIn = true, accountName = null, likeStatus = LikeStatus.INDIFFERENT,
                                        onToggleLike = {}, onPlayPause = {}, onNext = {}, onPrevious = {},
                                        onBlockedControl = {}, onSeek = {}, onSeekFraction = {}, onToggleShuffle = {},
                                        onCycleRepeat = {}, onToggleAutoplay = {}, onJumpTo = {}, onRemoveFromQueue = {},
                                        onMoveInQueue = { _, _ -> }, onClearQueue = {}, onOpenMenu = {}, onOpenAlbum = {},
                                        onOpenArtist = { _, _ -> }, onOpenPlaybackSource = {}, onListenTogether = {},
                                        lyrics = listOf(LyricLine(0, "First lyric"), LyricLine(20_000, "Current lyric")),
                                        lyricsSource = LyricsSource.KUGOU, lyricsProviderStates = emptyMap(),
                                        onSelectLyricsProvider = {}, lyricsUnavailable = false, lyricsOffsetOpen = false,
                                        onDismissLyricsOffset = {}, windowWidth = windowWidth, windowHeight = windowHeight)
                                }
                            }
                        }
                        mainClock.advanceTimeBy(2500)
                        waitForIdle()
                        if (!expectFullBleed) {
                            onNodeWithTag("landscape-fullbleed-artwork").assertDoesNotExist()
                            return@runTest
                        }
                        val bleed = onNodeWithTag("landscape-fullbleed-artwork").getUnclippedBoundsInRoot()
                        val expectedWidth = classicFullBleedWidth(
                            androidx.compose.ui.unit.Dp(width.toFloat()),
                            androidx.compose.ui.unit.Dp(height.toFloat()),
                        )
                        assertEquals(0f, bleed.left.value, 1f)
                        assertEquals(0f, bleed.top.value, 1f)
                        assertEquals(height.toFloat(), bleed.bottom.value, 1f)
                        assertEquals(expectedWidth.value, bleed.right.value, 1f)
                        onNodeWithTag("landscape-artwork").assertDoesNotExist()
                        onNodeWithTag("landscape-output-controls").assertDoesNotExist()

                        val topRightPill = onNodeWithTag("centered-apple-top-right-pill").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertTrue(topRightPill.right.value > width - 100f && topRightPill.top.value < 100f)
                        val bottomRightPill = onNodeWithTag("centered-apple-bottom-right-pill").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertTrue(bottomRightPill.right.value > width - 100f && bottomRightPill.bottom.value > height - 100f)
                        onNodeWithContentDescription("Shuffle off").assertIsDisplayed()
                        onNodeWithContentDescription("Repeat off").assertIsDisplayed()
                        val mainControls = onNodeWithTag("landscape-main-controls").getUnclippedBoundsInRoot()
                        assertTrue(mainControls.left.value > width / 2f,
                            "Main controls should start centered in the right pane: $mainControls")
                        assertTrue((mainControls.right - mainControls.left).value <= 465f,
                            "Main controls should stay compact instead of stretching across the wide pane: $mainControls")
                        onNodeWithTag("landscape-fullbleed-bottom-scrim").assertDoesNotExist()

                        onNodeWithContentDescription("Lyrics").performClick()
                        mainClock.advanceTimeBy(600)
                        waitForIdle()
                        assertEquals(bleed, onNodeWithTag("landscape-fullbleed-artwork").getUnclippedBoundsInRoot())
                        val lyricsBody = onNodeWithTag("landscape-lyrics-body").getUnclippedBoundsInRoot()
                        assertTrue(lyricsBody.right.value > 1400f, "Wide lyrics should extend beyond old 1100dp cap: $lyricsBody")
                        assertTrue((lyricsBody.right - lyricsBody.left).value > 600f, "Wide lyrics should fill the right pane: $lyricsBody")
                        onNodeWithTag("landscape-fullbleed-bottom-scrim").assertDoesNotExist()
                        onNodeWithTag("landscape-main-controls").assertDoesNotExist()
                        onNodeWithTag("landscape-fullbleed-artwork").performMouseInput { click(Offset(100f, 250f)) }
                        mainClock.advanceTimeBy(600)
                        waitForIdle()
                        val restoredFromLyrics = onNodeWithTag("landscape-main-controls").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertTrue(restoredFromLyrics.left.value > width / 2f,
                            "Controls should return to right pane after closing Lyrics: $restoredFromLyrics")

                        onNodeWithContentDescription("Up next").performClick()
                        mainClock.advanceTimeBy(600)
                        waitForIdle()
                        assertEquals(bleed, onNodeWithTag("landscape-fullbleed-artwork").getUnclippedBoundsInRoot())
                        onNodeWithTag("landscape-fullbleed-bottom-scrim").assertDoesNotExist()
                        onNodeWithTag("landscape-main-controls").assertDoesNotExist()
                        onNodeWithTag("landscape-other-pane").assertIsDisplayed()
                        onNodeWithTag("landscape-fullbleed-artwork").performMouseInput { click(Offset(100f, 250f)) }
                        mainClock.advanceTimeBy(600)
                        waitForIdle()
                        val restoredFromQueue = onNodeWithTag("landscape-main-controls").assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertTrue(restoredFromQueue.left.value > width / 2f,
                            "Controls should return to right pane after closing Queue: $restoredFromQueue")
                    } finally {
                        runOnIdle { mounted.value = false; DesktopWindowMode.exit() }
                        waitForIdle()
                        PlayerPlatform.install(DesktopPlayerHost)
                        previewArtwork.delete()
                    }
                }
            }
        }

    private fun verify(width: Int, height: Int, density: Float = 1f, reduceBlur: Boolean = true,
        verifyTrackChange: Boolean = false, verifyScroll: Boolean = true, verifyOutputMenu: Boolean = false,
        verifyBestPart: Boolean = false) = kotlinx.coroutines.test.runTest(timeout = 3.minutes) {
        val uiTest = createDesktopComposeUiTest(width = width, height = height)
        uiTest.runTest {
            with(uiTest) {
        mainClock.autoAdvance = false
        val lastScreen = MutableStateFlow(LastPlayerScreen.MAIN)
        val host = object : PlayerHost by DesktopPlayerHost {
            override val settings = object : PlayerSettingsSource by DesktopPlayerSettings {
                override val lastPlayerScreen = lastScreen
                override val playerLayout = MutableStateFlow(PlayerLayout.CLASSIC)
                override val reduceAnimation = MutableStateFlow(false)
                override val reduceDynamicBlur = MutableStateFlow(reduceBlur)
                override val animatedCanvas = MutableStateFlow(false)
                override val hideSongStatus = MutableStateFlow(false)
                override val hideVolumeBar = MutableStateFlow(false)
                override val syncedLyrics = MutableStateFlow(true)
                override fun setLastPlayerScreen(value: LastPlayerScreen) { lastScreen.value = value }
            }
            override suspend fun canvasFor(song: Song): com.music.bitchord.data.canvas.CanvasArtwork? = null
            @Composable override fun rememberRemoteArtworkUrl(song: Song?): String? = song?.thumbnailUrl
        }
        PlayerPlatform.install(host)
        DesktopWindowMode.exit()
        val mounted = mutableStateOf(true)
        val previewArtwork = if (verifyOutputMenu) DesktopPipUiTest.fixtureArtwork() else null
        val songs = listOf(
            Song("landscape-a", "Landscape Track A", "Test Artist", previewArtwork?.toURI()?.toString()),
            Song("landscape-b", "Landscape Track B", "Test Artist B", null),
        )
        val index = mutableStateOf(0)
        val bestPartSeeks = mutableListOf<Long>()
        val playhead = PlaybackPosition().apply { report(28_000) }
        val previousOpenConnect = DesktopPlayerHost.onOpenConnect
        var openedConnect = 0
        try {
            if (verifyOutputMenu) DesktopPlayerHost.onOpenConnect = { openedConnect++ }
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                    if (mounted.value) MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) {
                        val player: @Composable () -> Unit = {
                            DesktopPlayerSheet(true, onDismiss = {}, dragToDismiss = false) { windowWidth, windowHeight ->
                                NowPlayingScreen(song = songs[index.value], isPlaying = false, isLoading = false,
                                    position = playhead, durationMs = 400_000,
                                    audioVersionSwitching = false, qualityUpgraded = false,
                                    queue = songs, queueIndex = index.value, hasPrevious = true, hasNext = true,
                                    repeatMode = 0, shuffleEnabled = false, autoplayEnabled = false,
                                    signedIn = true, accountName = null, likeStatus = LikeStatus.INDIFFERENT,
                                    onToggleLike = {}, onPlayPause = {}, onNext = { index.value = 1 }, onPrevious = { index.value = 0 },
                                    onBlockedControl = {}, onSeek = {}, onSeekFraction = {}, onToggleShuffle = {},
                                    onCycleRepeat = {}, onToggleAutoplay = {}, onJumpTo = {}, onRemoveFromQueue = {},
                                    onMoveInQueue = { _, _ -> }, onClearQueue = {}, onOpenMenu = {}, onOpenAlbum = {},
                                    onOpenArtist = { _, _ -> }, onOpenPlaybackSource = {}, onListenTogether = {},
                                    lyrics = listOf(LyricLine(0, "First lyric"), LyricLine(20_000, "Current lyric"),
                                        LyricLine(40_000, "Next lyric"), LyricLine(60_000, "Last lyric")) +
                                        (4..15).map { LyricLine(it * 20_000L, "Later lyric $it") },
                                    lyricsSource = LyricsSource.KUGOU, lyricsProviderStates = emptyMap(),
                                    onSelectLyricsProvider = {}, lyricsUnavailable = false, lyricsOffsetOpen = false,
                                    onDismissLyricsOffset = {}, windowWidth = windowWidth, windowHeight = windowHeight,
                                    bestPartStartMs = if (verifyBestPart && index.value == 0) 90_000L else null,
                                    onBestPartSeek = { bestPartSeeks.add(it) })
                            }
                        }
                        if (verifyOutputMenu) {
                            val portal = remember { DesktopMenuPortalState() }
                            DesktopFrame(
                                containerColor = Color.Black,
                                hasFloatingPlayer = false,
                                homePanelOverlay = false,
                                menuPortal = portal,
                                onMenuClosed = {},
                                sidebarCollapsed = true,
                                sidebarDrawerOpen = false,
                                onSidebarCollapsedChange = {},
                                onSidebarDrawerOpenChange = {},
                                backdrop = {},
                                sidebar = { _, _, _ -> },
                                bottomBar = {},
                                topBar = {},
                                overlay = player,
                            ) { Box(Modifier.fillMaxSize().testTag("desktop-under-player")) }
                        } else player()
                    }
                }
            }
            mainClock.advanceTimeBy(2500)
            waitForIdle()
            if (verifyBestPart) {
                val button = onNodeWithText("Best Part", ignoreCase = true)
                button.assertIsDisplayed().performClick()
                mainClock.advanceTimeBy(500)
                button.assertDoesNotExist()
                runOnIdle {
                    assertEquals(listOf(90_000L), bestPartSeeks)
                    index.value = 1
                }
                mainClock.advanceTimeBy(500)
                button.assertDoesNotExist()
                runOnIdle { assertEquals(listOf(90_000L), bestPartSeeks) }
                return@runTest
            }
            if (verifyOutputMenu) {
                val title = DesktopStrings["audio_output", "Audio output"]
                val menu = onNodeWithText(title)
                val defaultOutput = onNode(
                    hasText(DesktopStrings["d_system_default", "System default"]) and
                        SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected),
                )
                val crossControl = onNodeWithText(DesktopSettingsPage.CONNECT.title)
                val triggers = listOf(
                    "expanded" to onNodeWithContentDescription(title),
                    "expanded-caption" to onNodeWithTag("player-output-caption"),
                )
                for ((variant, trigger) in triggers) {
                    val anchor = trigger.getUnclippedBoundsInRoot()
                    trigger.performMouseInput { click(center) }
                    mainClock.advanceTimeBy(320)
                    val bounds = menu.getUnclippedBoundsInRoot()
                    assertTrue(bounds.bottom < anchor.top, "Expanded output menu should open above its trigger: $bounds vs $anchor")
                    defaultOutput.assertIsDisplayed()
                    crossControl.assertIsDisplayed()
                    assertEquals(1, onAllNodes(isRoot()).fetchSemanticsNodes().size, "The menu must stay in the player window")
                    saveLandscapePlayerScreenshot(onRoot().captureToImage(), "audio-output-$variant.png")
                    menu.performKeyInput { pressKey(Key.Escape) }
                    mainClock.advanceTimeBy(360)
                    menu.assertDoesNotExist()
                }
                // Cross Control replaces the old diagnostics row in the compact route picker.
                // Its shortcut must dismiss the portal and invoke the settings action.
                triggers.first().second.performMouseInput { click(center) }
                mainClock.advanceTimeBy(320)
                crossControl.assertIsDisplayed().performClick()
                mainClock.advanceTimeBy(360)
                menu.assertDoesNotExist()
                runOnIdle { assertEquals(1, openedConnect) }
                return@runTest
            }
            val artwork = onNodeWithTag("landscape-artwork").getUnclippedBoundsInRoot()
            val header = onNodeWithTag("landscape-track-header").getUnclippedBoundsInRoot()
            val controls = onNodeWithTag("landscape-main-controls").getUnclippedBoundsInRoot()
            val output = onNodeWithTag("player-output-caption").getUnclippedBoundsInRoot()
            val lyricsButton = onNodeWithContentDescription("Lyrics").getUnclippedBoundsInRoot()
            assertTrue(header.top >= artwork.top, "Main metadata must stay above its transport without entering the toolbar")
            assertTrue(header.bottom < controls.top, "Transport must sit beneath the metadata")
            assertTrue(artwork.bottom < lyricsButton.top)
            assertTrue(lyricsButton.bottom < output.top, "Output caption must never overlay the real action buttons")
            val actionBounds = onNodeWithTag("landscape-output-controls").getUnclippedBoundsInRoot()
            val columns = onNodeWithTag("landscape-columns").getUnclippedBoundsInRoot()
            assertEquals((actionBounds.top - artwork.bottom).value, (columns.bottom - actionBounds.bottom).value, 1f)
            assertEquals((columns.left.value + columns.right.value) / 2,
                (actionBounds.left.value + actionBounds.right.value) / 2, 1f, "Center the complete group in the whole player")
            assertEquals(width / 2f,
                (onNodeWithContentDescription("Lyrics").fetchSemanticsNode().boundsInRoot.left +
                    onNodeWithContentDescription("Up next").fetchSemanticsNode().boundsInRoot.right) / 2f,
                1f, "Center the visible controls in the window, not just their container")
            assertTrue(controls.bottom <= actionBounds.top, "The centered toolbar must not cover compact transport controls")
            assertTrue(output.bottom <= onNodeWithTag("landscape-output-controls").getUnclippedBoundsInRoot().bottom)
            saveLandscapePlayerScreenshot(onRoot().captureToImage(), "$width-main.png")

            val title = onNodeWithText("Landscape Track A").getUnclippedBoundsInRoot()
            onNodeWithContentDescription("Next").performClick()
            mainClock.advanceTimeBy(120)
            waitForIdle()
            assertTrue(onNodeWithText("Landscape Track B").getUnclippedBoundsInRoot().top > title.top,
                "The actual song title must enter from below, without moving the header")
            assertEquals(header, onNodeWithTag("landscape-track-header").getUnclippedBoundsInRoot())
            assertEquals(controls, onNodeWithTag("landscape-main-controls").getUnclippedBoundsInRoot())
            mainClock.advanceTimeBy(500)

            onNodeWithContentDescription("Lyrics").performClick()
            mainClock.advanceTimeBy(140)
            waitForIdle()
            val moving = onNodeWithTag("landscape-track-header").getUnclippedBoundsInRoot()
            if (header.top > artwork.top) {
                assertTrue(moving.top >= artwork.top && moving.top < header.top,
                    "The real header must travel upward when Lyrics opens")
            } else assertEquals(artwork.top, moving.top)
            assertEquals(output, onNodeWithTag("player-output-caption").getUnclippedBoundsInRoot())
            saveLandscapePlayerScreenshot(onRoot().captureToImage(), "$width-opening-lyrics.png")
            mainClock.advanceTimeBy(600)
            waitForIdle()
            val lyricsHeader = onNodeWithTag("landscape-track-header").getUnclippedBoundsInRoot()
            assertEquals(artwork.top.value, lyricsHeader.top.value, 1f)
            assertEquals(artwork.top, onNodeWithTag("landscape-lyrics-body").getUnclippedBoundsInRoot().top)
            val frame = onNodeWithTag("landscape-lyrics-frame").getUnclippedBoundsInRoot()
            val viewport = onNodeWithTag("landscape-lyrics-viewport").getUnclippedBoundsInRoot()
            assertEquals(artwork.bottom.value, frame.bottom.value, 1f, "Lyrics cut out at the bottom of the cover")
            assertEquals(frame.bottom, viewport.bottom, "Hidden controls reserve no space")
            assertEquals(artwork.top, viewport.top, "Lyrics fill the header area rather than reserving a gap")
            onNodeWithText("Lyrics by KuGou").assertDoesNotExist()
            onNodeWithContentDescription("Romanize lyrics").assertDoesNotExist()
            onNodeWithContentDescription("Translate lyrics").assertDoesNotExist()
            saveLandscapePlayerScreenshot(onRoot().captureToImage(), "$width-lyrics-hidden-controls.png")
            mainClock.advanceTimeBy(2000)
            waitForIdle()
            onNodeWithText("Landscape Track B").assertDoesNotExist()
            onNodeWithText("Test Artist B").assertDoesNotExist()
            assertEquals(viewport, onNodeWithTag("landscape-lyrics-viewport").getUnclippedBoundsInRoot())

            if (verifyTrackChange) {
                runOnIdle { index.value = 0 }
                mainClock.advanceTimeBy(400)
                waitForIdle()
                onNodeWithText("Landscape Track A").assertIsDisplayed()
                onNodeWithText("Test Artist").assertIsDisplayed()
                onNodeWithText("Lyrics by KuGou").assertDoesNotExist()
                mainClock.advanceTimeBy(1400)
                onNodeWithText("Landscape Track A").assertIsDisplayed()
                mainClock.advanceTimeBy(500)
                waitForIdle()
                onNodeWithText("Landscape Track A").assertDoesNotExist()
                onNodeWithText("Test Artist").assertDoesNotExist()
                assertEquals(viewport, onNodeWithTag("landscape-lyrics-viewport").getUnclippedBoundsInRoot())
                return@runTest
            }

            onNodeWithTag("landscape-lyrics-frame").performMouseInput { enter(center) }
            mainClock.advanceTimeBy(300)
            waitForIdle()
            onNodeWithText("Lyrics by KuGou").assertIsDisplayed()
            onNodeWithText("Landscape Track B").assertIsDisplayed()
            onNodeWithText("Test Artist B").assertIsDisplayed()
            onNodeWithContentDescription("Romanize lyrics").assertIsDisplayed()
            onNodeWithContentDescription("Translate lyrics").assertIsDisplayed()
            for (description in listOf("Romanize lyrics", "Translate lyrics")) {
                val visibleBounds = onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot
                assertEquals(34f * density, visibleBounds.height, 1f,
                    "$description must be fully visible, not only the top of its circle")
            }
            val shortened = onNodeWithTag("landscape-lyrics-viewport").getUnclippedBoundsInRoot()
            assertEquals(44f, (viewport.bottom - shortened.bottom).value, 1f)
            assertEquals(frame, onNodeWithTag("landscape-lyrics-frame").getUnclippedBoundsInRoot())
            assertEquals(lyricsHeader, onNodeWithTag("landscape-track-header").getUnclippedBoundsInRoot())
            saveLandscapePlayerScreenshot(onRoot().captureToImage(), "$width-lyrics-hover-controls.png")

            // Enter the revealed footer itself: the fixed outer hover target must
            // keep all three controls present until the pointer actually leaves.
            onNodeWithText("Lyrics by KuGou").performMouseInput { moveTo(center) }
            mainClock.advanceTimeBy(100)
            onNodeWithContentDescription("Translate lyrics").assertIsDisplayed()
            onNodeWithTag("landscape-lyrics-frame").performMouseInput { moveTo(centerRight + Offset(8f, 0f)) }
            mainClock.advanceTimeBy(300)
            waitForIdle()
            onNodeWithText("Lyrics by KuGou").assertDoesNotExist()
            onNodeWithText("Landscape Track B").assertDoesNotExist()
            assertEquals(viewport, onNodeWithTag("landscape-lyrics-viewport").getUnclippedBoundsInRoot())

            if (verifyScroll) {
                runOnIdle {
                    // The fixture is paused; mark each simulated jump as an explicit seek.
                    playhead.seeks++
                    playhead.report(0)
                }
                mainClock.advanceTimeBy(2000)
                waitForIdle()
                val firstRow = onNodeWithTag("lyrics-row-0").getUnclippedBoundsInRoot()
                onNodeWithText("Landscape Track B").assertDoesNotExist()
                assertTrue((firstRow.top - frame.top).value in 0f..60f,
                    "The opening lyric starts at the top instead of leaving half the cover empty")
                saveLandscapePlayerScreenshot(onRoot().captureToImage(), "$width-lyrics-start.png")
                runOnIdle {
                    playhead.seeks++
                    playhead.report(200_000)
                }
                mainClock.advanceTimeBy(2000)
                waitForIdle()
                val laterRow = onNodeWithTag("lyrics-row-10").getUnclippedBoundsInRoot()
                assertEquals((frame.top.value + frame.bottom.value) / 2f,
                    (laterRow.top.value + laterRow.bottom.value) / 2f, 3f,
                    "Later lyrics settle in the center once preceding rows fill the upper half")
                saveLandscapePlayerScreenshot(onRoot().captureToImage(), "$width-lyrics-later.png")
                runOnIdle {
                    // The fixture is paused; mark each simulated jump as an explicit seek.
                    playhead.seeks++
                    playhead.report(0)
                }
                mainClock.advanceTimeBy(2000)
                waitForIdle()
                assertEquals(firstRow.top.value,
                    onNodeWithTag("lyrics-row-0").getUnclippedBoundsInRoot().top.value, 1f,
                    "Seeking back to the opening returns to the top")
            } else {
                // Normal/compact cases exercise the long seek scenario. The
                // HiDPI case focuses on real viewport/control geometry with blur.
                val opening = onNodeWithTag("lyrics-row-0").getUnclippedBoundsInRoot()
                assertTrue((opening.top - frame.top).value in 0f..60f)
            }

            onNodeWithContentDescription("Close lyrics").performClick()
            mainClock.advanceTimeBy(600)
            waitForIdle()
            assertEquals(header, onNodeWithTag("landscape-track-header").getUnclippedBoundsInRoot())
            assertEquals(controls, onNodeWithTag("landscape-main-controls").getUnclippedBoundsInRoot())
            onNodeWithContentDescription("Up next").performClick()
            mainClock.advanceTimeBy(600)
            waitForIdle()
            val queueBounds = onNodeWithTag("landscape-other-pane").getUnclippedBoundsInRoot()
            assertEquals(artwork.top.value, queueBounds.top.value, 1f)
            assertEquals(artwork.bottom.value, queueBounds.bottom.value, 1f)
        } finally {
            runOnIdle { mounted.value = false; DesktopWindowMode.exit() }
            waitForIdle()
            PlayerPlatform.install(DesktopPlayerHost)
            if (verifyOutputMenu) DesktopPlayerHost.onOpenConnect = previousOpenConnect
            previewArtwork?.delete()
        }
            }
        }
    }
}

@OptIn(ExperimentalTestApi::class)
private fun createDesktopComposeUiTest(width: Int, height: Int): DesktopComposeUiTest {
    val ctor = DesktopComposeUiTest::class.java.constructors.first {
        it.parameterCount >= 8 &&
            it.parameterTypes[0] == Int::class.javaPrimitiveType &&
            it.parameterTypes[1] == Int::class.javaPrimitiveType &&
            it.parameterTypes[it.parameterCount - 2] == Int::class.javaPrimitiveType
    }
    val args = arrayOfNulls<Any?>(ctor.parameterCount)
    args[0] = width
    args[1] = height
    args[2] = null
    args[3] = null
    args[4] = 0L
    args[5] = null
    if (ctor.parameterCount >= 9) args[6] = false
    args[ctor.parameterCount - 2] = 0b1111100
    args[ctor.parameterCount - 1] = null
    return ctor.newInstance(*args) as DesktopComposeUiTest
}

internal fun saveLandscapePlayerScreenshot(bitmap: androidx.compose.ui.graphics.ImageBitmap, name: String) {
    val output = java.awt.image.BufferedImage(bitmap.width, bitmap.height, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    val argb = IntArray(bitmap.width * bitmap.height)
    bitmap.readPixels(argb)
    output.setRGB(0, 0, bitmap.width, bitmap.height, argb, 0, bitmap.width)
    val target = java.io.File("build/reports/landscape-player/$name")
    target.parentFile.mkdirs()
    javax.imageio.ImageIO.write(output, "png", target)
}
