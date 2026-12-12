package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the window is on screen, and what closing it means. */
internal object DesktopWindowVisibility {

    private val _visible = MutableStateFlow(true)

    /** What the window's own `visible` is driven from. */
    val visible: StateFlow<Boolean> = _visible

    private val _raiseRequest = MutableStateFlow(0L)

    /**
     * Monotonic request id for "show and focus the main window".
     *
     * MPRIS invokes Raise from its D-Bus worker thread, while the native AWT window is owned by
     * Compose on the UI thread. Publishing a request here keeps those two concerns separated.
     */
    val raiseRequest: StateFlow<Long> = _raiseRequest

    private val _settingsRequest = MutableStateFlow(0L)
    val settingsRequest: StateFlow<Long> = _settingsRequest

    private val _trayEnabled = MutableStateFlow(true)
    val trayEnabled: StateFlow<Boolean> = _trayEnabled

    /** Persistently configure the background tray, independent of main-window visibility. */
    fun configureTray(enabled: Boolean, closeToTray: Boolean) {
        _trayEnabled.value = enabled
        keepRunningWhenClosed = enabled && closeToTray
    }

    fun showSettings() {
        show()
        _settingsRequest.value = _settingsRequest.value + 1L
    }

    /** Whether a close should hide rather than quit. */
    @Volatile
    var keepRunningWhenClosed: Boolean = false

    /** Registered by the app and removed on disposal. */
    @Volatile var onMainShown: () -> Unit = {}

    fun hideForPip() = hide()

    private fun hide() {
        _visible.value = false
        DesktopWindowMode.exit()
    }

    /** Brings the window back — from the tray menu, or the icon itself. */
    fun show() {
        _visible.value = true
        onMainShown()
    }

    /**
     * Brings the app back and asks the native window to become the active foreground window.
     * Main.kt performs the actual AWT focus operation after Compose has made the window visible.
     */
    fun raise() {
        _visible.value = true
        onMainShown()
        _raiseRequest.value = _raiseRequest.value + 1L
    }

    fun closeWithOptionalPip(controller: DesktopPipController?, finishClose: () -> Unit) {
        if (controller != null && keepRunningWhenClosed && DesktopPipSettings.state.value.onClose) {
            val opening = controller.show(onFailed = {
                if (keepRunningWhenClosed) finishClose()
            })
            if (opening) return
        }
        finishClose()
    }

    /**
     * Handles the window's close request.
     * @return true when the caller should end the application.
     */
    fun onCloseRequest(): Boolean {
        if (!keepRunningWhenClosed) return true
        hide()
        DesktopTrackLog.log("window closed to the tray; playback continues")
        return false
    }
}

/**
 * A focus change alone should not stop the lyric clock when the listener has explicitly opted in.
 * Never spend continuous frames on a minimized or hidden main window, even with the override.
 */
internal fun shouldAnimateDesktopLyrics(
    windowVisible: Boolean,
    windowMinimized: Boolean,
    windowFocused: Boolean,
    animateWhenUnfocused: Boolean,
): Boolean = windowVisible && !windowMinimized && (windowFocused || animateWhenUnfocused)
