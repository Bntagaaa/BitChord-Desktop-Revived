package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Window lifecycle only. Never owns playback, a decoder, or the lyrics repository. */
internal class DesktopPipController(
    private val canOpen: () -> Boolean = { DesktopPipGeometry.screens().isNotEmpty() },
    private val hideMain: () -> Unit = { DesktopWindowVisibility.hideForPip() },
    private val restoreMain: () -> Unit = { DesktopWindowVisibility.raise() },
    private val canCloseToTray: () -> Boolean = { DesktopWindowVisibility.keepRunningWhenClosed },
) {
    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open
    private val _raise = MutableStateFlow(0L)
    val raise: StateFlow<Long> = _raise
    private var disposed = false
    private var ready = false
    private var afterReady: (() -> Unit)? = null
    private var afterFailed: (() -> Unit)? = null

    @Synchronized fun show(onReady: (() -> Unit)? = null, onFailed: (() -> Unit)? = null): Boolean {
        if (disposed || !canOpen()) return false
        if (ready) {
            onReady?.invoke()
        } else {
            if (onReady != null) afterReady = onReady
            if (onFailed != null) afterFailed = onFailed
        }
        _raise.value += 1
        _open.value = true
        return true
    }
    @Synchronized fun windowReady(request: Long = _raise.value) {
        if (disposed || !_open.value || ready || request != _raise.value) return
        ready = true
        val complete = afterReady
        clearCallbacks()
        hideMain()
        complete?.invoke()
    }

    @Synchronized fun restore() {
        if (disposed || !_open.value) return
        reset()
        restoreMain()
    }

    @Synchronized fun mainShown() = reset()

    @Synchronized fun close(request: Long = _raise.value) {
        if (!_open.value || request != _raise.value) return
        val wasReady = ready
        val fallback = afterFailed
        reset()
        // Before the handoff the main window is still visible unless Close requested a tray fallback.
        if (fallback != null) fallback()
        else if (wasReady && !canCloseToTray()) restoreMain()
    }

    @Synchronized fun failed(request: Long = _raise.value) = close(request)

    @Synchronized fun dispose() {
        disposed = true
        reset()
    }

    private fun reset() {
        ready = false
        clearCallbacks()
        _open.value = false
    }

    private fun clearCallbacks() {
        afterReady = null
        afterFailed = null
    }
}
