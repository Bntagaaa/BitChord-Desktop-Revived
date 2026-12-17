package com.music.bitchord.desktop

import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopWindowsAndBlurAdjustmentsTest {

    @Test
    fun `power saving forces blur off even when reduceDynamicBlur is false`() {
        assertTrue(effectiveDesktopBlur(reduceDynamicBlur = false, powerSavingActive = false))
        assertFalse(effectiveDesktopBlur(reduceDynamicBlur = false, powerSavingActive = true))
        assertFalse(effectiveDesktopBlur(reduceDynamicBlur = true, powerSavingActive = false))
        assertFalse(effectiveDesktopBlur(reduceDynamicBlur = true, powerSavingActive = true))
    }

    @Test
    fun `migration from 1_10_4 enables liquid glass when blur was enabled and keeps it off when blur was disabled`() {
        val nodeA = Preferences.userRoot().node("bitchord-test-migrate-a-${System.nanoTime()}")
        val nodeB = Preferences.userRoot().node("bitchord-test-migrate-b-${System.nanoTime()}")
        try {
            val prefsA = DesktopPersistence(nodeA)
            prefsA.saveBoolean(DesktopAppearanceSettings.KEY_REDUCE_DYNAMIC_BLUR, false)
            assertTrue(resolveInitialLiquidGlass(prefsA))
            assertTrue(prefsA.boolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS, false))

            // Subsequent user toggle off is preserved after migration.
            prefsA.saveBoolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS, false)
            assertFalse(resolveInitialLiquidGlass(prefsA))

            val prefsB = DesktopPersistence(nodeB)
            prefsB.saveBoolean(DesktopAppearanceSettings.KEY_REDUCE_DYNAMIC_BLUR, true)
            assertFalse(resolveInitialLiquidGlass(prefsB))
            assertFalse(prefsB.boolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS, true))
        } finally {
            nodeA.removeNode()
            nodeB.removeNode()
        }
    }

    @Test
    fun `sidebar glow toggle disables docked liquid glass sidebar on linux while keeping floating glass`() {
        assertEquals(
            DesktopSidebarSurfaceMode.LIQUID_GLASS,
            resolveDesktopSidebarSurfaceMode(
                floating = false,
                liquidGlassAvailable = true,
                windowsMicaActive = false,
                sidebarGlowEnabled = true,
            ),
        )
        assertEquals(
            DesktopSidebarSurfaceMode.SOLID,
            resolveDesktopSidebarSurfaceMode(
                floating = false,
                liquidGlassAvailable = true,
                windowsMicaActive = false,
                sidebarGlowEnabled = false,
            ),
        )
        assertEquals(
            DesktopSidebarSurfaceMode.FLOATING_GLASS,
            resolveDesktopSidebarSurfaceMode(
                floating = true,
                liquidGlassAvailable = true,
                windowsMicaActive = false,
                sidebarGlowEnabled = false,
            ),
        )
    }
}
