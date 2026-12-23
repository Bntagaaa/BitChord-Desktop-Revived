package com.music.bitchord.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bitchord.desktopapp.generated.resources.*
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.desktop.backdrop.backdrops.layerBackdrop
import com.music.bitchord.desktop.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.desktop.backdrop.isRuntimeShaderSupported
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.cursor.IconButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.cursor.handCursor
import com.music.bitchord.ui.graphics.toImageBitmap
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.CanvasArtworkPlayer
import com.music.bitchord.ui.player.CanvasContentMode
import com.music.bitchord.ui.player.FullArtworkBlurBackdrop
import com.music.bitchord.ui.player.playerGlassCircle
import com.music.bitchord.ui.player.rememberAudioOutputGlyph
import com.music.bitchord.ui.player.rememberFloatingLyricsClock
import com.music.bitchord.ui.player.rememberFullArtworkBlurImage
import java.awt.MouseInfo
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource

private val PipAccent = Color(0xFFFA2D48)
private val PipCardRadius = 26.dp
private val PipCompactRadius = 22.dp
private val PipDrawerSurface = Color(0xEE14161C)

private fun pipAccentColor(): Color =
    if (DesktopTheme.useSystemAccent && DesktopTheme.systemAccent != null) DesktopTheme.palette.accent
    else Color.White

private fun pipOnAccentColor(accent: Color): Color =
    if (accent.luminance() > 0.55f) Color(0xFF14161A) else Color.White

private enum class PipPopover { NONE, VOLUME, OUTPUT, MORE }

