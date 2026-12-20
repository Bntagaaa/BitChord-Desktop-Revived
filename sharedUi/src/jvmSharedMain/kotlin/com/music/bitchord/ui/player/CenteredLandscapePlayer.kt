package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.audio_output
import com.music.bitchord.sharedui.resources.close_lyrics
import com.music.bitchord.sharedui.resources.open_lyrics
import com.music.bitchord.sharedui.resources.up_next
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.icons.SfStyleIcons
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private enum class CenteredSlot { Artwork, Controls, Panes, BottomLeft, BottomRight, VolumePopup }

private val CENTERED_MAX_CONTENT_WIDTH = 1200.dp
private val CENTERED_MAX_ART_SIZE = 500.dp
private val CENTERED_LYRICS_MAX_WIDTH = 520.dp
private val CENTERED_MIN_CONTROLS_WIDTH = 280.dp

internal data class CenteredLandscapeGeometry(
    val artworkSize: Int,
    val stackWidth: Int,
    val stackTop: Int,
    val centeredStackX: Int,
    val leftStackX: Int,
    val rightPaneContainerLeft: Int,
    val rightPaneLeft: Int,
    val rightPaneWidth: Int,
    val bottomBarTop: Int,
)

internal fun centeredLandscapeGeometry(
    width: Int,
    height: Int,
    inset: Int,
    controlsHeight: Int,
    reservedControlsHeight: Int,
    bottomBarHeight: Int,
    stackGap: Int,
    bottomGap: Int,
    maxContentWidth: Int,
    maxArtSize: Int,
    minControlsWidth: Int,
): CenteredLandscapeGeometry {
    val contentWidth = minOf(width, maxContentWidth)
    val contentLeft = (width - contentWidth) / 2
    val leftWidth = contentWidth / 2
    val rightWidth = contentWidth - leftWidth
    val leftContentWidth = (leftWidth - inset * 2).coerceAtLeast(0)
    val stackAreaHeight = (height - bottomBarHeight - bottomGap).coerceAtLeast(0)
    val effectiveControlsHeight = maxOf(controlsHeight, reservedControlsHeight)
    val maxArtHeight = (stackAreaHeight - effectiveControlsHeight - stackGap).coerceAtLeast(0)
    val artSize = minOf(leftContentWidth, maxArtHeight, maxArtSize)
    val stackWidth = maxOf(artSize, minOf(leftContentWidth, minControlsWidth))
    val stackHeight = artSize + stackGap + controlsHeight
    val stackTop = ((stackAreaHeight - stackHeight) / 2).coerceAtLeast(0)
    val centeredStackX = ((width - stackWidth) / 2).coerceAtLeast(inset)
    val leftStackX = contentLeft + inset + ((leftContentWidth - stackWidth) / 2).coerceAtLeast(0)
    return CenteredLandscapeGeometry(
        artworkSize = artSize,
        stackWidth = stackWidth,
        stackTop = stackTop,
        centeredStackX = centeredStackX,
        leftStackX = leftStackX,
        rightPaneContainerLeft = contentLeft + leftWidth,
        rightPaneLeft = contentLeft + leftWidth + inset,
        rightPaneWidth = (rightWidth - inset * 2).coerceAtLeast(0),
        bottomBarTop = (height - bottomBarHeight).coerceAtLeast(0),
    )
}

/**
 * Centered-to-split landscape player shell sharing [LandscapePlayerShell] backdrop
 * and top drag handle with [LandscapePlayerLayout].
 */
