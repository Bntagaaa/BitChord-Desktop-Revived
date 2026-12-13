package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopOverlaysTest {
    @Test
    fun openingConnectSettingsFromNowPlayingDismissesPlayerAndExitsFullscreen() {
        val overlays = DesktopOverlays().apply { nowPlaying = true }
        var exited = 0

        val startedNewSession = overlays.openSettingsPage(DesktopSettingsPage.CONNECT) { exited++ }

        assertTrue(startedNewSession)
        assertFalse(overlays.nowPlaying)
        assertEquals(DesktopSettingsPage.CONNECT, overlays.settingsPage)
        assertEquals(1, exited)
    }

    @Test
    fun switchingSettingsPagesPreservesSessionWithoutExitingFullscreen() {
        val overlays = DesktopOverlays().apply {
            nowPlaying = false
            settingsPage = DesktopSettingsPage.MAIN
        }
        var exited = 0

        val startedNewSession = overlays.openSettingsPage(DesktopSettingsPage.CONNECT) { exited++ }

        assertFalse(startedNewSession)
        assertFalse(overlays.nowPlaying)
        assertEquals(DesktopSettingsPage.CONNECT, overlays.settingsPage)
        assertEquals(0, exited)
    }
}
