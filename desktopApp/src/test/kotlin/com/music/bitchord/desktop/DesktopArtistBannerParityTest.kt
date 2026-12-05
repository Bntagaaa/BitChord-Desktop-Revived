package com.music.bitchord.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopArtistBannerParityTest {

    private fun artistArt(
        wideVideoUrl: String? = null,
        squareVideoUrl: String? = null,
    ) = DesktopAppleArtistArt(
        heroUrl = "https://example.com/hero.jpg",
        portraitUrl = null,
        wideVideoUrl = wideVideoUrl,
        squareVideoUrl = squareVideoUrl,
        logoUrl = null,
        logoAspect = 3f,
        background = 0xFF1F1F1F.toInt(),
        accent = 0xFFFFFFFF.toInt(),
        keyColor = null,
        bio = null,
        pageUrl = "https://music.apple.com/gb/artist/test/1",
    )

    @Test
    fun opaqueBoundsTrimTransparentPadding() {
        val width = 10
        val height = 6
        val pixels = IntArray(width * height)
        for (y in 2..4) {
            for (x in 3..7) {
                pixels[y * width + x] = 0xFFFFFFFF.toInt()
            }
        }
        val bounds = computeOpaqueBounds(pixels, width, height)
        assertEquals(OpaqueBounds(left = 3, top = 2, width = 5, height = 3), bounds)
    }

    @Test
    fun logoDisplaySizeKeepsWideWordmarksCompactAndTallMonogramsBalanced() {
        // Wide pill wordmark (e.g. 6:1 like rex orange county) stays capped at maxBoxWidthDp.
        val (wideW, wideH) = computeAppleLogoDisplaySize(
            trimmedWidth = 960,
            trimmedHeight = 160,
            maxBoxWidthDp = 260f,
            maxBoxHeightDp = 100f,
        )
        assertEquals(260f, wideW, 0.01f)
        assertEquals(260f / 6f, wideH, 0.01f)

        // Tall/square monogram (e.g. 1.25:1 like OR) stays capped at maxBoxHeightDp.
        val (tallW, tallH) = computeAppleLogoDisplaySize(
            trimmedWidth = 400,
            trimmedHeight = 320,
            maxBoxWidthDp = 260f,
            maxBoxHeightDp = 100f,
        )
        assertEquals(125f, tallW, 0.01f)
        assertEquals(100f, tallH, 0.01f)
    }

    @Test
    fun circularFallbackTriggersOnlyWhenNoMotionVideoExists() {
        assertTrue(shouldUseCircularArtistFallback(null))
        assertTrue(shouldUseCircularArtistFallback(artistArt(wideVideoUrl = null, squareVideoUrl = null)))
        assertFalse(shouldUseCircularArtistFallback(artistArt(wideVideoUrl = "https://example.com/wide.m3u8")))
        assertFalse(shouldUseCircularArtistFallback(artistArt(squareVideoUrl = "https://example.com/square.m3u8")))
    }

    @Test
    fun letterboxFeatherAppliesToSquareOnlyOrUltraWideMotion() {
        assertTrue(shouldUseLetterboxFeatherMotion(artistArt(squareVideoUrl = "https://example.com/sq.m3u8"), 1.0f))
        assertTrue(shouldUseLetterboxFeatherMotion(artistArt(wideVideoUrl = "https://example.com/wide.m3u8"), 2.6f))
        assertFalse(shouldUseLetterboxFeatherMotion(artistArt(wideVideoUrl = "https://example.com/wide.m3u8"), 16f / 9f))
    }

    @Test
    fun appleArtistWashClampsBrightGroundsToDarkMode() {
        val brightFlower = appleArtistWash(
            argb = 0xFFEAE6DF.toInt(),
            isLightTheme = false,
            fallbackSurface = Color(0xFF18181A),
        )
        assertTrue(brightFlower.luminance() < 0.08f)

        val pastel = appleArtistWash(
            argb = 0xFFD9C7F5.toInt(),
            isLightTheme = false,
            fallbackSurface = Color(0xFF18181A),
        )
        assertTrue(pastel.luminance() < 0.08f)
    }
}
