package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.music.bitchord.playback.PlaybackPosition
import java.awt.EventQueue
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.beans.PropertyChangeListener
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import org.jetbrains.compose.resources.painterResource

internal enum class DesktopPipDrawer { NONE, LYRICS, QUEUE }

@OptIn(FlowPreview::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopPipWindow(
    controller: DesktopPipController,
    presentation: DesktopPipState,
    position: PlaybackPosition,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    x11WindowScale: Float? = null,
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onToggleAutoplay: () -> Unit = {},
    onToggleAutomix: () -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onToggleLike: () -> Unit = {},
    onJumpToQueue: (Int) -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit = {},
    onClearUpcoming: () -> Unit = {},
) {
    val open by controller.open.collectAsState()
    if (!open) return
    val preferences by DesktopPipSettings.state.collectAsState()
    val reduceBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val raise by controller.raise.collectAsState()
    val appIcon by DesktopAppIconSettings.selected.collectAsState()
    var spaceHeld by remember { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    val activeDrawer = when {
        preferences.compact -> DesktopPipDrawer.NONE
        queueOpen -> DesktopPipDrawer.QUEUE
        preferences.lyrics -> DesktopPipDrawer.LYRICS
        else -> DesktopPipDrawer.NONE
    }
    val initial = remember { DesktopPipGeometry.restore(preferences.bounds, DesktopPipGeometry.screens()) }
    var baseBounds by remember { mutableStateOf(initial) }
    val initialWidth = if (preferences.compact) DesktopPipGeometry.COMPACT_WIDTH else initial.width
    val initialHeight = when {
        preferences.compact -> DesktopPipGeometry.COMPACT_HEIGHT
        activeDrawer != DesktopPipDrawer.NONE -> initial.height + DesktopPipGeometry.DRAWER_HEIGHT
        else -> initial.height
    }
    val state = rememberWindowState(
        position = WindowPosition.Absolute(initial.x.dp, initial.y.dp),
        width = initialWidth.dp,
        height = initialHeight.dp,
    )
    val pinSupported = remember { runCatching { Toolkit.getDefaultToolkit().isAlwaysOnTopSupported }.getOrDefault(false) }
    val translucentSupported = remember {
        runCatching {
            !GraphicsEnvironment.isHeadless() &&
                GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice
                    .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
        }.getOrDefault(false)
    }
    val handler = remember(controller, raise) {
        object : WindowExceptionHandlerFactory {
            override fun exceptionHandler(window: java.awt.Window) = object : WindowExceptionHandler {
                override fun onException(throwable: Throwable) {
                    DesktopTrackLog.log("PiP window failed: ${throwable.javaClass.simpleName}")
                    EventQueue.invokeLater { controller.failed(raise) }
                }
            }
        }
    }

    fun toggleLyrics() {
        queueOpen = false
        DesktopPipSettings.update { it.copy(compact = false, lyrics = !it.lyrics) }
    }

    fun toggleQueue() {
        if (preferences.compact) {
            DesktopPipSettings.update { it.copy(compact = false, lyrics = false) }
            queueOpen = true
        } else if (queueOpen) {
            queueOpen = false
        } else {
            if (preferences.lyrics) DesktopPipSettings.update { it.copy(lyrics = false) }
            queueOpen = true
        }
    }

    fun toggleCompact() {
        val nextCompact = !preferences.compact
        if (nextCompact) queueOpen = false
        DesktopPipSettings.update {
            it.copy(compact = nextCompact, lyrics = if (nextCompact) false else it.lyrics)
        }
    }

    CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides handler) {
        Window(
            onCloseRequest = { controller.close(raise) },
            state = state,
            title = "BitChord · Picture in picture",
            icon = painterResource(appIcon.resource),
            undecorated = true,
            transparent = translucentSupported,
            resizable = true,
            alwaysOnTop = preferences.pinned && pinSupported,
            onPreviewKeyEvent = { event ->
                when {
                    event.type == KeyEventType.KeyDown && event.key == Key.Escape -> {
                        if (activeDrawer != DesktopPipDrawer.NONE) {
                            queueOpen = false
                            if (preferences.lyrics) DesktopPipSettings.update { it.copy(lyrics = false) }
                        } else {
                            controller.restore()
                        }
                        true
                    }
                    event.type == KeyEventType.KeyDown && event.key == Key.L -> {
                        toggleLyrics()
                        true
                    }
                    event.type == KeyEventType.KeyDown && event.key == Key.Q -> {
                        toggleQueue()
                        true
                    }
                    event.type == KeyEventType.KeyDown && event.key == Key.M -> {
                        toggleCompact()
                        true
                    }
                    event.key == Key.Spacebar -> {
                        if (event.type == KeyEventType.KeyUp) spaceHeld = false
                        else if (event.type == KeyEventType.KeyDown && !spaceHeld) {
                            spaceHeld = true
                            if (!presentation.controlsLocked && presentation.song != null) onPlayPause()
                        }
                        true
                    }
                    else -> false
                }
            },
        ) {
            val native = window
            val systemDensity = LocalDensity.current
            // PiP keeps its own compact layout and does not inherit the main window's zoom.
            val pipDensity = remember(systemDensity, x11WindowScale) {
                desktopContentDensity(systemDensity, 100, x11WindowScale)
            }
            val currentDensity by rememberUpdatedState(pipDensity.density)
            val currentRequest by rememberUpdatedState(raise)
            val currentCompact by rememberUpdatedState(preferences.compact)
            val currentDrawer by rememberUpdatedState(activeDrawer)

            LaunchedEffect(native, appIcon) {
                DesktopWindowIcon.applyAndSync(native, appIcon, syncSystemLauncher = false)
            }
            DisposableEffect(native) {
                updatePipMinimumSize(native, currentDensity, currentCompact)
                val listener = object : WindowAdapter() {
                    override fun windowLostFocus(event: WindowEvent) { spaceHeld = false }
                    override fun windowClosed(event: WindowEvent) { controller.close(currentRequest) }
                }
                val hierarchy = HierarchyListener { event ->
                    if (event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong() != 0L && !native.isDisplayable) {
                        controller.close(currentRequest)
                    }
                }
                val configuration = PropertyChangeListener { updatePipMinimumSize(native, currentDensity, currentCompact) }
                native.addWindowListener(listener)
                native.addWindowFocusListener(listener)
                native.addHierarchyListener(hierarchy)
                native.addPropertyChangeListener("graphicsConfiguration", configuration)
                onDispose {
                    DesktopWindowIcon.release(native)
                    native.removeWindowListener(listener)
                    native.removeWindowFocusListener(listener)
                    native.removeHierarchyListener(hierarchy)
                    native.removePropertyChangeListener("graphicsConfiguration", configuration)
                    val bounds = native.bounds
                    val savedHeight = when {
                        currentCompact -> baseBounds.height
                        currentDrawer != DesktopPipDrawer.NONE -> (bounds.height - DesktopPipGeometry.DRAWER_HEIGHT).coerceAtLeast(DesktopPipGeometry.MIN_SQUARE_HEIGHT)
                        else -> bounds.height
                    }
                    val savedWidth = if (currentCompact) baseBounds.width else bounds.width
                    if (savedWidth > 0 && savedHeight > 0) {
                        DesktopPipSettings.update {
                            it.copy(bounds = DesktopPipBounds(bounds.x, bounds.y, savedWidth, savedHeight))
                        }
                    }
                }
            }

            // Resize smoothly when switching between square, compact capsule, and expanded drawer.
            LaunchedEffect(native, preferences.compact, activeDrawer) {
                if (!native.isShowing) return@LaunchedEffect
                updatePipMinimumSize(native, currentDensity, preferences.compact)
                val workArea = native.graphicsConfiguration?.let { config ->
                    Rectangle(config.bounds).apply {
                        runCatching { Toolkit.getDefaultToolkit().getScreenInsets(config) }.getOrNull()?.let {
                            x += it.left; y += it.top
                            width -= it.left + it.right; height -= it.top + it.bottom
                        }
                    }
                } ?: Rectangle(0, 0, 1280, 720)
                val targetW = if (preferences.compact) DesktopPipGeometry.COMPACT_WIDTH else baseBounds.width.coerceAtLeast(DesktopPipGeometry.DEFAULT_WIDTH)
                val targetH = when {
                    preferences.compact -> DesktopPipGeometry.COMPACT_HEIGHT
                    activeDrawer != DesktopPipDrawer.NONE -> (baseBounds.height.coerceAtLeast(DesktopPipGeometry.DEFAULT_HEIGHT) + DesktopPipGeometry.DRAWER_HEIGHT)
                        .coerceAtMost(workArea.height.coerceAtLeast(DesktopPipGeometry.MIN_SQUARE_HEIGHT))
                    else -> baseBounds.height.coerceAtLeast(DesktopPipGeometry.DEFAULT_HEIGHT)
                }
                val nextY = DesktopPipGeometry.clampExpandedY(native.y, targetH, workArea)
                if (native.width != targetW || native.height != targetH || native.y != nextY) {
                    native.setBounds(native.x, nextY, targetW, targetH)
                }
            }

            LaunchedEffect(native, pipDensity, preferences.compact) {
                withFrameNanos { }
                updatePipMinimumSize(native, pipDensity.density, preferences.compact)
            }
            LaunchedEffect(native, raise) {
                repeat(6) {
                    withFrameNanos { }
                    if (native.isShowing) {
                        updatePipMinimumSize(native, currentDensity, currentCompact)
                        controller.windowReady(raise)
                        return@LaunchedEffect
                    }
                }
                controller.failed(raise)
            }
            LaunchedEffect(raise) {
                state.isMinimized = false
                EventQueue.invokeLater { native.toFront(); native.requestFocus() }
            }
            LaunchedEffect(state, native) {
                snapshotFlow { state.position to state.size }.debounce(350).collect {
                    if (!state.isMinimized) {
                        val bounds = native.bounds
                        if (bounds.width <= 0 || bounds.height <= 0) return@collect
                        if (!currentCompact && currentDrawer == DesktopPipDrawer.NONE) {
                            baseBounds = DesktopPipBounds(bounds.x, bounds.y, bounds.width, bounds.height)
                            DesktopPipSettings.update { it.copy(bounds = baseBounds) }
                        } else {
                            // Keep the user's base square dimensions while updating only the X/Y position.
                            baseBounds = baseBounds.copy(x = bounds.x, y = bounds.y)
                            DesktopPipSettings.update { it.copy(bounds = baseBounds) }
                        }
                    }
                }
            }
            LogDesktopWindowScale("pip", native, systemDensity, pipDensity, 100, x11WindowScale)
            CompositionLocalProvider(LocalDensity provides pipDensity) {
                MaterialTheme(colorScheme = desktopColorScheme(), typography = desktopTypography()) {
                    // Remove the image/lyric composition while iconified. Playback remains owned by app.
                    if (!state.isMinimized) {
                        DesktopPipUi(
                            state = presentation,
                            position = position,
                            preferences = preferences,
                            reduceBlur = reduceBlur,
                            reduceAnimation = reduceAnimation,
                            onRestore = controller::restore,
                            onClose = { controller.close(raise) },
                            onPin = { DesktopPipSettings.update { it.copy(pinned = !it.pinned) } },
                            onLyrics = ::toggleLyrics,
                            onPlayPause = onPlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            onSeek = onSeek,
                            pinSupported = pinSupported,
                            activeDrawer = activeDrawer,
                            onQueue = ::toggleQueue,
                            onToggleCompact = ::toggleCompact,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onToggleAutoplay = onToggleAutoplay,
                            onToggleAutomix = onToggleAutomix,
                            onVolumeChange = onVolumeChange,
                            onToggleLike = onToggleLike,
                            onJumpToQueue = onJumpToQueue,
                            onRemoveFromQueue = onRemoveFromQueue,
                            onClearUpcoming = onClearUpcoming,
                            onDragWindow = { dx, dy ->
                                native.setLocation(native.x + dx, native.y + dy)
                            },
                            nativeWindow = native,
                        )
                    } else {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

private fun updatePipMinimumSize(window: java.awt.Window, contentDensity: Float, compact: Boolean) {
    val configuration = window.graphicsConfiguration ?: return
    val workArea = Rectangle(configuration.bounds)
    runCatching { Toolkit.getDefaultToolkit().getScreenInsets(configuration) }.getOrNull()?.let {
        workArea.width -= it.left + it.right
        workArea.height -= it.top + it.bottom
    }
    val transform = configuration.defaultTransform
    val minimum = DesktopPipGeometry.minimumSize(
        contentDensity, transform.scaleX, transform.scaleY, window.insets, workArea, compact = compact,
    )
    if (window.minimumSize != minimum) window.minimumSize = minimum
}
