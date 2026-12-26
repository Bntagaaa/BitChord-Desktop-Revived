package com.music.bitchord.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import com.music.bitchord.ui.LocalLyricAnimationAllowed
import com.music.bitchord.ui.ProvideDesktopPresentationLifecycle
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.data.DebugLog
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.lyrics.LyricsTranslation
import com.music.bitchord.data.spotify.SpotifyLibrary
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.awt.SwingWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.Frame
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.awt.event.WindowStateListener
import kotlin.math.roundToInt
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext
import kotlinx.coroutines.swing.Swing

fun main() {
    DesktopStartupDiagnostics.processEntry()
    if (!DesktopSingleInstance.acquireOrNotifyExisting()) {
        kotlin.system.exitProcess(0)
    }
    val bootstrapStarted = System.nanoTime()
    DesktopStartupDiagnostics.record(DesktopStartupDiagnostics.Milestone.BOOTSTRAP_START)
    DesktopApplicationResources.installShutdownHook()
    DesktopImageLoader.install()
    // Read the per-install welcome marker before services initialize or write preferences.
    val welcomeLaunch = DesktopWelcomeOnboarding.inspectStartup()
    // Before any WebView exists, so sign-in and PoToken pages share the same cookie jar.
    DesktopWebCookies.install()
    // The player is the phone's, from the shared UI module; this is what it reads underneath.
    PlayerPlatform.install(DesktopPlayerHost)
    com.music.bitchord.ui.AppUi.install(DesktopAppUiHost)
    com.music.bitchord.ui.screens.SpeedDialSetting.enabled = DesktopContentPreferences.homeSpeedDialFlow
    // The data layer both apps share logs through here, and keeps translated
    // lyrics beside the rest of the desktop's cache.
    DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
        DesktopTrackLog.log("$tag/$level: $message" + (error?.let { " (${it.message})" } ?: ""))
    }
    LyricsTranslation.cacheDir = DesktopMediaCache.directory.toFile()
    // Apply any persisted global HTTP/HTTPS/SOCKS5 proxy immediately.
    DesktopProxySettings.config.value
    // Publish saved WebDAV credentials into Http's auth interceptor.
    DesktopWebDavRepository.config.value
    // Spotify's account library shares the web-player token implementation used by Canvas.
    SpotifyLibrary.auth = SpotifyLibrary.Auth {
        DesktopSpotifyLibraryAuth.tokens()
    }
    // YouTube playback is the phone's StreamResolver over InnerTubeX, with BotGuard PoTokens
    // minted in JavaFX's WebView where the phone uses Android's.
    TrackLog.echo = { level, tag, message, error ->
        DesktopTrackLog.log("$tag/$level: $message" + (error?.let { " (${it.message})" } ?: ""))
    }
    val preferences = DesktopPersistence()
    DesktopWindowVisibility.configureTray(
        preferences.boolean("tray_icon", false),
        preferences.boolean("close_to_tray", false),
    )
    // Unlike the main Window, this service survives tray/PiP transitions.
    val playbackService = DesktopPlaybackService(preferences)
    // Resolve System mode before Compose paints so the initial palette is correct.
    DesktopTheme.initialize()
    DesktopStartupDiagnostics.record(
        DesktopStartupDiagnostics.Milestone.BOOTSTRAP_COMPLETE,
        durationNanos = System.nanoTime() - bootstrapStarted,
    )
    try { desktopMain(welcomeLaunch, playbackService) } finally {
        playbackService.close()
        DesktopApplicationResources.close()
        DesktopSingleInstance.release()
    }
}

