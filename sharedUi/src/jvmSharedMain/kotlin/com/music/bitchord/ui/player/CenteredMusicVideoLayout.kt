package com.music.bitchord.ui.player

import com.music.bitchord.ui.cursor.clickable
import androidx.compose.foundation.clickable as plainClickable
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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.blur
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
    MediaStage,
    Scrim,
    TopChrome,
    Controls,
    Panes,
    BottomLeft,
    BottomRight,
    VolumePopup,
}

private const val CENTERED_VIDEO_CONTROLS_IDLE_MS = 3_500L
private const val AUDIO_VIDEO_MORPH_MS = 520
private const val PANE_SPLIT_MORPH_MS = 440
private val SILKY_MORPH_EASING = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private val CENTERED_VIDEO_MAX_CONTENT_WIDTH = 1200.dp
private val CENTERED_VIDEO_MAX_ART_SIZE = 500.dp
private val CENTERED_VIDEO_MAX_CARD_WIDTH = 540.dp
private val CENTERED_VIDEO_FULL_CONTROLS_MAX_WIDTH = 560.dp
private val CENTERED_VIDEO_LYRICS_MAX_WIDTH = 520.dp
private val CENTERED_VIDEO_MIN_CONTROLS_WIDTH = 280.dp
private val CENTERED_VIDEO_CARD_CORNER = 14.dp
private val CENTERED_AUDIO_ART_CORNER = 12.dp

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

