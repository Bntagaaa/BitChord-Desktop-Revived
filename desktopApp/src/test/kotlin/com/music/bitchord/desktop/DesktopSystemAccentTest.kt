package com.music.bitchord.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.music.bitchord.ui.graphics.ColorUtils
import org.junit.Assert.assertEquals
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
    fun sidebarNavAccentFallsBackWhenBackdropIsNullOrAchromatic() {
        val baseAccent = Color(0xFF3584E4)
        assertEquals(
            baseAccent,
            resolveDesktopSidebarNavAccent(
                baseAccent = baseAccent,
                pageBackdropColor = null,
                isDarkTheme = true,
            ),
        )
        assertEquals(
            baseAccent,
            resolveDesktopSidebarNavAccent(
                baseAccent = baseAccent,
                pageBackdropColor = Color(0xFF202020),
                isDarkTheme = true,
            ),
        )
    }

    @Test
    fun sidebarNavAccentFollowsBackdropHueWithLegibleLightness() {
        val baseAccent = Color(0xFFFA586A)
        val blueWash = appleArtistWash(0xFF3584E4.toInt(), isLightTheme = false)
        val darkAccent = resolveDesktopSidebarNavAccent(
            baseAccent = baseAccent,
            pageBackdropColor = blueWash,
            isDarkTheme = true,
        )
        val lightAccent = resolveDesktopSidebarNavAccent(
            baseAccent = baseAccent,
            pageBackdropColor = blueWash,
            isDarkTheme = false,
        )

        val washHsl = FloatArray(3).also { ColorUtils.colorToHSL(blueWash.toArgb(), it) }
        val darkHsl = FloatArray(3).also { ColorUtils.colorToHSL(darkAccent.toArgb(), it) }
        val lightHsl = FloatArray(3).also { ColorUtils.colorToHSL(lightAccent.toArgb(), it) }

        assertEquals(washHsl[0], darkHsl[0], 4f)
        assertTrue(darkHsl[1] in 0.47f..0.83f)
        assertTrue(darkHsl[2] in 0.61f..0.73f)

        assertEquals(washHsl[0], lightHsl[0], 4f)
        assertTrue(lightHsl[1] in 0.47f..0.83f)
        assertTrue(lightHsl[2] in 0.37f..0.49f)
    }
}
