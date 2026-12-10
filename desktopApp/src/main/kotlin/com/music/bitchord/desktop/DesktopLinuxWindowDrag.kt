package com.music.bitchord.desktop

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.platform.unix.X11
import com.sun.jna.ptr.IntByReference
import java.awt.Cursor
import java.awt.MouseInfo
import java.awt.Window
import kotlin.math.roundToInt

/**
 * Initiates native Linux window move and edge-resize gestures via EWMH `_NET_WM_MOVERESIZE`
 * when running under X11 / XWayland, with AWT fallback positioning when unavailable.
 */
internal object DesktopLinuxWindowDrag {
    const val SIZE_TOPLEFT = 0
    const val SIZE_TOP = 1
    const val SIZE_TOPRIGHT = 2
    const val SIZE_RIGHT = 3
    const val SIZE_BOTTOMRIGHT = 4
    const val SIZE_BOTTOM = 5
    const val SIZE_BOTTOMLEFT = 6
    const val SIZE_LEFT = 7
    const val MOVE = 8

    private interface X11Ext : Library {
        fun XUngrabPointer(display: X11.Display, time: NativeLong): Int
    }

    private val x11Ext: X11Ext? by lazy {
        runCatching { Native.load("X11", X11Ext::class.java) }.getOrNull()
    }

    fun beginMoveResize(window: Window?, direction: Int): Boolean {
        if (!DesktopPlatform.isLinux || window == null || !window.isDisplayable) return false
        return runCatching {
            val windowId = Native.getWindowID(window)
            if (windowId == 0L) return false
            val x11 = X11.INSTANCE
            val display = x11.XOpenDisplay(null) ?: return false
            try {
                val root = x11.XDefaultRootWindow(display)
                val rootReturn = X11.WindowByReference()
                val childReturn = X11.WindowByReference()
                val rootX = IntByReference()
                val rootY = IntByReference()
                val winX = IntByReference()
                val winY = IntByReference()
                val mask = IntByReference()
                val queried = x11.XQueryPointer(
                    display,
                    root,
                    rootReturn,
                    childReturn,
                    rootX,
                    rootY,
                    winX,
                    winY,
                    mask,
                )
                if (!queried) return false

                // Release AWT/Swing's implicit pointer grab so the WM can take over the move/resize.
                x11Ext?.XUngrabPointer(display, NativeLong(X11.CurrentTime.toLong()))

                val atom = x11.XInternAtom(display, "_NET_WM_MOVERESIZE", false)
                val event = X11.XEvent()
                event.type = X11.ClientMessage
                event.setType(X11.XClientMessageEvent::class.java)
                val client = event.xclient
                client.type = X11.ClientMessage
                client.display = display
                client.window = X11.Window(windowId)
                client.message_type = atom
                client.format = 32
                client.data.setType(client.data.l::class.java)
                client.data.l[0] = NativeLong(rootX.value.toLong())
                client.data.l[1] = NativeLong(rootY.value.toLong())
                client.data.l[2] = NativeLong(direction.toLong())
                client.data.l[3] = NativeLong(1L) // Left mouse button
                client.data.l[4] = NativeLong(1L) // Source indication: normal application

                val eventMask = NativeLong((X11.SubstructureRedirectMask or X11.SubstructureNotifyMask).toLong())
                val status = x11.XSendEvent(display, root, 0, eventMask, event)
                x11.XFlush(display)
                status != 0
            } finally {
                x11.XCloseDisplay(display)
            }
        }.getOrDefault(false)
    }
}

private val EDGE_HIT_THICKNESS = 4.dp
private val CORNER_HIT_SIZE = 10.dp

/**
 * Thin outer hit strips for undecorated Linux floating windows so edges and corners resize
 * natively via `_NET_WM_MOVERESIZE`, with an AWT bounds fallback when EWMH is unavailable.
 */