internal fun blendedCenteredMediaGeometry(
    audio: CenteredLandscapeGeometry,
    audioTopOffset: Int,
    audioStackGap: Int,
    audioControlsHeight: Int,
    video: CenteredVideoGeometry,
    paneFraction: Float,
    videoFraction: Float,
    windowHeight: Int = 0,
    appleCenteredVertical: Boolean = false,
    minBottomClearance: Int = 0,
    opticalLiftPx: Int = 0,
): CenteredVideoGeometry {
    val p = paneFraction.coerceIn(0f, 1f)
    val v = videoFraction.coerceIn(0f, 1f)

    val audioStackX = lerpFloat(audio.centeredStackX.toFloat(), audio.leftStackX.toFloat(), p)
    val audioArtLeft = audioStackX + (audio.stackWidth - audio.artworkSize) / 2f
    val audioArtTop = if (appleCenteredVertical && windowHeight > 0) {
        val totalStackHeight = audio.artworkSize + audioStackGap + audioControlsHeight
        val idealTop = (windowHeight - totalStackHeight) / 2f - opticalLiftPx
        val minTop = audioTopOffset.toFloat()
        val maxTop = (windowHeight - minBottomClearance - totalStackHeight).coerceAtLeast(audioTopOffset).toFloat()
        idealTop.coerceIn(minTop, maxTop)
    } else {
        (audioTopOffset + audio.stackTop).toFloat()
    }
    val audioControlsTop = audioArtTop + audio.artworkSize + audioStackGap

    return CenteredVideoGeometry(
        videoLeft = lerpFloat(audioArtLeft, video.videoLeft.toFloat(), v).roundToInt(),
        videoTop = lerpFloat(audioArtTop, video.videoTop.toFloat(), v).roundToInt(),
        videoWidth = lerpFloat(audio.artworkSize.toFloat(), video.videoWidth.toFloat(), v).roundToInt().coerceAtLeast(1),
        videoHeight = lerpFloat(audio.artworkSize.toFloat(), video.videoHeight.toFloat(), v).roundToInt().coerceAtLeast(1),
        videoCornerDp = lerpFloat(CENTERED_AUDIO_ART_CORNER.value, video.videoCornerDp, v),
        controlsLeft = lerpFloat(audioStackX, video.controlsLeft.toFloat(), v).roundToInt(),
        controlsTop = lerpFloat(audioControlsTop, video.controlsTop.toFloat(), v).roundToInt(),
        controlsWidth = lerpFloat(audio.stackWidth.toFloat(), video.controlsWidth.toFloat(), v).roundToInt().coerceAtLeast(1),
        rightPaneContainerLeft = lerpFloat(audio.rightPaneContainerLeft.toFloat(), video.rightPaneContainerLeft.toFloat(), v).roundToInt(),
        rightPaneWidth = video.rightPaneWidth,
        paneTop = lerpFloat(audioArtTop, video.paneTop.toFloat(), v).roundToInt(),
        paneBottom = lerpFloat(
            (video.bottomBarTop - (audioControlsTop + audioControlsHeight)).coerceAtLeast(0f) + video.paneBottom.coerceAtMost(64),
            video.paneBottom.toFloat(),
            v,
        ).roundToInt().coerceAtLeast(0),
        bottomBarTop = video.bottomBarTop,
    )
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/**
 * Unified desktop Centered player shell for both Audio and Music Video:
 * - In Audio mode ([videoActive] = false), behaves like [CenteredLandscapePlayerLayout]
 *   with centered square artwork, controls + inline synced lyric strip below, and split Lyrics/Queue.
 * - Switching to Music Video ([videoActive] = true) smoothly widens & expands the square
 *   artwork into a full-bleed cinematic video (or a 16:9 split card when Lyrics/Queue is open)
 *   while smoothly widening and gliding the controls + lyric strip into place.
 */
@Composable
internal fun CenteredMusicVideoLayout(
    videoActive: Boolean,
    videoRendered: Boolean = true,
    pane: PlayerPane,
    isPlaying: Boolean,
    reduceMotion: Boolean,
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
    volume: (@Composable () -> Unit)?,
    volumeLevel: () -> Float,
    onVolumeChange: ((Float) -> Unit)? = null,
    onVolumeChangeFinished: () -> Unit = {},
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
    val videoReady = videoActive && videoRendered
    val videoLoading = videoActive && !videoRendered
    val inVideoFullBleed = videoReady && pane == PlayerPane.Main

    LaunchedEffect(inVideoFullBleed) {
        if (!inVideoFullBleed) controlsShown = true
    }
    LaunchedEffect(controlsShown, isPlaying, touches, inVideoFullBleed, volumeOpen) {
        if (inVideoFullBleed && controlsShown && isPlaying && !volumeOpen) {
            delay(CENTERED_VIDEO_CONTROLS_IDLE_MS)
            controlsShown = false
        }
    }

    val effectiveControlsVisible = !inVideoFullBleed || controlsShown || !isPlaying || volumeOpen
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

    val artworkBlurRadius by animateDpAsState(
        targetValue = if (videoLoading) 18.dp else 0.dp,
        animationSpec = if (reduceMotion) snap() else tween(240),
        label = "centeredVideoArtworkBlur",
    )

    val panelTransition = updateTransition(pane, label = "centeredVideoPaneTransition")
    val paneFraction by panelTransition.animateFloat(
        transitionSpec = {
            if (reduceMotion) snap()
            else tween(durationMillis = PANE_SPLIT_MORPH_MS, easing = SILKY_MORPH_EASING)
        },
        label = "centeredVideoPaneFraction",
    ) { if (it == PlayerPane.Main) 0f else 1f }

    val videoTransition = updateTransition(videoReady, label = "centeredAudioVideoTransition")
    val videoFraction by videoTransition.animateFloat(
        transitionSpec = {
            if (reduceMotion) snap()
            else tween(durationMillis = AUDIO_VIDEO_MORPH_MS, easing = SILKY_MORPH_EASING)
        },
        label = "centeredVideoFraction",
    ) { if (it) 1f else 0f }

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
                .testTag(if (videoReady) "centered-video-layout" else "centered-landscape-columns"),
        ) { constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val compact = width < 840.dp.roundToPx() || height < 620.dp.roundToPx()
            val inset = (if (compact) 18.dp else 32.dp).roundToPx()
            val cornerInset = (if (compact) 16.dp else 24.dp).roundToPx().coerceAtMost(width / 4)
            val topChromeClearance = if (appleLiquidGlass) {
                (if (topBarHeight > 0.dp) topBarHeight + 8.dp else 64.dp).roundToPx()
            } else {
                LANDSCAPE_HANDLE_STRIP.roundToPx()
            }
            val topChromeHeight = if (appleLiquidGlass) topChromeClearance else 44.dp.roundToPx()
            val audioTopOffset = topChromeClearance
            val audioBottomPad = if (appleLiquidGlass) {
                topChromeClearance
            } else {
                (if (compact) 8.dp else 20.dp).roundToPx()
            }
            val stackGap = (if (compact) 10.dp else 20.dp).roundToPx()
            val controlGap = (if (compact) 4.dp else 10.dp).roundToPx()
            val bottomGap = (if (compact) 10.dp else 18.dp).roundToPx()
            val maxContentPx = CENTERED_VIDEO_MAX_CONTENT_WIDTH.roundToPx()
            val maxArtPx = CENTERED_VIDEO_MAX_ART_SIZE.roundToPx()
            val maxCardWidthPx = CENTERED_VIDEO_MAX_CARD_WIDTH.roundToPx()
            val maxFullControlsPx = CENTERED_VIDEO_FULL_CONTROLS_MAX_WIDTH.roundToPx()
            val minControlsPx = CENTERED_VIDEO_MIN_CONTROLS_WIDTH.roundToPx()

            val backdropAlpha = lerpFloat(1f, paneFraction, videoFraction)
            val backdrop = subcompose(CenteredVideoSlot.Backdrop) {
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

            val desktopGlass = PlayerPlatform.host.mobileTextChrome
            val bottomLeft = if (appleLiquidGlass) null else subcompose(CenteredVideoSlot.BottomLeft) {
                Box(
                    Modifier
                        .graphicsLayer { alpha = if (inVideoFullBleed) controlsAlpha else 1f }
                        .testTag(if (videoReady) "centered-video-bottom-left" else "centered-bottom-left"),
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

            val bottomRight = if (appleLiquidGlass) null else subcompose(CenteredVideoSlot.BottomRight) {
                Row(
                    modifier = Modifier
                        .graphicsLayer { alpha = if (inVideoFullBleed) controlsAlpha else 1f }
                        .testTag(if (videoReady) "centered-video-bottom-right" else "centered-bottom-right"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AirPlayOutputButton(onOutput = onOpenOutput, glass = desktopGlass, outputOpen = audioOutputOpen)
                    if (volume != null) {
                        val muted = volumeLevel() <= 0f
                        BottomGlyph(
                            icon = if (muted) SfStyleIcons.VolumeOff else SfStyleIcons.VolumeUp,
                            contentDescription = "Volume",
                            onClick = { volumeOpen = !volumeOpen },
                            highlighted = volumeOpen,
                            vibrant = true,
                            glass = desktopGlass,
                        )
                    }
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
            }.single().measure(Constraints(maxWidth = width / 2, maxHeight = height))

            val bottomBarHeight = if (appleLiquidGlass) 40.dp.roundToPx() else maxOf(bottomLeft?.height ?: 0, bottomRight?.height ?: 0)
            val audioAvailableHeight = (height - audioTopOffset - audioBottomPad).coerceAtLeast(1)
            val reservedControlsPx = (if (compact) 204.dp else 238.dp).roundToPx()
            val contentWidth = minOf(width, maxContentPx)
            val leftContentWidth = ((contentWidth / 2) - inset * 2).coerceAtLeast(1)

            // Preliminary audio & video controls widths so we can interpolate smoothly before measuring.
            val audioBottomBar = if (appleLiquidGlass) 0 else bottomBarHeight
            val audioBottomGap = if (appleLiquidGlass) 0 else bottomGap
            val audioStackAreaHeight = (audioAvailableHeight - audioBottomBar - audioBottomGap).coerceAtLeast(1)
            val prelimArtSize = minOf(
                leftContentWidth,
                (audioStackAreaHeight - reservedControlsPx - stackGap).coerceAtLeast(1),
                maxArtPx,
            )
            val prelimAudioStackWidth = maxOf(prelimArtSize, minOf(leftContentWidth, minControlsPx))
            val splitVideoControlsWidth = maxOf(
                minOf(leftContentWidth, maxCardWidthPx),
                minOf(leftContentWidth, minControlsPx),
            )
            val fullVideoControlsWidth = minOf((width - inset * 2).coerceAtLeast(1), maxFullControlsPx)
            val targetVideoControlsWidth = lerpFloat(
                fullVideoControlsWidth.toFloat(),
                splitVideoControlsWidth.toFloat(),
                paneFraction,
            )
            val activeControlsWidth = lerpFloat(
                prelimAudioStackWidth.toFloat(),
                targetVideoControlsWidth,
                videoFraction,
            ).roundToInt().coerceAtLeast(1)

            val controls = subcompose(CenteredVideoSlot.Controls) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = if (inVideoFullBleed) controlsAlpha else 1f }
                        .testTag(if (videoReady) "centered-video-controls" else "centered-stack-controls"),
                ) {
                    header(compact, pane != PlayerPane.Queue)
                    Spacer(Modifier.height(controlGap.toDp()))
                    AnimatedVisibility(
                        visible = lyricStrip != null && pane != PlayerPane.Lyrics,
                        enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(180)) + expandVertically(tween(220)),
                        exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(140)) + shrinkVertically(tween(220)),
                    ) {
                        Box(Modifier.fillMaxWidth().testTag("centered-lyric-strip")) {
                            lyricStrip?.invoke()
                        }
                    }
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

            val audioGeom = centeredLandscapeGeometry(
                width = width,
                height = audioAvailableHeight,
                inset = inset,
                controlsHeight = controls.height,
                reservedControlsHeight = reservedControlsPx,
                bottomBarHeight = audioBottomBar,
                stackGap = stackGap,
                bottomGap = audioBottomGap,
                maxContentWidth = maxContentPx,
                maxArtSize = maxArtPx,
                minControlsWidth = minControlsPx,
            )
            val videoGeom = centeredVideoGeometry(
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
            val geom = blendedCenteredMediaGeometry(
                audio = audioGeom,
                audioTopOffset = audioTopOffset,
                audioStackGap = stackGap,
                audioControlsHeight = controls.height,
                video = videoGeom,
                paneFraction = paneFraction,
                videoFraction = videoFraction,
                windowHeight = height,
                appleCenteredVertical = appleLiquidGlass,
                minBottomClearance = audioBottomPad,
                opticalLiftPx = (if (compact) 16.dp else 26.dp).roundToPx(),
            )

            val mediaShape = RoundedCornerShape(geom.videoCornerDp.dp)
            val videoContentAlpha = ((videoFraction - 0.08f) / 0.42f).coerceIn(0f, 1f)
            val artworkContentAlpha = (1f - ((videoFraction - 0.35f) / 0.45f)).coerceIn(0f, 1f)
            val mediaStage = subcompose(CenteredVideoSlot.MediaStage) {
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
                        .testTag(if (videoReady) "centered-video-stage" else "landscape-artwork"),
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
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.24f))
                                .testTag("centered-video-loading"),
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
            }.single().measure(Constraints.fixed(geom.videoWidth, geom.videoHeight))

            val scrimAlpha = videoFraction * (1f - paneFraction) * controlsAlpha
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

            val topChromeAlpha = videoFraction * (if (inVideoFullBleed) controlsAlpha else 1f)
            val topChrome = subcompose(CenteredVideoSlot.TopChrome) {
                if (topChromeAlpha > 0.01f) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .graphicsLayer { alpha = topChromeAlpha },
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
                        if (!appleLiquidGlass) {
                            DesktopVideoQualityControl(
                                onClick = onOpenQuality,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 9.dp, end = topEndInset)
                                    .testTag("centered-video-quality"),
                            )
                        }
                    }
                }
            }.firstOrNull()?.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = height))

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

            val volumePopup = if (appleLiquidGlass) null else subcompose(CenteredVideoSlot.VolumePopup) {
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
                mediaStage.placeRelative(geom.videoLeft, geom.videoTop)
                scrim?.placeRelative(0, 0)
                if (pane != PlayerPane.Main || paneFraction > 0.01f) {
                    rightPane.placeRelative(geom.rightPaneContainerLeft, 0)
                }
                if (!inVideoFullBleed || controlsAlpha > 0.01f) {
                    topChrome?.placeRelative(0, 0)
                    controls.placeRelative(geom.controlsLeft, geom.controlsTop)
                    bottomLeft?.placeRelative(cornerInset, geom.bottomBarTop)
                    bottomRight?.placeRelative(
                        (width - cornerInset - bottomRight.width).coerceAtLeast(0),
                        geom.bottomBarTop,
                    )
                }
                if (volume != null && volumeOpen && volumePopup != null && volumePopup.width > 0) {
                    val popupGap = 10.dp.roundToPx()
                    volumePopup.placeRelative(
                        (width - cornerInset - volumePopup.width).coerceAtLeast(cornerInset),
                        (geom.bottomBarTop - volumePopup.height - popupGap).coerceAtLeast(0),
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
                                volumeAvailable = volume != null,
                                volumeLevel = volumeLevel,
                                onVolumeChange = onVolumeChange,
                                onVolumeChangeFinished = onVolumeChangeFinished,
                            )
                        }

                        AppleMusicBottomRightPill(
                            pane = pane,
                            lyricsEnabled = true,
                            queueButtonVisible = true,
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
