package com.music.bitchord.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinUser.*
import com.sun.jna.win32.StdCallLibrary
import java.awt.Frame
import java.awt.Window

/** Switches the existing HWND to borderless fullscreen while retaining its native placement. */
internal object DesktopWindowsFullscreen {
    private interface DpiUser32 : StdCallLibrary {
        fun SetThreadDpiAwarenessContext(context: Pointer): Pointer?
    }

    private val dpiUser32 by lazy { Native.load("user32", DpiUser32::class.java) }
    private val perMonitorAware = Pointer.createConstant(-3L) // DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE

    private data class Saved(
        val window: Window,
        val frameStyle: Int,
        val bounds: RECT,
        val placement: WINDOWPLACEMENT,
    )

    private var saved: Saved? = null

    fun isActive(window: Window): Boolean = saved?.window === window

    fun forget(window: Window) {
        if (isActive(window)) saved = null
    }

    fun apply(window: Window, enabled: Boolean): Boolean {
        if (isActive(window) == enabled) return true
        if (window !is Frame || !window.isDisplayable) return false
        return runCatching {
            val api = User32.INSTANCE
            val hwnd = HWND(Native.getWindowPointer(window))
            // User32 can virtualize coordinates for the calling thread. Read and write
            // physical pixels on both transitions, including when restoring a saved placement.
            val previousContext = checkNotNull(dpiUser32.SetThreadDpiAwarenessContext(perMonitorAware)) {
                "could not enter a per-monitor DPI context"
            }
            try {
                if (enabled) {
                    enter(api, hwnd, window)
                } else {
                    restore(api, hwnd, checkNotNull(saved))
                    saved = null
                }
            } finally {
                dpiUser32.SetThreadDpiAwarenessContext(previousContext)
            }
        }.onFailure { DesktopTrackLog.log("native fullscreen: ${it.message}") }.isSuccess
    }

    private fun enter(api: User32, hwnd: HWND, window: Frame) {
        val monitor = MONITORINFO()
        check(api.GetMonitorInfo(api.MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST), monitor).booleanValue())
        val bounds = RECT()
        check(api.GetWindowRect(hwnd, bounds))
        val placement = WINDOWPLACEMENT()
        check(api.GetWindowPlacement(hwnd, placement).booleanValue())
        val style = api.GetWindowLong(hwnd, GWL_STYLE)
        val previous = Saved(window, style and WS_OVERLAPPEDWINDOW, bounds, placement)

        // Keep the maximize bit and use physical Win32 coordinates for both rectangles.
        // Update hit testing before the single frame resize calculates client insets.
        DesktopWindowsNativeCaption.setFullscreen(true)
        api.SetWindowLong(hwnd, GWL_STYLE, style and WS_OVERLAPPEDWINDOW.inv())
        if (!setFrame(api, hwnd, monitor.rcMonitor)) {
            restore(api, hwnd, previous)
            error("could not size the fullscreen window")
        }
        saved = previous
    }

    private fun restore(api: User32, hwnd: HWND, previous: Saved) {
        val style = api.GetWindowLong(hwnd, GWL_STYLE)
        DesktopWindowsNativeCaption.setFullscreen(false)
        // Preserve live visibility and minimized state instead of restoring an old style wholesale.
        api.SetWindowLong(hwnd, GWL_STYLE, style or previous.frameStyle)
        val minimized = style and WS_MINIMIZE != 0
        val wasMaximized = previous.placement.showCmd == SW_SHOWMAXIMIZED
        if (wasMaximized || minimized) {
            // The native normal rectangle is in workspace coordinates. Restore it along with
            // the maximize state so the next unmaximize returns to the original floating bounds.
            val show = previous.placement.showCmd
            try {
                previous.placement.showCmd = when {
                    style and WS_VISIBLE == 0 -> SW_HIDE
                    minimized -> SW_SHOWMINNOACTIVE
                    else -> show
                }
                if (minimized && wasMaximized) {
                    previous.placement.flags = previous.placement.flags or WINDOWPLACEMENT.WPF_RESTORETOMAXIMIZED
                }
                check(api.SetWindowPlacement(hwnd, previous.placement).booleanValue())
            } finally {
                previous.placement.showCmd = show
            }
        }
        check(setFrame(api, hwnd, previous.bounds, minimized))
    }

    private fun setFrame(api: User32, hwnd: HWND, rect: RECT, minimized: Boolean = false): Boolean {
        val flags = SWP_FRAMECHANGED or SWP_NOZORDER or SWP_NOOWNERZORDER or SWP_NOACTIVATE
        return api.SetWindowPos(
            hwnd, null, rect.left, rect.top, rect.right - rect.left, rect.bottom - rect.top,
            if (minimized) flags or SWP_NOMOVE or SWP_NOSIZE else flags,
        )
    }
}
