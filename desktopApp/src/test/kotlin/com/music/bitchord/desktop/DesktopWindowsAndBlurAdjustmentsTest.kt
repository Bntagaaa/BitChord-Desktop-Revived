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
    fun `migration from 1_10_4 keeps liquid glass off by default regardless of blur setting`() {
        val nodeA = Preferences.userRoot().node("bitchord-test-migrate-a-${System.nanoTime()}")
        val nodeB = Preferences.userRoot().node("bitchord-test-migrate-b-${System.nanoTime()}")
        try {
            val prefsA = DesktopPersistence(nodeA)
            prefsA.saveBoolean(DesktopAppearanceSettings.KEY_REDUCE_DYNAMIC_BLUR, false)
            assertFalse(resolveInitialLiquidGlass(prefsA))
            assertFalse(prefsA.boolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS, true))

            // Subsequent user toggle on is preserved after migration.
            prefsA.saveBoolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS, true)
            assertTrue(resolveInitialLiquidGlass(prefsA))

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
    fun `migration from 1_10_4 enables sidebar glow by default unless reduce blur is active`() {
        val nodeA = Preferences.userRoot().node("bitchord-test-sidebar-glow-a-${System.nanoTime()}")
        val nodeB = Preferences.userRoot().node("bitchord-test-sidebar-glow-b-${System.nanoTime()}")
        try {
            val prefsA = DesktopPersistence(nodeA)
            prefsA.saveBoolean(DesktopAppearanceSettings.KEY_REDUCE_DYNAMIC_BLUR, false)
            assertTrue(resolveInitialSidebarGlow(prefsA))
            assertTrue(prefsA.boolean(DesktopAppearanceSettings.KEY_SIDEBAR_GLOW, false))

            // Subsequent user toggle off is preserved after migration.
            prefsA.saveBoolean(DesktopAppearanceSettings.KEY_SIDEBAR_GLOW, false)
            assertFalse(resolveInitialSidebarGlow(prefsA))

            val prefsB = DesktopPersistence(nodeB)
            prefsB.saveBoolean(DesktopAppearanceSettings.KEY_REDUCE_DYNAMIC_BLUR, true)
            assertFalse(resolveInitialSidebarGlow(prefsB))
            assertFalse(prefsB.boolean(DesktopAppearanceSettings.KEY_SIDEBAR_GLOW, true))
        } finally {
            nodeA.removeNode()
            nodeB.removeNode()
        }
    }

    @Test
    fun `sidebar glow works independently of liquid glass and falls back to solid when off or blur unavailable`() {
        assertEquals(
            DesktopSidebarSurfaceMode.LIQUID_GLASS,
            resolveDesktopSidebarSurfaceMode(
                floating = false,
                blurAvailable = true,
                windowsMicaActive = false,
                sidebarGlowEnabled = true,
            ),
        )
        assertEquals(
            DesktopSidebarSurfaceMode.SOLID,
            resolveDesktopSidebarSurfaceMode(
                floating = false,
                blurAvailable = true,
                windowsMicaActive = false,
                sidebarGlowEnabled = false,
            ),
        )
        assertEquals(
            DesktopSidebarSurfaceMode.SOLID,
            resolveDesktopSidebarSurfaceMode(
                floating = false,
                blurAvailable = false,
                windowsMicaActive = false,
                sidebarGlowEnabled = true,
            ),
        )
        assertEquals(
            DesktopSidebarSurfaceMode.FLOATING_GLASS,
            resolveDesktopSidebarSurfaceMode(
                floating = true,
                blurAvailable = true,
                windowsMicaActive = false,
                sidebarGlowEnabled = false,
            ),
        )
    }
}
