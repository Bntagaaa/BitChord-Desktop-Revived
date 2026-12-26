package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.cursor.toggleable
import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.bitchord_no_music
import bitchord.desktopapp.generated.resources.player_transport_next
import bitchord.desktopapp.generated.resources.player_transport_pause
import bitchord.desktopapp.generated.resources.player_transport_play
import bitchord.desktopapp.generated.resources.player_transport_previous
import bitchord.desktopapp.generated.resources.bin_volume_off
import com.music.bitchord.ui.components.VideoThumbnails
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.rememberPlayerScrub
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToLong

/** Extra desktop tools share the track's existing overflow, including at narrow widths. */
internal data class DesktopMiniPlayerMenuActions(
    val enabled: Boolean,
    val transportInMenu: Boolean,
    val panelsInMenu: Boolean,
    val secondaryInMenu: Boolean,
    val shuffle: Boolean,
    val repeatMode: DesktopRepeatMode,
    val sidePanel: DesktopSidePanel?,
    val onShuffleChange: (Boolean) -> Unit,
    val onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    val onOpenLyrics: () -> Unit,
    val onOpenQueue: () -> Unit,
    val onOpenPip: () -> Unit,
    val onOpenDetails: () -> Unit,
) {
    // Audio output is always a dedicated toolbar control, never overflow-only.
    val hasOverflow: Boolean get() = transportInMenu || panelsInMenu || secondaryInMenu
}

