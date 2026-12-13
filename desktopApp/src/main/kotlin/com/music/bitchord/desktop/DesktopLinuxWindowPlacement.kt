package com.music.bitchord.desktop

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.platform.unix.X11
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference
import java.awt.Frame
import java.awt.GraphicsDevice
import java.awt.Rectangle
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import javax.swing.Timer

/**
 * Toggles EWMH `_NET_WM_STATE_FULLSCREEN` on Linux without touching AWT's
 * `GraphicsDevice.fullScreenWindow`, which strips window translucency and
 * replaces the 32-bit ARGB visual while Skiko's GLX layer is live.
 */
internal object DesktopLinuxEwmhFullscreen {
    private const val NET_WM_STATE_REMOVE = 0L
    private const val NET_WM_STATE_ADD = 1L
    private const val EWMH_MAX_ATOMS = 1024L

    fun setFullscreen(window: Window, fullscreen: Boolean): Boolean {
        if (!DesktopPlatform.isLinux || !window.isDisplayable) return false
        return runCatching {
            val windowId = Native.getWindowID(window)
            if (windowId == 0L) return false
            val x11 = X11.INSTANCE
            val display = x11.XOpenDisplay(null) ?: return false
            try {
                val root = x11.XDefaultRootWindow(display)
                val wmStateAtom = x11.XInternAtom(display, "_NET_WM_STATE", false)
                val fsAtom = x11.XInternAtom(display, "_NET_WM_STATE_FULLSCREEN", false)
                if (wmStateAtom.toLong() == 0L || fsAtom.toLong() == 0L) return false
                if (!supportsFullscreen(x11, display, root, fsAtom)) return false

                val target = X11.Window(windowId)
                if (window.isShowing) {
                    val event = X11.XEvent()
                    event.type = X11.ClientMessage
                    event.setType(X11.XClientMessageEvent::class.java)
                    val client = event.xclient
                    client.type = X11.ClientMessage
                    client.display = display
                    client.window = target
                    client.message_type = wmStateAtom
                    client.format = 32
                    client.data.setType(client.data.l::class.java)
                    client.data.l[0] = NativeLong(if (fullscreen) NET_WM_STATE_ADD else NET_WM_STATE_REMOVE)
                    client.data.l[1] = NativeLong(fsAtom.toLong())
                    client.data.l[2] = NativeLong(0L)
                    client.data.l[3] = NativeLong(1L) // Source indication: normal application
                    client.data.l[4] = NativeLong(0L)

                    val eventMask = NativeLong((X11.SubstructureRedirectMask or X11.SubstructureNotifyMask).toLong())
                    val status = x11.XSendEvent(display, root, 0, eventMask, event)
                    x11.XSync(display, false)
                    status != 0
                } else if (!fullscreen) {
                    val existing = readAtomList(x11, display, target, wmStateAtom) ?: emptyList()
                    val remaining = existing.filter { it != fsAtom.toLong() }
                    if (remaining.isEmpty()) {
                        x11.XDeleteProperty(display, target, wmStateAtom)
                    } else {
                        val mem = Memory(remaining.size.toLong() * NativeLong.SIZE)
                        remaining.forEachIndexed { index, atom ->
                            mem.setNativeLong(index.toLong() * NativeLong.SIZE, NativeLong(atom))
                        }
                        x11.XChangeProperty(
                            display,
                            target,
                            wmStateAtom,
                            X11.XA_ATOM,
                            32,
                            X11.PropModeReplace,
                            mem,
                            remaining.size,
                        )
                    }
                    x11.XSync(display, false)
                    true
                } else {
                    false
                }
            } finally {
                x11.XCloseDisplay(display)
            }
        }.getOrDefault(false)
    }

    fun isFullscreen(window: Window): Boolean? {
        if (!DesktopPlatform.isLinux || !window.isDisplayable) return null
        return runCatching {
            val windowId = Native.getWindowID(window)
            if (windowId == 0L) return null
            val x11 = X11.INSTANCE
            val display = x11.XOpenDisplay(null) ?: return null
            try {
                val root = x11.XDefaultRootWindow(display)
                val wmStateAtom = x11.XInternAtom(display, "_NET_WM_STATE", false)
                val fsAtom = x11.XInternAtom(display, "_NET_WM_STATE_FULLSCREEN", false)
                if (wmStateAtom.toLong() == 0L || fsAtom.toLong() == 0L) return null
                if (!supportsFullscreen(x11, display, root, fsAtom)) return null
                val atoms = readAtomList(x11, display, X11.Window(windowId), wmStateAtom) ?: return null
                fsAtom.toLong() in atoms
            } finally {
                x11.XCloseDisplay(display)
            }
        }.getOrNull()
    }

