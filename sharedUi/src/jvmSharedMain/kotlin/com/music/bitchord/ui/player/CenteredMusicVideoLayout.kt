package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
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
import com.music.bitchord.ui.icons.SfStyleIcons
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private enum class CenteredVideoSlot {
    Backdrop,
    Video,
    Scrim,
    TopChrome,
    Controls,
    Panes,
    BottomLeft,
    BottomRight,
    VolumePopup,
}

private const val CENTERED_VIDEO_CONTROLS_IDLE_MS = 3_500L
private val CENTERED_VIDEO_MAX_CONTENT_WIDTH = 1200.dp
private val CENTERED_VIDEO_MAX_CARD_WIDTH = 540.dp
private val CENTERED_VIDEO_FULL_CONTROLS_MAX_WIDTH = 560.dp
private val CENTERED_VIDEO_LYRICS_MAX_WIDTH = 520.dp
private val CENTERED_VIDEO_MIN_CONTROLS_WIDTH = 280.dp
private val CENTERED_VIDEO_CARD_CORNER = 14.dp

internal data class CenteredVideoGeometry(
    val videoLeft: Int,
    val videoTop: Int,
    val videoWidth: Int,
    val videoHeight: Int,
    val videoCornerDp: Float,
    val controlsLeft: Int,
    val controlsTop: Int,
    val controlsWidth: Int,
    val rightPaneContainerLeft: Int,
    val rightPaneWidth: Int,
    val paneTop: Int,
    val paneBottom: Int,
    val bottomBarTop: Int,
)