@Composable
internal fun DesktopPipUi(
    state: DesktopPipState,
    position: PlaybackPosition,
    preferences: DesktopPipPreferences,
    reduceBlur: Boolean,
    reduceAnimation: Boolean,
    onRestore: () -> Unit,
    onClose: () -> Unit,
    onPin: () -> Unit,
    onLyrics: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    pinSupported: Boolean = true,
    activeDrawer: DesktopPipDrawer = when {
        preferences.compact -> DesktopPipDrawer.NONE
        preferences.lyrics -> DesktopPipDrawer.LYRICS
        else -> DesktopPipDrawer.NONE
    },
    onQueue: () -> Unit = {},
    onToggleCompact: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onToggleAutoplay: () -> Unit = {},
    onToggleAutomix: () -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onToggleLike: () -> Unit = {},
    onJumpToQueue: (Int) -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit = {},
    onClearUpcoming: () -> Unit = {},
    onDragWindow: ((Int, Int) -> Unit)? = null,
    nativeWindow: java.awt.Window? = null,
) {
    var popover by remember { mutableStateOf(PipPopover.NONE) }
    var lastNonZeroVolume by remember { mutableStateOf(if (state.volume > 0.01f) state.volume else 0.76f) }
    if (state.volume > 0.01f) {
        SideEffect { lastNonZeroVolume = state.volume }
    }
    val cornerRadius = if (preferences.compact) PipCompactRadius else PipCardRadius
    val cardShape = RoundedCornerShape(cornerRadius)
    val art = rememberPipArtwork(state.song?.thumbnailUrl)
    val drawerOpen = !preferences.compact && activeDrawer != DesktopPipDrawer.NONE
    val allowBlur = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.APP_CHROME)
    val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val useLiveGlass = !reduceBlur && allowBlur && liquidGlassEnabled && isRuntimeShaderSupported()
    val pipBackdrop = rememberLayerBackdrop()

    CompositionLocalProvider(
        LocalContentColor provides Color.White,
        LocalMinimumInteractiveComponentSize provides 0.dp,
        LocalDesktopBackdrop provides if (useLiveGlass) pipBackdrop else null,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(Color(0xFF16181E))
                .border(1.dp, Color.White.copy(alpha = 0.22f), cardShape)
                .testTag("pip-root"),
        ) {
            val totalHeight = maxHeight
            val topCardHeight = when {
                preferences.compact -> totalHeight
                drawerOpen -> (totalHeight - DesktopPipGeometry.DRAWER_HEIGHT.dp).coerceAtLeast(240.dp)
                else -> totalHeight
            }

            if (preferences.compact) {
                PipCompactCard(
                    state = state,
                    position = position,
                    art = art,
                    reduceBlur = reduceBlur,
                    reduceAnimation = reduceAnimation,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onSeek = onSeek,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    onMore = { popover = if (popover == PipPopover.MORE) PipPopover.NONE else PipPopover.MORE },
                    onClose = onClose,
                    onDragWindow = onDragWindow,
                    nativeWindow = nativeWindow,
                )
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(topCardHeight)
                            .clip(
                                if (drawerOpen) RoundedCornerShape(topStart = PipCardRadius, topEnd = PipCardRadius)
                                else cardShape,
                            )
                            .testTag("pip-cover"),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (useLiveGlass) Modifier.layerBackdrop(pipBackdrop) else Modifier),
                        ) {
                            PipArtworkBackdrop(
                                url = state.song?.thumbnailUrl,
                                art = art,
                                song = state.song,
                                playing = state.playing,
                                reduceBlur = reduceBlur,
                                reduceAnimation = reduceAnimation,
                            )
                            // Legibility scrim: subtle top vignette + smooth dark fade at the bottom
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = 0.28f),
                                        0.28f to Color.Transparent,
                                        0.52f to Color.Black.copy(alpha = 0.36f),
                                        0.76f to Color.Black.copy(alpha = 0.68f),
                                        1f to Color.Black.copy(alpha = 0.86f),
                                    ),
                                ),
                            )
                        }

                        // Top bar: Left (Restore + Pin), Right (Liquid Glass Pill + 1 single Close button). NO min/max!
                        PipTopBar(
                            pinned = preferences.pinned,
                            pinSupported = pinSupported,
                            lyricsActive = activeDrawer == DesktopPipDrawer.LYRICS,
                            queueActive = activeDrawer == DesktopPipDrawer.QUEUE,
                            outputActive = popover == PipPopover.OUTPUT,
                            volumeActive = popover == PipPopover.VOLUME,
                            onRestore = onRestore,
                            onPin = onPin,
                            onLyrics = {
                                popover = PipPopover.NONE
                                onLyrics()
                            },
                            onQueue = {
                                popover = PipPopover.NONE
                                onQueue()
                            },
                            onOutput = { popover = if (popover == PipPopover.OUTPUT) PipPopover.NONE else PipPopover.OUTPUT },
                            onVolume = { popover = if (popover == PipPopover.VOLUME) PipPopover.NONE else PipPopover.VOLUME },
                            onClose = onClose,
                            onDragWindow = onDragWindow,
                            nativeWindow = nativeWindow,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )

                        // Bottom Controls Overlay
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            PipMetadataRow(
                                state = state,
                                reduceAnimation = reduceAnimation,
                                onToggleLike = onToggleLike,
                                onMore = { popover = if (popover == PipPopover.MORE) PipPopover.NONE else PipPopover.MORE },
                            )
                            PipProgressBar(state = state, position = position, onSeek = onSeek)
                            PipTransportRow(
                                state = state,
                                onToggleShuffle = onToggleShuffle,
                                onPrevious = onPrevious,
                                onPlayPause = onPlayPause,
                                onNext = onNext,
                                onCycleRepeat = onCycleRepeat,
                            )
                        }
                    }

                    // Bottom-attached drawer (Lyrics or Queue)
                    if (drawerOpen) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(PipDrawerSurface)
                                .border(
                                    width = 0.5.dp,
                                    color = Color.White.copy(alpha = 0.10f),
                                    shape = RoundedCornerShape(bottomStart = PipCardRadius, bottomEnd = PipCardRadius),
                                ),
                        ) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.12f),
                                thickness = 0.5.dp,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                            when (activeDrawer) {
                                DesktopPipDrawer.LYRICS -> PipLyricsDrawer(
                                    state = state,
                                    position = position,
                                    reduceAnimation = reduceAnimation,
                                    onSeek = onSeek,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                DesktopPipDrawer.QUEUE -> PipQueueDrawer(
                                    state = state,
                                    onToggleAutoplay = onToggleAutoplay,
                                    onToggleAutomix = onToggleAutomix,
                                    onJumpToQueue = onJumpToQueue,
                                    onRemoveFromQueue = onRemoveFromQueue,
                                    onClearUpcoming = onClearUpcoming,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                DesktopPipDrawer.NONE -> Unit
                            }
                        }
                    }
                }
            }

            // Dismiss backdrop for inline popovers
            if (popover != PipPopover.NONE) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            popover = PipPopover.NONE
                        },
                )
            }

            // Inline Popovers
            when (popover) {
                PipPopover.VOLUME -> PipVolumePopover(
                    volume = state.volume,
                    onVolumeChange = onVolumeChange,
                    onToggleMute = {
                        onVolumeChange(if (state.volume > 0.001f) 0f else lastNonZeroVolume)
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 50.dp, end = 12.dp)
                        .testTag("pip-volume-popover"),
                )
                PipPopover.OUTPUT -> PipOutputPopover(
                    onOpenSettings = {
                        popover = PipPopover.NONE
                        onRestore()
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 50.dp, end = 12.dp)
                        .testTag("pip-output-popover"),
                )
                PipPopover.MORE -> PipMoreMenuPopover(
                    compact = preferences.compact,
                    pinned = preferences.pinned,
                    pinSupported = pinSupported,
                    liked = state.isLiked,
                    canCopyLink = state.song != null,
                    onToggleCompact = {
                        popover = PipPopover.NONE
                        onToggleCompact()
                    },
                    onTogglePin = {
                        popover = PipPopover.NONE
                        onPin()
                    },
                    onRestore = {
                        popover = PipPopover.NONE
                        onRestore()
                    },
                    onToggleLike = {
                        popover = PipPopover.NONE
                        onToggleLike()
                    },
                    onCopyLink = {
                        popover = PipPopover.NONE
                        state.song?.videoId?.takeIf { it.isNotBlank() }?.let { id ->
                            runCatching {
                                Toolkit.getDefaultToolkit().systemClipboard
                                    .setContents(StringSelection("https://music.youtube.com/watch?v=$id"), null)
                            }
                        }
                    },
                    onClose = {
                        popover = PipPopover.NONE
                        onClose()
                    },
                    modifier = Modifier
                        .align(if (preferences.compact) Alignment.TopEnd else Alignment.BottomEnd)
                        .padding(
                            top = if (preferences.compact) 52.dp else 0.dp,
                            bottom = if (preferences.compact) 0.dp else (if (drawerOpen) totalHeight - topCardHeight + 116.dp else 116.dp),
                            end = 12.dp,
                        ),
                )
                PipPopover.NONE -> Unit
            }
        }
    }
}