    private fun supportsFullscreen(x11: X11, display: X11.Display, root: X11.Window, fsAtom: X11.Atom): Boolean {
        // Always pass false (0): JNA marshals boolean true as -1 (0xff), which X_InternAtom rejects with BadValue.
        val wmCheckAtom = x11.XInternAtom(display, "_NET_SUPPORTING_WM_CHECK", false)
        val netSupportedAtom = x11.XInternAtom(display, "_NET_SUPPORTED", false)
        if (wmCheckAtom.toLong() == 0L || netSupportedAtom.toLong() == 0L) return false

        val actualType = X11.AtomByReference()
        val actualFormat = IntByReference()
        val nItems = NativeLongByReference()
        val bytesAfter = NativeLongByReference()
        val prop = PointerByReference()
        val hasWmCheck = try {
            val status = x11.XGetWindowProperty(
                display,
                root,
                wmCheckAtom,
                NativeLong(0L),
                NativeLong(1L),
                false,
                X11.XA_WINDOW,
                actualType,
                actualFormat,
                nItems,
                bytesAfter,
                prop,
            )
            status == X11.Success && prop.value != null && nItems.value.toInt() > 0
        } finally {
            prop.value?.let { x11.XFree(it) }
        }
        if (!hasWmCheck) return false

        val supported = readAtomList(x11, display, root, netSupportedAtom) ?: return false
        return fsAtom.toLong() in supported
    }

    private fun readAtomList(
        x11: X11,
        display: X11.Display,
        target: X11.Window,
        property: X11.Atom,
    ): List<Long>? {
        val actualType = X11.AtomByReference()
        val actualFormat = IntByReference()
        val nItems = NativeLongByReference()
        val bytesAfter = NativeLongByReference()
        val prop = PointerByReference()
        return try {
            val status = x11.XGetWindowProperty(
                display,
                target,
                property,
                NativeLong(0L),
                NativeLong(EWMH_MAX_ATOMS),
                false,
                X11.XA_ATOM,
                actualType,
                actualFormat,
                nItems,
                bytesAfter,
                prop,
            )
            if (status != X11.Success) return null
            val ptr = prop.value ?: return emptyList()
            val count = nItems.value.toInt()
            if (actualFormat.value != 32 || count <= 0) return emptyList()
            List(count) { index ->
                ptr.getNativeLong(index.toLong() * NativeLong.SIZE).toLong()
            }
        } finally {
            prop.value?.let { x11.XFree(it) }
        }
    }
}

/** Applies Linux fullscreen in one place and leaves the window manager's maximize state intact. */
internal class DesktopLinuxWindowPlacement(private val window: ComposeWindow) {
    private var ewmhActive = false
    private var manualFullscreen = false
    private var fullscreenDevice: GraphicsDevice? = null
    private var floatingBounds: Rectangle? = null
    private var cancelCompositorRefresh: (() -> Unit)? = null

    private fun cancelPendingCompositorRefresh() {
        val cancel = cancelCompositorRefresh ?: return
        cancelCompositorRefresh = null
        cancel()
    }

    private val device: GraphicsDevice
        get() = fullscreenDevice ?: window.graphicsConfiguration.device

    private val useEwmhFullscreen: Boolean
        get() = window.isUndecorated || !window.isOpaque

    val placement: WindowPlacement
        get() {
            val fs = when {
                manualFullscreen || device.fullScreenWindow === window -> true
                useEwmhFullscreen && window.isShowing && DesktopLinuxEwmhFullscreen.isFullscreen(window) == true -> true
                else -> false
            }
            if (!fs && window.isShowing) ewmhActive = false
            return when {
                fs -> WindowPlacement.Fullscreen
                window.extendedState and Frame.MAXIMIZED_BOTH != 0 -> WindowPlacement.Maximized
                else -> WindowPlacement.Floating
            }
        }