@Composable
internal fun CenteredLandscapePlayerLayout(
    pane: PlayerPane,
    lyricsEnabled: Boolean,
    queueButtonVisible: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenOutput: (Rect?) -> Unit = {},
    audioOutputOpen: Boolean = false,
    background: @Composable (Modifier) -> Unit,
    artwork: @Composable (Modifier) -> Unit,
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
    val appleLiquidGlass = PlayerPlatform.host.appleLiquidGlassPlayerChromeEnabled()
    if (appleLiquidGlass) {
        val topEndInset = LocalPlayerSheetTopEndInset.current
        val topBarHeight = LocalPlayerSheetTopBarHeight.current

        PlayerPlatform.host.ProvidePlayerGlassBackdrop { captureModifier ->
            BoxWithConstraints(modifier.fillMaxSize()) {
                val compact = maxHeight < 440.dp
                val cornerInset = if (compact) 14.dp else 20.dp
                val topClearance = if (topBarHeight > 0.dp) topBarHeight + 8.dp else 64.dp

                LandscapePlayerShell(
                    background = background,
                    showDragHandle = PlayerPlatform.host.musicVideoFullscreen == null,
                    modifier = Modifier.fillMaxSize().then(captureModifier),
                ) { shellCompact, gutter, reduceMotion, _ ->
                    CenteredLandscapePlayerColumns(
                        pane = pane,
                        compact = shellCompact,
                        gutter = gutter,
                        reduceMotion = reduceMotion,
                        lyricsEnabled = lyricsEnabled,
                        queueButtonVisible = queueButtonVisible,
                        onToggleLyrics = onToggleLyrics,
                        onToggleQueue = onToggleQueue,
                        onOpenOutput = onOpenOutput,
                        audioOutputOpen = audioOutputOpen,
                        artwork = artwork,
                        header = { active -> header(shellCompact, active) },
                        lyricStrip = lyricStrip,
                        scrubber = scrubber,
                        transport = { transport(shellCompact) },
                        volume = volume,
                        volumeLevel = volumeLevel,
                        appleLiquidGlassChrome = true,
                        lyricsPane = lyricsPane,
                        queuePane = queuePane,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = topClearance,
                                bottom = topClearance + (if (shellCompact) 24.dp else 44.dp),
                            ),
                    )
                }

                // Top-right Apple Music liquid glass pill: AirPlay + Volume slider + Speaker
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .then(
                            if (topBarHeight > 0.dp) {
                                Modifier.padding(end = topEndInset.coerceAtLeast(14.dp)).height(topBarHeight)
                            } else {
                                Modifier.padding(top = 14.dp, end = topEndInset.coerceAtLeast(14.dp))
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppleMusicTopRightPill(
                        audioOutputOpen = audioOutputOpen,
                        onOpenOutput = onOpenOutput,
                        volumeAvailable = volume != null,
                        volumeLevel = volumeLevel,
                        onVolumeChange = onVolumeChange,
                        onVolumeChangeFinished = onVolumeChangeFinished,
                    )
                }

                // Bottom-right Apple Music liquid glass pill: Lyrics + Queue
                AppleMusicBottomRightPill(
                    pane = pane,
                    lyricsEnabled = lyricsEnabled,
                    queueButtonVisible = queueButtonVisible,
                    onToggleLyrics = onToggleLyrics,
                    onToggleQueue = onToggleQueue,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = cornerInset, bottom = cornerInset),
                )
            }
        }
    } else {
        LandscapePlayerShell(
            background = background,
            showDragHandle = PlayerPlatform.host.musicVideoFullscreen == null,
            modifier = modifier,
        ) { compact, gutter, reduceMotion, _ ->
            CenteredLandscapePlayerColumns(
                pane = pane,
                compact = compact,
                gutter = gutter,
                reduceMotion = reduceMotion,
                lyricsEnabled = lyricsEnabled,
                queueButtonVisible = queueButtonVisible,
                onToggleLyrics = onToggleLyrics,
                onToggleQueue = onToggleQueue,
                onOpenOutput = onOpenOutput,
                audioOutputOpen = audioOutputOpen,
                artwork = artwork,
                header = { active -> header(compact, active) },
                lyricStrip = lyricStrip,
                scrubber = scrubber,
                transport = { transport(compact) },
                volume = volume,
                volumeLevel = volumeLevel,
                appleLiquidGlassChrome = false,
                lyricsPane = lyricsPane,
                queuePane = queuePane,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = LANDSCAPE_HANDLE_STRIP,
                        bottom = if (compact) 8.dp else 20.dp,
                    ),
            )
        }
    }
}