@Composable
private fun PipTopBar(
    pinned: Boolean,
    pinSupported: Boolean,
    lyricsActive: Boolean,
    queueActive: Boolean,
    outputActive: Boolean,
    volumeActive: Boolean,
    onRestore: () -> Unit,
    onPin: () -> Unit,
    onLyrics: () -> Unit,
    onQueue: () -> Unit,
    onOutput: () -> Unit,
    onVolume: () -> Unit,
    onClose: () -> Unit,
    onDragWindow: ((Int, Int) -> Unit)?,
    nativeWindow: java.awt.Window?,
    modifier: Modifier = Modifier,
) {
    var lastPointerX by remember { mutableStateOf(0) }
    var lastPointerY by remember { mutableStateOf(0) }
    val dragModifier = if (onDragWindow != null) {
        Modifier.pointerInput(nativeWindow, onDragWindow) {
            detectDragGestures(
                onDragStart = {
                    val info = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                    if (info != null) {
                        lastPointerX = info.x
                        lastPointerY = info.y
                    }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val info = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                    if (info != null) {
                        val dx = info.x - lastPointerX
                        val dy = info.y - lastPointerY
                        lastPointerX = info.x
                        lastPointerY = info.y
                        if (dx != 0 || dy != 0) onDragWindow(dx, dy)
                    } else {
                        onDragWindow(dragAmount.x.roundToInt(), dragAmount.y.roundToInt())
                    }
                },
            )
        }
    } else Modifier

    Box(modifier = modifier.fillMaxWidth()) {
        if (onDragWindow != null) {
            Box(modifier = Modifier.matchParentSize().then(dragModifier))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PipGlassCircleButton(
                    label = "Return to main window",
                    icon = DesktopIcons.Navigation.OpenInNew,
                    onClick = onRestore,
                )
                PipGlassCircleButton(
                    label = if (pinned) "Disable always on top" else "Always on top",
                    painter = painterResource(if (pinned) Res.drawable.pip_pin_fill else Res.drawable.pip_pin),
                    onClick = onPin,
                    selected = pinned,
                    enabled = pinSupported,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                // Liquid Glass Pill (Lyrics, Queue, Output/Connect, Volume)
                Row(
                    modifier = Modifier
                        .desktopPipLiquidGlass(CircleShape)
                        .padding(horizontal = 3.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    PipPillIconButton(
                        label = if (lyricsActive) "Hide lyrics" else "Show lyrics",
                        painter = painterResource(if (lyricsActive) Res.drawable.pip_lyrics_fill else Res.drawable.pip_lyrics),
                        active = lyricsActive,
                        onClick = onLyrics,
                    )
                    PipPillIconButton(
                        label = if (queueActive) "Hide queue" else "Show queue",
                        painter = painterResource(if (queueActive) Res.drawable.pip_queue_fill else Res.drawable.pip_queue),
                        active = queueActive,
                        onClick = onQueue,
                    )
                    PipPillIconButton(
                        label = "Audio output",
                        painter = painterResource(if (outputActive) Res.drawable.pip_output_fill else Res.drawable.pip_output),
                        active = outputActive,
                        onClick = onOutput,
                    )
                    PipPillIconButton(
                        label = "Volume",
                        painter = painterResource(if (volumeActive) Res.drawable.pip_volume_fill else Res.drawable.pip_volume),
                        active = volumeActive,
                        onClick = onVolume,
                    )
                }

                // Single Close button on top-right (NO minimize, NO maximize)
                PipGlassCircleButton(
                    label = "Close picture in picture",
                    icon = DesktopIcons.Actions.Close,
                    onClick = onClose,
                    isClose = true,
                )
            }
        }
    }
}

@Composable
private fun PipCompactCard(
    state: DesktopPipState,
    position: PlaybackPosition,
    art: ImageBitmap?,
    reduceBlur: Boolean,
    reduceAnimation: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onMore: () -> Unit,
    onClose: () -> Unit,
    onDragWindow: ((Int, Int) -> Unit)?,
    nativeWindow: java.awt.Window?,
) {
    var lastPointerX by remember { mutableStateOf(0) }
    var lastPointerY by remember { mutableStateOf(0) }
    val dragModifier = if (onDragWindow != null) {
        Modifier.pointerInput(nativeWindow, onDragWindow) {
            detectDragGestures(
                onDragStart = {
                    val info = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                    if (info != null) { lastPointerX = info.x; lastPointerY = info.y }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val info = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                    if (info != null) {
                        val dx = info.x - lastPointerX
                        val dy = info.y - lastPointerY
                        lastPointerX = info.x
                        lastPointerY = info.y
                        if (dx != 0 || dy != 0) onDragWindow(dx, dy)
                    } else {
                        onDragWindow(dragAmount.x.roundToInt(), dragAmount.y.roundToInt())
                    }
                },
            )
        }
    } else Modifier

    Box(Modifier.fillMaxSize().background(Color(0xFF1A1C24))) {
        PipBackgroundOnly(state.song?.thumbnailUrl, art, reduceBlur, reduceAnimation)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.56f)))
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().then(dragModifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .testTag("pip-cover"),
                ) {
                    if (art != null) {
                        Image(
                            BitmapPainter(art),
                            "Current artwork",
                            Modifier.fillMaxSize().testTag("pip-artwork"),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        state.song?.title ?: "Nothing playing",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("pip-title"),
                    )
                    Text(
                        pipSubtitle(state.song),
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                state.qualityBadgeLabel()?.let { badge ->
                    Text(
                        badge,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                PipGlassCircleButton(
                    label = "More options",
                    painter = painterResource(Res.drawable.album_more),
                    onClick = onMore,
                    size = 26.dp,
                )
                PipGlassCircleButton("Close picture in picture", DesktopIcons.Actions.Close, onClose, size = 26.dp, isClose = true)
            }

            PipProgressBar(state = state, position = position, onSeek = onSeek, compact = true)
            PipTransportRow(
                state = state,
                onToggleShuffle = onToggleShuffle,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onCycleRepeat = onCycleRepeat,
                compact = true,
            )
        }
    }
}

@Composable
private fun PipArtworkBackdrop(
    url: String?,
    art: ImageBitmap?,
    song: Song?,
    playing: Boolean,
    reduceBlur: Boolean,
    reduceAnimation: Boolean,
) {
    val prepared = if (!reduceBlur) rememberFullArtworkBlurImage(url, CARD_ART_PX, prepare = art != null, bitmapOverride = art) else art
    val animatedCanvasEnabled by DesktopPlayerSettings.animatedCanvas.collectAsState()
    val motionCanvas by produceState<CanvasArtwork?>(
        initialValue = if (animatedCanvasEnabled && !reduceAnimation && song != null && !song.isVideo) {
            DesktopPlayerHost.cachedCanvas(song)
        } else {
            null
        },
        key1 = song?.videoId,
        key2 = animatedCanvasEnabled,
        key3 = reduceAnimation,
    ) {
        if (!animatedCanvasEnabled || reduceAnimation || song == null || song.isVideo) {
            value = null
            return@produceState
        }
        value = DesktopPlayerHost.cachedCanvas(song) ?: DesktopPlayerHost.canvasFor(song)
    }

    PipBackgroundOnly(url, prepared, reduceBlur, reduceAnimation)
    if (art != null) {
        Image(
            painter = BitmapPainter(art),
            contentDescription = "Current artwork",
            modifier = Modifier.fillMaxSize().testTag("pip-artwork"),
            contentScale = ContentScale.Crop,
        )
    }
    val activeCanvas = motionCanvas
    if (song?.isVideo == true) {
        DesktopMusicVideoSurface(
            song.videoId,
            fit = false,
            onRendered = {},
            modifier = Modifier.fillMaxSize(),
            showFailure = false,
        )
    } else if (activeCanvas != null && song != null) {
        CanvasArtworkPlayer(
            canvas = activeCanvas,
            isPlaying = playing,
            contentMode = CanvasContentMode.CROP,
            frameCapturePx = 0,
            playbackIdentity = song.videoId,
            modifier = Modifier.fillMaxSize(),
        )
    } else if (song != null) {
        DesktopAutoMixOverlay(
            song,
            Modifier.fillMaxSize(),
            CARD_ART_PX,
            mini = true,
            contentScale = ContentScale.Crop,
        )
    }
    if (!reduceBlur && prepared != null) {
        Image(
            painter = BitmapPainter(prepared),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.40f to Color.Transparent,
                            0.62f to Color.Black.copy(alpha = 0.72f),
                            0.86f to Color.Black,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        )
    }
}

@Composable
private fun PipBackgroundOnly(url: String?, prepared: ImageBitmap?, reduceBlur: Boolean, reduceAnimation: Boolean) {
    var previous by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(reduceBlur) { previous = null }
    if (prepared != null || url == null) SideEffect { previous = prepared }
    val image = prepared ?: previous.takeUnless { reduceBlur }
    Crossfade(
        targetState = image,
        animationSpec = tween(if (reduceAnimation || reduceBlur) 0 else 260),
        modifier = Modifier
            .fillMaxSize()
            .testTag(if (reduceBlur) "pip-background-sharp" else "pip-background-prepared"),
        label = "pip artwork",
    ) { bitmap ->
        FullArtworkBlurBackdrop(
            bitmap,
            Modifier.testTag(if (bitmap != null) "pip-background-image" else "pip-background-empty"),
        )
    }
}

@Composable
private fun PipMetadataRow(
    state: DesktopPipState,
    reduceAnimation: Boolean,
    onToggleLike: () -> Unit,
    onMore: () -> Unit,
) {
    val marqueeModifier = if (!reduceAnimation) {
        Modifier.basicMarquee(
            iterations = Int.MAX_VALUE,
            initialDelayMillis = 1500,
            repeatDelayMillis = 2500,
            velocity = 30.dp,
        )
    } else {
        Modifier
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = state.song?.title ?: "Nothing playing",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.then(marqueeModifier).testTag("pip-title"),
            )
            Text(
                text = pipSubtitle(state.song),
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = marqueeModifier,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            PipSoftActionCircle(
                label = if (state.isLiked) "Remove from favourites" else "Favourite",
                icon = if (state.isLiked) DesktopIcons.Player.LikeFilled else DesktopIcons.Player.Like,
                active = state.isLiked,
                enabled = state.song != null && state.canLike,
                onClick = onToggleLike,
                testTag = "pip-like",
            )
            PipSoftActionCircle(
                label = "More options",
                painter = painterResource(Res.drawable.album_more),
                active = false,
                enabled = true,
                onClick = onMore,
                testTag = "pip-more",
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PipProgressBar(
    state: DesktopPipState,
    position: PlaybackPosition,
    onSeek: (Long) -> Unit,
    compact: Boolean = false,
) {
    var drag by remember(state.song?.videoId) { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0L)
    val value = drag ?: if (duration > 0L) (position.positionMs.toDouble() / duration).toFloat().coerceIn(0f, 1f) else 0f
    val elapsedMs = (value * duration).toLong()
    val remainingMs = (duration - elapsedMs).coerceAtLeast(0L)
    val currentTrack by rememberUpdatedState(state.song?.videoId)
    val gestureTrack = state.song?.videoId

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
        key(gestureTrack) {
            PipTrackSlider(
                value = value,
                enabled = duration > 0L && !state.controlsLocked,
                thumbSize = if (compact) 10.dp else 14.dp,
                trackHeight = if (compact) 4.dp else 6.dp,
                inactiveColor = Color.White.copy(alpha = 0.20f),
                activeColor = Color.White.copy(alpha = if (state.controlsLocked) 0.35f else 0.62f),
                onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.takeIf { currentTrack == gestureTrack && !state.controlsLocked }?.let {
                        onSeek((it * duration).toLong())
                    }
                    drag = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 16.dp else 20.dp)
                    .handCursor(duration > 0L && !state.controlsLocked)
                    .testTag("pip-seek"),
            )
        }
        val timeStyle = TextStyle(
            fontSize = 11.sp,
            fontFeatureSettings = "tnum",
            color = Color.White.copy(alpha = 0.68f),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(pipTime(elapsedMs), style = timeStyle)
            state.qualityBadge()?.takeIf { !compact }?.let { badge ->
                val badgeDrawable = when (badge) {
                    DesktopPipQualityBadge.DOLBY_ATMOS -> Res.drawable.pip_badge_dolby_atmos
                    DesktopPipQualityBadge.HI_RES_LOSSLESS -> Res.drawable.pip_badge_hi_res_lossless
                    DesktopPipQualityBadge.LOSSLESS -> Res.drawable.pip_badge_lossless
                }
                Image(
                    painter = painterResource(badgeDrawable),
                    contentDescription = state.qualityBadgeLabel(),
                    colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.78f)),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(13.dp).testTag("pip-quality-badge"),
                )
            }
            Text("−${pipTime(remainingMs)}", style = timeStyle)
        }
    }
}

