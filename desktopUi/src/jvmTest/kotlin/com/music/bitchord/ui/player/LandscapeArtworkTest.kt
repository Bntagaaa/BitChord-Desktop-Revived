package com.music.bitchord.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.music.bitchord.data.canvas.CanvasArtwork
import java.awt.image.BufferedImage
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LandscapeArtworkTest {
    @Test fun stillArtworkDrawsDuringFadeAndReturnsWhenCanvasStops() {
        val cover = Files.createTempFile("landscape-cover", ".png").toFile()
        try {
            val red = BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until red.height) for (x in 0 until red.width) red.setRGB(x, y, 0xff0000)
            check(ImageIO.write(red, "png", cover))
            val spec = AtomicReference<CanvasVideoSpec>()
            val host = Proxy.newProxyInstance(PlayerHost::class.java.classLoader, arrayOf(PlayerHost::class.java)) {
                _, method, args ->
                check(method.name == "CanvasVideo") { method.name }
                spec.set(args[0] as CanvasVideoSpec)
                null
            } as PlayerHost
            PlayerPlatform.withHostForTest(host) {
                val loaded = mutableStateOf(false)
                val rendered = mutableStateOf(false)
                runDesktopComposeUiTest(width = 128, height = 128) {
                    setContent {
                        val context = LocalPlatformContext.current
                        val request = remember(context) { ImageRequest.Builder(context).data(cover).build() }
                        LandscapeArtwork(
                            artRequest = request,
                            artLoaded = loaded.value,
                            onArtState = { loaded.value = it is AsyncImagePainter.State.Success },
                            canvas = CanvasArtwork("fixture:animation"),
                            canvasRendered = rendered.value,
                            isPlaying = true,
                            onCanvasRenderedChange = { rendered.value = it },
                            playbackIdentity = "track-id",
                            modifier = Modifier.fillMaxSize().testTag("artwork"),
                        )
                    }
                    waitUntil(timeoutMillis = 5_000) { loaded.value && spec.get() != null }
                    assertEquals("track-id", spec.get().playbackIdentity)
                    assertEquals(0, spec.get().frameCapturePx)
                    fun sampleRed() = onNodeWithTag("artwork").captureToImage().toPixelMap()[64, 64].red
                    assertTrue(sampleRed() > 0.9f)
                    runOnIdle {
                        spec.get().onRenderedChanged(true)
                        spec.get().onCoverChanged(.5f)
                    }
                    assertTrue(sampleRed() > 0.9f, "The fade still draws over the cover")
                    runOnIdle { spec.get().onCoverChanged(1f) }
                    assertTrue(sampleRed() < .8f, "The opaque video no longer needs the cover draw")
                    runOnIdle { spec.get().onRenderedChanged(false) }
                    assertTrue(sampleRed() > 0.9f, "The still cover returns when video is unavailable")
                }
            }
        } finally { Files.deleteIfExists(cover.toPath()) }
    }

    @Test fun classicFullBleedWidthCapsAspectOnWideWindows() {
        assertEquals(573.44f, classicFullBleedWidth(1024.dp, 768.dp).value, 0.01f)
        assertEquals(1075.2f, classicFullBleedWidth(1920.dp, 1080.dp).value, 0.01f)
        assertEquals(483.0f, classicFullBleedWidth(900.dp, 420.dp).value, 0.01f)
        assertEquals(1242.0f, classicFullBleedWidth(2560.dp, 1080.dp).value, 0.01f)
    }

    @Test fun fullBleedArtworkFeathersRightEdgeAndForwardsCanvasSampling() {
        val cover = Files.createTempFile("landscape-fullbleed-cover", ".png").toFile()
        try {
            val red = BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until red.height) for (x in 0 until red.width) red.setRGB(x, y, 0xff0000)
            check(ImageIO.write(red, "png", cover))
            val spec = AtomicReference<CanvasVideoSpec>()
            val host = Proxy.newProxyInstance(PlayerHost::class.java.classLoader, arrayOf(PlayerHost::class.java)) {
                _, method, args ->
                check(method.name == "CanvasVideo") { method.name }
                spec.set(args[0] as CanvasVideoSpec)
                null
            } as PlayerHost
            PlayerPlatform.withHostForTest(host) {
                val loaded = mutableStateOf(false)
                runDesktopComposeUiTest(width = 200, height = 100) {
                    setContent {
                        val context = LocalPlatformContext.current
                        val request = remember(context) { ImageRequest.Builder(context).data(cover).build() }
                        Box(Modifier.fillMaxSize().background(Color.Blue).testTag("fullbleed-artwork")) {
                            LandscapeArtwork(
                                artRequest = request,
                                artLoaded = loaded.value,
                                onArtState = { loaded.value = it is AsyncImagePainter.State.Success },
                                canvas = CanvasArtwork("fixture:animation"),
                                canvasRendered = false,
                                isPlaying = true,
                                onCanvasRenderedChange = {},
                                playbackIdentity = "track-fullbleed",
                                fullBleed = true,
                                refreshFrameEveryMs = 3_000L,
                                frameCapturePx = 128,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    waitUntil(timeoutMillis = 5_000) { loaded.value && spec.get() != null }
                    assertEquals(128, spec.get().frameCapturePx)
                    assertEquals(3_000L, spec.get().refreshFrameEveryMs)
                    val pixels = onNodeWithTag("fullbleed-artwork").captureToImage().toPixelMap()
                    val leftOpaque = pixels[200 / 6, 50]
                    val midFeather = pixels[(200 * 0.80f).toInt(), 50]
                    val rightEdge = pixels[199, 50]
                    assertTrue(leftOpaque.red > 0.9f && leftOpaque.blue < 0.1f, "Left area should stay opaque red: $leftOpaque")
                    assertTrue(midFeather.red in 0.05f..0.95f && midFeather.blue in 0.05f..0.95f, "Mid-feather should blend red and blue: $midFeather")
                    assertTrue(rightEdge.red < 0.05f && rightEdge.blue > 0.9f, "Right edge should fade to blue backdrop: $rightEdge")
                }
            }
        } finally { Files.deleteIfExists(cover.toPath()) }
    }
}
