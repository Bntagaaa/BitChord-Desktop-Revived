package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.clickable
import androidx.compose.foundation.clickable as plainClickable
import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.desktop.backdrop.backdrops.layerBackdrop
import com.music.bitchord.desktop.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.desktop.backdrop.isRuntimeShaderSupported
import com.music.bitchord.ui.player.LocalCenteredLyrics
import com.music.bitchord.ui.player.LocalPlayerSheetChromeVisibility
import com.music.bitchord.ui.player.LocalPlayerSheetTopBarHeight
import com.music.bitchord.ui.player.LocalPlayerSheetTopEndInset
import com.music.bitchord.ui.player.playerGlassCircle
import kotlinx.coroutines.launch

/** Interpolated Spatial Depth curves for the floating-player open/close transition. */
internal data class DesktopPlayerModernSheetGeometry(
    val translationYPx: Float,
    val sheetScale: Float,
    val sheetCornerRadiusDp: Float,
    val sheetAlpha: Float,
    val scrimAlpha: Float,
    val backgroundScale: Float,
    val backgroundTranslationYDp: Float,
    val backgroundCornerRadiusDp: Float,
)

internal fun desktopPlayerModernSheetGeometry(
    progress: Float,
    windowHeightPx: Float,
): DesktopPlayerModernSheetGeometry {
    val p = progress.coerceIn(0f, 1f)
    val safeH = windowHeightPx.coerceAtLeast(1f)
    return DesktopPlayerModernSheetGeometry(
        translationYPx = lerpFloat(safeH * SPATIAL_DEPTH_TRAVEL_FRACTION, 0f, progress),
        sheetScale = lerpFloat(SPATIAL_DEPTH_START_SCALE, 1f, progress).coerceAtLeast(0.88f),
        sheetCornerRadiusDp = lerpFloat(SPATIAL_DEPTH_SHEET_CORNER_DP, 0f, p),
        sheetAlpha = (p / 0.32f).coerceIn(0f, 1f),
        scrimAlpha = (SPATIAL_DEPTH_MAX_SCRIM_ALPHA * p).coerceIn(0f, SPATIAL_DEPTH_MAX_SCRIM_ALPHA),
        backgroundScale = lerpFloat(1f, SPATIAL_DEPTH_BG_SCALE, p),
        backgroundTranslationYDp = lerpFloat(0f, SPATIAL_DEPTH_BG_LIFT_DP, p),
        backgroundCornerRadiusDp = lerpFloat(0f, SPATIAL_DEPTH_BG_CORNER_DP, p),
    )
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/**
 * The expanded desktop player host:
 * - When [morphAnchor] is provided (floating mini-player mode), the player opens and closes
 *   with a Spatial Depth transition: 24% rise driven by [DesktopMenuMotion.SpringSoft],
 *   `0.92x -> 1.0x` scale and `28.dp -> 0.dp` rounded corners, paired with `0.925x` / `16.dp`
 *   3D depth recession on the library behind — 100% GPU graphicsLayer with clip disabled at rest.
 * - When [morphAnchor] is null (old top player mode), it falls back to the classic 1.10.3
 *   full-height vertical slide.
 */
@Composable
internal fun DesktopPlayerSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    dragToDismiss: Boolean = true,
    onOpenPip: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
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

    // Track whether the floating player mode owns this sheet instance; clear immediately
    // when reopened without a floating anchor (e.g. switched to old top player).
    var useModernSheet by remember { mutableStateOf(morphAnchor != null && !morphAnchor.isEmpty) }
    if (morphAnchor != null && !morphAnchor.isEmpty) {
        useModernSheet = true
    } else if (!wasMounted || !mounted) {
        useModernSheet = false
    }

    DisposableEffect(mounted, useModernSheet) {
        onMorphActiveChanged?.invoke(mounted && useModernSheet)
        if (!mounted || !useModernSheet) {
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
        val useSystemTitleBar by DesktopAppearanceSettings.useSystemTitleBar.collectAsState()
        val linuxImmersive = LocalDesktopLinuxImmersive.current
        val captionInsetEnd = DesktopWindowsCaptionMetrics.captionInsetEnd(
            isWindows = DesktopPlatform.isWindows,
            isFullscreen = fullscreen,
            uiScalePercent = uiScalePercent,
            isNativeCaptionAttached = DesktopWindowsNativeCaption.attachedRevision >= 0 && DesktopWindowsNativeCaption.isAttached,
            useSystemTitleBar = useSystemTitleBar,
        ) + linuxImmersive.trailingInset
        val captionInsetStart = linuxImmersive.leadingInset
        val useOldFullscreenControls by DesktopAppearanceSettings.useOldFullscreenControls.collectAsState()
        val appleFullscreenControls = !useOldFullscreenControls
        val endPad = if (linuxImmersive.active && linuxImmersive.trailingInset > 0.dp) {
            captionInsetEnd
        } else {
            14.dp + captionInsetEnd
        }
        val topEndChromeInset = if (appleFullscreenControls) {
            endPad
        } else {
            endPad + (if (onOpenPip != null) 34.dp + 8.dp else 0.dp) + 34.dp + 8.dp
        }
        val topBarHeight = if (linuxImmersive.active) linuxImmersive.titleBarHeight else 0.dp
        val chromeAlpha by animateFloatAsState(
            targetValue = if (chromeVisible) 1f else 0f,
            animationSpec = tween(if (chromeVisible) 180 else 280),
            label = "playerSheetChromeAlpha",
        )
        val allowBlur = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.APP_CHROME)
        val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
        val useLiveGlassBackdrop = appleFullscreenControls && allowBlur && liquidGlassEnabled && isRuntimeShaderSupported()
        val sheetBackdrop = if (useLiveGlassBackdrop) rememberLayerBackdrop() else null
        val pillShape = RoundedCornerShape(percent = 50)

        @Composable
        fun BoxScope.SheetChromeAndContent() {
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (sheetBackdrop != null) Modifier.layerBackdrop(sheetBackdrop) else Modifier),
            ) {
                CompositionLocalProvider(
                    LocalCenteredLyrics provides true,
                    LocalPlayerSheetTopEndInset provides topEndChromeInset,
                    LocalPlayerSheetTopBarHeight provides topBarHeight,
                    LocalPlayerSheetChromeVisibility provides { show -> chromeVisible = show },
                ) { content(windowWidth, windowHeight) }
            }
            if (chromeAlpha > 0.01f && !appleFullscreenControls) {
                val startPad = if (linuxImmersive.active && captionInsetStart > 0.dp) {
                    captionInsetStart
                } else {
                    14.dp + captionInsetStart
                }
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .then(
                            if (linuxImmersive.active) {
                                Modifier.padding(start = startPad).height(linuxImmersive.titleBarHeight)
                            } else {
                                Modifier.padding(start = startPad, top = 14.dp, bottom = 14.dp, end = 14.dp)
                            },
                        )
                        .graphicsLayer { alpha = chromeAlpha }
                        .registerTitleBarInteractive("player_sheet_dismiss"),
                    contentAlignment = Alignment.Center,
                ) {
                    val dismissInteraction = remember { MutableInteractionSource() }
                    val dismissHovered by dismissInteraction.collectIsHoveredAsState()
                    Box(
                        Modifier
                            .size(34.dp)
                            .playerGlassCircle(hovered = dismissHovered)
                            .hoverable(dismissInteraction)
                            .plainClickable(
                                interactionSource = dismissInteraction,
                                indication = null,
                                onClick = onDismiss,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            DesktopIcons.Window.ExpandMore,
                            "Minimize player",
                            tint = Color.White.copy(alpha = if (dismissHovered) 0.98f else 0.90f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .then(
                            if (linuxImmersive.active) {
                                Modifier.padding(start = 8.dp, end = endPad).height(linuxImmersive.titleBarHeight)
                            } else {
                                Modifier.padding(top = 14.dp, bottom = 8.dp, start = 8.dp, end = endPad)
                            },
                        )
                        .graphicsLayer { alpha = chromeAlpha }
                        .registerTitleBarInteractive("player_sheet_actions"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onOpenPip != null) DesktopPipLauncher(onOpenPip, tint = Color.White, iconSize = 18.dp, glass = true)
                    val fsInteraction = remember { MutableInteractionSource() }
                    val fsHovered by fsInteraction.collectIsHoveredAsState()
                    Box(
                        Modifier
                            .size(34.dp)
                            .playerGlassCircle(hovered = fsHovered)
                            .hoverable(fsInteraction)
                            .plainClickable(
                                interactionSource = fsInteraction,
                                indication = null,
                                onClick = { DesktopWindowMode.toggle() },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (fullscreen) DesktopIcons.Window.ExitFullscreen else DesktopIcons.Window.Fullscreen,
                            "Toggle fullscreen",
                            tint = Color.White.copy(alpha = if (fsHovered) 0.98f else 0.90f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else if (chromeAlpha > 0.01f) {
                val startPad = if (linuxImmersive.active && captionInsetStart > 0.dp) {
                    captionInsetStart
                } else {
                    14.dp + captionInsetStart
                }
                CompositionLocalProvider(LocalDesktopBackdrop provides sheetBackdrop) {
                    Row(
                        Modifier
                            .align(Alignment.TopStart)
                            .then(
                                if (linuxImmersive.active) {
                                    Modifier.padding(start = startPad).height(linuxImmersive.titleBarHeight)
                                } else {
                                    Modifier.padding(start = startPad, top = 14.dp, bottom = 14.dp, end = 14.dp)
                                },
                            )
                            .graphicsLayer { alpha = chromeAlpha },
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val dismissInteraction = remember { MutableInteractionSource() }
                        val dismissHovered by dismissInteraction.collectIsHoveredAsState()
                        Box(
                            Modifier
                                .size(40.dp)
                                .desktopApplePlayerLiquidGlass(CircleShape)
                                .registerTitleBarInteractive("player_sheet_dismiss"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(if (dismissHovered) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                                    .hoverable(dismissInteraction)
                                    .plainClickable(
                                        interactionSource = dismissInteraction,
                                        indication = null,
                                        onClick = onDismiss,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    DesktopIcons.Window.ExpandMore,
                                    "Minimize player",
                                    tint = Color.White.copy(alpha = if (dismissHovered) 0.98f else 0.92f),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        val fsInteraction = remember { MutableInteractionSource() }
                        val fsHovered by fsInteraction.collectIsHoveredAsState()
                        if (onOpenPip != null) {
                            Row(
                                Modifier
                                    .height(40.dp)
                                    .desktopApplePlayerLiquidGlass(pillShape)
                                    .padding(horizontal = 3.dp)
                                    .registerTitleBarInteractive("player_sheet_actions"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                DesktopPipLauncher(
                                    onOpenPip,
                                    tint = Color.White,
                                    iconSize = 19.dp,
                                    inPill = true,
                                )
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(if (fsHovered) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                                        .hoverable(fsInteraction)
                                        .plainClickable(
                                            interactionSource = fsInteraction,
                                            indication = null,
                                            onClick = { DesktopWindowMode.toggle() },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (fullscreen) DesktopIcons.Window.ExitFullscreen else DesktopIcons.Window.Fullscreen,
                                        "Toggle fullscreen",
                                        tint = Color.White.copy(alpha = if (fsHovered) 0.98f else 0.92f),
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        } else {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .desktopApplePlayerLiquidGlass(CircleShape)
                                    .registerTitleBarInteractive("player_sheet_actions"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(if (fsHovered) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                                        .hoverable(fsInteraction)
                                        .plainClickable(
                                            interactionSource = fsInteraction,
                                            indication = null,
                                            onClick = { DesktopWindowMode.toggle() },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (fullscreen) DesktopIcons.Window.ExitFullscreen else DesktopIcons.Window.Fullscreen,
                                        "Toggle fullscreen",
                                        tint = Color.White.copy(alpha = if (fsHovered) 0.98f else 0.92f),
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // The handle the landscape player draws at its top edge, made to do
            // on a click what it promises for a drag.
            if (dragToDismiss) Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(HANDLE_HIT_WIDTH_FRACTION)
                    .height(HANDLE_HIT_HEIGHT)
                    .registerTitleBarInteractive("player_sheet_handle")
                    .plainClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        if (useModernSheet) {
            val progress = remember { Animatable(0f) }

            LaunchedEffect(visible, reduceMotion) {
                if (visible) {
                    if (reduceMotion) {
                        progress.snapTo(1f)
                        morphProgressOut?.floatValue = 1f
                    } else {
                        // Let frame 0 compose & lay out NowPlayingScreen so the spring starts on a clean vsync.
                        if (progress.value <= 0.001f) withFrameNanos { }
                        progress.animateTo(1f, tween(SPATIAL_DEPTH_OPEN_MS, easing = DesktopMenuMotion.SpringSoft)) {
                            morphProgressOut?.floatValue = value.coerceIn(0f, 1f)
                        }
                        morphProgressOut?.floatValue = progress.value.coerceIn(0f, 1f)
                    }
                } else {
                    if (reduceMotion) {
                        progress.snapTo(0f)
                        morphProgressOut?.floatValue = 0f
                    } else {
                        progress.animateTo(0f, tween(SPATIAL_DEPTH_CLOSE_MS, easing = DesktopMenuMotion.SpringClose)) {
                            morphProgressOut?.floatValue = value.coerceIn(0f, 1f)
                        }
                        morphProgressOut?.floatValue = 0f
                    }
                    mounted = false
                }
            }

            val dragState = rememberDraggableState { delta ->
                val dragSpan = (heightPx * 0.55f).coerceAtLeast(1f)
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
                            val geom = desktopPlayerModernSheetGeometry(p, size.height)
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
                                progress.animateTo(1f, SPATIAL_DEPTH_SETTLE_SPRING) {
                                    morphProgressOut?.floatValue = value.coerceIn(0f, 1f)
                                }
                                morphProgressOut?.floatValue = progress.value.coerceIn(0f, 1f)
                            }
                        },
                    ),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val rawP = progress.value
                            val p = rawP.coerceIn(0f, 1f)
                            if (p >= 0.9995f && visible) {
                                translationY = 0f
                                scaleX = 1f
                                scaleY = 1f
                                alpha = 1f
                                clip = false
                                shape = RectangleShape
                            } else {
                                val geom = desktopPlayerModernSheetGeometry(rawP, size.height)
                                translationY = geom.translationYPx
                                scaleX = geom.sheetScale
                                scaleY = geom.sheetScale
                                alpha = geom.sheetAlpha
                                if (geom.sheetCornerRadiusDp > 0.5f) {
                                    clip = true
                                    shape = RoundedCornerShape(geom.sheetCornerRadiusDp.dp)
                                } else {
                                    clip = false
                                    shape = RectangleShape
                                }
                            }
                        }
                        .then(modifier),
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
                    .then(modifier)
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

private const val SPATIAL_DEPTH_TRAVEL_FRACTION = 0.24f
private const val SPATIAL_DEPTH_START_SCALE = 0.92f
private const val SPATIAL_DEPTH_SHEET_CORNER_DP = 28f
private const val SPATIAL_DEPTH_MAX_SCRIM_ALPHA = 0.48f
private const val SPATIAL_DEPTH_BG_SCALE = 0.925f
private const val SPATIAL_DEPTH_BG_LIFT_DP = -10f
private const val SPATIAL_DEPTH_BG_CORNER_DP = 16f
private const val SPATIAL_DEPTH_OPEN_MS = 540
private const val SPATIAL_DEPTH_CLOSE_MS = 300
private val SPATIAL_DEPTH_SETTLE_SPRING = spring<Float>(
    dampingRatio = 0.88f,
    stiffness = 340f,
    visibilityThreshold = 0.0005f,
)

private const val SHEET_OPEN_MS = 360
private const val SHEET_CLOSE_MS = 280
private const val SHEET_SETTLE_MS = 220
private const val DISMISS_FRACTION = 0.25f
private const val DISMISS_VELOCITY = 1_600f
private const val HANDLE_HIT_WIDTH_FRACTION = 0.2f
private val HANDLE_HIT_HEIGHT = 24.dp