@Composable
private fun PipTransportRow(
    state: DesktopPipState,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    compact: Boolean = false,
) {
    val locked = state.controlsLocked
    val secondarySize = if (compact) 30.dp else 40.dp
    val mainSize = if (compact) 36.dp else 48.dp
    val repeatActive = state.repeatMode == "ALL" || state.repeatMode == "ONE"

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(
            onClick = onToggleShuffle,
            enabled = !locked,
            modifier = Modifier.size(secondarySize).testTag("pip-shuffle"),
        ) {
            Icon(
                DesktopIcons.Player.Shuffle,
                contentDescription = "Shuffle",
                tint = when {
                    locked -> Color.White.copy(alpha = 0.28f)
                    state.shuffle -> pipAccentColor()
                    else -> Color.White.copy(alpha = 0.58f)
                },
                modifier = Modifier.size(if (compact) 16.dp else 22.dp),
            )
        }
        IconButton(
            onClick = onPrevious,
            enabled = state.previous && !locked,
            modifier = Modifier.size(secondarySize).testTag("pip-previous"),
        ) {
            Icon(
                painterResource(Res.drawable.player_transport_previous),
                contentDescription = "Previous",
                tint = Color.White.copy(alpha = if (state.previous && !locked) 1f else 0.3f),
                modifier = Modifier.size(if (compact) 20.dp else 30.dp),
            )
        }
        IconButton(
            onClick = onPlayPause,
            enabled = state.song != null && !locked,
            modifier = Modifier
                .size(mainSize)
                .handCursor(state.song != null && !locked)
                .testTag("pip-play"),
        ) {
            if (state.loading || (state.playing && state.buffering)) {
                CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            } else {
                Icon(
                    painterResource(
                        if (state.playing) Res.drawable.player_transport_pause else Res.drawable.player_transport_play,
                    ),
                    contentDescription = if (state.playing) "Pause" else "Play",
                    tint = Color.White.copy(alpha = if (state.song != null && !locked) 1f else 0.35f),
                    modifier = Modifier.size(if (compact) 24.dp else 36.dp),
                )
            }
        }
        IconButton(
            onClick = onNext,
            enabled = state.next && !locked,
            modifier = Modifier.size(secondarySize).testTag("pip-next"),
        ) {
            Icon(
                painterResource(Res.drawable.player_transport_next),
                contentDescription = "Next",
                tint = Color.White.copy(alpha = if (state.next && !locked) 1f else 0.3f),
                modifier = Modifier.size(if (compact) 20.dp else 30.dp),
            )
        }
        IconButton(
            onClick = onCycleRepeat,
            enabled = !locked,
            modifier = Modifier.size(secondarySize).testTag("pip-repeat"),
        ) {
            Icon(
                if (state.repeatMode == "ONE") DesktopIcons.Player.RepeatOne else DesktopIcons.Player.Repeat,
                contentDescription = "Repeat",
                tint = when {
                    locked -> Color.White.copy(alpha = 0.28f)
                    repeatActive -> pipAccentColor()
                    else -> Color.White.copy(alpha = 0.58f)
                },
                modifier = Modifier.size(if (compact) 16.dp else 22.dp),
            )
        }
    }
}

