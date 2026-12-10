package com.music.bitchord.desktop

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import java.awt.EventQueue
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.util.concurrent.FutureTask
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

class DesktopLinuxWindowPlacementTest {
    @Test fun fullscreenRestoresFloatingBoundsAndStaysHiddenOnClose() = withWindow { window, placement ->
        val before = onEdt { window.bounds }
        repeat(3) {
            onEdt { placement.apply(WindowPlacement.Fullscreen) }
            await { placement.placement == WindowPlacement.Fullscreen }
            onEdt { placement.apply(WindowPlacement.Floating) }
            await { placement.placement == WindowPlacement.Floating && window.bounds == before }
        }

        onEdt {
            placement.apply(WindowPlacement.Fullscreen)
            window.isVisible = false
        }
        // Let Skiko process the hidden event before restoring the placement.
        onEdt {
            placement.apply(WindowPlacement.Floating)
            assertFalse(window.isVisible)
            assertEquals(WindowPlacement.Floating, placement.placement)
            window.isVisible = true
        }
        await { window.isShowing && window.placement == WindowPlacement.Floating && window.bounds == before }
    }

    @Test fun fullscreenFromMaximizedKeepsTheFloatingBoundsForUnmaximize() {
        assumeTrue(DesktopPlatform.isLinux && !GraphicsEnvironment.isHeadless())
        assumeTrue(Toolkit.getDefaultToolkit().isFrameStateSupported(Frame.MAXIMIZED_BOTH))
        withWindow { window, placement ->
            val before = onEdt { window.bounds }
            onEdt { placement.apply(WindowPlacement.Maximized) }
            await { placement.placement == WindowPlacement.Maximized && window.width > before.width }
            val maximized = onEdt { window.bounds }
            onEdt { placement.apply(WindowPlacement.Fullscreen) }
            await { placement.placement == WindowPlacement.Fullscreen }
            onEdt { placement.apply(WindowPlacement.Maximized) }
            await { placement.placement == WindowPlacement.Maximized && window.bounds == maximized }
            onEdt { placement.apply(WindowPlacement.Floating) }
            await { placement.placement == WindowPlacement.Floating && window.bounds == before }
        }
    }

    private fun withWindow(check: (ComposeWindow, DesktopLinuxWindowPlacement) -> Unit) {
        assumeTrue(DesktopPlatform.isLinux && !GraphicsEnvironment.isHeadless())
        val window = onEdt {
            ComposeWindow().apply {
                bounds = Rectangle(113, 97, 710, 520)
                isVisible = true
            }
        }
        try {
            val placement = onEdt { DesktopLinuxWindowPlacement(window) }
            check(window, placement)
        } finally {
            onEdt { window.dispose() }
        }
    }

    private fun await(condition: () -> Boolean) {
        repeat(100) {
            if (onEdt(condition)) return
            Thread.sleep(20)
        }
        assertTrue(onEdt(condition), "Window did not reach the expected placement and bounds")
    }

    private fun <T> onEdt(action: () -> T): T {
        val task = FutureTask(action)
        EventQueue.invokeAndWait(task)
        return task.get()
    }
}