@Composable
internal fun DesktopLinuxWindowEdgeResizeOverlay(
    window: Window?,
    enabled: Boolean,
) {
    if (!DesktopPlatform.isLinux || !enabled || window == null) return
    Box(Modifier.fillMaxSize()) {
        ResizeHitZone(
            window = window,
            direction = DesktopLinuxWindowDrag.SIZE_TOP,
            cursorType = Cursor.N_RESIZE_CURSOR,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(EDGE_HIT_THICKNESS),
        )
        ResizeHitZone(
            window = window,
            direction = DesktopLinuxWindowDrag.SIZE_BOTTOM,
            cursorType = Cursor.S_RESIZE_CURSOR,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(EDGE_HIT_THICKNESS),
        )
        ResizeHitZone(
            window = window,
            direction = DesktopLinuxWindowDrag.SIZE_LEFT,
            cursorType = Cursor.W_RESIZE_CURSOR,
            modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().width(EDGE_HIT_THICKNESS),
        )
        ResizeHitZone(
            window = window,
            direction = DesktopLinuxWindowDrag.SIZE_RIGHT,
            cursorType = Cursor.E_RESIZE_CURSOR,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(EDGE_HIT_THICKNESS),
        )
        ResizeHitZone(
            window = window,
            direction = DesktopLinuxWindowDrag.SIZE_TOPLEFT,
            cursorType = Cursor.NW_RESIZE_CURSOR,
            modifier = Modifier.align(Alignment.TopStart).size(CORNER_HIT_SIZE),
        )
        ResizeHitZone(
            window = window,
            direction = DesktopLinuxWindowDrag.SIZE_TOPRIGHT,
            cursorType = Cursor.NE_RESIZE_CURSOR,
            modifier = Modifier.align(Alignment.TopEnd).size(CORNER_HIT_SIZE),
        )
        ResizeHitZone(
            window = window,
            direction = DesktopLinuxWindowDrag.SIZE_BOTTOMLEFT,
            cursorType = Cursor.SW_RESIZE_CURSOR,
            modifier = Modifier.align(Alignment.BottomStart).size(CORNER_HIT_SIZE),
        )
        ResizeHitZone(
            window = window,
            direction = DesktopLinuxWindowDrag.SIZE_BOTTOMRIGHT,
            cursorType = Cursor.SE_RESIZE_CURSOR,
            modifier = Modifier.align(Alignment.BottomEnd).size(CORNER_HIT_SIZE),
        )
    }
}

@Composable
private fun BoxScope.ResizeHitZone(
    window: Window,
    direction: Int,
    cursorType: Int,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(cursorType)))
            .pointerInput(window, direction) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                    down.consume()
                    if (DesktopLinuxWindowDrag.beginMoveResize(window, direction)) {
                        return@awaitEachGesture
                    }
                    // Fallback when the WM ignores _NET_WM_MOVERESIZE.
                    val startPointer = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: return@awaitEachGesture
                    val startBounds = window.bounds
                    val minW = window.minimumSize.width.coerceAtLeast(DesktopMainWindowGeometry.MIN_WIDTH)
                    val minH = window.minimumSize.height.coerceAtLeast(DesktopMainWindowGeometry.MIN_HEIGHT)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        val currentPointer = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: continue
                        val dx = (currentPointer.x - startPointer.x).toFloat().roundToInt()
                        val dy = (currentPointer.y - startPointer.y).toFloat().roundToInt()
                        var x = startBounds.x
                        var y = startBounds.y
                        var w = startBounds.width
                        var h = startBounds.height
                        if (direction in listOf(
                                DesktopLinuxWindowDrag.SIZE_LEFT,
                                DesktopLinuxWindowDrag.SIZE_TOPLEFT,
                                DesktopLinuxWindowDrag.SIZE_BOTTOMLEFT,
                            )
                        ) {
                            val nextW = (startBounds.width - dx).coerceAtLeast(minW)
                            x = startBounds.x + (startBounds.width - nextW)
                            w = nextW
                        }
                        if (direction in listOf(
                                DesktopLinuxWindowDrag.SIZE_RIGHT,
                                DesktopLinuxWindowDrag.SIZE_TOPRIGHT,
                                DesktopLinuxWindowDrag.SIZE_BOTTOMRIGHT,
                            )
                        ) {
                            w = (startBounds.width + dx).coerceAtLeast(minW)
                        }
                        if (direction in listOf(
                                DesktopLinuxWindowDrag.SIZE_TOP,
                                DesktopLinuxWindowDrag.SIZE_TOPLEFT,
                                DesktopLinuxWindowDrag.SIZE_TOPRIGHT,
                            )
                        ) {
                            val nextH = (startBounds.height - dy).coerceAtLeast(minH)
                            y = startBounds.y + (startBounds.height - nextH)
                            h = nextH
                        }
                        if (direction in listOf(
                                DesktopLinuxWindowDrag.SIZE_BOTTOM,
                                DesktopLinuxWindowDrag.SIZE_BOTTOMLEFT,
                                DesktopLinuxWindowDrag.SIZE_BOTTOMRIGHT,
                            )
                        ) {
                            h = (startBounds.height + dy).coerceAtLeast(minH)
                        }
                        window.setBounds(x, y, w, h)
                    }
                }
            },
    )
}
