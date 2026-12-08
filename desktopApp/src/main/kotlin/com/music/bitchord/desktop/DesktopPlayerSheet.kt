package com.music.bitchord.desktop

import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.player.LocalCenteredLyrics
import com.music.bitchord.ui.player.LocalPlayerSheetChromeVisibility
import com.music.bitchord.ui.player.LocalPlayerSheetTopEndInset
import kotlin.math.pow
import kotlinx.coroutines.launch

/** Interpolated container-transform bounds for the floating-player morph transition. */
internal data class DesktopPlayerMorphGeometry(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float,
    val cornerRadiusPx: Float,
    val contentScale: Float,
    val contentAlpha: Float,
    val containerAlpha: Float,
    val shadowDp: Float,
)

internal fun desktopPlayerMorphGeometry(
    anchor: Rect,
    windowWidthPx: Float,
    windowHeightPx: Float,
    progress: Float,
): DesktopPlayerMorphGeometry {
    val p = progress.coerceIn(0f, 1f)
    val safeW = windowWidthPx.coerceAtLeast(1f)
    val safeH = windowHeightPx.coerceAtLeast(1f)
    val clampedLeft = anchor.left.coerceIn(0f, (safeW - 1f).coerceAtLeast(0f))
    val clampedTop = anchor.top.coerceIn(0f, (safeH - 1f).coerceAtLeast(0f))
    val clampedWidth = anchor.width.coerceIn(1f, safeW)
    val clampedHeight = anchor.height.coerceIn(1f, safeH)
    // Power curve keeps the flying card sleekly rounded mid-flight and melts smoothly to 0dp at the edges.
    val cornerT = p.pow(1.6f)
    // Slight ease-out bloom on content scale so artwork & controls emerge cleanly early without cropping.
    val scaleT = 1f - (1f - p) * (1f - p)
    val minScale = maxOf(clampedWidth / safeW, MORPH_MIN_CONTENT_SCALE).coerceAtMost(1f)
    return DesktopPlayerMorphGeometry(
        leftPx = lerpFloat(clampedLeft, 0f, p),
        topPx = lerpFloat(clampedTop, 0f, p),
        widthPx = lerpFloat(clampedWidth, safeW, p),
        heightPx = lerpFloat(clampedHeight, safeH, p),
        cornerRadiusPx = lerpFloat(clampedHeight / 2f, 0f, cornerT).coerceAtLeast(0f),
        contentScale = lerpFloat(minScale, 1f, scaleT),
        contentAlpha = ((p - 0.04f) / 0.22f).coerceIn(0f, 1f),
        containerAlpha = (p / 0.16f).coerceIn(0f, 1f),
        shadowDp = lerpFloat(16f, 0f, p).coerceAtLeast(0f),
    )
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/**
 * The expanded desktop player host:
 * - When [morphAnchor] is provided (floating mini-player mode), the player opens and closes
 *   with a physics-spring, zero-recomposition GPU container-transform morph directly from/to
 *   the floating mini-player capsule in both audio and video modes.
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
    // Mounted while it animates out, so the close transition is seen.
    var mounted by remember { mutableStateOf(visible) }
    val wasMounted = mounted
    if (visible) mounted = true

    // Snapshot the anchor when opening so the symmetric close morph always targets the pill,
    // and clear it immediately if reopened without an anchor (e.g. switched to old top player).
    var latchedAnchor by remember { mutableStateOf<Rect?>(null) }
    if (morphAnchor != null && !morphAnchor.isEmpty) {
        latchedAnchor = morphAnchor
    } else if (!wasMounted || !mounted) {
        latchedAnchor = null
    }
    val useMorph = latchedAnchor != null

    DisposableEffect(mounted, useMorph) {
        onMorphActiveChanged?.invoke(mounted && useMorph)
        if (!mounted || !useMorph) {
            morphProgressOut?.floatValue = 0f
        }
        onDispose {
            onMorphActiveChanged?.invoke(false)
            morphProgressOut?.floatValue = 0f
        }
    }

    if (!mounted) return

    val reduceMotion by DesktopPlayerSettings.reduceAnimation.collectAsState()
    var sheetOrigin by remember { mutableStateOf(Offset.Zero) }
    var chromeVisible by remember { mutableStateOf(true) }
    LaunchedEffect(visible) {
        if (visible) chromeVisible = true
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords -> sheetOrigin = coords.positionInRoot() },
    ) {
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
        fun BoxScope.SheetChromeAndContent() {
            CompositionLocalProvider(
                LocalCenteredLyrics provides true,
                LocalPlayerSheetTopEndInset provides topEndChromeInset,
                LocalPlayerSheetChromeVisibility provides { show -> chromeVisible = show },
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

        if (useMorph) {
            val anchor = latchedAnchor!!
            val localAnchor = remember(anchor, sheetOrigin) { anchor.translate(-sheetOrigin) }
            val progress = remember { Animatable(0f) }
            val clipPath = remember { Path() }

            LaunchedEffect(visible, reduceMotion) {
                if (visible) {
                    if (reduceMotion) {
                        progress.snapTo(1f)
                        morphProgressOut?.floatValue = 1f
                    } else {
                        // Let frame 0 compose & lay out NowPlayingScreen while p == 0f so the
                        // physics spring starts on a clean vsync with zero initial frame drop.
                        if (progress.value <= 0.001f) withFrameNanos { }
                        progress.animateTo(1f, MORPH_OPEN_SPRING) {
                            morphProgressOut?.floatValue = value
                        }
                        morphProgressOut?.floatValue = progress.value
                    }
                } else {
                    if (reduceMotion) {
                        progress.snapTo(0f)
                        morphProgressOut?.floatValue = 0f
                    } else {
                        progress.animateTo(0f, MORPH_CLOSE_SPRING) {
                            morphProgressOut?.floatValue = value
                        }
                        morphProgressOut?.floatValue = 0f
                    }
                    mounted = false
                }
            }

            val dragState = rememberDraggableState { delta ->
                val dragSpan = (heightPx * 0.72f).coerceAtLeast(1f)
                scope.launch {
                    val next = (progress.value - delta / dragSpan).coerceIn(0f, 1f)
                    progress.snapTo(next)
                    morphProgressOut?.floatValue = next
                }
            }

            // Single stable composition tree: progress.value is read ONLY in drawWithContent
            // and graphicsLayer so NowPlayingScreen is never recomposed, relaid out, or remounted
            // during open, drag, settle, or close.
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag("desktop-player-morph-container")
                    .draggable(
                        enabled = dragToDismiss,
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            val currentP = progress.value.coerceIn(0f, 1f)
                            if ((1f - currentP) > DISMISS_FRACTION || velocity > DISMISS_VELOCITY) {
                                onDismiss()
                            } else {
                                progress.animateTo(1f, MORPH_SETTLE_SPRING) {
                                    morphProgressOut?.floatValue = value
                                }
                                morphProgressOut?.floatValue = progress.value
                            }
                        },
                    )
                    .drawWithContent {
                        val p = progress.value.coerceIn(0f, 1f)
                        if (p >= MORPH_SETTLED_EPSILON) {
                            drawContent()
                        } else if (p > MORPH_HIDDEN_EPSILON) {
                            val geom = desktopPlayerMorphGeometry(
                                anchor = localAnchor,
                                windowWidthPx = size.width,
                                windowHeightPx = size.height,
                                progress = p,
                            )
                            // Soft backdrop scrim over the receding library window.
                            drawRect(
                                color = Color.Black.copy(alpha = 0.50f * p),
                                topLeft = Offset.Zero,
                                size = size,
                            )
                            // Two-layer feathered GPU elevation halo behind the flying rounded card.
                            val haloStrength = geom.containerAlpha * (1f - p)
                            if (haloStrength > 0.005f) {
                                val outerSpread = 16.dp.toPx()
                                val innerSpread = 7.dp.toPx()
                                drawRoundRect(
                                    color = Color.Black.copy(alpha = 0.08f * haloStrength),
                                    topLeft = Offset(geom.leftPx - outerSpread, geom.topPx - outerSpread * 0.5f),
                                    size = Size(geom.widthPx + outerSpread * 2f, geom.heightPx + outerSpread * 2f),
                                    cornerRadius = CornerRadius(geom.cornerRadiusPx + outerSpread * 0.6f),
                                )
                                drawRoundRect(
                                    color = Color.Black.copy(alpha = 0.16f * haloStrength),
                                    topLeft = Offset(geom.leftPx - innerSpread, geom.topPx - innerSpread * 0.3f),
                                    size = Size(geom.widthPx + innerSpread * 2f, geom.heightPx + innerSpread * 2f),
                                    cornerRadius = CornerRadius(geom.cornerRadiusPx + innerSpread * 0.5f),
                                )
                            }
                            val roundRect = RoundRect(
                                left = geom.leftPx,
                                top = geom.topPx,
                                right = geom.leftPx + geom.widthPx,
                                bottom = geom.topPx + geom.heightPx,
                                cornerRadius = CornerRadius(geom.cornerRadiusPx, geom.cornerRadiusPx),
                            )
                            clipPath.rewind()
                            clipPath.addRoundRect(roundRect)
                            clipPath(clipPath) {
                                drawRect(
                                    color = morphBackdropColor.copy(alpha = geom.containerAlpha),
                                    topLeft = Offset(geom.leftPx, geom.topPx),
                                    size = Size(geom.widthPx, geom.heightPx),
                                )
                                this@drawWithContent.drawContent()
                            }
                            val rimAlpha = 0.14f * haloStrength
                            if (rimAlpha > 0.004f) {
                                drawPath(
                                    path = clipPath,
                                    color = Color.White.copy(alpha = rimAlpha),
                                    style = Stroke(width = 1.dp.toPx()),
                                )
                            }
                        }
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = progress.value.coerceIn(0f, 1f)
                            if (p >= MORPH_SETTLED_EPSILON) {
                                scaleX = 1f
                                scaleY = 1f
                                translationX = 0f
                                translationY = 0f
                                alpha = 1f
                            } else {
                                val geom = desktopPlayerMorphGeometry(
                                    anchor = localAnchor,
                                    windowWidthPx = size.width,
                                    windowHeightPx = size.height,
                                    progress = p,
                                )
                                scaleX = geom.contentScale
                                scaleY = geom.contentScale
                                translationX = (geom.leftPx + geom.widthPx / 2f) - size.width / 2f
                                translationY = (geom.topPx + geom.heightPx / 2f) - size.height / 2f
                                alpha = geom.contentAlpha
                            }
                        },
                ) {
                    SheetChromeAndContent()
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

private const val MORPH_MIN_CONTENT_SCALE = 0.44f
private const val MORPH_SETTLED_EPSILON = 0.9995f
private const val MORPH_HIDDEN_EPSILON = 0.0005f
private val MORPH_OPEN_SPRING = spring<Float>(
    dampingRatio = 0.88f,
    stiffness = 300f,
    visibilityThreshold = 0.0005f,
)
private val MORPH_CLOSE_SPRING = spring<Float>(
    dampingRatio = 0.95f,
    stiffness = 440f,
    visibilityThreshold = 0.0005f,
)
private val MORPH_SETTLE_SPRING = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 360f,
    visibilityThreshold = 0.0005f,
)

private const val SHEET_OPEN_MS = 360
private const val SHEET_CLOSE_MS = 280
private const val SHEET_SETTLE_MS = 220
private const val DISMISS_FRACTION = 0.25f
private const val DISMISS_VELOCITY = 1_600f
private const val HANDLE_HIT_WIDTH_FRACTION = 0.2f
private val HANDLE_HIT_HEIGHT = 24.dp
