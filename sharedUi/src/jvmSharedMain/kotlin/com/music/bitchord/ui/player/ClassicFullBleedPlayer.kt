package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable as plainClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.close_lyrics
import com.music.bitchord.sharedui.resources.open_lyrics
import com.music.bitchord.sharedui.resources.up_next
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.icons.BitChordIcons
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private enum class ClassicFullBleedSlot {
    Backdrop,
    MediaStage,
    Scrim,
    Controls,
    Panes,
    LyricsHeader,
    BottomLeft,
    BottomRight,
}

private const val CLASSIC_VIDEO_CONTROLS_IDLE_MS = 3_500L
private const val CLASSIC_AUDIO_VIDEO_MORPH_MS = 520
private const val CLASSIC_PANE_SPLIT_MORPH_MS = 440
private val CLASSIC_SILKY_EASING = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private val CLASSIC_VIDEO_CARD_CORNER = 14.dp
private val CLASSIC_VIDEO_FULL_CONTROLS_MAX_WIDTH = 560.dp
private val CLASSIC_VIDEO_SPLIT_MAX_CARD_WIDTH = 540.dp
private val CLASSIC_VIDEO_MIN_CONTROLS_WIDTH = 280.dp

internal data class ClassicFullBleedGeometry(
    val mediaLeft: Int,
    val mediaTop: Int,
    val mediaWidth: Int,
    val mediaHeight: Int,
    val mediaCornerDp: Float,
    val controlsLeft: Int,
    val controlsTop: Int,
    val controlsWidth: Int,
    val rightPaneLeft: Int,
    val rightPaneWidth: Int,
    val rightStartInset: Int,
    val rightEndInset: Int,
    val rightContentWidth: Int,
    val topClearance: Int,
    val bottomClearance: Int,
)

