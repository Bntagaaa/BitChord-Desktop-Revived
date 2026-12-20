package com.music.bitchord.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSystemAccentTest {

    @Test
    fun parsesXdgPortalAccentColorReply() {
        val sample = """
            variant       variant          struct {
               double 0.568627
               double 0.254902
               double 0.67451
            }
        """.trimIndent()
        val parsed = DesktopSystemTheme.parsePortalAccentColor(sample)
        assertNotNull(parsed)
        assertEquals(0.568627f, parsed!!.red, 0.001f)
        assertEquals(0.254902f, parsed.green, 0.001f)
        assertEquals(0.67451f, parsed.blue, 0.001f)
    }

    @Test
    fun rejectsMalformedPortalAccentColor() {
        assertNull(DesktopSystemTheme.parsePortalAccentColor("variant double 1.5 double 0.2"))
        assertNull(DesktopSystemTheme.parsePortalAccentColor(""))
    }

    @Test
    fun mapsGnomeNamedAccentColors() {
        assertEquals(Color(0xFF9141AC), DesktopSystemTheme.gnomeNamedAccentColor("'purple'"))
        assertEquals(Color(0xFF3584E4), DesktopSystemTheme.gnomeNamedAccentColor("blue"))
        assertNull(DesktopSystemTheme.gnomeNamedAccentColor("unknown"))
    }

    @Test
    fun resolvePaletteAppliesSystemAccentOnlyWhenEnabled() {
        val accent = Color(0xFF3584E4)
        val disabled = DesktopTheme.resolvePalette(
            choice = DesktopThemeMode.DARK,
            osDark = true,
            pitchBlack = false,
            useSystemAccent = false,
            systemAccent = accent,
        )
        assertEquals(DARK_PALETTE.accent, disabled.accent)
        assertEquals(DARK_PALETTE.navAccent, disabled.navAccent)
        assertEquals(DARK_PALETTE.switchAccent, disabled.switchAccent)

        val enabledDark = DesktopTheme.resolvePalette(
            choice = DesktopThemeMode.DARK,
            osDark = true,
            pitchBlack = false,
            useSystemAccent = true,
            systemAccent = accent,
        )
        assertEquals(accent, enabledDark.accent)
        assertEquals(accent, enabledDark.navAccent)
        assertEquals(accent, enabledDark.switchAccent)

        val brightYellow = Color(0xFFFFEE55)
        val enabledLight = DesktopTheme.resolvePalette(
            choice = DesktopThemeMode.LIGHT,
            osDark = false,
            pitchBlack = false,
            useSystemAccent = true,
            systemAccent = brightYellow,
        )
        assertTrue(enabledLight.accent.red < brightYellow.red)
        assertEquals(enabledLight.accent, enabledLight.navAccent)
        assertEquals(enabledLight.accent, enabledLight.switchAccent)

        val fallbackDark = DesktopTheme.resolvePalette(
            choice = DesktopThemeMode.DARK,
            osDark = true,
            pitchBlack = false,
            useSystemAccent = true,
            systemAccent = null,
        )
        assertEquals(DARK_PALETTE.switchAccent, fallbackDark.switchAccent)

        val fallbackLight = DesktopTheme.resolvePalette(
            choice = DesktopThemeMode.LIGHT,
            osDark = false,
            pitchBlack = false,
            useSystemAccent = true,
            systemAccent = null,
        )
        assertEquals(LIGHT_PALETTE.switchAccent, fallbackLight.switchAccent)
    }

    @Test
    fun playPillColorsStayNeutralRegardlessOfSystemAccent() {
        val dark = resolveDesktopPlayPillColors(isDarkSurface = true)
        assertEquals(Color.White, dark.container)
        assertEquals(Color.Black, dark.content)

        val light = resolveDesktopPlayPillColors(isDarkSurface = false)
        assertEquals(LIGHT_PALETTE.accent, light.container)
        assertEquals(LIGHT_PALETTE.onAccent, light.content)
    }

    @Test
    fun extractArtworkPaletteFindsChromaticAccentAndSkipsGrayscale() {
        val grayPixels = IntArray(8 * 8) { 0xFF808080.toInt() }
        val grayPalette = extractArtworkPalette(grayPixels, width = 8, height = 8)
        assertNull(grayPalette.accent)

        val mixedPixels = IntArray(8 * 8) { 0xFF141414.toInt() }
        val teal = 0xFF2AA198.toInt()
        mixedPixels[0] = teal
        mixedPixels[1] = teal
        val mixedPalette = extractArtworkPalette(mixedPixels, width = 8, height = 8)
        assertNotNull(mixedPalette.accent)
        assertTrue(mixedPalette.accent!!.green > mixedPalette.accent!!.red)
        assertTrue(mixedPalette.accent!!.blue > mixedPalette.accent!!.red)

        val darkChromaticPixels = IntArray(8 * 8) { 0xFF280A0A.toInt() }
        val darkPalette = extractArtworkPalette(darkChromaticPixels, width = 8, height = 8)
        assertNotNull(darkPalette.accent)
        assertTrue(darkPalette.accent!!.red > darkPalette.accent!!.blue)
    }

    @Test
    fun pickSidebarPageAccentColorFitsContrastInDarkAndLightModes() {
        val vibrant = Color(0xFF3584E4)
        assertEquals(vibrant, pickSidebarPageAccentColor(vibrant, isDarkTheme = true))

        val veryDarkPurple = Color(0xFF2E1042)
        assertTrue(veryDarkPurple.luminance() < 0.14f)
        val lifted = pickSidebarPageAccentColor(veryDarkPurple, isDarkTheme = true)
        assertNotNull(lifted)
        assertTrue(lifted!!.luminance() >= 0.22f)
        assertTrue(lifted.blue > lifted.green)
        assertTrue(lifted.red > lifted.green)

        val brightYellow = Color(0xFFFFEE55)
        assertTrue(brightYellow.luminance() > 0.65f)
        val darkened = pickSidebarPageAccentColor(brightYellow, isDarkTheme = false)
        assertNotNull(darkened)
        assertTrue(darkened!!.luminance() <= 0.34f)
    }

    @Test
    fun resolveArtistSidebarAccentColorFollowsPriorityOrder() {
        val bg = Color(0xFF2A1440).toArgb()
        val key = Color(0xFFE07A5F)
        val accent = Color(0xFF3584E4)
        val baseArt = DesktopAppleArtistArt(
            heroUrl = "https://example.com/hero.jpg",
            portraitUrl = null,
            wideVideoUrl = null,
            squareVideoUrl = null,
            logoUrl = null,
            logoAspect = 3f,
            background = bg,
            accent = accent.toArgb(),
            keyColor = key.toArgb(),
            bio = null,
            pageUrl = "https://music.apple.com/us/artist/test/1",
        )
        assertEquals(key, resolveArtistSidebarAccentColor(baseArt, artworkPalette = null, isDarkTheme = true))
        assertFalse(needsArtistAccentArtworkSample(baseArt))

        val noKeyArt = baseArt.copy(keyColor = null)
        assertEquals(accent, resolveArtistSidebarAccentColor(noKeyArt, artworkPalette = null, isDarkTheme = true))
        assertFalse(needsArtistAccentArtworkSample(noKeyArt))

        val genericWhiteAccentArt = baseArt.copy(keyColor = null, accent = Color.White.toArgb())
        assertTrue(needsArtistAccentArtworkSample(genericWhiteAccentArt))
        val artworkAccent = Color(0xFF2AA198)
        val palette = DesktopArtworkPalette(primary = Color(0xFF555555), secondary = Color(0xFF444444), accent = artworkAccent)
        assertEquals(
            artworkAccent,
            resolveArtistSidebarAccentColor(genericWhiteAccentArt, artworkPalette = palette, isDarkTheme = true),
        )

        val bgFallback = resolveArtistSidebarAccentColor(genericWhiteAccentArt, artworkPalette = null, isDarkTheme = true)
        assertNotNull(bgFallback)
        assertTrue(bgFallback!!.luminance() >= 0.22f)

        val monochromeArt = baseArt.copy(
            background = 0xFF1F1F1F.toInt(),
            accent = 0xFFFFFFFF.toInt(),
            keyColor = null,
        )
        val monochromePalette = DesktopArtworkPalette(primary = Color(0xFF404040), secondary = Color(0xFF303030), accent = null)
        assertNull(resolveArtistSidebarAccentColor(monochromeArt, artworkPalette = monochromePalette, isDarkTheme = true))
    }

    @Test
    fun resolveCollectionSidebarAccentColorHandlesChromaticAndGrayscalePalettes() {
        assertNull(resolveCollectionSidebarAccentColor(null, isDarkTheme = true))

        val grayscale = DesktopArtworkPalette(primary = Color(0xFF707070), secondary = Color(0xFF505050), accent = null)
        assertNull(resolveCollectionSidebarAccentColor(grayscale, isDarkTheme = true))

        val chromaticAccent = Color(0xFFD96B43)
        val withAccent = DesktopArtworkPalette(primary = Color(0xFF444444), secondary = Color(0xFF333333), accent = chromaticAccent)
        assertEquals(chromaticAccent, resolveCollectionSidebarAccentColor(withAccent, isDarkTheme = true))

        val primaryOnly = DesktopArtworkPalette(primary = Color(0xFF3B245C), secondary = Color(0xFF302040), accent = null)
        val resolvedPrimary = resolveCollectionSidebarAccentColor(primaryOnly, isDarkTheme = true)
        assertNotNull(resolvedPrimary)
        assertTrue(resolvedPrimary!!.luminance() >= 0.22f)
    }
}