@Composable
internal fun AppleMusicTopRightPill(
    audioOutputOpen: Boolean,
    onOpenOutput: (Rect?) -> Unit,
    volumeAvailable: Boolean,
    volumeLevel: () -> Float,
    onVolumeChange: ((Float) -> Unit)?,
    onVolumeChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(percent = 50)
    var lastNonZeroVolume by remember { mutableFloatStateOf(volumeLevel().takeIf { it > 0.01f } ?: 0.7f) }
    val currentVolume = volumeLevel().coerceIn(0f, 1f)
    LaunchedEffect(currentVolume) {
        if (currentVolume > 0.01f) lastNonZeroVolume = currentVolume
    }
    val output = rememberAudioOutputGlyph()
    var outputBounds by remember { mutableStateOf<Rect?>(null) }

    Row(
        modifier = modifier
            .height(40.dp)
            .then(PlayerPlatform.host.playerLiquidGlassModifier(pillShape))
            .padding(horizontal = 3.dp)
            .testTag("centered-apple-top-right-pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AppleGlassPillIconButton(
            icon = if (audioOutputOpen && output.icon == BitChordIcons.AirPlay) {
                BitChordIcons.AirPlayFilled
            } else {
                output.icon
            },
            contentDescription = stringResource(Res.string.audio_output),
            iconSize = 20.dp,
            active = audioOutputOpen,
            useActiveMask = false,
            onClick = { onOpenOutput(outputBounds) },
            modifier = Modifier.onGloballyPositioned { outputBounds = it.boundsInRoot() },
        )
        if (volumeAvailable && onVolumeChange != null) {
            Box(
                Modifier
                    .padding(horizontal = 2.dp)
                    .width(1.dp)
                    .height(18.dp)
                    .background(Color.White.copy(alpha = 0.24f)),
            )
            AppleGlassVolumeSlider(
                value = currentVolume,
                onValueChange = { level ->
                    if (level > 0.01f) lastNonZeroVolume = level
                    onVolumeChange(level)
                },
                onValueChangeFinished = onVolumeChangeFinished,
                modifier = Modifier
                    .width(112.dp)
                    .padding(horizontal = 2.dp),
            )
            val muted = currentVolume <= 0.001f
            AppleGlassPillIconButton(
                icon = if (muted) SfStyleIcons.VolumeOff else SfStyleIcons.VolumeUp,
                contentDescription = "Volume",
                iconSize = 20.dp,
                active = false,
                onClick = {
                    if (muted) {
                        onVolumeChange(lastNonZeroVolume.coerceIn(0.05f, 1f))
                    } else {
                        lastNonZeroVolume = currentVolume
                        onVolumeChange(0f)
                    }
                    onVolumeChangeFinished()
                },
            )
        }
    }
}

@Composable
internal fun AppleMusicBottomRightPill(
    pane: PlayerPane,
    lyricsEnabled: Boolean,
    queueButtonVisible: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!lyricsEnabled && !queueButtonVisible) return
    val pillShape = RoundedCornerShape(percent = 50)
    val onlyOne = lyricsEnabled != queueButtonVisible
    val shape = if (onlyOne) CircleShape else pillShape
    Row(
        modifier = modifier
            .height(40.dp)
            .then(if (onlyOne) Modifier.width(40.dp) else Modifier)
            .then(PlayerPlatform.host.playerLiquidGlassModifier(shape))
            .then(if (onlyOne) Modifier else Modifier.padding(horizontal = 3.dp))
            .testTag("centered-apple-bottom-right-pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        if (lyricsEnabled) {
            AppleGlassPillIconButton(
                icon = if (pane == PlayerPane.Lyrics) BitChordIcons.LyricsQuoteFilled else BitChordIcons.LyricsQuote,
                contentDescription = stringResource(
                    if (pane == PlayerPane.Lyrics) Res.string.close_lyrics else Res.string.open_lyrics,
                ),
                iconSize = 20.dp,
                active = pane == PlayerPane.Lyrics,
                onClick = onToggleLyrics,
            )
        }
        if (queueButtonVisible) {
            AppleGlassPillIconButton(
                icon = if (pane == PlayerPane.Queue) BitChordIcons.QueueFilled else BitChordIcons.Queue,
                contentDescription = stringResource(Res.string.up_next),
                iconSize = 20.dp,
                active = pane == PlayerPane.Queue,
                onClick = onToggleQueue,
            )
        }
    }
}

@Composable
private fun AppleGlassPillIconButton(
    icon: ImageVector,
    contentDescription: String,
    iconSize: Dp,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    useActiveMask: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .then(
                if (active && useActiveMask) {
                    Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawCircle(
                                color = Color.White.copy(alpha = 0.88f),
                                blendMode = BlendMode.SrcOut,
                            )
                        }
                } else if (active) {
                    Modifier.background(Color.White.copy(alpha = 0.16f))
                } else if (hovered) {
                    Modifier.background(Color.White.copy(alpha = 0.14f))
                } else {
                    Modifier
                },
            )
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = if (active || hovered) 0.98f else 0.90f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun AppleGlassVolumeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clamped = value.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(26.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    onValueChange((offset.x / w).coerceIn(0f, 1f))
                    onValueChangeFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = onValueChangeFinished,
                    onDragCancel = onValueChangeFinished,
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        onValueChange((change.position.x / w).coerceIn(0f, 1f))
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
            val trackH = 4.dp.toPx()
            val thumbW = 19.dp.toPx()
            val thumbH = 12.dp.toPx()
            val trackY = (size.height - trackH) / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, trackY),
                size = Size(size.width, trackH),
                cornerRadius = corner,
            )
            val usableW = (size.width - thumbW).coerceAtLeast(1f)
            val thumbX = usableW * clamped
            val activeW = (thumbX + thumbW / 2f).coerceIn(0f, size.width)
            if (activeW > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.90f),
                    topLeft = Offset(0f, trackY),
                    size = Size(activeW, trackH),
                    cornerRadius = corner,
                )
            }
            val thumbY = (size.height - thumbH) / 2f
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.22f),
                topLeft = Offset(thumbX, thumbY + 1.dp.toPx()),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f),
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(thumbX, thumbY),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f),
            )
        }
    }
}

