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

        // BitChord-PC parity: wide static banners from Apple or YouTube also stay full-bleed (non-circular).
        val wideApple = artistArt().copy(heroAspect = 2f)
        assertFalse(shouldUseCircularArtistHero(ArtistHeroSource.APPLE, wideApple, HeroDimensions(1920, 1080), null))
        assertFalse(shouldUseCircularArtistHero(ArtistHeroSource.YOUTUBE, null, null, HeroDimensions(1920, 1080)))
        assertTrue(shouldUseCircularArtistHero(ArtistHeroSource.YOUTUBE, null, null, HeroDimensions(800, 800)))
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

    @Test
    fun collectionBackdropWashUsesSoftLightTintInLightModeAndDarkWashInDarkMode() {
        val lightFallback = Color(0xFFF5F5F7)
        val darkFallback = Color(0xFF18181A)

        val warmLightWash = resolveCollectionBackdropWash(
            argb = 0xFF8A6838.toInt(),
            isLightTheme = true,
            fallbackSurface = lightFallback,
        )
        assertTrue(warmLightWash.luminance() > 0.75f)

        val monochromeLightWash = resolveCollectionBackdropWash(
            argb = 0xFF202020.toInt(),
            isLightTheme = true,
            fallbackSurface = lightFallback,
        )
        assertEquals(lightFallback, monochromeLightWash)

        val nullLightWash = resolveCollectionBackdropWash(
            argb = null,
            isLightTheme = true,
            fallbackSurface = lightFallback,
        )
        assertEquals(lightFallback, nullLightWash)

        val warmDarkWash = resolveCollectionBackdropWash(
            argb = 0xFF8A6838.toInt(),
            isLightTheme = false,
            fallbackSurface = darkFallback,
        )
        assertEquals(
            appleArtistWash(0xFF8A6838.toInt(), isLightTheme = false, fallbackSurface = darkFallback),
            warmDarkWash,
        )
    }

    @Test
    fun heroControlsLiftStaysZeroWhenClearOfFloatingPlayerOrTopPlayerMode() {
        // 1920x1080 @ 100% scale (~1040dp viewport height): hero ends at 820dp, well above floating player.
        assertEquals(
            0f,
            computeArtistHeroControlsLiftDp(
                heroHeightDp = 820f,
                viewportHeightDp = 1040f,
                floatingPlayerHeightDp = 86f,
                circular = false,
            ),
            0.01f,
        )

        // Legacy top player active (floatingPlayerHeightDp = 0): never lift even on shorter viewports.
        assertEquals(
            0f,
            computeArtistHeroControlsLiftDp(
                heroHeightDp = 820f,
                viewportHeightDp = 816f,
                floatingPlayerHeightDp = 0f,
                circular = false,
            ),
            0.01f,
        )
    }

    @Test
    fun heroControlsLiftClearsFloatingPlayerAt125PercentScale() {
        // 1920x1080 @ 125% scale (~816dp viewport height):
        // controlsBottomY = 820 - 24 = 796; safeBottomY = 816 - (86 + 16) = 714 -> overlap = 82dp.
        assertEquals(
            82f,
            computeArtistHeroControlsLiftDp(
                heroHeightDp = 820f,
                viewportHeightDp = 816f,
                floatingPlayerHeightDp = 86f,
                circular = false,
            ),
            0.01f,
        )
    }

    @Test
    fun heroControlsLiftClampsOnVeryShortWindowsAndHandlesCircularFallback() {
        // Full-bleed on ultra-short window: maxLift = 580 - 24 - 240 = 316dp.
        assertEquals(
            316f,
            computeArtistHeroControlsLiftDp(
                heroHeightDp = 580f,
                viewportHeightDp = 300f,
                floatingPlayerHeightDp = 86f,
                circular = false,
            ),
            0.01f,
        )

        // Circular artist banner (446dp) on 125% 1080p viewport (816dp) does not overlap.
        assertEquals(
            0f,
            computeArtistHeroControlsLiftDp(
                heroHeightDp = 446f,
                viewportHeightDp = 816f,
                floatingPlayerHeightDp = 86f,
                circular = true,
            ),
            0.01f,
        )

        // Circular artist banner on a very short window (450dp):
        // overlap = (446 - 24) - (450 - 102) = 422 - 348 = 74dp; maxLift = 446 - 24 - 340 = 82dp -> 74dp.
        assertEquals(
            74f,
            computeArtistHeroControlsLiftDp(
                heroHeightDp = 446f,
                viewportHeightDp = 450f,
                floatingPlayerHeightDp = 86f,
                circular = true,
            ),
            0.01f,
        )
    }
}