@Composable
private fun PipLyricsDrawer(
    state: DesktopPipState,
    position: PlaybackPosition,
    reduceAnimation: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines = state.currentLyrics()
    val label = when {
        state.song == null -> "Your lyrics appear here"
        state.lyricsTrack != state.song.videoId || state.lyricsLoading -> "Finding lyrics…"
        lines.isNullOrEmpty() -> state.lyricsError ?: "Lyrics unavailable"
        else -> null
    }

    Box(modifier = modifier.testTag("pip-lyrics"), contentAlignment = Alignment.CenterStart) {
        if (label != null) {
            Text(
                label,
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (lines != null && lines.none { it.timeMs > 0 }) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(lines) { line ->
                    Text(line.text, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.85f))
                }
            }
        } else if (lines != null) {
            val visibleLines = remember(lines) { lines.filterNot { it.isGap } }
            val clock = rememberFloatingLyricsClock(state.song!!.videoId, position, state.playing && !state.buffering, visible = true)
            val activeIndex by remember(visibleLines, clock) {
                derivedStateOf { visibleLines.indexOfLast { it.timeMs <= clock.longValue } }
            }
            val listState = rememberLazyListState()
            LaunchedEffect(activeIndex) {
                val target = (activeIndex - 1).coerceAtLeast(0)
                if (reduceAnimation) listState.scrollToItem(target)
                else listState.animateScrollToItem(target)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().animateContentSize(tween(if (reduceAnimation) 0 else 180)),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (activeIndex < 0) {
                    item(key = "intro") {
                        Text(
                            "Intro",
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.testTag("pip-active-lyric"),
                        )
                    }
                }
                itemsIndexed(visibleLines, key = { index, line -> "$index-${line.timeMs}" }) { index, line ->
                    val isActive = index == activeIndex
                    val isNear = kotlin.math.abs(index - activeIndex) == 1
                    Text(
                        text = line.text,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(
                            alpha = when {
                                isActive -> 1f
                                isNear -> 0.44f
                                else -> 0.28f
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.controlsLocked && line.timeMs >= 0L) {
                                onSeek(line.timeMs)
                            }
                            .let { mod -> if (isActive) mod.testTag("pip-active-lyric") else mod },
                    )
                }
            }
        }
    }
}

