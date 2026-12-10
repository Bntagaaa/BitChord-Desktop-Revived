package com.music.bitchord.desktop

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import java.awt.Frame
import java.awt.GraphicsDevice
import java.awt.Rectangle

/** Applies Linux fullscreen in one place and leaves the window manager's maximize state intact. */
internal class DesktopLinuxWindowPlacement(private val window: ComposeWindow) {
    private var fullscreenDevice: GraphicsDevice? = null
    private var floatingBounds: Rectangle? = null

    private val device: GraphicsDevice
        get() = fullscreenDevice ?: window.graphicsConfiguration.device

    val placement: WindowPlacement
        get() = when {
            device.fullScreenWindow === window -> WindowPlacement.Fullscreen
            window.extendedState and Frame.MAXIMIZED_BOTH != 0 -> WindowPlacement.Maximized
            else -> WindowPlacement.Floating
        }

    fun apply(destination: WindowPlacement) {
        val current = placement
        if (current == destination && fullscreenDevice == null) return

        if (destination == WindowPlacement.Fullscreen) {
            if (current == destination) return
            floatingBounds = window.bounds.takeIf { current == WindowPlacement.Floating }
            val screen = device
            fullscreenDevice = screen
            screen.fullScreenWindow = window
            return
        }

        if (current == WindowPlacement.Fullscreen) {
            device.fullScreenWindow = null
        }
        fullscreenDevice = null

        // Skiko caches fullscreen on componentHidden. If it saw the old value before
        // we cleared the device, clear its saved flag before the window is mapped again.
        if (!window.isShowing && window.placement == WindowPlacement.Fullscreen) {
            window.placement = WindowPlacement.Floating
        }
        if (placement != destination) window.placement = destination
        if (destination == WindowPlacement.Floating) {
            floatingBounds?.let { if (window.bounds != it) window.bounds = it }
        }
        floatingBounds = null
    }
}
