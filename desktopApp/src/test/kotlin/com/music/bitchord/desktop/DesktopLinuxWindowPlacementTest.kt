package com.music.bitchord.desktop

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import java.awt.Color
import java.awt.EventQueue
import java.awt.Frame
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

class DesktopLinuxWindowPlacementTest {
    @Test fun fullscreenRestoresFloatingBoundsAndStaysHiddenOnClose() = withWindow { window, placement ->
        val before = onEdt { window.bounds }
        repeat(3) {
            onEdt { placement.apply(WindowPlacement.Fullscreen) }
            await({ "expected Fullscreen, got placement=${placement.placement}, bounds=${window.bounds}" }) {
                placement.placement == WindowPlacement.Fullscreen && window.width > before.width
            }
            onEdt { placement.apply(WindowPlacement.Floating) }
            await({ "expected Floating & $before, got placement=${placement.placement}, bounds=${window.bounds}" }) {
                placement.placement == WindowPlacement.Floating && window.bounds == before
            }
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

    @Test fun translucentUndecoratedFullscreenPreservesOpacityAndGraphicsConfig() {
        assumeTrue(DesktopPlatform.isLinux && !GraphicsEnvironment.isHeadless())
        val device = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice
        assumeTrue(device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT))
        val screenBounds = device.defaultConfiguration.bounds
        val mapped = AtomicBoolean(false)
        val window = onEdt {
            ComposeWindow().apply {
                isUndecorated = true
                background = Color(0, 0, 0, 0)
                bounds = Rectangle(screenBounds.x + 113, screenBounds.y + 97, 710, 520)
                addComponentListener(object : ComponentAdapter() {
                    override fun componentResized(e: ComponentEvent) { mapped.set(true) }
                })
                isVisible = true
            }
        }
        try {
            val placement = onEdt { DesktopLinuxWindowPlacement(window) }
            await { mapped.get() && window.isShowing }
            Thread.sleep(150)
            val beforeBounds = onEdt { window.bounds }
            val beforeGc = onEdt { window.graphicsConfiguration }
            assertFalse(onEdt { window.isOpaque })
            assertEquals(0, onEdt { window.background.alpha })
            assertTrue(onEdt { window.graphicsConfiguration.isTranslucencyCapable })

            onEdt { placement.apply(WindowPlacement.Fullscreen) }
            await({ "expected Fullscreen > ${beforeBounds.width}, got placement=${placement.placement}, bounds=${window.bounds}" }) {
                placement.placement == WindowPlacement.Fullscreen && window.width > beforeBounds.width
            }
            assertFalse(onEdt { window.isOpaque })
            assertEquals(0, onEdt { window.background.alpha })
            assertTrue(onEdt { window.graphicsConfiguration.isTranslucencyCapable })
            assertSame(beforeGc, onEdt { window.graphicsConfiguration })
            assertNull(onEdt { window.graphicsConfiguration.device.fullScreenWindow })

            onEdt { placement.apply(WindowPlacement.Floating) }
            await({ "expected Floating & $beforeBounds, got placement=${placement.placement}, bounds=${window.bounds}" }) {
                placement.placement == WindowPlacement.Floating && window.bounds == beforeBounds
            }
            Thread.sleep(350)
            await({ "expected settled Floating & $beforeBounds, got placement=${placement.placement}, bounds=${window.bounds}" }) {
                placement.placement == WindowPlacement.Floating && window.bounds == beforeBounds
            }
            assertFalse(onEdt { window.isOpaque })
            assertEquals(0, onEdt { window.background.alpha })
            assertTrue(onEdt { window.graphicsConfiguration.isTranslucencyCapable })
            assertSame(beforeGc, onEdt { window.graphicsConfiguration })
        } finally {
            onEdt { window.dispose() }
        }
    }

    private fun withWindow(check: (ComposeWindow, DesktopLinuxWindowPlacement) -> Unit) {
        assumeTrue(DesktopPlatform.isLinux && !GraphicsEnvironment.isHeadless())
        val mapped = AtomicBoolean(false)
        val window = onEdt {
            ComposeWindow().apply {
                bounds = Rectangle(113, 97, 710, 520)
                addComponentListener(object : ComponentAdapter() {
                    override fun componentResized(e: ComponentEvent) { mapped.set(true) }
                })
                isVisible = true
            }
        }
        try {
            val placement = onEdt { DesktopLinuxWindowPlacement(window) }
            await { mapped.get() && window.isShowing && window.width == 710 && window.height == 520 }
            Thread.sleep(150)
            check(window, placement)
        } finally {
            onEdt { window.dispose() }
        }
    }

    private fun await(
        detail: () -> String = { "Window did not reach the expected placement and bounds" },
        condition: () -> Boolean,
    ) {
        repeat(100) {
            if (onEdt(condition)) return
            Thread.sleep(20)
        }
        assertTrue(onEdt(condition), onEdt(detail))
    }

    private fun <T> onEdt(action: () -> T): T {
        val task = FutureTask(action)
        EventQueue.invokeAndWait(task)
        return task.get()
    }
}