@Composable
internal fun DesktopMiniPlayer(
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    volume: Float,
    shuffle: Boolean,
    repeatMode: DesktopRepeatMode,
    sidePanel: DesktopSidePanel?,
    onExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChange: (Boolean) -> Unit,
    onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onOpenAudioOutput: (Rect) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenPip: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenDetails: () -> Unit,
    liked: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
    songMenu: (@Composable (DesktopMiniPlayerMenuActions) -> Unit)? = null,
    muted: Boolean = false,
    onToggleMute: () -> Unit = {},
    pipOpen: Boolean = false,
    audioOutputOpen: Boolean = false,
    morphProgress: () -> Float = { 0f },
    onBoundsChanged: ((Rect) -> Unit)? = null,
    hiddenBehindPlayer: Boolean = false,
    onSeek: ((Long) -> Unit)? = null,
    onOpenArtist: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    val foreground = DesktopForeground
    val dockSurface = if (!hiddenBehindPlayer && DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.FLOATING_PLAYER)) {
        Modifier.desktopBarGlass(shape, DesktopBlurArea.FLOATING_PLAYER)
    } else {
        Modifier
            .background(DesktopTheme.palette.floatingPlayerSurface, shape)
            .border(0.5.dp, DesktopBarEdge, shape)
    }
    Surface(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .then(
                if (onBoundsChanged != null) {
                    Modifier.onGloballyPositioned { coords ->
                        val bounds = coords.boundsInRoot()
                        if (!bounds.isEmpty) onBoundsChanged(bounds)
                    }
                } else Modifier,
            )
            .graphicsLayer {
                val p = morphProgress().coerceIn(0f, 1f)
                val fadeT = (p / 0.35f).coerceIn(0f, 1f)
                alpha = 1f - fadeT
                translationY = (-14).dp.toPx() * fadeT
                val liftScale = 1f + 0.025f * fadeT
                scaleX = liftScale
                scaleY = liftScale
            }
            // The shadow precedes clipping so it remains outside the capsule.
            .shadow(16.dp, shape, clip = false,
                ambientColor = Color.Black.copy(alpha = 0.22f),
                spotColor = Color.Black.copy(alpha = 0.30f))
            .clip(shape)
            .then(dockSurface)
            .background(Brush.verticalGradient(listOf(
                Color.White.copy(alpha = if (DesktopTheme.isDark) 0.045f else 0.32f),
                Color.Transparent,
                Color.Black.copy(alpha = if (DesktopTheme.isDark) 0.055f else 0.025f),
            )))
            .testTag("mini-player"),
        shape = shape,
        color = Color.Transparent,
        tonalElevation = 0.dp,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(58.dp)) {
            val compact = maxWidth < 640.dp
            val panelsInMenu = maxWidth < 440.dp
            val secondaryInMenu = maxWidth < 450.dp
            val showArtwork = maxWidth >= 380.dp && (song?.isVideo != true || maxWidth >= 480.dp)
            val transportSize = if (compact) 28.dp else 34.dp
            val toolSize = if (compact) 28.dp else 32.dp
            val menuActions = DesktopMiniPlayerMenuActions(
                enabled = song != null,
                transportInMenu = compact,
                panelsInMenu = panelsInMenu,
                secondaryInMenu = secondaryInMenu,
                shuffle = shuffle,
                repeatMode = repeatMode,
                sidePanel = sidePanel,
                onShuffleChange = onShuffleChange,
                onRepeatModeChange = onRepeatModeChange,
                onOpenLyrics = onOpenLyrics,
                onOpenQueue = onOpenQueue,
                onOpenPip = onOpenPip,
                onOpenDetails = onOpenDetails,
            )
            Row(
                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
                ) {
                    if (!compact) DesktopToolbarButton(onClick = { onShuffleChange(!shuffle) }, size = transportSize) {
                        Icon(DesktopIcons.Player.Shuffle, "Shuffle",
                            tint = miniPlayerActionTint(shuffle), modifier = Modifier.size(19.dp))
                    }
                    DesktopToolbarButton(onClick = onPrevious, enabled = previousEnabled, size = transportSize) {
                        Icon(painterResource(Res.drawable.player_transport_previous), "Previous",
                            tint = if (previousEnabled) foreground else foreground.copy(alpha = 0.4f),
                            modifier = Modifier.size(28.dp))
                    }
                    DesktopToolbarButton(onClick = onPlayPause, enabled = song != null, size = transportSize) {
                        if (isLoading) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = foreground, strokeWidth = 2.dp)
                        } else {
                            Icon(painterResource(if (isPlaying) Res.drawable.player_transport_pause else Res.drawable.player_transport_play),
                                if (isPlaying) "Pause" else "Play", tint = foreground, modifier = Modifier.size(32.dp))
                        }
                    }
                    DesktopToolbarButton(onClick = onNext, enabled = song != null, size = transportSize) {
                        Icon(painterResource(Res.drawable.player_transport_next), "Next", tint = foreground, modifier = Modifier.size(28.dp))
                    }
                    if (!compact) DesktopToolbarButton(onClick = { onRepeatModeChange(repeatMode.next()) }, size = transportSize) {
                        Icon(if (repeatMode == DesktopRepeatMode.ONE) DesktopIcons.Player.RepeatOne
                            else DesktopIcons.Player.Repeat, "Repeat ${repeatMode.label()}",
                            tint = miniPlayerActionTint(repeatMode != DesktopRepeatMode.OFF),
                            modifier = Modifier.size(19.dp))
                    }
                }
                Spacer(Modifier.width(if (compact) 8.dp else 14.dp))
                if (song == null) {
                    Spacer(Modifier.weight(1f))
                } else {
                    DesktopMiniPlayerTrack(
                        song = song,
                        position = position,
                        durationMs = durationMs,
                        onSeek = onSeek,
                        showArtwork = showArtwork,
                        hiddenBehindPlayer = hiddenBehindPlayer,
                        liked = liked,
                        onToggleLike = onToggleLike,
                        songMenu = songMenu,
                        menuActions = menuActions,
                        onExpand = onExpand,
                        onOpenArtist = onOpenArtist,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.width(8.dp))
                DesktopMiniPlayerTools(
                    song = song, actions = menuActions, buttonSize = toolSize, volume = volume,
                    onVolumeChange = onVolumeChange,
                    onOpenAudioOutput = onOpenAudioOutput,
                    muted = muted, onToggleMute = onToggleMute,
                    pipOpen = pipOpen, audioOutputOpen = audioOutputOpen,
                )
            }
            if (song == null) {
                // Keep the empty-state brand geometrically centered, independent of tool widths.
                Image(painterResource(Res.drawable.bitchord_no_music), "BitChord",
                    Modifier.align(Alignment.Center).size(48.dp))
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DesktopMiniPlayerTrack(
    song: Song,
    position: PlaybackPosition,
    durationMs: Long,
    onSeek: ((Long) -> Unit)?,
    showArtwork: Boolean,
    hiddenBehindPlayer: Boolean,
    liked: Boolean,
    onToggleLike: (() -> Unit)?,
    songMenu: (@Composable (DesktopMiniPlayerMenuActions) -> Unit)?,
    menuActions: DesktopMiniPlayerMenuActions,
    onExpand: () -> Unit,
    onOpenArtist: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val artistInteraction = remember { MutableInteractionSource() }
    val artistHovered by artistInteraction.collectIsHoveredAsState()
    val trackHoverInteraction = remember { MutableInteractionSource() }
    val rawTrackHovered by trackHoverInteraction.collectIsHoveredAsState()
    val artworkHoverInteraction = remember { MutableInteractionSource() }
    val rawArtworkHovered by artworkHoverInteraction.collectIsHoveredAsState()
    val trackHovered = !hiddenBehindPlayer && rawTrackHovered
    val artworkHovered = !hiddenBehindPlayer && rawArtworkHovered
    val foreground = DesktopForeground
    val reduceAnim by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val animMs = if (reduceAnim) 0 else 170

    val seek = onSeek.takeUnless { hiddenBehindPlayer || durationMs <= 0 }
    key(song.videoId, durationMs, seek != null) {
        val scrub = rememberPlayerScrub(song.videoId, position, durationMs)
        val scrubInteraction = remember { MutableInteractionSource() }
        val scrubFocused by scrubInteraction.collectIsFocusedAsState()
        var scrubHovered by remember { mutableStateOf(false) }
        var scrubDragging by remember { mutableStateOf(false) }
        LaunchedEffect(hiddenBehindPlayer) {
            if (hiddenBehindPlayer) {
                scrubHovered = false
                scrubDragging = false
            }
        }
        val scrubActive = seek != null && (scrubHovered || scrubDragging || scrubFocused)

        val shown = scrub.shown(position.positionMs, durationMs)
        val elapsedMs = (shown.toDouble() * durationMs).roundToLong()
        val finishSeek = {
            scrubDragging = false
            scrub.release { seek?.invoke((it.toDouble() * durationMs).roundToLong()) }
        }
        val seekTo = { fraction: Float ->
            scrub.drag(fraction.coerceIn(0f, 1f))
            finishSeek()
        }

        val blurRadius by animateDpAsState(
            targetValue = if (scrubActive) 8.dp else 0.dp,
            animationSpec = tween(animMs),
            label = "miniPlayerTrackBlur",
        )
        val normalAlpha by animateFloatAsState(
            targetValue = if (scrubActive) 0.62f else 1f,
            animationSpec = tween(animMs),
            label = "miniPlayerTrackAlpha",
        )
        val artScale by animateFloatAsState(
            targetValue = if (!scrubActive && !hiddenBehindPlayer && (artworkHovered || focused)) 1.06f else 1f,
            animationSpec = tween(if (reduceAnim) 0 else 180),
            label = "miniPlayerArtZoom",
        )

        BoxWithConstraints(
            modifier
                .height(48.dp)
                .hoverable(trackHoverInteraction, enabled = !hiddenBehindPlayer),
        ) {
            val trackWidth = maxWidth
            Column(
                Modifier
                    .fillMaxSize()
                    .then(if (blurRadius > 0.25.dp) Modifier.blur(blurRadius, BlurredEdgeTreatment.Unbounded) else Modifier)
                    .graphicsLayer { alpha = normalAlpha },
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            enabled = !scrubActive && !hiddenBehindPlayer,
                            role = Role.Button,
                            onClick = onExpand,
                        )
                        .semantics { contentDescription = "Expand player" }
                        .testTag("mini-player-track"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showArtwork) {
                        val videoBetaEnabled by DesktopVideoBeta.enabled.collectAsState()
                        val videoEnabledForSong = videoBetaEnabled && song.isVideo
                        val videoActive = videoEnabledForSong && !hiddenBehindPlayer
                        var videoRendered by remember(song.videoId, videoEnabledForSong) { mutableStateOf(false) }
                        var lastVideoId by remember { mutableStateOf<String?>(null) }
                        if (videoActive) {
                            lastVideoId = song.videoId
                        }
                        val videoReady = videoEnabledForSong && videoRendered
                        val videoLoading = videoActive && !videoRendered
                        val morphEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                        val targetArtWidth = if (videoReady && !VideoThumbnails.square) 38.dp * (16f / 9f) else 38.dp
                        val artWidth by animateDpAsState(
                            targetValue = targetArtWidth,
                            animationSpec = if (reduceAnim) snap() else tween(420, easing = morphEasing),
                            label = "miniPlayerArtWidth",
                        )
                        val coverAlpha by animateFloatAsState(
                            targetValue = if (videoReady) 0f else 1f,
                            animationSpec = if (reduceAnim) snap() else tween(360, easing = morphEasing),
                            label = "miniPlayerCoverAlpha",
                        )
                        val videoAlpha by animateFloatAsState(
                            targetValue = if (videoReady) 1f else 0f,
                            animationSpec = if (reduceAnim) snap() else tween(360, easing = morphEasing),
                            label = "miniPlayerVideoAlpha",
                        )
                        val coverBlur by animateDpAsState(
                            targetValue = if (videoLoading || videoReady) 6.dp else 0.dp,
                            animationSpec = if (reduceAnim) snap() else tween(280, easing = morphEasing),
                            label = "miniPlayerCoverBlur",
                        )
                        val videoBlur by animateDpAsState(
                            targetValue = if (videoReady) 0.dp else 6.dp,
                            animationSpec = if (reduceAnim) snap() else tween(280, easing = morphEasing),
                            label = "miniPlayerVideoBlur",
                        )
                        val showVideoSurface = videoActive || (!hiddenBehindPlayer && videoAlpha > 0.01f && lastVideoId != null)
                        val activeVideoId = if (videoActive) song.videoId else lastVideoId
                        Box(
                            Modifier
                                .width(artWidth)
                                .height(38.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .hoverable(artworkHoverInteraction, enabled = !hiddenBehindPlayer)
                                .testTag("mini-player-artwork"),
                        ) {
                            if (coverAlpha > 0.01f) {
                                val coverScale = artScale * (if (videoReady) 1.04f else 1f)
                                DesktopAutoMixArtwork(
                                    song,
                                    ROW_ART_PX,
                                    Modifier
                                        .fillMaxSize()
                                        .then(if (coverBlur > 0.25.dp) Modifier.blur(coverBlur, BlurredEdgeTreatment.Unbounded) else Modifier)
                                        .graphicsLayer {
                                            alpha = coverAlpha
                                            scaleX = coverScale
                                            scaleY = coverScale
                                        },
                                )
                            }
                            if (showVideoSurface && activeVideoId != null) {
                                val videoScale = artScale * (if (videoReady) 1f else 1.04f)
                                DesktopMusicVideoSurface(
                                    id = activeVideoId,
                                    fit = false,
                                    onRendered = { rendered ->
                                        if (videoActive) videoRendered = rendered
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(if (videoBlur > 0.25.dp) Modifier.blur(videoBlur, BlurredEdgeTreatment.Unbounded) else Modifier)
                                        .graphicsLayer {
                                            alpha = if (videoLoading) 0.01f else videoAlpha
                                            scaleX = videoScale
                                            scaleY = videoScale
                                        }
                                        .testTag("mini-player-video"),
                                    showFailure = false,
                                    compact = true,
                                )
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = videoLoading,
                                enter = if (reduceAnim) fadeIn(snap()) else fadeIn(tween(180)),
                                exit = if (reduceAnim) fadeOut(snap()) else fadeOut(tween(180)),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                val shimmerTransition = rememberInfiniteTransition(label = "miniPlayerVideoShimmer")
                                val shimmerPhase by shimmerTransition.animateFloat(
                                    initialValue = -1f,
                                    targetValue = 2f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(1200, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart,
                                    ),
                                    label = "miniPlayerVideoShimmerPhase",
                                )
                                Box(
                                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (!reduceAnim) {
                                        Canvas(Modifier.fillMaxSize()) {
                                            val startX = size.width * shimmerPhase
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    colors = listOf(
                                                        Color.Transparent,
                                                        Color.White.copy(alpha = 0.24f),
                                                        Color.Transparent,
                                                    ),
                                                    startX = startX - size.width * 0.6f,
                                                    endX = startX + size.width * 0.6f,
                                                ),
                                            )
                                        }
                                    }
                                    CircularProgressIndicator(
                                        Modifier.size(14.dp),
                                        color = Color.White,
                                        strokeWidth = 1.8.dp,
                                    )
                                }
                            }
                            if (!scrubActive && !hiddenBehindPlayer && (artworkHovered || focused)) {
                                Box(
                                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.30f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(DesktopIcons.Navigation.OpenInFull, null, tint = Color.White, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                        Spacer(Modifier.width(9.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Row(
                            Modifier.height(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = song.title,
                                color = foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 14.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            AnimatedVisibility(
                                visible = onToggleLike != null && (trackHovered || liked),
                                enter = fadeIn(tween(if (reduceAnim) 0 else 140)),
                                exit = fadeOut(tween(if (reduceAnim) 0 else 140)),
                            ) {
                                if (onToggleLike != null) {
                                    Box(
                                        Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .desktopHoverWash()
                                            .toggleable(liked, role = Role.Checkbox, onValueChange = { onToggleLike() }),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (liked) DesktopIcons.Player.LikeFilled else DesktopIcons.Player.Like,
                                            contentDescription = if (liked) DesktopStrings["remove_from_liked", "Remove from Liked Music"] else DesktopStrings["like", "Like"],
                                            tint = miniPlayerActionTint(liked),
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                        val artistBoxColor = if (artistHovered && onOpenArtist != null) {
                            foreground.copy(alpha = if (DesktopTheme.isDark) 0.12f else 0.08f)
                        } else {
                            Color.Transparent
                        }
                        Box(
                            Modifier
                                .offset(x = (-4).dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(artistBoxColor)
                                .then(
                                    if (onOpenArtist != null) {
                                        Modifier
                                            .hoverable(artistInteraction)
                                            .clickable(
                                                interactionSource = artistInteraction,
                                                indication = null,
                                                role = Role.Button,
                                                onClick = onOpenArtist,
                                            )
                                            .testTag("mini-player-artist")
                                    } else Modifier,
                                )
                                .padding(horizontal = 4.dp),
                        ) {
                            Text(
                                text = song.artist,
                                color = if (artistHovered && onOpenArtist != null) foreground else foreground.copy(alpha = 0.66f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                    Box(Modifier.padding(start = 4.dp).size(32.dp), contentAlignment = Alignment.Center) {
                        if (songMenu != null) {
                            songMenu(menuActions)
                        } else if (menuActions.hasOverflow) {
                            DesktopMiniPlayerFallbackMenu(true, menuActions, 32.dp)
                        }
                    }
                }

                // Idle read-only thin progress bar anchored at the bottom.
                Box(Modifier.fillMaxWidth().height(10.dp), contentAlignment = Alignment.BottomCenter) {
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .graphicsLayer { alpha = if (scrubActive) 0f else 1f }
                            .testTag("mini-player-progress")
                            .semantics {
                                if (durationMs > 0) {
                                    progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                                }
                            },
                    ) {
                        val radius = CornerRadius(size.height / 2)
                        drawRoundRect(foreground.copy(alpha = 0.16f), cornerRadius = radius)
                        drawRoundRect(
                            foreground.copy(alpha = 0.88f),
                            size = Size(size.width * shown, size.height),
                            cornerRadius = radius,
                        )
                    }
                }
            }

            // Hover scrub overlay: timestamps right above the bottom seek bar.
            if (scrubActive && durationMs > 0 && trackWidth >= 140.dp) {
                val timeStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 2.dp, end = 2.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val elapsedSeconds = elapsedMs / 1_000L
                    Text(
                        text = remember(elapsedSeconds) { formatTime(elapsedMs) },
                        color = foreground,
                        style = timeStyle,
                        maxLines = 1,
                        softWrap = false,
                    )
                    val showTotalDuration by DesktopAppearanceSettings.showTotalDuration.collectAsState()
                    val totalDuration = durationMs.takeIf { it > 0L }
                    val remainingMs = durationMs - elapsedMs
                    val remainingSeconds = remainingMs / 1_000L
                    Text(
                        text = if (showTotalDuration && totalDuration != null) {
                            remember(totalDuration) { formatTime(totalDuration) }
                        } else {
                            remember(remainingSeconds) { "-" + formatTime(remainingMs) }
                        },
                        color = foreground,
                        style = timeStyle,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // Strict bottom hot-zone: moving up off this strip immediately closes scrubActive.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(if (scrubActive) 22.dp else 11.dp)
                    .then(
                        if (seek != null) {
                            Modifier
                                .onPointerEvent(PointerEventType.Enter) { scrubHovered = true }
                                .onPointerEvent(PointerEventType.Exit) { scrubHovered = false }
                        } else Modifier,
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                DesktopThinSlider(
                    value = shown,
                    onValueChange = {
                        scrubDragging = true
                        scrub.drag(it)
                    },
                    onValueChangeFinished = finishSeek,
                    onValueChangeCancelled = {
                        scrubDragging = false
                        scrub.cancelDrag()
                    },
                    idleHeight = if (scrubActive) 7.dp else 2.dp,
                    activeHeight = 8.dp,
                    interactive = seek != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (scrubActive) 12.dp else 11.dp)
                        .graphicsLayer { alpha = if (scrubActive) 1f else 0f }
                        .testTag("mini-player-seek")
                        .then(
                            if (seek != null) {
                                Modifier
                                    .onKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown || event.isAltPressed || event.isCtrlPressed ||
                                            event.isMetaPressed || event.isShiftPressed
                                        ) return@onKeyEvent false
                                        val step = 5_000f / durationMs
                                        val next = when (event.key) {
                                            Key.DirectionLeft, Key.DirectionDown -> shown - step
                                            Key.DirectionRight, Key.DirectionUp -> shown + step
                                            Key.MoveHome -> 0f
                                            Key.MoveEnd -> 1f
                                            else -> return@onKeyEvent false
                                        }
                                        seekTo(next)
                                        true
                                    }
                                    .focusable(interactionSource = scrubInteraction)
                            } else Modifier,
                        )
                        .semantics {
                            contentDescription = "Playback position"
                            if (durationMs > 0) {
                                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                            }
                            if (seek != null) setProgress { seekTo(it); true }
                        },
                )
            }
        }
    }
}

internal fun miniPlayerActionTint(active: Boolean): Color =
    if (active) DesktopForeground else DesktopSecondary

@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DesktopMiniPlayerTools(
    song: Song?,
    actions: DesktopMiniPlayerMenuActions,
    buttonSize: Dp,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onOpenAudioOutput: (Rect) -> Unit,
    muted: Boolean,
    onToggleMute: () -> Unit,
    pipOpen: Boolean,
    audioOutputOpen: Boolean,
) {
    var regionHovered by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var volumeRequested by remember(muted) { mutableStateOf(false) }
    var awaitingSpeakerEnter by remember { mutableStateOf(false) }
    val showVolume = !muted && !awaitingSpeakerEnter && (volumeRequested || dragging)
    val duration = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 120
    Row(Modifier.height(40.dp).testTag("mini-player-actions"), verticalAlignment = Alignment.CenterVertically) {
        if (song == null && actions.hasOverflow) {
            Box(Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
                DesktopMiniPlayerFallbackMenu(false, actions, buttonSize)
            }
        }
        if (!actions.secondaryInMenu) {
            DesktopPipLauncher(actions.onOpenPip, enabled = song != null,
                tint = miniPlayerActionTint(pipOpen).let { if (song == null) it.copy(alpha = 0.4f) else it },
                iconSize = 19.dp)
            val detailsOpen = actions.sidePanel == DesktopSidePanel.DETAILS
            DesktopToolbarButton(onClick = actions.onOpenDetails, size = 32.dp) {
                Icon(
                    if (detailsOpen) DesktopIcons.Player.NowPlayingDetailsFilled else DesktopIcons.Player.NowPlayingDetails,
                    "Now playing details",
                    tint = miniPlayerActionTint(detailsOpen),
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        Row(
            Modifier.height(40.dp)
                .onPointerEvent(PointerEventType.Enter) { regionHovered = true }
                .onPointerEvent(PointerEventType.Exit) {
                    regionHovered = false
                    if (!dragging) volumeRequested = false
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // At the narrowest widths Lyrics and Queue already live in More. Swap only the
            // inline slots, so the track keeps the same width in both layouts.
            val swapWidth = with(LocalDensity.current) {
                val panelWidths = if (actions.panelsInMenu) 0 else 2 * buttonSize.roundToPx()
                (DesktopAudioOutputButtonSize.roundToPx() + panelWidths).toDp()
            }
            Box(Modifier.width(swapWidth).height(40.dp), contentAlignment = Alignment.Center) {
                Crossfade(
                    targetState = showVolume,
                    animationSpec = if (muted || awaitingSpeakerEnter) snap() else tween(duration),
                ) { sliderVisible ->
                    if (sliderVisible) {
                        DesktopThinSlider(
                            value = volume,
                            onValueChange = {
                                dragging = true
                                onVolumeChange(it)
                            },
                            onValueChangeFinished = {
                                dragging = false
                                if (!regionHovered) volumeRequested = false
                            },
                            idleHeight = 4.dp,
                            activeHeight = 7.dp,
                            interactive = showVolume,
                            modifier = Modifier.fillMaxWidth().then(if (showVolume) {
                                Modifier.testTag("mini-player-volume")
                                    .onKeyEvent { adjustMiniPlayerVolume(it, volume, onVolumeChange) }
                                    .focusable()
                                    .semantics {
                                        contentDescription = "Volume"
                                        progressBarRangeInfo = ProgressBarRangeInfo(volume.coerceIn(0f, 1f), 0f..1f)
                                        setProgress { onVolumeChange(it.coerceIn(0f, 1f)); true }
                                    }
                            } else Modifier),
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DesktopAudioOutputButton(
                                onOpenAudioOutput,
                                iconSize = 19.dp,
                                tint = miniPlayerActionTint(audioOutputOpen),
                                interactive = !showVolume,
                                active = audioOutputOpen,
                            )
                            if (!actions.panelsInMenu) {
                                MiniPlayerPanelButton(
                                    BitChordIcons.LyricsQuote,
                                    "Lyrics",
                                    DesktopSidePanel.LYRICS,
                                    actions.sidePanel,
                                    buttonSize,
                                    !showVolume,
                                    actions.onOpenLyrics,
                                    activeIcon = DesktopIcons.Player.LyricsFilled,
                                )
                                MiniPlayerPanelButton(
                                    DesktopIcons.Player.Queue,
                                    "Queue",
                                    DesktopSidePanel.QUEUE,
                                    actions.sidePanel,
                                    buttonSize,
                                    !showVolume,
                                    actions.onOpenQueue,
                                    activeIcon = DesktopIcons.Player.QueueFilled,
                                )
                            }
                        }
                    }
                }
            }

            val volumeAction = if (muted) "Unmute" else "Mute"
            TooltipBox(TooltipDefaults.rememberPlainTooltipPositionProvider(),
                tooltip = { PlainTooltip { Text(volumeAction) } },
                state = rememberTooltipState(), focusable = false) {
                DesktopToolbarButton(
                    onClick = {
                        awaitingSpeakerEnter = true
                        volumeRequested = false
                        dragging = false
                        onToggleMute()
                    },
                    size = buttonSize,
                    modifier = Modifier
                        .onPointerEvent(PointerEventType.Enter) {
                            if (!muted) {
                                awaitingSpeakerEnter = false
                                volumeRequested = true
                            }
                        }
                        .onKeyEvent { !muted && adjustMiniPlayerVolume(it, volume, onVolumeChange) }
                        .testTag("mini-player-volume-button"),
                ) {
                    Icon(
                        DesktopIcons.Audio.volumeFor(volume, muted),
                        volumeAction,
                        tint = DesktopForeground,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerPanelButton(
    icon: ImageVector,
    label: String,
    panel: DesktopSidePanel,
    activePanel: DesktopSidePanel?,
    size: Dp,
    interactive: Boolean,
    onClick: () -> Unit,
    activeIcon: ImageVector = icon,
) {
    val active = activePanel == panel
    val glyph: @Composable () -> Unit = {
        Icon(if (active) activeIcon else icon, label.takeIf { interactive }, tint = miniPlayerActionTint(active),
            modifier = Modifier.size(19.dp))
    }
    if (interactive) {
        DesktopToolbarButton(onClick = onClick, size = size, content = glyph)
    } else {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) { glyph() }
    }
}

private fun adjustMiniPlayerVolume(
    event: KeyEvent,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val next = when (event.key) {
        Key.DirectionLeft, Key.DirectionDown -> volume - 0.05f
        Key.DirectionRight, Key.DirectionUp -> volume + 0.05f
        Key.MoveHome -> 0f
        Key.MoveEnd -> 1f
        else -> return false
    }
    onVolumeChange(next.coerceIn(0f, 1f))
    return true
}

@Composable
private fun DesktopMiniPlayerFallbackMenu(hasSong: Boolean, actions: DesktopMiniPlayerMenuActions, buttonSize: Dp) {
    var open by remember { mutableStateOf(false) }
    val anchorId = remember { Any() }
    var buttonBounds by remember { mutableStateOf<Rect?>(null) }
    val buttonModifier = Modifier.onGloballyPositioned { buttonBounds = it.boundsInRoot() }
    Box {
        if (hasSong) {
            DesktopMoreButton(
                onClick = { open = true },
                modifier = buttonModifier.size(buttonSize),
                tint = miniPlayerActionTint(open),
            )
        } else {
            DesktopToolbarButton(onClick = { open = true }, size = buttonSize, modifier = buttonModifier) {
                Icon(DesktopIcons.Settings.Tune, "Player options", tint = miniPlayerActionTint(open), modifier = Modifier.size(18.dp))
            }
        }
        if (open) DesktopMenuSurface(
            onDismiss = { open = false },
            anchor = buttonBounds,
            overlayAnchor = true,
            anchorId = anchorId,
        ) {
            DesktopMiniPlayerMenuItems(actions, onDismiss = { open = false })
        }
    }
}
