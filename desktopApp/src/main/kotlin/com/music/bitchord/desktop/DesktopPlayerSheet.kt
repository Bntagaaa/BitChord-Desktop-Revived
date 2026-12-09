package com.music.bitchord.desktop

import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.player.LocalCenteredLyrics
import com.music.bitchord.ui.player.LocalPlayerCinemaReveal
import com.music.bitchord.ui.player.LocalPlayerSheetChromeVisibility
import com.music.bitchord.ui.player.LocalPlayerSheetTopEndInset
import kotlinx.coroutines.launch

/** Interpolated Cinema Blur Dissolve curves for the floating-player open/close transition. */
internal data class DesktopPlayerCinemaGeometry(
    val sheetAlpha: Float,
    val scrimAlpha: Float,
    val backdropScale: Float,
    val appScale: Float,
    val appBlurDp: Float,
)

internal fun desktopPlayerCinemaGeometry(progress: Float): DesktopPlayerCinemaGeometry {
    val p = progress.coerceIn(0f, 1f)
    val easeOut = 1f - (1f - p) * (1f - p) * (1f - p)
    return DesktopPlayerCinemaGeometry(
        sheetAlpha = (p / 0.68f).coerceIn(0f, 1f),
        scrimAlpha = (0.56f * p).coerceIn(0f, 0.56f),
        backdropScale = lerpFloat(1.07f, 1f, easeOut),
        appScale = lerpFloat(1f, 1.02f, p),
        appBlurDp = lerpFloat(0f, 10f, p),
    )
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/**
 * The expanded desktop player host:
 * - When [morphAnchor] is provided (floating mini-player mode), the player opens and closes
 *   with a zero-recomposition **Cinema Blur Dissolve**: the library softly blurs & zooms while
 *   the player backdrop settles from 1.07x -> 1.0x and the artwork, controls, and lyrics bloom
 *   in with gentle staggered choreography (working identically for both audio and video).
 * - When [morphAnchor] is null (old top player mode), it falls back to the classic vertical
 *   bottom-sheet slide.
 */
@Composable
internal fun DesktopPlayerSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    dragToDismiss: Boolean = true,
    onOpenPip: (() -> Unit)? = null,
    morphAnchor: Rect? = null,
    morphBackdropColor: Color = Color(0xFF1A1614),
    morphProgressOut: MutableFloatState? = null,
    onMorphActiveChanged: ((Boolean) -> Unit)? = null,
    content: @Composable BoxScope.(windowWidth: Dp, windowHeight: Dp) -> Unit,
) {
    // Mounted while it animates out, so the close dissolve is seen.
    var mounted by remember { mutableStateOf(visible) }
    val wasMounted = mounted
    if (visible) mounted = true

    // Track whether the floating player mode owns this sheet instance; clear immediately
    // when reopened without a floating anchor (e.g. switched to old top player).
    var useCinemaDissolve by remember { mutableStateOf(morphAnchor != null && !morphAnchor.isEmpty) }
    if (morphAnchor != null && !morphAnchor.isEmpty) {
        useCinemaDissolve = true
    } else if (!wasMounted || !mounted) {
        useCinemaDissolve = false
    }

    DisposableEffect(mounted, useCinemaDissolve) {
        onMorphActiveChanged?.invoke(mounted && useCinemaDissolve)
        if (!mounted || !useCinemaDissolve) {
            morphProgressOut?.floatValue = 0f
        }
        onDispose {
            onMorphActiveChanged?.invoke(false)
            morphProgressOut?.floatValue = 0f
        }
    }

    if (!mounted) return

    val reduceMotion by DesktopPlayerSettings.reduceAnimation.collectAsState()
    var chromeVisible by remember { mutableStateOf(true) }
    LaunchedEffect(visible) {
        if (visible) chromeVisible = true
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val windowWidth = maxWidth
        val windowHeight = maxHeight
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val scope = rememberCoroutineScope()

        val fullscreen by DesktopWindowMode.fullScreen.collectAsState()
        val uiScalePercent by DesktopUiScaleSettings.percent.collectAsState()
        val captionInsetEnd = DesktopWindowsCaptionMetrics.captionInsetEnd(
            isWindows = DesktopPlatform.isWindows,
            isFullscreen = fullscreen,
            uiScalePercent = uiScalePercent,
        )
        val topEndChromeInset = 8.dp + captionInsetEnd + (if (onOpenPip != null) 32.dp else 0.dp) + 32.dp + 8.dp
        val chromeAlpha by animateFloatAsState(
            targetValue = if (chromeVisible) 1f else 0f,
            animationSpec = tween(if (chromeVisible) 180 else 280),
            label = "playerSheetChromeAlpha",
        )

        @Composable
        fun BoxScope.SheetChromeAndContent(cinemaReveal: () -> Float = { 1f }) {
            CompositionLocalProvider(
                LocalCenteredLyrics provides true,
                LocalPlayerSheetTopEndInset provides topEndChromeInset,
                LocalPlayerSheetChromeVisibility provides { show -> chromeVisible = show },
                LocalPlayerCinemaReveal provides cinemaReveal,
            ) { content(windowWidth, windowHeight) }
            if (chromeAlpha > 0.01f) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .graphicsLayer { alpha = chromeAlpha }
                        .registerTitleBarInteractive("player_sheet_dismiss"),
                ) {
                    DesktopToolbarButton(onClick = onDismiss, size = 32.dp) {
                        Icon(
                            DesktopIcons.Window.ExpandMore,
                            "Minimize player",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, bottom = 8.dp, start = 8.dp, end = 8.dp + captionInsetEnd)
                        .graphicsLayer { alpha = chromeAlpha }
                        .registerTitleBarInteractive("player_sheet_actions"),
                ) {
                    if (onOpenPip != null) DesktopPipLauncher(onOpenPip, tint = Color.White)
                    DesktopToolbarButton(onClick = { DesktopWindowMode.toggle() }, size = 32.dp) {
                        Icon(
                            if (fullscreen) DesktopIcons.Window.ExitFullscreen else DesktopIcons.Window.Fullscreen,
                            "Toggle fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (dragToDismiss) Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(HANDLE_HIT_WIDTH_FRACTION)
                    .height(HANDLE_HIT_HEIGHT)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        if (useCinemaDissolve) {
            val progress = remember { Animatable(0f) }

            LaunchedEffect(visible, reduceMotion) {
                if (visible) {
                    if (reduceMotion) {
                        progress.snapTo(1f)
                        morphProgressOut?.floatValue = 1f
                    } else {
                        // Let frame 0 compose & lay out NowPlayingScreen before the dissolve clock starts.
                        if (progress.value <= 0.001f) withFrameNanos { }
                        progress.animateTo(1f, tween(CINEMA_OPEN_MS, easing = CINEMA_OPEN_EASING)) {
                            morphProgressOut?.floatValue = value
                        }
                        morphProgressOut?.floatValue = progress.value
                    }
                } else {
                    if (reduceMotion) {
                        progress.snapTo(0f)
                        morphProgressOut?.floatValue = 0f
                    } else {
                        progress.animateTo(0f, tween(CINEMA_CLOSE_MS, easing = CINEMA_CLOSE_EASING)) {
                            morphProgressOut?.floatValue = value
                        }
                        morphProgressOut?.floatValue = 0f
                    }
                    mounted = false
                }
            }

            val dragState = rememberDraggableState { delta ->
                val dragSpan = (heightPx * 0.60f).coerceAtLeast(1f)
                scope.launch {
                    val next = (progress.value - delta / dragSpan).coerceIn(0f, 1f)
                    progress.snapTo(next)
                    morphProgressOut?.floatValue = next
                }
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .testTag("desktop-player-morph-container")
                    .drawBehind {
                        val p = progress.value.coerceIn(0f, 1f)
                        if (p > 0.001f && p < 0.999f) {
                            val geom = desktopPlayerCinemaGeometry(p)
                            drawRect(Color.Black.copy(alpha = geom.scrimAlpha))
                        }
                    }
                    .draggable(
                        enabled = dragToDismiss,
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            val currentP = progress.value.coerceIn(0f, 1f)
                            if ((1f - currentP) > DISMISS_FRACTION || velocity > DISMISS_VELOCITY) {
                                onDismiss()
                            } else {
                                progress.animateTo(1f, tween(CINEMA_SETTLE_MS, easing = CINEMA_OPEN_EASING)) {
                                    morphProgressOut?.floatValue = value
                                }
                                morphProgressOut?.floatValue = progress.value
                            }
                        },
                    ),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = progress.value.coerceIn(0f, 1f)
                            if (p >= 0.999f) {
                                alpha = 1f
                                translationY = 0f
                            } else {
                                val geom = desktopPlayerCinemaGeometry(p)
                                alpha = geom.sheetAlpha
                                // Subtle gentle drift on close / drag-down without ever clipping.
                                translationY = (1f - p) * 10.dp.toPx()
                            }
                        },
                ) {
                    SheetChromeAndContent(cinemaReveal = { progress.value })
                }
            }
        } else {
            val offset = remember { Animatable(heightPx) }
            LaunchedEffect(visible, reduceMotion) {
                if (visible) {
                    if (dragToDismiss && !reduceMotion) {
                        offset.animateTo(0f, tween(SHEET_OPEN_MS, easing = FastOutSlowInEasing))
                    } else {
                        offset.snapTo(0f)
                    }
                } else {
                    if (reduceMotion) offset.snapTo(heightPx)
                    else offset.animateTo(heightPx, tween(SHEET_CLOSE_MS, easing = FastOutSlowInEasing))
                    mounted = false
                }
            }

            val dragState = rememberDraggableState { delta ->
                scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, heightPx)) }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = offset.value }
                    .draggable(
                        enabled = dragToDismiss,
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (offset.value > heightPx * DISMISS_FRACTION || velocity > DISMISS_VELOCITY) {
                                onDismiss()
                            } else {
                                offset.animateTo(0f, tween(SHEET_SETTLE_MS, easing = FastOutSlowInEasing))
                            }
                        },
                    ),
            ) {
                SheetChromeAndContent()
            }
        }
    }
}

private const val CINEMA_OPEN_MS = 440
private const val CINEMA_CLOSE_MS = 280
private const val CINEMA_SETTLE_MS = 240
private val CINEMA_OPEN_EASING = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val CINEMA_CLOSE_EASING = CubicBezierEasing(0.32f, 0.0f, 0.22f, 1.0f)

private const val SHEET_OPEN_MS = 360
private const val SHEET_CLOSE_MS = 280
private const val SHEET_SETTLE_MS = 220
private const val DISMISS_FRACTION = 0.25f
private const val DISMISS_VELOCITY = 1_600f
private const val HANDLE_HIT_WIDTH_FRACTION = 0.2f
private val HANDLE_HIT_HEIGHT = 24.dp