@OptIn(FlowPreview::class)
private fun desktopMain(
    welcomeLaunch: DesktopWelcomeOnboarding.Launch,
    playbackService: DesktopPlaybackService,
) = application {
    val startup = remember { DesktopStartup() }
    val x11WindowScale by rememberX11WindowScale()
    if (DesktopScaleDiagnostics.enabled) {
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { DesktopScaleDiagnostics.logEnvironment() } }
    }
    var backgroundReady by remember { mutableStateOf(false) }
    DesktopStartupDiagnostics.once(DesktopStartupDiagnostics.Milestone.AWT_READY)
    DisposableEffect(Unit) { onDispose { DesktopApplicationResources.close() } }
    LaunchedEffect(startup) {
        startup.awaitInteractive()
        playbackService.startRestoring()
        backgroundReady = true
        withContext(Dispatchers.IO) {
            runCatching { DesktopPresence.install(DesktopApplicationResources.owner) }
                .onFailure { DesktopTrackLog.log("presence initialization failed: ${it.javaClass.simpleName}") }
            if (DesktopPlatform.isWindows) preloadCaptionIconFont()
        }
        delay(3_500L)
        withContext(Dispatchers.IO) {
            DesktopAppleMusicCanvas.warmToken()
        }
    }
    // Closing puts the window away rather than ending the process, while there is a tray icon to
    // bring it back from — see [DesktopWindowVisibility].
    val visible by DesktopWindowVisibility.visible.collectAsState()
    val raiseRequest by DesktopWindowVisibility.raiseRequest.collectAsState()
    // Hoisted so the player can fill the screen and system caption actions stay synchronized.
    val placement by DesktopWindowMode.placement.collectAsState()
    val fullScreen by DesktopWindowMode.fullScreen.collectAsState()
    // Where and how large the window was left last time, recovered onto a monitor that exists
    // now — see [DesktopMainWindowGeometry.restore].
    val openingBounds = remember {
        DesktopMainWindowGeometry.restore(
            DesktopMainWindowSettings.bounds.value,
            DesktopMainWindowGeometry.screens(),
        )
    }
    val state = rememberWindowState(
        position = WindowPosition.Absolute(openingBounds.x.dp, openingBounds.y.dp),
        width = openingBounds.width.dp,
        height = openingBounds.height.dp,
    )
    val pipHost = remember { DesktopPipHost() }
    val appIcon by DesktopAppIconSettings.selected.collectAsState()
    var mainWindow by remember { mutableStateOf<ComposeWindow?>(null) }
    val closeWindow: () -> Unit = remember {
        {
            // AWT can resize an exclusive fullscreen window as part of dispose().
            // Hide the peer before either disposing it or restoring it for the tray.
            mainWindow?.isVisible = false
            if (DesktopWindowVisibility.onCloseRequest()) exitApplication()
        }
    }
    LaunchedEffect(visible, state.isMinimized) {
        if (!visible || state.isMinimized) {
            // The main Window remains composed while hidden, so trim inactive caches
            // without waiting for native window destruction (which no longer happens).
            DesktopMemoryOptimizer.onWindowHidden()
        } else {
            DesktopMemoryOptimizer.onWindowShown()
        }
    }
    // Background transport services and PiP stay independent of main-window visibility.
    if (backgroundReady) DesktopBackgroundPlaybackHost(playbackService, pipHost)
    DesktopPipHostWindow(pipHost, x11WindowScale)
    // Keep the main Window IN composition when hidden to tray or PiP, just like 1.9.3.
    // Its Compose page state, Home scroll and native peer survive show/hide cycles.
    // The playback engine stays process-owned; no stream or UI reconstruction on restore.
    val useSystemTitleBar by DesktopAppearanceSettings.useSystemTitleBar.collectAsState()
    val linuxImmersiveEnabled = DesktopPlatform.isLinux && !useSystemTitleBar
    var initialSettingsPage by remember { mutableStateOf<DesktopSettingsPage?>(null) }
    var appliedLinuxImmersive by remember { mutableStateOf(linuxImmersiveEnabled) }
    if (appliedLinuxImmersive != linuxImmersiveEnabled) {
        appliedLinuxImmersive = linuxImmersiveEnabled
        initialSettingsPage = DesktopSettingsPage.WINDOW_SYSTEM
    }
    @Composable
    fun FrameWindowScope.MainWindowContent() {
        val composeWindow = window
        val linuxPlacement = remember(composeWindow) { DesktopLinuxWindowPlacement(composeWindow) }
        DisposableEffect(composeWindow) {
            mainWindow = composeWindow
            onDispose { mainWindow = null }
        }
        DisposableEffect(composeWindow) {
            DesktopStartupDiagnostics.once(DesktopStartupDiagnostics.Milestone.WINDOW_CREATED)
            if (DesktopStartupDiagnostics.isEnabled) {
                composeWindow.onRenderApiChanged {
                    DesktopStartupDiagnostics.once(DesktopStartupDiagnostics.Milestone.SKIKO_READY)
                }
            }
            val listener = HierarchyListener { event ->
                if (event.changeFlags and HierarchyEvent.SHOWING_CHANGED.toLong() != 0L && composeWindow.isShowing) {
                    startup.nativeWindowShowing()
                }
            }
            composeWindow.addHierarchyListener(listener)
            if (composeWindow.isShowing) startup.nativeWindowShowing()
            onDispose { composeWindow.removeHierarchyListener(listener) }
        }
        fun saveFloatingBounds() {
            val actual = if (DesktopPlatform.isLinux) linuxPlacement.placement else composeWindow.placement
            if (actual != WindowPlacement.Floating ||
                DesktopWindowsFullscreen.isActive(composeWindow) ||
                composeWindow.extendedState and Frame.ICONIFIED != 0
            ) return
            val bounds = composeWindow.bounds
            if (bounds.width > 0 && bounds.height > 0) {
                DesktopMainWindowSettings.update(
                    DesktopMainWindowBounds(bounds.x, bounds.y, bounds.width, bounds.height),
                )
            }
        }
        // Since this code applies placement directly to the peer, WindowState only observes it.
        LaunchedEffect(composeWindow) {
            snapshotFlow { state.placement }.collect { observed ->
                val actual = if (DesktopPlatform.isLinux) linuxPlacement.placement else composeWindow.placement
                if (observed == actual) DesktopWindowMode.adopt(observed)
            }
        }
        LaunchedEffect(composeWindow, placement, fullScreen, visible) {
            withContext(Dispatchers.Swing) {
                val showing = DesktopWindowVisibility.visible.value
                val destination = DesktopWindowMode.placement.value
                val fullscreen = DesktopWindowMode.fullScreen.value
                // Hiding first also covers PiP, where there is no native close event.
                if (!showing && composeWindow.isVisible) composeWindow.isVisible = false
                if (fullscreen && composeWindow.isShowing) saveFloatingBounds()
                when {
                    DesktopPlatform.isLinux -> {
                        if (destination == WindowPlacement.Fullscreen && !composeWindow.isShowing) return@withContext
                        linuxPlacement.apply(destination)
                        DesktopWindowMode.adopt(linuxPlacement.placement)
                    }
                    DesktopPlatform.isWindows -> {
                        if (fullscreen && !composeWindow.isShowing) return@withContext
                        val wasFullscreen = DesktopWindowsFullscreen.isActive(composeWindow)
                        val applied = DesktopWindowsFullscreen.apply(composeWindow, fullscreen)
                        if (fullscreen && !applied) DesktopWindowMode.exit()
                        if (!fullscreen && !wasFullscreen && composeWindow.placement != destination) {
                            composeWindow.placement = destination
                        }
                        DesktopWindowMode.adopt(composeWindow.placement)
                    }
                }
            }
        }
        LaunchedEffect(composeWindow) {
            snapshotFlow { Triple(state.placement, state.isMinimized, state.position to state.size) }
                .debounce(350)
                .collect {
                    if (!DesktopWindowMode.fullScreen.value &&
                        DesktopWindowMode.placement.value == WindowPlacement.Floating
                    ) saveFloatingBounds()
                }
        }
        DisposableEffect(composeWindow, linuxPlacement) {
            if (!DesktopPlatform.isLinux) {
                onDispose {}
            } else {
                val sync = { DesktopWindowMode.adopt(linuxPlacement.placement) }
                val componentListener = object : ComponentAdapter() {
                    override fun componentResized(e: ComponentEvent) { sync() }
                }
                val stateListener = WindowStateListener { sync() }
                composeWindow.addComponentListener(componentListener)
                composeWindow.addWindowStateListener(stateListener)
                onDispose {
                    composeWindow.removeComponentListener(componentListener)
                    composeWindow.removeWindowStateListener(stateListener)
                }
            }
        }
        DisposableEffect(composeWindow) {
            onDispose {
                saveFloatingBounds()
                DesktopWindowsFullscreen.forget(composeWindow)
            }
        }

        // AWT receives these keys even when a Compose child or embedded video has focus.
        // Handle press because a fullscreen Wayland surface can lose focus before release.
        DisposableEffect(composeWindow) {
            val focusManager = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager()
            val dispatcher = java.awt.KeyEventDispatcher { event ->
                DesktopPlatform.isLinux &&
                    event.id == java.awt.event.KeyEvent.KEY_PRESSED &&
                    (event.keyCode == java.awt.event.KeyEvent.VK_ESCAPE ||
                        event.keyCode == java.awt.event.KeyEvent.VK_F11) &&
                    javax.swing.SwingUtilities.isDescendingFrom(event.component, composeWindow) &&
                    DesktopWindowMode.exitOnEscape()
            }
            focusManager.addKeyEventDispatcher(dispatcher)
            onDispose { focusManager.removeKeyEventDispatcher(dispatcher) }
        }

        // Neither Windows nor AppImage should treat spawning a process as a healthy restart.
        // A real, mapped Compose window acknowledges the launch using a unique local marker.
        LaunchedEffect(composeWindow) {
            if ((DesktopPlatform.isLinux || DesktopPlatform.isWindows) && System.getenv("BITCHORD_UPDATE_READY_FILE") != null) {
                DesktopWindowVisibility.raise()
                state.isMinimized = false
                // A mapped window plus a second frame callback, rather than JVM process entry.
                var visibleFrames = 0
                repeat(900) {
                    androidx.compose.runtime.withFrameNanos { }
                    if (composeWindow.isShowing && !state.isMinimized && composeWindow.width > 0 && composeWindow.height > 0) {
                        visibleFrames++
                        if (visibleFrames >= 2 && withContext(Dispatchers.IO) { DesktopUpdateReadiness.acknowledge() }) return@LaunchedEffect
                    } else visibleFrames = 0
                    delay(100)
                }
            }
        }
        val isDarkTheme = DesktopTheme.isDark
        val micaSidebarEnabled by DesktopAppearanceSettings.micaSidebar.collectAsState()
        val isPitchBlack = isDarkTheme && DesktopTheme.palette.sidebarSurface == Color.Black
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        var windowsTransparencyAllowed by remember { mutableStateOf(true) }
        LaunchedEffect(composeWindow, micaSidebarEnabled, state.isMinimized, visible, windowFocused) {
            if (!DesktopPlatform.isWindows || !DesktopSidebarMica.isSupported || !micaSidebarEnabled || !visible || state.isMinimized) {
                return@LaunchedEffect
            }
            windowsTransparencyAllowed = withContext(Dispatchers.IO) { DesktopSidebarMica.isTransparencyAllowed() }
            while (true) {
                delay(60_000)
                windowsTransparencyAllowed = withContext(Dispatchers.IO) { DesktopSidebarMica.isTransparencyAllowed() }
            }
        }
        val windowsMicaSurfaceReady = remember(composeWindow) { DesktopWindowsMicaHost.isPrepared(composeWindow) }
        val wantRealMica = DesktopPlatform.isWindows &&
            windowsMicaSurfaceReady &&
            micaSidebarEnabled &&
            !fullScreen &&
            !isPitchBlack &&
            windowsTransparencyAllowed
        // System mode and system accent follow changes while the app remains open and visible. Native probes run off the UI thread.
        LaunchedEffect(startup, visible, state.isMinimized, DesktopTheme.mode, DesktopTheme.useSystemAccent) {
            val pollDark = DesktopTheme.mode == DesktopThemeMode.SYSTEM
            val pollAccent = DesktopTheme.useSystemAccent
            if (!visible || state.isMinimized || (!pollDark && !pollAccent)) {
                return@LaunchedEffect
            }
            startup.awaitInteractive()
            if (pollDark) DesktopTheme.updateSystemDark(withContext(Dispatchers.IO) { DesktopSystemTheme.isDark() })
            if (pollAccent) DesktopTheme.updateSystemAccentColors(withContext(Dispatchers.IO) { DesktopSystemTheme.accentColors() })
            while (true) {
                delay(15_000)
                if (pollDark) DesktopTheme.updateSystemDark(withContext(Dispatchers.IO) { DesktopSystemTheme.isDark() })
                if (pollAccent) DesktopTheme.updateSystemAccentColors(withContext(Dispatchers.IO) { DesktopSystemTheme.accentColors() })
            }
        }
        // Update both the AWT surface and Windows' system caption without remounting UI.
        LaunchedEffect(composeWindow, isDarkTheme, wantRealMica) {
            if (DesktopPlatform.isWindows && windowsMicaSurfaceReady) {
                DesktopWindowsMicaHost.syncSurfaceBackground(composeWindow, wantRealMica, isDarkTheme)
            } else {
                val background = if (!isDarkTheme) {
                    java.awt.Color(0xF7F7F9)
                } else {
                    java.awt.Color.BLACK
                }
                composeWindow.background = background
                composeWindow.contentPane.background = background
            }
            if (DesktopPlatform.isWindows) {
                DesktopWindowsCaptionAppearance.setDarkMode(isDarkTheme)
            }
        }
        LaunchedEffect(composeWindow, appIcon, startup) {
            startup.awaitInteractive()
            DesktopWindowIcon.applyAndSync(composeWindow, appIcon, syncSystemLauncher = false)
            delay(2_000L)
            DesktopWindowIcon.applyAndSync(composeWindow, appIcon, syncSystemLauncher = true)
        }
        DisposableEffect(composeWindow) {
            onDispose {
                DesktopWindowIcon.release(composeWindow)
                DesktopWindowsCaptionAppearance.detach(composeWindow)
                if (DesktopPlatform.isWindows) {
                    DesktopWindowsTaskbarControls.detach(composeWindow)
                    DesktopWindowsNativeCaption.detachAll(composeWindow)
                }
            }
        }
        var wasVisible by remember(composeWindow) { mutableStateOf(visible) }
        LaunchedEffect(composeWindow, visible) {
            val becameVisible = !wasVisible && visible
            wasVisible = visible
            if (DesktopPlatform.isWindows && becameVisible) {
                delay(150)
                DesktopWindowsTaskbarControls.resync(composeWindow)
                DesktopWindowIcon.applyAndSync(composeWindow, appIcon, syncSystemLauncher = false)
            }
        }
        LaunchedEffect(raiseRequest) {
            if (raiseRequest == 0L) return@LaunchedEffect

            // MPRIS Raise is also what desktop-shell media widgets use for "open player".
            // Restore a minimized/hidden BitChord first, then defer the foreground request by one
            // AWT turn so the compositor sees a mapped window before toFront/requestFocus.
            state.isMinimized = false
            EventQueue.invokeLater {
                if (DesktopWindowVisibility.visible.value && composeWindow.isShowing) {
                    composeWindow.toFront()
                    composeWindow.requestFocus()
                }
            }
        }
        val openingSize = remember { state.size }
        var windowsCaptionReady by remember(composeWindow) { mutableStateOf(false) }
        LaunchedEffect(composeWindow) {
            if (DesktopPlatform.isWindows && windowsMicaSurfaceReady) {
                DesktopWindowsMicaHost.syncSurfaceBackground(composeWindow, wantRealMica, isDarkTheme)
            } else {
                val initialBackground = if (!isDarkTheme) {
                    java.awt.Color(0xF7F7F9)
                } else {
                    java.awt.Color.BLACK
                }
                composeWindow.background = initialBackground
                composeWindow.contentPane.background = initialBackground
            }
            if (DesktopPlatform.isWindows) {
                // AWT dimensions use logical screen coordinates; its peer applies monitor DPI.
                // Leave the opening size to rememberWindowState, including native frame insets.
                composeWindow.minimumSize = Dimension(DesktopMainWindowGeometry.MIN_WIDTH, DesktopMainWindowGeometry.MIN_HEIGHT)
                // Unpack and load native Windows DLLs off the EDT to avoid blocking the Win32 message loop.
                withContext(Dispatchers.IO) {
                    DesktopWindowsCaptionAppearance.preload()
                    DesktopWindowsNativeCaption.preload()
                    DesktopWindowsTaskbarControls.preload()
                    DesktopWindowsNativeAudio.preload()
                }
                // Styling may need the HWND created a frame after composition. Never gate the
                // integrated caption or taskbar controls on optional DWM attribute styling.
                repeat(40) {
                    val hwndReady = composeWindow.isDisplayable &&
                        runCatching { com.sun.jna.Native.getWindowPointer(composeWindow) }.getOrNull()
                            ?.let { com.sun.jna.Pointer.nativeValue(it) != 0L } == true
                    if (hwndReady) {
                        DesktopWindowsCaptionAppearance.attach(composeWindow)
                        windowsCaptionReady = true
                        DesktopWindowsNativeAudio.attachWindow(composeWindow)
                        DesktopWindowsTaskbarControls.attach(composeWindow)
                        return@LaunchedEffect
                    }
                    delay(50)
                }
                DesktopWindowsCaptionAppearance.attach(composeWindow)
                windowsCaptionReady = true
                DesktopWindowsNativeAudio.attachWindow(composeWindow)
                DesktopWindowsTaskbarControls.attach(composeWindow)
            } else {
                // Linux AWT/JVM already reports window dimensions in scaled logical units.
                // Applying the graphics transform again doubles HiDPI/fractional scaling
                // under X11/XWayland (notably GNOME on Wayland). Keep macOS unchanged.
                val transform = composeWindow.graphicsConfiguration.defaultTransform
                val scaleX = if (DesktopPlatform.isLinux) 1.0 else transform.scaleX
                val scaleY = if (DesktopPlatform.isLinux) 1.0 else transform.scaleY
                composeWindow.minimumSize = Dimension(
                    (DesktopMainWindowGeometry.MIN_WIDTH * scaleX).roundToInt(),
                    (DesktopMainWindowGeometry.MIN_HEIGHT * scaleY).roundToInt(),
                )
                composeWindow.size = Dimension(
                    (openingSize.width.value * scaleX).roundToInt(),
                    (openingSize.height.value * scaleY).roundToInt(),
                )
            }
        }
        LaunchedEffect(composeWindow, windowsCaptionReady, useSystemTitleBar) {
            if (!DesktopPlatform.isWindows || !windowsCaptionReady) return@LaunchedEffect
            if (useSystemTitleBar) {
                DesktopWindowsNativeCaption.detach(composeWindow)
            } else {
                val initialTitleBarPx = (DesktopWindowsCaptionMetrics.INTEGRATED_TITLE_BAR_HEIGHT.value *
                    composeWindow.graphicsConfiguration.defaultTransform.scaleY).roundToInt()
                DesktopWindowsNativeCaption.attach(composeWindow, initialTitleBarPx)
            }
        }
        LaunchedEffect(composeWindow, windowsCaptionReady, wantRealMica, isDarkTheme, useSystemTitleBar) {
            if (!DesktopPlatform.isWindows || !windowsCaptionReady) return@LaunchedEffect
            val applied = DesktopWindowsNativeCaption.setMicaBackdrop(
                composeWindow,
                enabled = wantRealMica,
                darkMode = isDarkTheme,
            )
            if (windowsMicaSurfaceReady) {
                DesktopWindowsMicaHost.syncSurfaceBackground(
                    composeWindow,
                    micaActive = wantRealMica && applied,
                    isDarkTheme = isDarkTheme,
                )
            }
            if (!wantRealMica || !applied) {
                DesktopWindowsCaptionAppearance.setDarkMode(isDarkTheme)
                if (useSystemTitleBar) {
                    DesktopWindowBackdrop.apply()
                }
            }
        }
        val uiScalePercent by DesktopUiScaleSettings.percent.collectAsState()
        val systemDensity = LocalDensity.current
        val uiDensity = remember(systemDensity, uiScalePercent, x11WindowScale) {
            desktopContentDensity(systemDensity, uiScalePercent, x11WindowScale)
        }
        LogDesktopWindowScale("main", composeWindow, systemDensity, uiDensity, uiScalePercent, x11WindowScale)
        // Only lyrics can opt out of the focus-based frame limiter; when the main window is
        // minimized or hidden, keep the frame loop suspended regardless of the preference.
        val animateLyricsWhileUnfocused by DesktopAppearanceSettings.animateLyricsWhileUnfocused.collectAsState()
        LaunchedEffect(windowFocused, visible) {
            if (windowFocused && visible) PhoneConnectController.onForeground()
        }
        val lyricsAnimationAllowed = shouldAnimateDesktopLyrics(
            windowVisible = visible,
            windowMinimized = state.isMinimized,
            windowFocused = windowFocused,
            animateWhenUnfocused = animateLyricsWhileUnfocused,
        )
        val windowActions = remember(state, closeWindow) {
            DesktopWindowActions(
                onMinimize = { state.isMinimized = true },
                onToggleMaximize = { DesktopWindowMode.toggleMaximized() },
                onClose = closeWindow,
            )
        }
        val captionSystemDensity = remember(systemDensity) {
            Density(systemDensity.density, fontScale = 1f)
        }
        CompositionLocalProvider(
            LocalDensity provides uiDensity,
            LocalDesktopSystemDensity provides captionSystemDensity,
            LocalDesktopNativeWindow provides composeWindow,
            LocalLyricAnimationAllowed provides lyricsAnimationAllowed,
            LocalDesktopWindowActions provides windowActions,
        ) {
            ProvideDesktopPresentationLifecycle(visible && !state.isMinimized) {
                DesktopFlyoutHost {
                    BitChordDesktopApp(welcomeLaunch, pipHost, playbackService, startup, initialSettingsPage)
                }
            }
        }
    }

    if (DesktopPlatform.isWindows && DesktopSidebarMica.isSupported) {
        @OptIn(ExperimentalComposeUiApi::class)
        SwingWindow(
            onCloseRequest = closeWindow,
            state = state,
            visible = visible,
            title = "BitChord",
            icon = null,
            decoration = WindowDecoration.SystemDefault,
            transparent = false,
            resizable = true,
            init = { composeWindow -> DesktopWindowsMicaHost.prepareBeforeShow(composeWindow) },
        ) {
            MainWindowContent()
        }
    } else {
        key(linuxImmersiveEnabled) {
            Window(
                onCloseRequest = closeWindow,
                visible = visible,
                title = "BitChord",
                icon = null,
                state = state,
                // Linux uses client-side immersive decorations when enabled; otherwise the OS draws its frame.
                undecorated = linuxImmersiveEnabled,
                transparent = false,
                resizable = true,
            ) {
                MainWindowContent()
            }
        }
    }
}
