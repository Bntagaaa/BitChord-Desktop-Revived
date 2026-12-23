package com.music.bitchord.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.Frame
import java.awt.Window

/**
 * Windows taskbar thumbnail toolbar media controls (Previous, Play/Pause, Next)
 * backed by `bitchord_window.dll` (`taskbar_controls.cpp` / `ITaskbarList3`).
 *
 * Absent on non-Windows platforms or when the native window bridge is unavailable,
 * every call is a no-op.
 */
internal object DesktopWindowsTaskbarControls {

    internal class Controller(
        val onPrevious: () -> Unit,
        val onPlayPause: () -> Unit,
        val onNext: () -> Unit,
    )

    private data class Snapshot(
        val isPlaying: Boolean = false,
        val canPrevious: Boolean = false,
        val canPlayPause: Boolean = false,
        val canNext: Boolean = false,
    )

    private val available: Boolean by lazy {
        DesktopPlatform.isWindows &&
            runCatching { DesktopAnalysisRuntime.loadNative(LIBRARY) }
                .onFailure { DesktopTrackLog.log("Windows taskbar controls unavailable: ${it.message}") }
                .isSuccess
    }

    @Volatile
    private var controller: Controller? = null

    @Volatile
    private var attachedWindow: Window? = null

    @Volatile
    private var hwndPtr: Long = 0L

    @Volatile
    private var latestSnapshot = Snapshot()

    /** Preloads `bitchord_window.dll` off the UI thread so window attachment never stalls the EDT. */
    fun preload(): Boolean = available

    fun start(controller: Controller) {
        this.controller = controller
    }

    fun stop() {
        controller = null
        val window = attachedWindow
        if (window != null) {
            detach(window)
        }
    }

    fun attach(window: Window): Boolean {
        if (!available || window !is Frame || !window.isDisplayable) return false
        val pointer = runCatching { Native.getWindowPointer(window) }.getOrNull()
            ?.let { Pointer.nativeValue(it) }
            ?.takeIf { it != 0L } ?: return false
        val ok = runCatching { nativeAttach(pointer) }
            .onFailure { DesktopTrackLog.log("Windows taskbar controls attach failed: ${it.message}") }
            .getOrDefault(false)
        if (ok) {
            attachedWindow = window
            hwndPtr = pointer
            val snapshot = latestSnapshot
            runCatching {
                nativeUpdate(
                    hwndPtr = pointer,
                    playing = snapshot.isPlaying,
                    canPrevious = snapshot.canPrevious,
                    canPlayPause = snapshot.canPlayPause,
                    canNext = snapshot.canNext,
                )
            }
        }
        return ok
    }

    fun resync(window: Window) {
        if (!available) return
        if (attachedWindow === window && hwndPtr != 0L) {
            runCatching { nativeAttach(hwndPtr) }
        } else {
            attach(window)
        }
    }

    fun detach(window: Window) {
        if (attachedWindow === window && hwndPtr != 0L) {
            val ptr = hwndPtr
            attachedWindow = null
            hwndPtr = 0L
            runCatching { nativeDetach(ptr) }
        }
    }

    fun publish(
        isPlaying: Boolean,
        canPrevious: Boolean,
        canPlayPause: Boolean,
        canNext: Boolean,
    ) {
        val snapshot = Snapshot(
            isPlaying = isPlaying,
            canPrevious = canPrevious,
            canPlayPause = canPlayPause,
            canNext = canNext,
        )
        if (snapshot == latestSnapshot) return
        latestSnapshot = snapshot
        val ptr = hwndPtr
        if (!available || ptr == 0L) return
        runCatching {
            nativeUpdate(
                hwndPtr = ptr,
                playing = snapshot.isPlaying,
                canPrevious = snapshot.canPrevious,
                canPlayPause = snapshot.canPlayPause,
                canNext = snapshot.canNext,
            )
        }
    }

    /** Called from the native side when a taskbar thumbnail toolbar button is clicked. */
    @JvmStatic
    fun onButton(button: Int) {
        val target = controller ?: return
        when (button) {
            BUTTON_PREVIOUS -> target.onPrevious()
            BUTTON_PLAY_PAUSE -> target.onPlayPause()
            BUTTON_NEXT -> target.onNext()
        }
    }

    @JvmStatic private external fun nativeAttach(hwndPtr: Long): Boolean
    @JvmStatic private external fun nativeDetach(hwndPtr: Long)
    @JvmStatic private external fun nativeUpdate(
        hwndPtr: Long,
        playing: Boolean,
        canPrevious: Boolean,
        canPlayPause: Boolean,
        canNext: Boolean,
    )

    private const val LIBRARY = "bitchord_window"

    private const val BUTTON_PREVIOUS = 0
    private const val BUTTON_PLAY_PAUSE = 1
    private const val BUTTON_NEXT = 2
}