    fun apply(destination: WindowPlacement) {
        val current = placement
        if (destination != WindowPlacement.Floating || current != destination) {
            cancelPendingCompositorRefresh()
        }
        if (current == destination && fullscreenDevice == null && !manualFullscreen) return

        if (destination == WindowPlacement.Fullscreen) {
            if (current == WindowPlacement.Fullscreen) return
            floatingBounds = window.bounds.takeIf { current == WindowPlacement.Floating }
            if (useEwmhFullscreen && DesktopLinuxEwmhFullscreen.setFullscreen(window, true)) {
                ewmhActive = true
                return
            }
            if (!window.isOpaque) {
                // Never call AWT setFullScreenWindow on a translucent window: it clears alpha
                // and switches GraphicsConfiguration while Skiko's GLX surface is active.
                manualFullscreen = true
                window.bounds = window.graphicsConfiguration.bounds
                return
            }
            val screen = device
            fullscreenDevice = screen
            screen.fullScreenWindow = window
            return
        }

        val wasEwmh = ewmhActive || (useEwmhFullscreen && window.isShowing && DesktopLinuxEwmhFullscreen.isFullscreen(window) == true)
        if (wasEwmh) {
            DesktopLinuxEwmhFullscreen.setFullscreen(window, false)
            ewmhActive = false
        }
        val restoreBoundsManually = !wasEwmh || !window.isShowing
        if (manualFullscreen) {
            manualFullscreen = false
        }
        if (fullscreenDevice != null) {
            if (device.fullScreenWindow === window) {
                device.fullScreenWindow = null
            }
            fullscreenDevice = null
        }

        // Skiko caches fullscreen on componentHidden. If it saw the old value before
        // we cleared the device, clear its saved flag before the window is mapped again.
        if (!window.isShowing && window.placement == WindowPlacement.Fullscreen) {
            window.placement = WindowPlacement.Floating
        }
        if (destination == WindowPlacement.Maximized) {
            if (window.extendedState and Frame.MAXIMIZED_BOTH == 0) {
                window.placement = WindowPlacement.Maximized
            }
        } else if (destination == WindowPlacement.Floating) {
            if (window.extendedState and Frame.MAXIMIZED_BOTH != 0) {
                window.placement = WindowPlacement.Floating
            }
            if (restoreBoundsManually) {
                floatingBounds?.let { if (window.bounds != it) window.bounds = it }
            }
            if (wasEwmh && window.isShowing) {
                scheduleCompositorRefresh()
            }
        }
        floatingBounds = null
    }

    /**
     * Mutter / GNOME Shell extensions (such as rounded-corner / border decorators) can miss the
     * EWMH unfullscreen -> floating transition while Skiko's GLX surface settles. Wait until the
     * unfullscreen geometry stabilizes, then issue a 1px size nudge and immediate restore so the
     * compositor sees a floating size-changed event and re-applies borders and rounded corners.
     */
    private fun scheduleCompositorRefresh() {
        cancelPendingCompositorRefresh()
        var finished = false
        var activeListener: ComponentAdapter? = null
        val activeTimers = mutableListOf<Timer>()

        lateinit var cancelClosure: () -> Unit
        fun cleanup() {
            if (finished) return
            finished = true
            activeListener?.let {
                window.removeComponentListener(it)
                activeListener = null
            }
            activeTimers.forEach { it.stop() }
            activeTimers.clear()
            if (cancelCompositorRefresh === cancelClosure) {
                cancelCompositorRefresh = null
            }
        }
        cancelClosure = { cleanup() }
        cancelCompositorRefresh = cancelClosure

        lateinit var settleTimer: Timer
        val timeoutTimer = Timer(700) { cleanup() }.apply { isRepeats = false }
        settleTimer = Timer(140) {
            timeoutTimer.stop()
            activeListener?.let {
                window.removeComponentListener(it)
                activeListener = null
            }
            if (finished || !window.isShowing || !window.isDisplayable || placement != WindowPlacement.Floating) {
                cleanup()
                return@Timer
            }
            val targetWidth = window.width
            val targetHeight = window.height
            if (targetWidth <= 1 || targetHeight <= 1) {
                cleanup()
                return@Timer
            }
            val screenWidth = window.graphicsConfiguration?.bounds?.width ?: Int.MAX_VALUE
            val minWidth = window.minimumSize?.width ?: 1
            val nudgedWidth = when {
                targetWidth + 1 < screenWidth -> targetWidth + 1
                targetWidth - 1 >= minWidth -> targetWidth - 1
                else -> {
                    cleanup()
                    return@Timer
                }
            }

            lateinit var restoreTimer: Timer
            fun restoreSize() {
                cleanup()
                if (window.isShowing &&
                    window.isDisplayable &&
                    placement == WindowPlacement.Floating &&
                    window.width == nudgedWidth &&
                    window.height == targetHeight
                ) {
                    window.setSize(targetWidth, targetHeight)
                }
            }

            val restoreListener = object : ComponentAdapter() {
                override fun componentResized(e: ComponentEvent) {
                    if (!finished && window.width == nudgedWidth) {
                        restoreSize()
                    }
                }
            }
            restoreTimer = Timer(80) { restoreSize() }.apply { isRepeats = false }
            activeListener = restoreListener
            activeTimers.add(restoreTimer)
            window.addComponentListener(restoreListener)
            restoreTimer.start()
            window.setSize(nudgedWidth, targetHeight)
        }.apply { isRepeats = false }

        val exitListener = object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent) {
                if (finished || !window.isShowing || !window.isDisplayable) {
                    cleanup()
                    return
                }
                if (placement != WindowPlacement.Floating) return
                settleTimer.restart()
            }
        }
        activeListener = exitListener
        activeTimers.add(settleTimer)
        activeTimers.add(timeoutTimer)
        window.addComponentListener(exitListener)
        timeoutTimer.start()
        if (placement == WindowPlacement.Floating) {
            settleTimer.start()
        }
    }
}
