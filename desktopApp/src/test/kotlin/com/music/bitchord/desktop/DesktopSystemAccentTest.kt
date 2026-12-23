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

    @Test
    fun parsesWinRtPackedColor() {
        // Windows.UI.Color { A=0xFF, R=0xD1, G=0x34, B=0x38 } -> little-endian 0x3834D1FF.
        assertEquals(Color(0xFFD13438), DesktopSystemTheme.parseWinRtColor(0x3834D1FF))
    }

    @Test
    fun parsesWindowsAccentPaletteAndRejectsInvalidData() {
        val redPalette = accentPaletteBytes(
            light3 = Color(0xFFF4B8B5),
            light2 = Color(0xFFE8807A),
            light1 = Color(0xFFDF5958),
            base = Color(0xFFD13438),
            dark1 = Color(0xFFA81E24),
            dark2 = Color(0xFF7D1014),
            dark3 = Color(0xFF5B0B0D),
        )
        val parsed = DesktopSystemTheme.parseWindowsAccentPalette(redPalette)
        assertNotNull(parsed)
        assertEquals(Color(0xFFD13438), parsed!!.base)
        assertEquals(Color(0xFFA81E24), parsed.light)
        assertEquals(Color(0xFFE8807A), parsed.dark)

        assertNull(DesktopSystemTheme.parseWindowsAccentPalette(ByteArray(16)))
        assertNull(DesktopSystemTheme.parseWindowsAccentPalette(ByteArray(32)))
    }

    @Test
    fun resolveWindowsRegistryPrefersLiveWallpaperColorWhenAutomatic() {
        val staleRedPalette = accentPaletteBytes(
            light3 = Color(0xFFF4B8B5),
            light2 = Color(0xFFE8807A),
            light1 = Color(0xFFDF5958),
            base = Color(0xFFD13438),
            dark1 = Color(0xFFA81E24),
            dark2 = Color(0xFF7D1014),
            dark3 = Color(0xFF5B0B0D),
        )
        val staleRedAbgr = 0xFF3834D1.toInt()
        val liveBlueColorizationArgb = 0xC40078D4.toInt()

        val withStalePalette = DesktopSystemTheme.resolveWindowsRegistryAccentColors(
            autoColorization = true,
            accentPalette = staleRedPalette,
            accentColorAbgr = staleRedAbgr,
            colorizationColorArgb = liveBlueColorizationArgb,
        )
        assertNotNull(withStalePalette)
        assertEquals(Color(0xFF0078D4), withStalePalette!!.base)
        assertTrue(withStalePalette.dark!!.blue > withStalePalette.dark!!.red)
        assertTrue(withStalePalette.dark!!.red > withStalePalette.base.red)

        val bluePalette = accentPaletteBytes(
            light3 = Color(0xFF99EBFF),
            light2 = Color(0xFF60CDFF),
            light1 = Color(0xFF2899F5),
            base = Color(0xFF0078D4),
            dark1 = Color(0xFF005FB8),
            dark2 = Color(0xFF004E8C),
            dark3 = Color(0xFF002050),
        )
        val withFreshPalette = DesktopSystemTheme.resolveWindowsRegistryAccentColors(
            autoColorization = true,
            accentPalette = bluePalette,
            accentColorAbgr = staleRedAbgr,
            colorizationColorArgb = 0xC41A82D0.toInt(),
        )
        assertNotNull(withFreshPalette)
        assertEquals(Color(0xFF60CDFF), withFreshPalette!!.dark)
        assertEquals(Color(0xFF005FB8), withFreshPalette.light)
    }

    @Test
    fun resolveWindowsRegistryUsesMatchingPaletteWhenManualAndGuardsStalePalette() {
        val redPalette = accentPaletteBytes(
            light3 = Color(0xFFF4B8B5),
            light2 = Color(0xFFE8807A),
            light1 = Color(0xFFDF5958),
            base = Color(0xFFD13438),
            dark1 = Color(0xFFA81E24),
            dark2 = Color(0xFF7D1014),
            dark3 = Color(0xFF5B0B0D),
        )
        val matching = DesktopSystemTheme.resolveWindowsRegistryAccentColors(
            autoColorization = false,
            accentPalette = redPalette,
            accentColorAbgr = 0xFF3834D1.toInt(),
            colorizationColorArgb = null,
        )
        assertEquals(Color(0xFFE8807A), matching!!.dark)
        assertEquals(Color(0xFFA81E24), matching.light)

        val mismatched = DesktopSystemTheme.resolveWindowsRegistryAccentColors(
            autoColorization = false,
            accentPalette = redPalette,
            accentColorAbgr = 0xFFD47800.toInt(), // blue #0078D4 in 0xAABBGGRR
            colorizationColorArgb = null,
        )
        assertEquals(Color(0xFF0078D4), mismatched!!.base)
        assertTrue(mismatched.dark!!.green > mismatched.base.green)
    }

    @Test
    fun resolvePaletteUsesThemeSpecificWindowsAccentShades() {
        val windowsRed = DesktopSystemAccentColors(
            base = Color(0xFFD13438),
            light = Color(0xFFA81E24),
            dark = Color(0xFFE8807A),
        )

        val dark = DesktopTheme.resolvePalette(
            choice = DesktopThemeMode.DARK,
            osDark = true,
            pitchBlack = false,
            useSystemAccent = true,
            systemAccentColors = windowsRed,
        )
        assertEquals(Color(0xFFE8807A), dark.accent)
        assertEquals(Color(0xFFE8807A), dark.navAccent)
        assertEquals(Color(0xFFE8807A), dark.switchAccent)
        assertEquals(Color.Black, dark.onAccent)

        val light = DesktopTheme.resolvePalette(
            choice = DesktopThemeMode.LIGHT,
            osDark = false,
            pitchBlack = false,
            useSystemAccent = true,
            systemAccentColors = windowsRed,
        )
        assertEquals(Color(0xFFA81E24), light.accent)
        assertEquals(Color(0xFFA81E24), light.navAccent)
        assertEquals(Color(0xFFA81E24), light.switchAccent)
        assertEquals(Color.White, light.onAccent)
    }

    private fun accentPaletteBytes(
        light3: Color,
        light2: Color,
        light1: Color,
        base: Color,
        dark1: Color,
        dark2: Color,
        dark3: Color,
        unused: Color = Color.Black,
    ): ByteArray {
        val slots = listOf(light3, light2, light1, base, dark1, dark2, dark3, unused)
        val out = ByteArray(slots.size * 4)
        slots.forEachIndexed { index, color ->
            val offset = index * 4
            out[offset] = (color.red * 255f + 0.5f).toInt().toByte()
            out[offset + 1] = (color.green * 255f + 0.5f).toInt().toByte()
            out[offset + 2] = (color.blue * 255f + 0.5f).toInt().toByte()
            out[offset + 3] = 0xFF.toByte()
        }
        return out
    }
}