internal fun centeredVideoGeometry(
    width: Int,
    height: Int,
    inset: Int,
    topChromeHeight: Int,
    controlsHeight: Int,
    bottomBarHeight: Int,
    stackGap: Int,
    bottomGap: Int,
    maxContentWidth: Int,
    maxCardWidth: Int,
    maxFullControlsWidth: Int,
    minControlsWidth: Int,
    paneFraction: Float,
): CenteredVideoGeometry {
    val p = paneFraction.coerceIn(0f, 1f)
    val contentWidth = minOf(width, maxContentWidth)
    val contentLeft = (width - contentWidth) / 2
    val leftWidth = contentWidth / 2
    val rightWidth = contentWidth - leftWidth
    val leftContentWidth = (leftWidth - inset * 2).coerceAtLeast(1)

    val bottomBarTop = (height - bottomBarHeight - bottomGap).coerceAtLeast(0)
    val stackAreaTop = topChromeHeight
    val stackAreaHeight = (bottomBarTop - stackAreaTop - bottomGap).coerceAtLeast(1)

    // Split-view 16:9 video card fitted cleanly above the controls stack.
    val maxCardHeight = (stackAreaHeight - controlsHeight - stackGap).coerceAtLeast(80)
    val widthBoundCardWidth = minOf(leftContentWidth, maxCardWidth)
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

    val splitStackWidth = maxOf(splitVideoWidth, minOf(leftContentWidth, minControlsWidth))
    val splitStackHeight = splitVideoHeight + stackGap + controlsHeight
    val splitStackTop = stackAreaTop + ((stackAreaHeight - splitStackHeight) / 2).coerceAtLeast(0)
    val splitStackLeft = contentLeft + inset + ((leftContentWidth - splitStackWidth) / 2).coerceAtLeast(0)
    val splitVideoLeft = splitStackLeft + ((splitStackWidth - splitVideoWidth) / 2).coerceAtLeast(0)
    val splitControlsTop = splitStackTop + splitVideoHeight + stackGap

    // Full-bleed floating controls centered above the bottom bar.
    val fullControlsWidth = minOf((width - inset * 2).coerceAtLeast(1), maxFullControlsWidth)
    val fullControlsLeft = ((width - fullControlsWidth) / 2).coerceAtLeast(inset)
    val fullControlsTop = (bottomBarTop - controlsHeight - bottomGap / 2).coerceAtLeast(stackAreaTop)

    return CenteredVideoGeometry(
        videoLeft = lerpFloat(0f, splitVideoLeft.toFloat(), p).roundToInt(),
        videoTop = lerpFloat(0f, splitStackTop.toFloat(), p).roundToInt(),
        videoWidth = lerpFloat(width.toFloat(), splitVideoWidth.toFloat(), p).roundToInt().coerceAtLeast(1),
        videoHeight = lerpFloat(height.toFloat(), splitVideoHeight.toFloat(), p).roundToInt().coerceAtLeast(1),
        videoCornerDp = lerpFloat(0f, CENTERED_VIDEO_CARD_CORNER.value, p),
        controlsLeft = lerpFloat(fullControlsLeft.toFloat(), splitStackLeft.toFloat(), p).roundToInt(),
        controlsTop = lerpFloat(fullControlsTop.toFloat(), splitControlsTop.toFloat(), p).roundToInt(),
        controlsWidth = lerpFloat(fullControlsWidth.toFloat(), splitStackWidth.toFloat(), p).roundToInt().coerceAtLeast(1),
        rightPaneContainerLeft = contentLeft + leftWidth,
        rightPaneWidth = rightWidth.coerceAtLeast(0),
        paneTop = splitStackTop.coerceAtLeast(topChromeHeight),
        paneBottom = (height - (splitStackTop + splitStackHeight)).coerceAtLeast(bottomBarHeight + bottomGap * 2),
        bottomBarTop = bottomBarTop,
    )
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/**
 * Cinematic full-bleed + split-view music video player for the Centered player layout:
 * - In [PlayerPane.Main], the video fills the window edge-to-edge on pure black with
 *   auto-hiding floating controls, quality badge, and bottom dock toggles.
 * - Opening [PlayerPane.Queue] or [PlayerPane.Lyrics] smoothly shrinks the live video
 *   into a rounded 16:9 card on the left over the dynamic artwork mesh backdrop while
 *   revealing Up Next or Synced Lyrics on the right — without recreating the video surface.
 */
@Composable
internal fun CenteredMusicVideoLayout(
    pane: PlayerPane,
    isPlaying: Boolean,
    reduceMotion: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onClosePane: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenOutput: (Rect?) -> Unit = {},
    background: @Composable (Modifier) -> Unit,
    video: @Composable BoxScope.() -> Unit,
    header: @Composable (compact: Boolean, active: Boolean) -> Unit,
    scrubber: @Composable () -> Unit,
    transport: @Composable (compact: Boolean) -> Unit,
    volume: (@Composable () -> Unit)?,
    volumeLevel: () -> Float,
    lyricsPane: @Composable () -> Unit,
    queuePane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var volumeOpen by remember { mutableStateOf(false) }
    LaunchedEffect(volume == null) {
        if (volume == null) volumeOpen = false
    }

    var controlsShown by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    val inFullBleed = pane == PlayerPane.Main

    LaunchedEffect(inFullBleed) {
        if (!inFullBleed) controlsShown = true
    }
    LaunchedEffect(controlsShown, isPlaying, touches, inFullBleed, volumeOpen) {
        if (inFullBleed && controlsShown && isPlaying && !volumeOpen) {
            delay(CENTERED_VIDEO_CONTROLS_IDLE_MS)
            controlsShown = false
        }
    }

    val effectiveControlsVisible = !inFullBleed || controlsShown || !isPlaying || volumeOpen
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
        label = "centeredVideoControlsAlpha",
    )

    val panelTransition = updateTransition(pane, label = "centeredVideoPaneTransition")
    val paneFraction by panelTransition.animateFloat(
        transitionSpec = {
            if (reduceMotion) snap()
            else tween(
                durationMillis = 440,
                easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
            )
        },
        label = "centeredVideoPaneFraction",
    ) { if (it == PlayerPane.Main) 0f else 1f }

    val topEndInset = LocalPlayerSheetTopEndInset.current

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        SubcomposeLayout(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(inFullBleed) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Move || event.type == PointerEventType.Press) {
                                if (inFullBleed) {
                                    controlsShown = true
                                    touches++
                                }
                            }
                        }
                    }
                }
                .testTag("centered-video-layout"),
        ) { constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val compact = width < 840.dp.roundToPx() || height < 620.dp.roundToPx()
            val inset = (if (compact) 18.dp else 32.dp).roundToPx()
            val cornerInset = (if (compact) 16.dp else 24.dp).roundToPx().coerceAtMost(width / 4)
            val topChromeHeight = 44.dp.roundToPx()
            val stackGap = (if (compact) 12.dp else 20.dp).roundToPx()
            val controlGap = (if (compact) 4.dp else 10.dp).roundToPx()
            val bottomGap = (if (compact) 10.dp else 18.dp).roundToPx()
            val maxContentPx = CENTERED_VIDEO_MAX_CONTENT_WIDTH.roundToPx()
            val maxCardWidthPx = CENTERED_VIDEO_MAX_CARD_WIDTH.roundToPx()
            val maxFullControlsPx = CENTERED_VIDEO_FULL_CONTROLS_MAX_WIDTH.roundToPx()
            val minControlsPx = CENTERED_VIDEO_MIN_CONTROLS_WIDTH.roundToPx()

            val backdrop = subcompose(CenteredVideoSlot.Backdrop) {
                if (paneFraction > 0.001f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = paneFraction },
                    ) {
                        background(Modifier.fillMaxSize())
                    }
                }
            }.firstOrNull()?.measure(Constraints.fixed(width, height))

            val bottomLeft = subcompose(CenteredVideoSlot.BottomLeft) {
                Box(
                    Modifier
                        .graphicsLayer { alpha = if (inFullBleed) controlsAlpha else 1f }
                        .testTag("centered-video-bottom-left"),
                ) {
                    BottomGlyph(
                        icon = BitChordIcons.LyricsQuote,
                        contentDescription = stringResource(
                            if (pane == PlayerPane.Lyrics) Res.string.close_lyrics else Res.string.open_lyrics,
                        ),
                        onClick = onToggleLyrics,
                        highlighted = pane == PlayerPane.Lyrics,
                        vibrant = true,
                    )
                }
            }.single().measure(Constraints(maxWidth = width / 2, maxHeight = height))

            val bottomRight = subcompose(CenteredVideoSlot.BottomRight) {
                Row(
                    modifier = Modifier
                        .graphicsLayer { alpha = if (inFullBleed) controlsAlpha else 1f }
                        .testTag("centered-video-bottom-right"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AirPlayOutputButton(onOutput = onOpenOutput)
                    if (volume != null) {
                        val muted = volumeLevel() <= 0f
                        BottomGlyph(
                            icon = if (muted) SfStyleIcons.VolumeOff else SfStyleIcons.VolumeUp,
                            contentDescription = "Volume",
                            onClick = { volumeOpen = !volumeOpen },
                            highlighted = volumeOpen,
                            vibrant = true,
                        )
                    }
                    BottomGlyph(
                        icon = BitChordIcons.Queue,
                        contentDescription = stringResource(Res.string.up_next),
                        onClick = onToggleQueue,
                        highlighted = pane == PlayerPane.Queue,
                        haptic = if (pane == PlayerPane.Queue) Haptic.Tap else Haptic.Expand,
                        vibrant = true,
                    )
                }
            }.single().measure(Constraints(maxWidth = width / 2, maxHeight = height))

            val bottomBarHeight = maxOf(bottomLeft.height, bottomRight.height)

            // Pre-compute controls width to measure controls height accurately.
            val contentWidth = minOf(width, maxContentPx)
            val leftContentWidth = ((contentWidth / 2) - inset * 2).coerceAtLeast(1)
            val splitControlsWidth = maxOf(
                minOf(leftContentWidth, maxCardWidthPx),
                minOf(leftContentWidth, minControlsPx),
            )
            val fullControlsWidth = minOf((width - inset * 2).coerceAtLeast(1), maxFullControlsPx)
            val activeControlsWidth = lerpFloat(fullControlsWidth.toFloat(), splitControlsWidth.toFloat(), paneFraction)
                .roundToInt()
                .coerceAtLeast(1)

            val controls = subcompose(CenteredVideoSlot.Controls) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = if (inFullBleed) controlsAlpha else 1f }
                        .testTag("centered-video-controls"),
                ) {
                    header(compact, pane != PlayerPane.Queue)
                    Spacer(Modifier.height(controlGap.toDp()))
                    scrubber()
                    Spacer(Modifier.height(controlGap.toDp()))
                    transport(compact)
                }
            }.single().measure(
                Constraints(
                    minWidth = activeControlsWidth,
                    maxWidth = activeControlsWidth,
                    maxHeight = height,
                ),
            )

            val geom = centeredVideoGeometry(
                width = width,
                height = height,
                inset = inset,
                topChromeHeight = topChromeHeight,
                controlsHeight = controls.height,
                bottomBarHeight = bottomBarHeight,
                stackGap = stackGap,
                bottomGap = bottomGap,
                maxContentWidth = maxContentPx,
                maxCardWidth = maxCardWidthPx,
                maxFullControlsWidth = maxFullControlsPx,
                minControlsWidth = minControlsPx,
                paneFraction = paneFraction,
            )

            val videoShape = RoundedCornerShape(geom.videoCornerDp.dp)
            val videoPlaceable = subcompose(CenteredVideoSlot.Video) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(videoShape)
                        .background(Color.Black)
                        .then(
                            if (paneFraction > 0.01f) {
                                Modifier.border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.10f * paneFraction),
                                    videoShape,
                                )
                            } else Modifier,
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (inFullBleed) {
                                controlsShown = !controlsShown
                                touches++
                            } else {
                                onClosePane()
                            }
                        }
                        .testTag("centered-video-stage"),
                    content = video,
                )
            }.single().measure(Constraints.fixed(geom.videoWidth, geom.videoHeight))

            val scrimAlpha = (1f - paneFraction) * controlsAlpha
            val scrim = subcompose(CenteredVideoSlot.Scrim) {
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
                                .height(290.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.45f),
                                            Color.Black.copy(alpha = 0.82f),
                                        ),
                                    ),
                                ),
                        )
                    }
                }
            }.firstOrNull()?.measure(Constraints.fixed(width, height))

            val topChrome = subcompose(CenteredVideoSlot.TopChrome) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .graphicsLayer { alpha = if (inFullBleed) controlsAlpha else 1f },
                ) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.34f)),
                    )
                    DesktopVideoQualityControl(
                        onClick = onOpenQuality,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 9.dp, end = topEndInset)
                            .testTag("centered-video-quality"),
                    )
                }
            }.single().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = height))

            val rightPane = subcompose(CenteredVideoSlot.Panes) {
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
                            when {
                                reduceMotion -> EnterTransition.None togetherWith ExitTransition.None
                                targetState == PlayerPane.Lyrics -> fadeIn(tween(140)) togetherWith fadeOut(tween(120))
                                else -> fadeIn(tween(180, delayMillis = 120)) togetherWith fadeOut(tween(100))
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "centeredVideoSidePane",
                    ) { shown ->
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(
                                    start = inset.toDp(),
                                    end = inset.toDp(),
                                    top = geom.paneTop.toDp(),
                                    bottom = geom.paneBottom.toDp(),
                                ),
                            contentAlignment = Alignment.TopStart,
                        ) {
                            Box(
                                Modifier
                                    .widthIn(max = CENTERED_VIDEO_LYRICS_MAX_WIDTH)
                                    .fillMaxSize()
                                    .testTag(
                                        when (shown) {
                                            PlayerPane.Lyrics -> "centered-video-lyrics-pane"
                                            PlayerPane.Queue -> "centered-video-queue-pane"
                                            PlayerPane.Main -> "centered-video-empty-pane"
                                        },
                                    )
                                    .then(if (shown == PlayerPane.Main) Modifier.clearAndSetSemantics {} else Modifier)
                                    .then(
                                        if (shown == PlayerPane.Lyrics) {
                                            Modifier.landscapeLyricEdges(fadeTop = true, fadeBottom = true)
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
            }.single().measure(Constraints.fixed(geom.rightPaneWidth.coerceAtLeast(1), height))

            val volumePopup = subcompose(CenteredVideoSlot.VolumePopup) {
                Box {
                    AnimatedVisibility(
                        visible = volume != null && volumeOpen,
                        enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(180)) + scaleIn(
                            initialScale = 0.95f,
                            animationSpec = tween(180),
                            transformOrigin = TransformOrigin(1f, 1f),
                        ),
                        exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(150)) + scaleOut(
                            targetScale = 0.95f,
                            animationSpec = tween(150),
                            transformOrigin = TransformOrigin(1f, 1f),
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(236.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFF1E2028).copy(alpha = 0.78f))
                                .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("centered-volume-popup"),
                        ) {
                            volume?.invoke()
                        }
                    }
                }
            }.single().measure(Constraints(maxWidth = width, maxHeight = height))

            layout(width, height) {
                backdrop?.placeRelative(0, 0)
                videoPlaceable.placeRelative(geom.videoLeft, geom.videoTop)
                scrim?.placeRelative(0, 0)
                if (pane != PlayerPane.Main || paneFraction > 0.01f) {
                    rightPane.placeRelative(geom.rightPaneContainerLeft, 0)
                }
                if (!inFullBleed || controlsAlpha > 0.01f) {
                    topChrome.placeRelative(0, 0)
                    controls.placeRelative(geom.controlsLeft, geom.controlsTop)
                    bottomLeft.placeRelative(cornerInset, geom.bottomBarTop)
                    bottomRight.placeRelative(
                        (width - cornerInset - bottomRight.width).coerceAtLeast(0),
                        geom.bottomBarTop,
                    )
                }
                if (volume != null && volumeOpen && volumePopup.width > 0) {
                    val popupGap = 10.dp.roundToPx()
                    volumePopup.placeRelative(
                        (width - cornerInset - volumePopup.width).coerceAtLeast(cornerInset),
                        (geom.bottomBarTop - volumePopup.height - popupGap).coerceAtLeast(0),
                    )
                }
            }
        }
    }
}
