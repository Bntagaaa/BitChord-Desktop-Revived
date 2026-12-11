package com.music.bitchord.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinUser.MONITORINFO
import com.sun.jna.platform.win32.WinUser.MONITOR_DEFAULTTONEAREST
import com.sun.jna.win32.StdCallLibrary
import java.awt.EventQueue
import java.awt.Frame
import java.awt.GraphicsEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

class DesktopWindowsFullscreenTest {
    private interface DpiUser32 : StdCallLibrary {
        fun SetThreadDpiAwarenessContext(context: Pointer): Pointer?
        fun AreDpiAwarenessContextsEqual(first: Pointer, second: Pointer): Boolean
    }

    @Test fun fullscreenFitsThePhysicalMonitorAndRestoresBoundsFromADpiUnawareCaller() {
        assumeTrue(DesktopPlatform.isWindows && !GraphicsEnvironment.isHeadless())
        val dpi = Native.load("user32", DpiUser32::class.java)
        val unaware = Pointer.createConstant(-1L) // DPI_AWARENESS_CONTEXT_UNAWARE
        val perMonitorAware = Pointer.createConstant(-3L) // DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE
        val api = User32.INSTANCE

        EventQueue.invokeAndWait {
            val window = Frame().apply {
                setBounds(80, 80, 480, 320)
                isVisible = true
            }
            try {
                val hwnd = HWND(Native.getWindowPointer(window))
                val originalContext = assertNotNull(dpi.SetThreadDpiAwarenessContext(perMonitorAware))
                try {
                    val monitor = MONITORINFO()
                    assertTrue(api.GetMonitorInfo(api.MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST), monitor).booleanValue())
                    val before = windowBounds(api, hwnd)

                    for (enabled in listOf(true, false)) {
                        assertNotNull(dpi.SetThreadDpiAwarenessContext(unaware))
                        assertTrue(DesktopWindowsFullscreen.apply(window, enabled))
                        val callerContext = assertNotNull(dpi.SetThreadDpiAwarenessContext(perMonitorAware))
                        assertTrue(dpi.AreDpiAwarenessContextsEqual(unaware, callerContext))
                        val expected = if (enabled) monitor.rcMonitor.toRectangle() else before
                        assertEquals(expected, windowBounds(api, hwnd))
                    }
                } finally {
                    dpi.SetThreadDpiAwarenessContext(originalContext)
                }
            } finally {
                DesktopWindowsFullscreen.forget(window)
                window.dispose()
            }
        }
    }

    private fun windowBounds(api: User32, hwnd: HWND) = RECT().apply {
        assertTrue(api.GetWindowRect(hwnd, this))
    }.toRectangle()
}
