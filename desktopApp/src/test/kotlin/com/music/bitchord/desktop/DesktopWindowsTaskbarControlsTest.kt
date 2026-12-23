package com.music.bitchord.desktop

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Verifies the Windows taskbar thumbnail toolbar button IDs and no-op safety
 * when the Windows native window bridge is absent.
 */
class DesktopWindowsTaskbarControlsTest {

    private val pressed = mutableListOf<String>()

    private fun install() {
        DesktopWindowsTaskbarControls.start(
            DesktopWindowsTaskbarControls.Controller(
                onPrevious = { pressed += "previous" },
                onPlayPause = { pressed += "play_pause" },
                onNext = { pressed += "next" },
            ),
        )
    }

    @AfterTest
    fun tearDown() = DesktopWindowsTaskbarControls.stop()

    @Test
    fun everyButtonReachesItsOwnControl() {
        install()
        (0..2).forEach(DesktopWindowsTaskbarControls::onButton)
        assertEquals(listOf("previous", "play_pause", "next"), pressed)
    }

    @Test
    fun anUnknownButtonIsIgnored() {
        install()
        DesktopWindowsTaskbarControls.onButton(99)
        DesktopWindowsTaskbarControls.onButton(-1)
        assertEquals(emptyList(), pressed)
    }

    @Test
    fun publishBeforeAttachIsANoOp() {
        install()
        DesktopWindowsTaskbarControls.publish(
            isPlaying = true,
            canPrevious = true,
            canPlayPause = true,
            canNext = true,
        )
        DesktopWindowsTaskbarControls.publish(
            isPlaying = true,
            canPrevious = true,
            canPlayPause = true,
            canNext = true,
        )
    }

    @Test
    fun preloadIsSafeWithoutWindowsBridge() {
        DesktopWindowsTaskbarControls.preload()
    }
}