private fun classicLerp(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

internal fun classicFullBleedGeometry(
    width: Int,
    height: Int,
    bleedWidthPx: Int,
    gutterPx: Int,
    rightEndInsetPx: Int,
    topClearancePx: Int,
    bottomClearancePx: Int,
    maxRightWidthPx: Int,
    maxMainControlsWidthPx: Int,
    maxVideoFullControlsWidthPx: Int,
    maxVideoCardWidthPx: Int,
    minVideoControlsWidthPx: Int,
    controlsHeight: Int,
    stackGapPx: Int,
    bottomGapPx: Int,
    paneFraction: Float,
    videoFraction: Float,
): ClassicFullBleedGeometry {
    val p = paneFraction.coerceIn(0f, 1f)
    val v = videoFraction.coerceIn(0f, 1f)

    val safeBleed = bleedWidthPx.coerceIn(1, width.coerceAtLeast(1))
    val leftWidth = minOf(width / 2, (safeBleed * 0.88f).roundToInt()).coerceAtLeast(1)
    val rightAvailable = (width - leftWidth).coerceAtLeast(0)
    val rightWidth = minOf(rightAvailable, maxRightWidthPx).coerceAtLeast(1)
    val rightStartInset = gutterPx.coerceAtMost(rightWidth / 4)
    val rightEndInset = rightEndInsetPx.coerceAtMost(rightWidth / 4)
    val rightContentWidth = (rightWidth - rightStartInset - rightEndInset).coerceAtLeast(1)
    val mainControlsWidth = minOf(rightContentWidth, maxMainControlsWidthPx).coerceAtLeast(1)

    val stageTop = topClearancePx.coerceIn(0, height)
    val stageBottom = (height - bottomClearancePx).coerceIn(stageTop, height)
    val stageHeight = (stageBottom - stageTop).coerceAtLeast(1)

    // Audio Main: controls centered in the right pane beside the full-bleed left cover.
    val audioControlsLeft = leftWidth + rightStartInset + (rightContentWidth - mainControlsWidth) / 2
    val audioControlsTop = stageTop + ((stageHeight - controlsHeight) / 2).coerceAtLeast(0)

    // Video Main (cinema): 100% full-bleed video + floating bottom-center controls.
    val videoFullControlsWidth = minOf((width - gutterPx * 2).coerceAtLeast(1), maxVideoFullControlsWidthPx)
    val videoFullControlsLeft = ((width - videoFullControlsWidth) / 2).coerceAtLeast(0)
    val videoFullControlsTop = (stageBottom - controlsHeight - bottomGapPx).coerceAtLeast(stageTop)

    // Video Split (Lyrics / Queue open): rounded 16:9 video card on the left + controls below.
    val splitInset = gutterPx.coerceAtMost(leftWidth / 4)
    val leftContentWidth = (leftWidth - splitInset * 2).coerceAtLeast(1)
    val maxCardHeight = (stageHeight - controlsHeight - stackGapPx).coerceAtLeast(80)
    val widthBoundCardWidth = minOf(leftContentWidth, maxVideoCardWidthPx)
    val widthBoundCardHeight = (widthBoundCardWidth * 9f / 16f).roundToInt()
    val splitVideoWidth: Int
    val splitVideoHeight: Int
    if (widthBoundCardHeight <= maxCardHeight) {
        splitVideoWidth = widthBoundCardWidth.coerceAtLeast(1)
        splitVideoHeight = widthBoundCardHeight.coerceAtLeast(1)
    } else {
        splitVideoHeight = maxCardHeight.coerceAtLeast(1)
        splitVideoWidth = (splitVideoHeight * 16f / 9f).roundToInt().coerceIn(1, leftContentWidth)
    }
    val splitStackWidth = maxOf(splitVideoWidth, minOf(leftContentWidth, minVideoControlsWidthPx))
    val splitStackHeight = splitVideoHeight + stackGapPx + controlsHeight
    val splitStackTop = stageTop + ((stageHeight - splitStackHeight) / 2).coerceAtLeast(0)
    val splitStackLeft = splitInset + ((leftContentWidth - splitStackWidth) / 2).coerceAtLeast(0)
    val splitVideoLeft = splitStackLeft + ((splitStackWidth - splitVideoWidth) / 2).coerceAtLeast(0)
    val splitControlsTop = splitStackTop + splitVideoHeight + stackGapPx

    val videoMediaLeft = classicLerp(0f, splitVideoLeft.toFloat(), p)
    val videoMediaTop = classicLerp(0f, splitStackTop.toFloat(), p)
    val videoMediaWidth = classicLerp(width.toFloat(), splitVideoWidth.toFloat(), p)
    val videoMediaHeight = classicLerp(height.toFloat(), splitVideoHeight.toFloat(), p)
    val videoCornerDp = classicLerp(0f, CLASSIC_VIDEO_CARD_CORNER.value, p)

    val videoControlsLeft = classicLerp(videoFullControlsLeft.toFloat(), splitStackLeft.toFloat(), p)
    val videoControlsTop = classicLerp(videoFullControlsTop.toFloat(), splitControlsTop.toFloat(), p)
    val videoControlsWidth = classicLerp(videoFullControlsWidth.toFloat(), splitStackWidth.toFloat(), p)

    return ClassicFullBleedGeometry(
        mediaLeft = classicLerp(0f, videoMediaLeft, v).roundToInt(),
        mediaTop = classicLerp(0f, videoMediaTop, v).roundToInt(),
        mediaWidth = classicLerp(safeBleed.toFloat(), videoMediaWidth, v).roundToInt().coerceAtLeast(1),
        mediaHeight = classicLerp(height.toFloat(), videoMediaHeight, v).roundToInt().coerceAtLeast(1),
        mediaCornerDp = classicLerp(0f, videoCornerDp, v),
        controlsLeft = classicLerp(audioControlsLeft.toFloat(), videoControlsLeft, v).roundToInt(),
        controlsTop = classicLerp(audioControlsTop.toFloat(), videoControlsTop, v).roundToInt(),
        controlsWidth = classicLerp(mainControlsWidth.toFloat(), videoControlsWidth, v).roundToInt().coerceAtLeast(1),
        rightPaneLeft = leftWidth,
        rightPaneWidth = rightWidth,
        rightStartInset = rightStartInset,
        rightEndInset = rightEndInset,
        rightContentWidth = rightContentWidth,
        topClearance = stageTop,
        bottomClearance = bottomClearancePx,
    )
}

/**
 * Unified desktop Classic Full-Bleed layout for both Audio and Music Video:
 * - Audio and Video Loading keep the full-bleed left cover + wide right pane
 *   (blurring the left cover with a centered spinner while video loads).
 * - Once video is rendered, Main expands cleanly to 100% full-bleed cinema video
 *   with Centered's auto-hiding HUD, scrims, Quality pill, and Liquid Glass chrome.
 * - Opening Lyrics or Queue in Video mode morphs to a rounded 16:9 video card on
 *   the left with controls below and Classic's wide right pane (`up to 960.dp`).
 */
@Composable
internal fun ClassicFullBleedPlayerLayout(
    trackKey: String,
    videoActive: Boolean,
    videoRendered: Boolean,
    pane: PlayerPane,
    isPlaying: Boolean,
    reduceMotion: Boolean,
    lyricsEnabled: Boolean,
    queueButtonVisible: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onClosePane: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenOutput: (Rect?) -> Unit = {},
    audioOutputOpen: Boolean = false,
    background: @Composable (Modifier) -> Unit,
    artwork: @Composable (Modifier) -> Unit,
    video: @Composable BoxScope.() -> Unit,
    header: @Composable (compact: Boolean, active: Boolean) -> Unit,
    lyricStrip: (@Composable () -> Unit)?,
    scrubber: @Composable () -> Unit,
    transport: @Composable (compact: Boolean) -> Unit,
    volumeAvailable: Boolean = true,
    volumeLevel: () -> Float = { 1f },
    onVolumeChange: ((Float) -> Unit)? = null,
    onVolumeChangeFinished: () -> Unit = {},
    lyricsPane: @Composable () -> Unit,
    queuePane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var controlsShown by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    val videoReady = videoActive && videoRendered
    val videoLoading = videoActive && !videoRendered
    val inVideoFullBleed = videoReady && pane == PlayerPane.Main

    LaunchedEffect(inVideoFullBleed) {
        if (!inVideoFullBleed) controlsShown = true
    }
    LaunchedEffect(controlsShown, isPlaying, touches, inVideoFullBleed) {
        if (inVideoFullBleed && controlsShown && isPlaying) {
            delay(CLASSIC_VIDEO_CONTROLS_IDLE_MS)
            controlsShown = false
        }
    }

    val effectiveControlsVisible = !inVideoFullBleed || controlsShown || !isPlaying
    val sheetChromeCallback = LocalPlayerSheetChromeVisibility.current
    LaunchedEffect(effectiveControlsVisible, sheetChromeCallback) {
        sheetChromeCallback?.invoke(effectiveControlsVisible)
    }
    DisposableEffect(sheetChromeCallback) {
        onDispose { sheetChromeCallback?.invoke(true) }
    }

    val controlsAlpha by animateFloatAsState(
        targetValue = if (effectiveControlsVisible) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(if (effectiveControlsVisible) 180 else 280),
        label = "classicVideoControlsAlpha",
    )

    val artworkBlurRadius by animateDpAsState(
        targetValue = if (videoLoading) 18.dp else 0.dp,
        animationSpec = if (reduceMotion) snap() else tween(240),
        label = "classicVideoArtworkBlur",
    )

    val panelTransition = updateTransition(pane, label = "classicFullBleedPaneTransition")
    val paneFraction by panelTransition.animateFloat(
        transitionSpec = {
            if (reduceMotion) snap()
            else tween(durationMillis = CLASSIC_PANE_SPLIT_MORPH_MS, easing = CLASSIC_SILKY_EASING)
        },
        label = "classicFullBleedPaneFraction",
    ) { if (it == PlayerPane.Main) 0f else 1f }

    val videoTransition = updateTransition(videoReady, label = "classicFullBleedVideoTransition")
    val videoFraction by videoTransition.animateFloat(
        transitionSpec = {
            if (reduceMotion) snap()
            else tween(durationMillis = CLASSIC_AUDIO_VIDEO_MORPH_MS, easing = CLASSIC_SILKY_EASING)
        },
        label = "classicFullBleedVideoFraction",
    ) { if (it) 1f else 0f }

    // Lyrics auto-hide hover header when in Audio / Video Loading Lyrics mode.
    val chrome = remember { LandscapeLyricsChrome() }
    val headerInteraction = remember { MutableInteractionSource() }
    val headerHovered by headerInteraction.collectIsHoveredAsState()
    val lyricsAutoHideHeader = !videoReady && pane == PlayerPane.Lyrics
    SideEffect { chrome.headerHovered = headerHovered && lyricsAutoHideHeader }
    var introductoryHeader by remember(pane, videoReady, trackKey) { mutableStateOf(true) }
    LaunchedEffect(pane, videoReady, trackKey) {
        if (lyricsAutoHideHeader) {
            delay(2000)
            introductoryHeader = false
        }
    }
    val showLyricsHeader = !lyricsAutoHideHeader || introductoryHeader || chrome.bodyActive || headerHovered
    val lyricsHeaderReveal by animateFloatAsState(
        targetValue = if (showLyricsHeader) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(LANDSCAPE_CHROME_MOTION_MS),
        label = "classicLyricsHeaderReveal",
    )

    val topEndInset = LocalPlayerSheetTopEndInset.current
    val topBarHeight = LocalPlayerSheetTopBarHeight.current
    val appleLiquidGlass = PlayerPlatform.host.appleLiquidGlassPlayerChromeEnabled()

    val wakeControlsModifier = Modifier.pointerInput(inVideoFullBleed) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Move || event.type == PointerEventType.Press) {
                    if (inVideoFullBleed) {
                        controlsShown = true
                        touches++
                    }
                }
            }
        }
    }

    @Composable
    fun PlayerSubcomposeContent(layoutModifier: Modifier) {
        SubcomposeLayout(
            modifier = layoutModifier
                .background(Color.Black)
                .testTag(if (videoReady) "centered-video-layout" else "classic-fullbleed-layout"),
        ) { constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val compact = height.toDp() < 440.dp
            val compactChrome = width < 840.dp.roundToPx() || height < 620.dp.roundToPx()
            val gutterPx = PLAYER_GUTTER.roundToPx()
            val rightEndInsetPx = (if (compact) gutterPx.toDp() else 48.dp).roundToPx()
            val topClearancePx = if (appleLiquidGlass) {
                (if (topBarHeight > 0.dp) topBarHeight + 8.dp else 64.dp).roundToPx()
            } else {
                LANDSCAPE_HANDLE_STRIP.roundToPx()
            }
            val bottomClearancePx = if (appleLiquidGlass) {
                (if (compact) 62.dp else 72.dp).roundToPx()
            } else {
                (if (compact) 8.dp else 20.dp).roundToPx()
            }
            val bleedWidthPx = classicFullBleedWidth(width.toDp(), height.toDp()).roundToPx()
            val maxRightWidthPx = CLASSIC_FULL_BLEED_MAX_RIGHT_WIDTH.roundToPx()
            val maxMainControlsWidthPx = CLASSIC_FULL_BLEED_MAIN_MAX_WIDTH.roundToPx()
            val maxVideoFullControlsWidthPx = CLASSIC_VIDEO_FULL_CONTROLS_MAX_WIDTH.roundToPx()
            val maxVideoCardWidthPx = CLASSIC_VIDEO_SPLIT_MAX_CARD_WIDTH.roundToPx()
            val minVideoControlsWidthPx = CLASSIC_VIDEO_MIN_CONTROLS_WIDTH.roundToPx()
            val stackGapPx = (if (compactChrome) 10.dp else 20.dp).roundToPx()
            val controlGapPx = (if (compact) 4.dp else 10.dp).roundToPx()
            val bottomGapPx = (if (compactChrome) 8.dp else 14.dp).roundToPx()

            val leftWidth = minOf(width / 2, (bleedWidthPx.coerceIn(1, width.coerceAtLeast(1)) * 0.88f).roundToInt()).coerceAtLeast(1)
            val rightWidth = minOf((width - leftWidth).coerceAtLeast(0), maxRightWidthPx).coerceAtLeast(1)
            val rStart = gutterPx.coerceAtMost(rightWidth / 4)
            val rEnd = rightEndInsetPx.coerceAtMost(rightWidth / 4)
            val rContent = (rightWidth - rStart - rEnd).coerceAtLeast(1)
            val prelimMainControlsWidth = minOf(rContent, maxMainControlsWidthPx).coerceAtLeast(1)
            val prelimFullVideoWidth = minOf((width - gutterPx * 2).coerceAtLeast(1), maxVideoFullControlsWidthPx)
            val splitLeftContent = (leftWidth - gutterPx.coerceAtMost(leftWidth / 4) * 2).coerceAtLeast(1)
            val prelimSplitVideoWidth = maxOf(
                minOf(splitLeftContent, maxVideoCardWidthPx),
                minOf(splitLeftContent, minVideoControlsWidthPx),
            )
            val prelimVideoControlsWidth = classicLerp(prelimFullVideoWidth.toFloat(), prelimSplitVideoWidth.toFloat(), paneFraction)
            val activeControlsWidth = classicLerp(prelimMainControlsWidth.toFloat(), prelimVideoControlsWidth, videoFraction)
                .roundToInt()
                .coerceAtLeast(1)

            val controlsStackAlpha = classicLerp(1f - paneFraction, 1f, videoFraction) *
                (if (inVideoFullBleed) controlsAlpha else 1f)

            val backdropAlpha = classicLerp(1f, paneFraction, videoFraction)
            val backdrop = subcompose(ClassicFullBleedSlot.Backdrop) {
                if (backdropAlpha > 0.001f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = backdropAlpha },
                    ) {
                        background(Modifier.fillMaxSize())
                    }
                }
            }.firstOrNull()?.measure(Constraints.fixed(width, height))

            val controls = subcompose(ClassicFullBleedSlot.Controls) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = controlsStackAlpha }
                        .then(if (controlsStackAlpha < 0.05f) Modifier.clearAndSetSemantics {} else Modifier)
                        .testTag(if (videoReady) "centered-video-controls" else "landscape-main-controls"),
                ) {
                    if (videoReady || pane == PlayerPane.Main) {
                        header(compact, pane != PlayerPane.Queue)
                        Spacer(Modifier.height(controlGapPx.toDp()))
                    }
                    AnimatedVisibility(
                        visible = lyricStrip != null && pane != PlayerPane.Lyrics,
                        enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(180)) + expandVertically(tween(220)),
                        exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(140)) + shrinkVertically(tween(220)),
                    ) {
                        Box(Modifier.fillMaxWidth()) {
                            lyricStrip?.invoke()
                        }
                    }
                    scrubber()
                    Spacer(Modifier.height(controlGapPx.toDp()))
                    transport(compact)
                }
            }.single().measure(
                Constraints(
                    minWidth = activeControlsWidth,
                    maxWidth = activeControlsWidth,
                    maxHeight = height,
                ),
            )

            val geom = classicFullBleedGeometry(
                width = width,
                height = height,
                bleedWidthPx = bleedWidthPx,
                gutterPx = gutterPx,
                rightEndInsetPx = rightEndInsetPx,
                topClearancePx = topClearancePx,
                bottomClearancePx = bottomClearancePx,
                maxRightWidthPx = maxRightWidthPx,
                maxMainControlsWidthPx = maxMainControlsWidthPx,
                maxVideoFullControlsWidthPx = maxVideoFullControlsWidthPx,
                maxVideoCardWidthPx = maxVideoCardWidthPx,
                minVideoControlsWidthPx = minVideoControlsWidthPx,
                controlsHeight = controls.height,
                stackGapPx = stackGapPx,
                bottomGapPx = bottomGapPx,
                paneFraction = paneFraction,
                videoFraction = videoFraction,
            )

            val lyricsHeader = if (lyricsAutoHideHeader) {
                subcompose(ClassicFullBleedSlot.LyricsHeader) {
                    Box(
                        Modifier
                            .clipToBounds()
                            .hoverable(headerInteraction, enabled = lyricsAutoHideHeader)
                            .testTag("landscape-track-header"),
                    ) {
                        Box(
                            Modifier
                                .then(if (showLyricsHeader) Modifier else Modifier.clearAndSetSemantics {})
                                .layout { measurable, bounds ->
                                    val child = measurable.measure(bounds)
                                    layout(child.width, child.height) {
                                        if (lyricsHeaderReveal > 0f) child.placeRelativeWithLayer(0, 0) {
                                            translationY = -(1f - lyricsHeaderReveal) * child.height
                                            alpha = lyricsHeaderReveal
                                        }
                                    }
                                },
                        ) { header(compact, true) }
                    }
                }.single().measure(
                    Constraints(
                        minWidth = geom.rightContentWidth,
                        maxWidth = geom.rightContentWidth,
                        maxHeight = height,
                    ),
                )
            } else null

            val mediaShape = RoundedCornerShape(geom.mediaCornerDp.dp)
            val videoContentAlpha = ((videoFraction - 0.08f) / 0.42f).coerceIn(0f, 1f)
            val artworkContentAlpha = (1f - ((videoFraction - 0.35f) / 0.45f)).coerceIn(0f, 1f)

            val mediaStage = subcompose(ClassicFullBleedSlot.MediaStage) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(mediaShape)
                        .background(if (videoFraction > 0.01f) Color.Black.copy(alpha = videoFraction) else Color.Transparent)
                        .then(
                            if (videoFraction > 0.01f && paneFraction > 0.01f) {
                                Modifier.border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.10f * paneFraction * videoFraction),
                                    mediaShape,
                                )
                            } else Modifier,
                        )
                        .then(
                            if (videoReady) {
                                Modifier.plainClickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    if (inVideoFullBleed) {
                                        controlsShown = !controlsShown
                                        touches++
                                    } else {
                                        onClosePane()
                                    }
                                }
                            } else Modifier,
                        )
                        .testTag(if (videoReady) "centered-video-stage" else "landscape-fullbleed-artwork"),
                ) {
                    if (videoActive || videoFraction > 0.001f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (videoLoading) 0.01f else videoContentAlpha },
                            content = video,
                        )
                    }
                    if (artworkContentAlpha > 0.001f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = artworkContentAlpha }
                                .then(if (artworkBlurRadius > 0.dp) Modifier.blur(artworkBlurRadius) else Modifier),
                        ) {
                            artwork(Modifier.fillMaxSize())
                        }
                    }
                    AnimatedVisibility(
                        visible = videoLoading,
                        enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(180)),
                        exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(180)),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("classic-video-loading"),
                        ) {
                            // Feathered dark veil matching the left full-bleed cover dissolve.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .background(Color.Black.copy(alpha = 0.24f))
                                    .drawWithContent {
                                        drawContent()
                                        if (size.width > 0f) {
                                            drawRect(
                                                brush = horizontalFullBleedFadeBrush(size.width),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        }
                                    },
                            )
                            // Center the spinner in the opaque visible region of the cover.
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth(0.72f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(34.dp),
                                )
                            }
                        }
                    }
                }
            }.single().measure(Constraints.fixed(geom.mediaWidth, geom.mediaHeight))

            val scrimAlpha = videoFraction * (1f - paneFraction) * controlsAlpha
            val scrim = subcompose(ClassicFullBleedSlot.Scrim) {
                if (scrimAlpha > 0.01f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = scrimAlpha },
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(88.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.52f), Color.Transparent),
                                    ),
                                ),
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(320.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.48f),
                                            Color.Black.copy(alpha = 0.84f),
                                        ),
                                    ),
                                ),
                        )
                    }
                }
            }.firstOrNull()?.measure(Constraints.fixed(width, height))

            val rightPane = subcompose(ClassicFullBleedSlot.Panes) {
                CompositionLocalProvider(LocalLandscapeLyricsChrome provides chrome) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = paneFraction }
                            .vibrantDiscChrome(
                                pane == PlayerPane.Lyrics && desktopVibrantChromeEnabled(LocalPlayerChrome.current),
                            ),
                    ) {
                        AnimatedContent(
                            targetState = pane,
                            transitionSpec = {
                                if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                                else fadeIn(tween(180, delayMillis = 120)) togetherWith fadeOut(tween(100))
                            },
                            modifier = Modifier.fillMaxSize(),
                            label = "classicFullBleedSidePane",
                        ) { shown ->
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(
                                        start = geom.rightStartInset.toDp(),
                                        end = geom.rightEndInset.toDp(),
                                        top = geom.topClearance.toDp(),
                                        bottom = geom.bottomClearance.toDp(),
                                    )
                                    .testTag(
                                        when {
                                            videoReady && shown == PlayerPane.Lyrics -> "centered-video-lyrics-pane"
                                            videoReady && shown == PlayerPane.Queue -> "centered-video-queue-pane"
                                            shown == PlayerPane.Lyrics -> "landscape-lyrics-body"
                                            else -> "landscape-other-pane"
                                        },
                                    )
                                    .then(if (shown == PlayerPane.Main) Modifier.clearAndSetSemantics {} else Modifier)
                                    .then(
                                        if (shown == PlayerPane.Lyrics) {
                                            Modifier.landscapeLyricEdges(
                                                top = {
                                                    if (lyricsAutoHideHeader && lyricsHeader != null) {
                                                        (lyricsHeader.height.toFloat() * lyricsHeaderReveal).coerceAtLeast(0f)
                                                    } else 0f
                                                },
                                                fadeTop = true,
                                                fadeBottom = true,
                                            )
                                        } else Modifier,
                                    ),
                            ) {
                                when (shown) {
                                    PlayerPane.Main -> Unit
                                    PlayerPane.Lyrics -> lyricsPane()
                                    PlayerPane.Queue -> queuePane()
                                }
                            }
                        }
                    }
                }
            }.single().measure(Constraints.fixed(geom.rightPaneWidth, height))

            val desktopGlass = PlayerPlatform.host.mobileTextChrome
            val bottomLeft = if (appleLiquidGlass || !lyricsEnabled) null else subcompose(ClassicFullBleedSlot.BottomLeft) {
                Box(
                    Modifier
                        .graphicsLayer { alpha = if (inVideoFullBleed) controlsAlpha else 1f }
                        .testTag(if (videoReady) "centered-video-bottom-left" else "classic-bottom-left"),
                ) {
                    BottomGlyph(
                        icon = if (desktopGlass && pane == PlayerPane.Lyrics) BitChordIcons.LyricsQuoteFilled else BitChordIcons.LyricsQuote,
                        contentDescription = stringResource(
                            if (pane == PlayerPane.Lyrics) Res.string.close_lyrics else Res.string.open_lyrics,
                        ),
                        onClick = onToggleLyrics,
                        highlighted = pane == PlayerPane.Lyrics,
                        vibrant = true,
                        glass = desktopGlass,
                    )
                }
            }.single().measure(Constraints(maxWidth = width / 2, maxHeight = height))

            val bottomRight = if (appleLiquidGlass) null else subcompose(ClassicFullBleedSlot.BottomRight) {
                Row(
                    modifier = Modifier
                        .graphicsLayer { alpha = if (inVideoFullBleed) controlsAlpha else 1f }
                        .testTag(if (videoReady) "centered-video-bottom-right" else "classic-bottom-right"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AirPlayOutputButton(onOutput = onOpenOutput, glass = desktopGlass, outputOpen = audioOutputOpen)
                    if (queueButtonVisible) {
                        BottomGlyph(
                            icon = if (desktopGlass && pane == PlayerPane.Queue) BitChordIcons.QueueFilled else BitChordIcons.Queue,
                            contentDescription = stringResource(Res.string.up_next),
                            onClick = onToggleQueue,
                            highlighted = pane == PlayerPane.Queue,
                            haptic = if (pane == PlayerPane.Queue) Haptic.Tap else Haptic.Expand,
                            vibrant = true,
                            glass = desktopGlass,
                        )
                    }
                }
            }.single().measure(Constraints(maxWidth = width / 2, maxHeight = height))

            val cornerInsetPx = (if (compactChrome) 14.dp else 20.dp).roundToPx()
            layout(width, height) {
                backdrop?.placeRelative(0, 0)
                mediaStage.placeRelative(geom.mediaLeft, geom.mediaTop)
                scrim?.placeRelative(0, 0)
                if (pane != PlayerPane.Main || paneFraction > 0.01f) {
                    rightPane.placeRelative(geom.rightPaneLeft, 0)
                }
                if (controlsStackAlpha > 0.01f) {
                    controls.placeRelative(geom.controlsLeft, geom.controlsTop)
                }
                lyricsHeader?.placeRelative(geom.rightPaneLeft + geom.rightStartInset, geom.topClearance)
                if (!inVideoFullBleed || controlsAlpha > 0.01f) {
                    bottomLeft?.placeRelative(
                        cornerInsetPx,
                        (height - cornerInsetPx - bottomLeft.height).coerceAtLeast(0),
                    )
                    bottomRight?.placeRelative(
                        (width - cornerInsetPx - bottomRight.width).coerceAtLeast(0),
                        (height - cornerInsetPx - bottomRight.height).coerceAtLeast(0),
                    )
                }
            }
        }
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        if (appleLiquidGlass) {
            PlayerPlatform.host.ProvidePlayerGlassBackdrop { captureModifier ->
                BoxWithConstraints(modifier.fillMaxSize().then(wakeControlsModifier)) {
                    val compactChrome = maxWidth < 840.dp || maxHeight < 620.dp
                    val cornerInsetDp = if (compactChrome) 14.dp else 20.dp
                    val chromeAlpha = if (inVideoFullBleed) controlsAlpha else 1f

                    PlayerSubcomposeContent(Modifier.fillMaxSize().then(captureModifier))

                    if (chromeAlpha > 0.01f) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .then(
                                    if (topBarHeight > 0.dp) {
                                        Modifier.padding(end = topEndInset.coerceAtLeast(14.dp)).height(topBarHeight)
                                    } else {
                                        Modifier.padding(top = 14.dp, end = topEndInset.coerceAtLeast(14.dp))
                                    },
                                )
                                .graphicsLayer { alpha = chromeAlpha },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (videoFraction > 0.01f) {
                                DesktopVideoQualityControl(
                                    onClick = onOpenQuality,
                                    modifier = Modifier
                                        .graphicsLayer { alpha = videoFraction }
                                        .testTag("centered-video-quality"),
                                )
                            }
                            AppleMusicTopRightPill(
                                audioOutputOpen = audioOutputOpen,
                                onOpenOutput = onOpenOutput,
                                volumeAvailable = volumeAvailable,
                                volumeLevel = volumeLevel,
                                onVolumeChange = onVolumeChange,
                                onVolumeChangeFinished = onVolumeChangeFinished,
                            )
                        }

                        AppleMusicBottomRightPill(
                            pane = pane,
                            lyricsEnabled = lyricsEnabled,
                            queueButtonVisible = queueButtonVisible,
                            onToggleLyrics = onToggleLyrics,
                            onToggleQueue = onToggleQueue,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = cornerInsetDp, bottom = cornerInsetDp)
                                .graphicsLayer { alpha = chromeAlpha },
                        )
                    }
                }
            }
        } else {
            PlayerSubcomposeContent(modifier.fillMaxSize().then(wakeControlsModifier))
        }
    }
}
