package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class DesktopPipUiTest {
    @BeforeTest fun installHost() { com.music.bitchord.ui.player.PlayerPlatform.install(DesktopPlayerHost) }

    private fun state(url: String? = null) = DesktopPipState(
        song = Song("fixture", "A very long song title that should stay inside the floating window", "BitChord · Studio session", url, albumName = "Liquid Skies"),
        playing = false,
        loading = false,
        buffering = false,
        durationMs = 180000,
        previous = true,
        next = true,
        controlsLocked = false,
        lyricsTrack = "fixture",
        lyrics = listOf(
            LyricLine(1000, "A quieter kind of morning"),
            LyricLine(4000, "Keep the music close"),
            LyricLine(8000, "Every note finds a place"),
            LyricLine(12000, "And the day moves on"),
        ),
        lyricsLoading = false,
        lyricsError = null,
        streamFormat = DesktopStreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 48_000, channels = 2),
        queueSongs = listOf(
            Song("fixture", "A very long song title", "BitChord", url),
            Song("next-1", "Coastal Horizon", "Soraia", null, albumName = "Golden Drift"),
        ),
        queueIndex = 0,
    )

    @Test fun `square expanded drawer and compact sizes keep controls inside bounds`() {
        val artwork = fixtureArtwork()
        try {
            val cases = listOf(
                Triple(340, 340, DesktopPipPreferences(lyrics = false, compact = false)),
                Triple(340, 658, DesktopPipPreferences(lyrics = true, compact = false)),
                Triple(390, 158, DesktopPipPreferences(lyrics = false, compact = true)),
            )
            for ((width, height, prefs) in cases) {
                runDesktopComposeUiTest(width = width, height = height) {
                    val position = PlaybackPosition().apply { report(5000) }
                    val model = state(artwork.toURI().toString())
                    val blurReduced = mutableStateOf(false)
                    setContent {
                        MaterialTheme(colorScheme = desktopColorScheme(), typography = desktopTypography()) {
                            DesktopPipUi(model, position, prefs, blurReduced.value, true, {}, {}, {}, {}, {}, {}, {}, {})
                        }
                    }
                    waitUntil(timeoutMillis = 15000) { onAllNodesWithTag("pip-cover").fetchSemanticsNodes().isNotEmpty() }
                    val root = onNodeWithTag("pip-root").fetchSemanticsNode().boundsInRoot
                    for (tag in listOf("pip-play", "pip-previous", "pip-next", "pip-shuffle", "pip-repeat", "pip-seek", "pip-title", "pip-cover")) {
                        val bounds = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                        assertTrue(bounds.left >= root.left - .5f && bounds.right <= root.right + .5f, "$width x $height: $tag width $bounds $root")
                        assertTrue(bounds.top >= root.top - .5f && bounds.bottom <= root.bottom + .5f, "$width x $height: $tag height $bounds $root")
                    }
                    if (prefs.lyrics) {
                        onNodeWithTag("pip-active-lyric").assertTextEquals("Keep the music close")
                        val lyricsBounds = onNodeWithTag("pip-lyrics").fetchSemanticsNode().boundsInRoot
                        assertTrue(lyricsBounds.bottom <= root.bottom + .5f)
                    }
                    if (width == 340 && height == 340) {
                        runOnIdle { blurReduced.value = true }
                        onNodeWithTag("pip-background-sharp").assertExists()
                        onNodeWithTag("pip-background-prepared").assertDoesNotExist()
                    }
                }
            }
        } finally { artwork.delete() }
    }

    @Test fun `controls delegate once locks hold and global blur changes immediately`() = runDesktopComposeUiTest(width = 340, height = 658) {
        val model = mutableStateOf(state())
        val blur = mutableStateOf(false)
        val preferences = mutableStateOf(DesktopPipPreferences(lyrics = true))
        val position = PlaybackPosition().apply { report(5000) }
        var plays = 0; var previous = 0; var next = 0; var seeks = 0
        var shuffles = 0; var repeats = 0; var likes = 0
        setContent {
            MaterialTheme {
                DesktopPipUi(
                    state = model.value,
                    position = position,
                    preferences = preferences.value,
                    reduceBlur = blur.value,
                    reduceAnimation = true,
                    onRestore = {},
                    onClose = {},
                    onPin = {},
                    onLyrics = { preferences.value = preferences.value.copy(lyrics = !preferences.value.lyrics) },
                    onPlayPause = { plays++ },
                    onPrevious = { previous++ },
                    onNext = { next++ },
                    onSeek = { seeks++ },
                    onToggleShuffle = { shuffles++ },
                    onCycleRepeat = { repeats++ },
                    onToggleLike = { likes++ },
                )
            }
        }
        onNodeWithTag("pip-play").performClick()
        onNodeWithTag("pip-previous").performClick()
        onNodeWithTag("pip-next").performClick()
        onNodeWithTag("pip-shuffle").performClick()
        onNodeWithTag("pip-repeat").performClick()
        onNodeWithTag("pip-like").performClick()
        onNodeWithTag("pip-action-Volume").performClick()
        onNodeWithTag("pip-volume-popover").assertExists()
        onNodeWithTag("pip-action-Volume").performClick()
        onNodeWithTag("pip-volume-popover").assertDoesNotExist()
        onNodeWithTag("pip-seek").performTouchInput { click(center) }
        runOnIdle {
            assertEquals(1, plays); assertEquals(1, previous); assertEquals(1, next); assertEquals(1, seeks)
            assertEquals(1, shuffles); assertEquals(1, repeats); assertEquals(1, likes)
            blur.value = true
        }
        onNodeWithTag("pip-background-sharp").assertExists()
        onNodeWithTag("pip-background-prepared").assertDoesNotExist()
        onNodeWithContentDescription("Hide lyrics").performClick()
        onNodeWithTag("pip-lyrics").assertDoesNotExist()
        onNodeWithContentDescription("Show lyrics").performClick()
        onNodeWithTag("pip-lyrics").assertExists()
        runOnIdle { model.value = model.value.copy(controlsLocked = true) }
        onNodeWithTag("pip-play").assertIsNotEnabled()
        onNodeWithTag("pip-next").assertIsNotEnabled()
        onNodeWithTag("pip-shuffle").assertIsNotEnabled()
        onNodeWithTag("pip-repeat").assertIsNotEnabled()
        onNodeWithTag("pip-seek").assertIsNotEnabled()
    }

    @Test fun `queue drawer displays upcoming songs and toggles`() = runDesktopComposeUiTest(width = 340, height = 658) {
        val position = PlaybackPosition().apply { report(5000) }
        var autoplays = 0; var automixes = 0; var jumps = -1
        setContent {
            MaterialTheme {
                DesktopPipUi(
                    state = state(),
                    position = position,
                    preferences = DesktopPipPreferences(lyrics = false),
                    reduceBlur = true,
                    reduceAnimation = true,
                    onRestore = {}, onClose = {}, onPin = {}, onLyrics = {},
                    onPlayPause = {}, onPrevious = {}, onNext = {}, onSeek = {},
                    activeDrawer = DesktopPipDrawer.QUEUE,
                    onToggleAutoplay = { autoplays++ },
                    onToggleAutomix = { automixes++ },
                    onJumpToQueue = { jumps = it },
                )
            }
        }
        onNodeWithTag("pip-queue-drawer").assertExists()
        onNodeWithText("Coastal Horizon").performClick()
        onNodeWithText("AutoPlay").performClick()
        onNodeWithText("AutoMix").performClick()
        runOnIdle {
            assertEquals(1, jumps)
            assertEquals(1, autoplays)
            assertEquals(1, automixes)
        }
    }

    @Test fun `unsynced missing and new track lyrics never show stale active words`() = runDesktopComposeUiTest(width = 340, height = 658) {
        val model = mutableStateOf(state())
        val position = PlaybackPosition().apply { report(5000) }
        setContent {
            MaterialTheme {
                DesktopPipUi(model.value, position, DesktopPipPreferences(lyrics = true), true, true, {}, {}, {}, {}, {}, {}, {}, {})
            }
        }
        onNodeWithTag("pip-active-lyric").assertTextEquals("Keep the music close")
        runOnIdle { model.value = model.value.copy(song = model.value.song!!.copy(videoId = "new")) }
        onNodeWithText("Finding lyrics…").assertExists()
        onNodeWithText("Keep the music close").assertDoesNotExist()
        runOnIdle { model.value = model.value.copy(lyricsTrack = "new", lyrics = listOf(LyricLine(0, "Plain lyrics without timestamps"))) }
        onNodeWithText("Plain lyrics without timestamps").assertExists()
        runOnIdle { model.value = model.value.copy(lyrics = null, lyricsError = "Lyrics unavailable") }
        onNodeWithText("Lyrics unavailable").assertExists()
    }

    @Test fun `shared lyrics offset and paused seeks update the floating lyric without a lookup`() = runDesktopComposeUiTest(width = 340, height = 658) {
        val old = DesktopPlayerSettings.lyricsOffsetMs.value
        val position = PlaybackPosition().apply { report(5000) }
        try {
            DesktopPlayerSettings.lyricsOffsetMs.value = 1500
            setContent {
                MaterialTheme {
                    DesktopPipUi(state(), position, DesktopPipPreferences(lyrics = true), true, true, {}, {}, {}, {}, {}, {}, {}, {})
                }
            }
            onNodeWithTag("pip-active-lyric").assertTextEquals("A quieter kind of morning")
            runOnIdle { DesktopPlayerSettings.lyricsOffsetMs.value = -2000 }
            onNodeWithTag("pip-active-lyric").assertTextEquals("Keep the music close")
            runOnIdle {
                position.seeks++
                position.report(9000)
            }
            onNodeWithTag("pip-active-lyric").assertTextEquals("Every note finds a place")
            runOnIdle {
                DesktopPlayerSettings.lyricsOffsetMs.value = 0
                position.seeks++
                position.report(500)
            }
            onNodeWithTag("pip-active-lyric").assertTextEquals("Intro")
        } finally { DesktopPlayerSettings.lyricsOffsetMs.value = old }
    }

    @Test fun `one artwork request supplies both cover and backdrop across resizes`() = runDesktopComposeUiTest(width = 800, height = 800) {
        val fixture = fixtureArtwork(); val bytes = fixture.readBytes(); fixture.delete()
        val requests = java.util.concurrent.atomic.AtomicInteger()
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/cover.png") { exchange ->
            requests.incrementAndGet()
            exchange.responseHeaders.add("Content-Type", "image/png")
            exchange.responseHeaders.add("Cache-Control", "no-store")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val dimensions = mutableStateOf(340 to 340)
            val model = state("http://127.0.0.1:${server.address.port}/cover.png")
            val position = PlaybackPosition().apply { report(5000) }
            setContent {
                MaterialTheme {
                    Box(Modifier.size(dimensions.value.first.dp, dimensions.value.second.dp)) {
                        DesktopPipUi(model, position, DesktopPipPreferences(lyrics = false), false, true, {}, {}, {}, {}, {}, {}, {}, {})
                    }
                }
            }
            waitUntil(timeoutMillis = 10000) { onAllNodesWithTag("pip-background-image").fetchSemanticsNodes().isNotEmpty() }
            for (size in listOf(380 to 380, 340 to 658, 390 to 158)) {
                runOnIdle { dimensions.value = size }; waitForIdle()
            }
            assertEquals(1, requests.get(), "cover, prepared blur and resized layouts must share one fetch")
        } finally { server.stop(0) }
    }

    companion object {
        fun fixtureArtwork(): File {
            val image = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)
            val paint = image.createGraphics()
            paint.paint = java.awt.GradientPaint(0f, 0f, java.awt.Color(19, 96, 101), 512f, 512f, java.awt.Color(198, 159, 89))
            paint.fillRect(0, 0, 512, 512)
            paint.color = java.awt.Color(18, 48, 52); paint.fillOval(120, 90, 280, 280)
            paint.color = java.awt.Color(219, 209, 177); paint.fillOval(230, 200, 60, 60)
            paint.dispose()
            return File.createTempFile("pip-artwork-", ".png").also { ImageIO.write(image, "png", it) }
        }
    }
}