@Composable
private fun PipQueueDrawer(
    state: DesktopPipState,
    onToggleAutoplay: () -> Unit,
    onToggleAutomix: () -> Unit,
    onJumpToQueue: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onClearUpcoming: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val upcoming = if (state.queueIndex in state.queueSongs.indices) {
        state.queueSongs.drop(state.queueIndex + 1).mapIndexed { offset, song ->
            (state.queueIndex + 1 + offset) to song
        }
    } else {
        emptyList()
    }
    val history = state.historySongs.filterNot { it.videoId == state.song?.videoId }.take(12)

    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 12.dp).testTag("pip-queue-drawer"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PipQueueTogglePill(
                label = "AutoPlay",
                icon = DesktopIcons.Player.Autoplay,
                active = state.autoplay,
                onClick = onToggleAutoplay,
                modifier = Modifier.weight(1f),
            )
            PipQueueTogglePill(
                label = "AutoMix",
                icon = BitChordIcons.AutoMix,
                active = state.automix,
                onClick = onToggleAutomix,
                modifier = Modifier.weight(1f),
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "queue-header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Queue", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    if (upcoming.isNotEmpty() && !state.controlsLocked) {
                        Text(
                            "Clear",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = pipAccentColor(),
                            modifier = Modifier.clickable { onClearUpcoming() },
                        )
                    }
                }
            }
            if (upcoming.isEmpty()) {
                item(key = "queue-empty") {
                    Text(
                        "No upcoming songs",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
            } else {
                items(upcoming, key = { (idx, song) -> "up-$idx-${song.videoId}" }) { (index, song) ->
                    PipQueueRow(
                        song = song,
                        onClick = { if (!state.controlsLocked) onJumpToQueue(index) },
                        onRemove = if (!state.controlsLocked) ({ onRemoveFromQueue(index) }) else null,
                    )
                }
            }
            if (history.isNotEmpty()) {
                item(key = "history-header") {
                    Text(
                        "History",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
                    )
                }
                items(history, key = { "hist-${it.videoId}" }) { song ->
                    PipQueueRow(
                        song = song,
                        onClick = {
                            val idx = state.queueSongs.indexOfFirst { it.videoId == song.videoId }
                            if (idx >= 0 && !state.controlsLocked) onJumpToQueue(idx)
                        },
                        onRemove = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun PipQueueTogglePill(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = pipAccentColor()
    val contentTint = if (active) pipOnAccentColor(accent) else Color.White
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (active) accent else Color.White.copy(alpha = 0.12f))
            .border(1.dp, if (active) Color.Transparent else Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = contentTint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = contentTint)
    }
}

@Composable
private fun PipQueueRow(
    song: Song,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val thumb = rememberPipArtwork(song.thumbnailUrl)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            if (thumb != null) {
                Image(BitmapPainter(thumb), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(song.title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pipSubtitle(song), fontSize = 11.sp, color = Color.White.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(24.dp)) {
                Icon(DesktopIcons.Actions.Close, "Remove", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PipVolumePopover(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pct = (volume.coerceIn(0f, 1f) * 100f).roundToInt()
    Column(
        modifier = modifier
            .width(214.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xE61C1E26))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Volume", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.65f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onToggleMute, modifier = Modifier.size(24.dp)) {
                Icon(
                    if (volume <= 0.001f) DesktopIcons.Audio.VolumeOff else DesktopIcons.Audio.VolumeUp,
                    contentDescription = "Mute",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            PipTrackSlider(
                value = volume.coerceIn(0f, 1f),
                enabled = true,
                thumbSize = 12.dp,
                trackHeight = 4.dp,
                inactiveColor = Color.White.copy(alpha = 0.24f),
                activeColor = Color.White,
                onValueChange = onVolumeChange,
                onValueChangeFinished = {},
                modifier = Modifier.weight(1f).height(18.dp),
            )
            Text("$pct%", fontSize = 11.sp, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.width(32.dp))
        }
    }
}

@Composable
private fun PipOutputPopover(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeOutput by DesktopAudioOutputSettings.activeState.collectAsState()
    val currentMode by DesktopAudioOutputSettings.mode.collectAsState()
    Column(
        modifier = modifier
            .width(236.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xE61C1E26))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Output & Connect", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.65f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    activeOutput.deviceName.ifBlank { "System Audio Output" },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    currentMode.displayName(),
                    fontSize = 10.5.sp,
                    color = Color.White.copy(alpha = 0.62f),
                )
            }
            Icon(DesktopIcons.Actions.Check, null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
        }
        Text(
            "Manage devices in main window →",
            fontSize = 11.sp,
            color = if (DesktopTheme.useSystemAccent && DesktopTheme.systemAccent != null) DesktopTheme.palette.accent else Color.White.copy(alpha = 0.88f),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenSettings)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PipMoreMenuPopover(
    compact: Boolean,
    pinned: Boolean,
    pinSupported: Boolean,
    liked: Boolean,
    canCopyLink: Boolean,
    onToggleCompact: () -> Unit,
    onTogglePin: () -> Unit,
    onRestore: () -> Unit,
    onToggleLike: () -> Unit,
    onCopyLink: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(210.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xEB1C1E26))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PipMenuRow(if (compact) "Show Large Artwork" else "Hide Large Artwork", onClick = onToggleCompact)
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f), thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
        if (pinSupported) {
            PipMenuRow(if (pinned) "Disable Always on Top" else "Enable Always on Top", onClick = onTogglePin)
        }
        PipMenuRow("Return to Main Window", onClick = onRestore)
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f), thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
        PipMenuRow(if (liked) "Unfavourite" else "Favourite", onClick = onToggleLike)
        if (canCopyLink) {
            PipMenuRow("Copy Link", onClick = onCopyLink)
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f), thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
        PipMenuRow("Close Picture in Picture", tint = Color(0xFFFF6B7E), onClick = onClose)
    }
}

@Composable
private fun PipMenuRow(label: String, tint: Color = Color.White, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val accent = pipAccentColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (hovered) accent else Color.Transparent)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (hovered) pipOnAccentColor(accent) else tint,
        )
    }
}