/**
 * Centered-to-split landscape player arrangement:
 * - In [PlayerPane.Main], artwork and controls stack in a centered column.
 * - Opening [PlayerPane.Lyrics] or [PlayerPane.Queue] slides that column left
 *   with `tween(360)` (matching the classic title/artist motion) while revealing
 *   the active side pane on the right.
 */
@Composable
internal fun CenteredLandscapePlayerColumns(
    pane: PlayerPane,
    compact: Boolean,
    gutter: Dp,
    reduceMotion: Boolean,
    lyricsEnabled: Boolean,
    queueButtonVisible: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenOutput: (Rect?) -> Unit = {},
    audioOutputOpen: Boolean = false,
    artwork: @Composable (Modifier) -> Unit,
    header: @Composable (active: Boolean) -> Unit,
    lyricStrip: (@Composable () -> Unit)?,
    scrubber: @Composable () -> Unit,
    transport: @Composable () -> Unit,
    volume: (@Composable () -> Unit)?,
    volumeLevel: () -> Float,
    lyricsPane: @Composable () -> Unit,
    queuePane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    appleLiquidGlassChrome: Boolean = false,
) {
    var volumeOpen by remember { mutableStateOf(false) }
    LaunchedEffect(volume == null) {
        if (volume == null) volumeOpen = false
    }

    val panelTransition = updateTransition(pane, label = "centeredPlayerPosition")
    val paneFraction by panelTransition.animateFloat(
        transitionSpec = {
            if (reduceMotion) snap()
            else tween(
                durationMillis = 440,
                easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
            )
        },
        label = "centeredPaneFraction",
    ) { if (it == PlayerPane.Main) 0f else 1f }

    SubcomposeLayout(modifier.testTag("centered-landscape-columns")) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val maxContentPx = CENTERED_MAX_CONTENT_WIDTH.roundToPx()
        val contentWidth = minOf(width, maxContentPx)
        val mainLeftWidth = contentWidth / 2
        val inset = gutter.roundToPx().coerceAtMost(mainLeftWidth / 2)
        val cornerInset = (if (compact) 16.dp else 24.dp).roundToPx().coerceAtMost(width / 4)
        val leftContentWidth = (mainLeftWidth - inset * 2).coerceAtLeast(0)
        val stackGap = (if (compact) 10.dp else 22.dp).roundToPx()
        val controlGap = (if (compact) 4.dp else 10.dp).roundToPx()
        val bottomGap = if (appleLiquidGlassChrome) 0 else (if (compact) 8.dp else 16.dp).roundToPx()
        val maxArtPx = CENTERED_MAX_ART_SIZE.roundToPx()
        val minControlsWidthPx = CENTERED_MIN_CONTROLS_WIDTH.roundToPx()

        val desktopGlass = PlayerPlatform.host.mobileTextChrome
        val bottomLeft = if (appleLiquidGlassChrome) null else subcompose(CenteredSlot.BottomLeft) {
            Box(Modifier.testTag("centered-bottom-left")) {
                if (lyricsEnabled) {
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
            }
        }.single().measure(Constraints(maxWidth = mainLeftWidth, maxHeight = height))

        val bottomRight = if (appleLiquidGlassChrome) null else subcompose(CenteredSlot.BottomRight) {
            Row(
                modifier = Modifier.testTag("centered-bottom-right"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
            }
        }.single().measure(Constraints(maxWidth = contentWidth - mainLeftWidth, maxHeight = height))

        val bottomBarHeight = if (appleLiquidGlassChrome) 0 else maxOf(bottomLeft?.height ?: 0, bottomRight?.height ?: 0)
        val stackAreaHeight = (height - bottomBarHeight - bottomGap).coerceAtLeast(0)
        val reservedControlsPx = (if (compact) 204.dp else 238.dp).roundToPx()
        val prelimArtSize = minOf(
            leftContentWidth,
            (stackAreaHeight - reservedControlsPx - stackGap).coerceAtLeast(0),
            maxArtPx,
        )
        val prelimStackWidth = maxOf(prelimArtSize, minOf(leftContentWidth, minControlsWidthPx))

        val controls = subcompose(CenteredSlot.Controls) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("centered-stack-controls"),
            ) {
                header(pane != PlayerPane.Queue)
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
                transport()
            }
        }.single().measure(
            Constraints(
                minWidth = prelimStackWidth,
                maxWidth = prelimStackWidth,
                maxHeight = stackAreaHeight,
            ),
        )

        val geometry = centeredLandscapeGeometry(
            width = width,
            height = height,
            inset = inset,
            controlsHeight = controls.height,
            reservedControlsHeight = reservedControlsPx,
            bottomBarHeight = bottomBarHeight,
            stackGap = stackGap,
            bottomGap = bottomGap,
            maxContentWidth = maxContentPx,
            maxArtSize = maxArtPx,
            minControlsWidth = minControlsWidthPx,
        )

        val art = subcompose(CenteredSlot.Artwork) {
            Box(Modifier.testTag("landscape-artwork")) { artwork(Modifier.fillMaxSize()) }
        }.single().measure(Constraints.fixed(geometry.artworkSize, geometry.artworkSize))

        val rightWidth = (geometry.rightPaneWidth + inset * 2).coerceAtLeast(0)
        val stackBottom = geometry.stackTop + art.height + stackGap + controls.height
        val paneTopPadding = geometry.stackTop.toDp()
        val paneBottomPadding = (height - stackBottom).coerceAtLeast(bottomBarHeight + bottomGap).toDp()
        val rightPane = subcompose(CenteredSlot.Panes) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .vibrantDiscChrome(
                        pane == PlayerPane.Lyrics && desktopVibrantChromeEnabled(LocalPlayerChrome.current),
                    ),
            ) {
                AnimatedContent(
                    targetState = pane,
                    transitionSpec = {
                        when {
                            reduceMotion -> EnterTransition.None togetherWith ExitTransition.None
                            targetState == PlayerPane.Lyrics -> fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                            else -> fadeIn(tween(180, delayMillis = 180)) togetherWith fadeOut(tween(100))
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "centeredSidePane",
                ) { shown ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(
                                start = inset.toDp(),
                                end = inset.toDp(),
                                top = paneTopPadding,
                                bottom = paneBottomPadding,
                            ),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        Box(
                            Modifier
                                .widthIn(max = CENTERED_LYRICS_MAX_WIDTH)
                                .fillMaxSize()
                                .testTag(if (shown == PlayerPane.Lyrics) "landscape-lyrics-body" else "landscape-other-pane")
                                .then(if (shown == PlayerPane.Main) Modifier.clearAndSetSemantics {} else Modifier)
                                .then(
                                    if (shown == PlayerPane.Lyrics) {
                                        Modifier.landscapeLyricEdges(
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
        }.single().measure(Constraints.fixed(rightWidth, height))

        val volumePopup = if (appleLiquidGlassChrome) null else subcompose(CenteredSlot.VolumePopup) {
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

        val stackX = (geometry.centeredStackX + (geometry.leftStackX - geometry.centeredStackX) * paneFraction).roundToInt()

        layout(width, height) {
            art.placeRelative(stackX + (geometry.stackWidth - art.width) / 2, geometry.stackTop)
            controls.placeRelative(
                stackX + (geometry.stackWidth - controls.width) / 2,
                geometry.stackTop + art.height + stackGap,
            )
            if (pane != PlayerPane.Main || paneFraction > 0f) {
                rightPane.placeRelative(geometry.rightPaneContainerLeft, 0)
            }
            bottomLeft?.placeRelative(cornerInset, geometry.bottomBarTop)
            bottomRight?.placeRelative(
                (width - cornerInset - bottomRight.width).coerceAtLeast(0),
                geometry.bottomBarTop,
            )
            if (volume != null && volumeOpen && volumePopup != null && volumePopup.width > 0) {
                val popupGap = 10.dp.roundToPx()
                volumePopup.placeRelative(
                    (width - cornerInset - volumePopup.width).coerceAtLeast(cornerInset),
                    (geometry.bottomBarTop - volumePopup.height - popupGap).coerceAtLeast(0),
                )
            }
        }
    }
}