@Composable
private fun PipTrackSlider(
    value: Float,
    enabled: Boolean,
    thumbSize: Dp,
    trackHeight: Dp,
    inactiveColor: Color,
    activeColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clamped = value.coerceIn(0f, 1f)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestEnabled by rememberUpdatedState(enabled)
    Canvas(
        modifier = modifier
            .semantics { if (!enabled) disabled() }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    latestOnChange((offset.x / w).coerceIn(0f, 1f))
                    latestOnFinished()
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = { if (latestEnabled) latestOnFinished() },
                    onDragCancel = { if (latestEnabled) latestOnFinished() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        latestOnChange((change.position.x / w).coerceIn(0f, 1f))
                    },
                )
            },
    ) {
        val cy = size.height / 2f
        val barH = trackHeight.toPx()
        val radiusPx = thumbSize.toPx() / 2f
        val thumbX = (radiusPx + (size.width - radiusPx * 2f) * clamped)
            .coerceIn(radiusPx, (size.width - radiusPx).coerceAtLeast(radiusPx))
        val corner = CornerRadius(barH / 2f)
        drawRoundRect(
            color = inactiveColor,
            topLeft = Offset(0f, cy - barH / 2f),
            size = Size(size.width, barH),
            cornerRadius = corner,
        )
        drawRoundRect(
            color = activeColor,
            topLeft = Offset(0f, cy - barH / 2f),
            size = Size(thumbX, barH),
            cornerRadius = corner,
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.22f),
            radius = radiusPx,
            center = Offset(thumbX, cy + 1f),
        )
        drawCircle(
            color = Color.White,
            radius = radiusPx,
            center = Offset(thumbX, cy),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PipGlassCircleButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
    isClose: Boolean = false,
    size: Dp = 30.dp,
) {
    PipGlassCircleButton(
        label = label,
        painter = rememberVectorPainter(icon),
        onClick = onClick,
        selected = selected,
        enabled = enabled,
        isClose = isClose,
        size = size,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PipGlassCircleButton(
    label: String,
    painter: Painter,
    onClick: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
    isClose: Boolean = false,
    size: Dp = 30.dp,
) {
    val isDark = DesktopTheme.isDark
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val knockoutColor = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF14161A).copy(alpha = 0.88f)
    val iconBaseColor = if (isDark) Color.White else Color(0xFF14161A)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        focusable = false,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .then(
                    when {
                        selected -> Modifier
                            .clip(CircleShape)
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawCircle(
                                    color = knockoutColor,
                                    blendMode = BlendMode.SrcOut,
                                )
                            }
                        isClose && hovered -> Modifier
                            .clip(CircleShape)
                            .background(PipAccent.copy(alpha = 0.92f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        else -> Modifier
                            .desktopPipLiquidGlass(CircleShape)
                            .then(
                                if (hovered) Modifier.background(
                                    if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f),
                                    CircleShape,
                                ) else Modifier,
                            )
                    },
                )
                .hoverable(interaction, enabled = enabled)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
                .testTag("pip-action-$label"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                contentDescription = label,
                tint = when {
                    !enabled -> iconBaseColor.copy(alpha = 0.30f)
                    isClose && hovered -> Color.White
                    selected || hovered -> iconBaseColor.copy(alpha = 0.98f)
                    else -> iconBaseColor.copy(alpha = 0.92f)
                },
                modifier = Modifier.size(if (size <= 26.dp) 13.dp else 15.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PipPillIconButton(
    label: String,
    painter: Painter,
    active: Boolean,
    onClick: () -> Unit,
) {
    val isDark = DesktopTheme.isDark
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val knockoutColor = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF14161A).copy(alpha = 0.88f)
    val iconBaseColor = if (isDark) Color.White else Color(0xFF14161A)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        focusable = false,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .then(
                    when {
                        active -> Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawCircle(
                                    color = knockoutColor,
                                    blendMode = BlendMode.SrcOut,
                                )
                            }
                        hovered -> Modifier.background(
                            if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f),
                        )
                        else -> Modifier
                    },
                )
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .testTag("pip-action-$label"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                contentDescription = label,
                tint = iconBaseColor.copy(alpha = if (active || hovered) 0.98f else 0.92f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PipSoftActionCircle(
    label: String,
    icon: ImageVector,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    PipSoftActionCircle(
        label = label,
        painter = rememberVectorPainter(icon),
        active = active,
        enabled = enabled,
        onClick = onClick,
        testTag = testTag,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PipSoftActionCircle(
    label: String,
    painter: Painter,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        focusable = false,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    if (hovered) Color.White.copy(alpha = 0.26f)
                    else Color.White.copy(alpha = 0.16f),
                )
                .border(0.8.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                .hoverable(interaction, enabled = enabled)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                contentDescription = label,
                tint = Color.White.copy(alpha = if (enabled) (if (active) 1f else 0.90f) else 0.35f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun rememberPipArtwork(url: String?): ImageBitmap? {
    val context = LocalPlatformContext.current
    return key(url) {
        val image by produceState<ImageBitmap?>(null, url) {
            if (url != null) {
                val request = ImageRequest.Builder(context).data(url.artworkAt(CARD_ART_PX)).size(512).build()
                val loaded = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                value = loaded?.image?.toImageBitmap()
            }
        }
        image
    }
}

private fun pipSubtitle(song: Song?): String {
    if (song == null) return "Choose a song in BitChord"
    val album = song.albumName?.takeIf { it.isNotBlank() }
    return if (album != null) "${song.artist} — $album" else song.artist
}

private fun pipTime(ms: Long) =
    "${ms.coerceAtLeast(0) / 60000}:${((ms.coerceAtLeast(0) / 1000) % 60).toString().padStart(2, '0')}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DesktopPipLauncher(
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = DesktopSecondary,
    iconSize: Dp = 18.dp,
    glass: Boolean = false,
    inPill: Boolean = false,
) {
    TooltipBox(
        TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text("Picture in picture") } },
        state = rememberTooltipState(),
        focusable = false,
    ) {
        if (inPill) {
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (hovered) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                    .hoverable(interactionSource, enabled = enabled)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    DesktopIcons.Window.PictureInPicture,
                    "Picture in picture",
                    tint = tint.copy(alpha = if (hovered) 0.98f else 0.92f),
                    modifier = Modifier.size(iconSize),
                )
            }
        } else if (glass) {
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            Box(
                Modifier
                    .size(34.dp)
                    .playerGlassCircle(hovered = hovered)
                    .hoverable(interactionSource, enabled = enabled)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    DesktopIcons.Window.PictureInPicture,
                    "Picture in picture",
                    tint = tint.copy(alpha = if (hovered) 0.98f else 0.90f),
                    modifier = Modifier.size(iconSize),
                )
            }
        } else {
            DesktopToolbarButton(onClick, enabled, size = 32.dp) {
                Icon(DesktopIcons.Window.PictureInPicture, "Picture in picture", tint = tint, modifier = Modifier.size(iconSize))
            }
        }
    }
}
