package com.music.bitchord.ui.player

import com.music.bitchord.ui.icons.SfStyleIcons

import com.music.bitchord.ui.components.ExplicitBadge

import com.music.bitchord.sharedui.resources.*

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import com.music.bitchord.ui.graphics.FADE_CURVE_STOPS
import com.music.bitchord.ui.graphics.smootherStep
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song

/**
 * The widest the two columns are allowed to get between them, centred in
 * whatever is left over.
 *
 * Without a cap the lyric column simply takes every pixel past the artwork,
 * and on a wide window that is a column of text with a hand's width of empty
 * backdrop trailing off the right of every line. Lyrics are read down, not
 * across: past a certain measure the extra width is further for the eye to
 * travel back rather than more room for the words.
 */
private val LANDSCAPE_PLAYER_MAX_WIDTH = 1100.dp

/**
 * Below this height the landscape player tightens its right column — smaller
 * transport, shorter gaps — so a phone on its side fits the credits, the
 * scrubber, the transport and the volume bar between its status and
 * navigation bars without any of them falling off the bottom.
 */
private val LANDSCAPE_COMPACT_HEIGHT = 440.dp

/**
 * Side margin of the landscape player's sleeve column and credits on a
 * phone-height window, in place of [PLAYER_GUTTER].
 */
private val LANDSCAPE_GUTTER_COMPACT = 20.dp

/** The landscape sleeve's corner radius, at rest. */
internal val LANDSCAPE_ART_CORNER = 12.dp

/** The landscape sleeve's shape at rest, for a caller with no docking to do. */
private val LandscapeArtShape = RoundedCornerShape(LANDSCAPE_ART_CORNER)

/** Room above the landscape columns for the sheet's drag handle. */
internal val LANDSCAPE_HANDLE_STRIP = 24.dp

/** Share of the full-bleed left artwork width dissolved smoothly into the backdrop. */
internal const val CLASSIC_FULL_BLEED_FADE_FRACTION = 0.42f

/** Width of the full-bleed left cover stage, capped so wide windows don't over-crop square art. */
fun classicFullBleedWidth(windowWidth: Dp, windowHeight: Dp): Dp =
    minOf(windowWidth * 0.56f, windowHeight * 1.15f)

internal val CLASSIC_FULL_BLEED_MAX_RIGHT_WIDTH = 960.dp
internal val CLASSIC_FULL_BLEED_MAIN_MAX_WIDTH = 460.dp
internal val CLASSIC_FULL_BLEED_DOCKED_MAX_WIDTH = 410.dp

internal fun horizontalFullBleedFadeBrush(
    width: Float,
    fadeFraction: Float = CLASSIC_FULL_BLEED_FADE_FRACTION,
): Brush = Brush.horizontalGradient(
    colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
        val t = i / FADE_CURVE_STOPS.toFloat()
        t to Color.Black.copy(alpha = 1f - smootherStep(t))
    },
    startX = width * (1f - fadeFraction),
    endX = width,
)

/**
 * The player in a landscape window — a tablet, or a phone on its side. See
 * [landscapePlayerAvailable].
 *
 * Two columns of equal width. The left one is the same in every state: the
 * sleeve, and under it the lyrics / output / queue row with the output name —
 * the controls for *which* of the three the right column shows. The right one
 * is that one thing: the credits and transport, the lyric sheet or the queue.
 * Nothing else is drawn twice and nothing moves between columns, so opening
 * the lyrics or the queue is only ever the right column's page being turned.
 *
 * Purely the arrangement. Every slot is built by [NowPlayingScreen], which is
 * where the state behind all of them lives — the same state the portrait
 * player reads, so rotating mid-song carries the open panel, the scrub and the
 * translation mode straight across.
 *
 * Held to [LANDSCAPE_PLAYER_MAX_WIDTH] and centred, inside the safe-drawing
 * insets: a phone on its side has its status bar, navigation bar and camera
 * cutout down the short edges, and the player's content keeps clear of all
 * three while its backdrop still runs underneath them.
 */
@Composable
internal fun LandscapePlayerShell(
    background: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    showDragHandle: Boolean = true,
    fullBleedArtwork: (@Composable (Modifier) -> Unit)? = null,
    fullBleedBottomScrim: Boolean = false,
    content: @Composable (compact: Boolean, gutter: Dp, reduceMotion: Boolean, containerModifier: Modifier) -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        background(Modifier.fillMaxSize())

        if (fullBleedArtwork != null) {
            val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
            val scrimAlpha by animateFloatAsState(
                targetValue = if (fullBleedBottomScrim) 1f else 0f,
                animationSpec = if (reduceMotion) snap() else tween(380, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                label = "landscapeFullBleedBottomScrim",
            )
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val bleedWidth = classicFullBleedWidth(maxWidth, maxHeight)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(bleedWidth)
                        .fillMaxHeight()
                        .testTag("landscape-fullbleed-artwork"),
                ) {
                    fullBleedArtwork(Modifier.fillMaxSize())
                    if (scrimAlpha > 0.005f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .fillMaxHeight(0.54f)
                                .testTag("landscape-fullbleed-bottom-scrim")
                                .graphicsLayer {
                                    alpha = scrimAlpha
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.24f to Color.Black.copy(alpha = 0.16f),
                                        0.55f to Color.Black.copy(alpha = 0.52f),
                                        1f to Color.Black.copy(alpha = 0.82f),
                                    ),
                                )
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
                    }
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            val compact = maxHeight < LANDSCAPE_COMPACT_HEIGHT
            val gutter = if (compact) LANDSCAPE_GUTTER_COMPACT else PLAYER_GUTTER
            val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
            content(
                compact,
                gutter,
                reduceMotion,
                Modifier
                    .widthIn(max = LANDSCAPE_PLAYER_MAX_WIDTH)
                    .fillMaxSize()
                    .padding(
                        top = LANDSCAPE_HANDLE_STRIP,
                        bottom = if (compact) 8.dp else 20.dp,
                    ),
            )

            // The sheet closes from a downward drag anywhere nothing else
            // claims, as it does in portrait; hidden on desktop centered player.
            if (showDragHandle) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = 8.dp)
                        .width(38.dp)
                        .height(5.dp)
                        .shadow(2.dp, RoundedCornerShape(3.dp), clip = false)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            Color.White.copy(
                                alpha = if (PlayerPlatform.host.mobileTextChrome) {
                                    DESKTOP_PLAYER_HANDLE_ALPHA
                                } else 0.70f,
                            ),
                        ),
                )
            }
        }
    }
}

@Composable
internal fun LandscapePlayerLayout(
    pane: PlayerPane,
    trackKey: String,
    background: @Composable (Modifier) -> Unit,
    /** The sleeve; handed a modifier that already fixes its square size. */
    artwork: @Composable (Modifier) -> Unit,
    /** The row under the sleeve, emitted into its column. */
    actions: @Composable () -> Unit,
    /** Kept mounted across pane switches; its text moves independently of the controls. */
    header: @Composable (compact: Boolean, active: Boolean) -> Unit,
    /** Credits and transport. [compact] is a phone-height window. */
    mainPane: @Composable (compact: Boolean) -> Unit,
    lyricsPane: @Composable () -> Unit,
    queuePane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    fullBleedArtwork: Boolean = false,
    lyricsEnabled: Boolean = true,
    queueButtonVisible: Boolean = true,
    onToggleLyrics: () -> Unit = {},
    onToggleQueue: () -> Unit = {},
    onOpenOutput: (Rect?) -> Unit = {},
    audioOutputOpen: Boolean = false,
    volumeAvailable: Boolean = true,
    volumeLevel: () -> Float = { 1f },
    onVolumeChange: ((Float) -> Unit)? = null,
    onVolumeChangeFinished: () -> Unit = {},
) {
    val appleLiquidGlass = fullBleedArtwork && PlayerPlatform.host.appleLiquidGlassPlayerChromeEnabled()
    if (appleLiquidGlass) {
        val topEndInset = LocalPlayerSheetTopEndInset.current
        val topBarHeight = LocalPlayerSheetTopBarHeight.current

        PlayerPlatform.host.ProvidePlayerGlassBackdrop { captureModifier ->
            BoxWithConstraints(modifier.fillMaxSize()) {
                val compact = maxHeight < LANDSCAPE_COMPACT_HEIGHT
                val cornerInset = if (compact) 14.dp else 20.dp
                val topClearance = if (topBarHeight > 0.dp) topBarHeight + 8.dp else 64.dp
                val bottomClearance = if (compact) 62.dp else 72.dp
                val bleedWidth = classicFullBleedWidth(maxWidth, maxHeight)

                LandscapePlayerShell(
                    background = background,
                    showDragHandle = PlayerPlatform.host.musicVideoFullscreen == null,
                    fullBleedArtwork = artwork,
                    fullBleedBottomScrim = pane != PlayerPane.Main,
                    modifier = Modifier.fillMaxSize().then(captureModifier),
                ) { shellCompact, gutter, reduceMotion, _ ->
                    LandscapePlayerColumns(
                        pane = pane,
                        trackKey = trackKey,
                        compact = shellCompact,
                        gutter = gutter,
                        reduceMotion = reduceMotion,
                        artwork = artwork,
                        actions = actions,
                        header = { active -> header(shellCompact, active) },
                        mainPane = { mainPane(shellCompact) },
                        lyricsPane = lyricsPane,
                        queuePane = queuePane,
                        boundLyricsToArtwork = PlayerPlatform.host.musicVideoFullscreen != null,
                        showInlineArtwork = false,
                        showBottomActions = false,
                        fullBleedWideRightPane = true,
                        fullBleedArtworkWidth = bleedWidth,
                        dockControlsWhenPaneOpen = true,
                        rightPaneTopInset = topClearance,
                        rightPaneBottomInset = bottomClearance,
                        dockBottomInset = if (shellCompact) 16.dp else 24.dp,
                        modifier = Modifier.fillMaxSize(),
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
                        volumeAvailable = volumeAvailable,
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
    } else if (fullBleedArtwork) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val bleedWidth = classicFullBleedWidth(maxWidth, maxHeight)
            LandscapePlayerShell(
                background = background,
                showDragHandle = PlayerPlatform.host.musicVideoFullscreen == null,
                fullBleedArtwork = artwork,
                modifier = Modifier.fillMaxSize(),
            ) { compact, gutter, reduceMotion, _ ->
                LandscapePlayerColumns(
                    pane = pane,
                    trackKey = trackKey,
                    compact = compact,
                    gutter = gutter,
                    reduceMotion = reduceMotion,
                    artwork = artwork,
                    actions = actions,
                    header = { active -> header(compact, active) },
                    mainPane = { mainPane(compact) },
                    lyricsPane = lyricsPane,
                    queuePane = queuePane,
                    boundLyricsToArtwork = PlayerPlatform.host.musicVideoFullscreen != null,
                    showInlineArtwork = false,
                    showBottomActions = true,
                    fullBleedWideRightPane = true,
                    fullBleedArtworkWidth = bleedWidth,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = LANDSCAPE_HANDLE_STRIP,
                            bottom = if (compact) 8.dp else 20.dp,
                        ),
                )
            }
        }
    } else {
        LandscapePlayerShell(
            background = background,
            modifier = modifier,
        ) { compact, gutter, reduceMotion, containerModifier ->
            LandscapePlayerColumns(
                pane = pane,
                trackKey = trackKey,
                compact = compact,
                gutter = gutter,
                reduceMotion = reduceMotion,
                artwork = artwork,
                actions = actions,
                header = { active -> header(compact, active) },
                mainPane = { mainPane(compact) },
                lyricsPane = lyricsPane,
                queuePane = queuePane,
                boundLyricsToArtwork = PlayerPlatform.host.musicVideoFullscreen != null,
                showInlineArtwork = true,
                modifier = containerModifier,
            )
        }
    }
}

/**
 * The landscape player's sleeve: the still cover, and over it the looping
 * clip when there is one.
 *
 * Draws from the screen's own [request][PlayerArtwork.request] rather than a
 * request of its own, so it shares the portrait sleeve's bitmap, its retries
 * and its [loaded][PlayerArtwork.loaded] — rotating never reloads the cover.
 *
 * The clip keeps playing whichever pane is up. The portrait player stops it
 * because its sleeve shrinks to a thumbnail behind a panel; this one never
 * shrinks.
 */
@Composable
internal fun LandscapeArtwork(
    artRequest: ImageRequest,
    artLoaded: Boolean,
    onArtState: (AsyncImagePainter.State) -> Unit,
    canvas: CanvasArtwork?,
    canvasRendered: Boolean,
    isPlaying: Boolean,
    onCanvasRenderedChange: (Boolean) -> Unit,
    playbackIdentity: String,
    modifier: Modifier = Modifier,
    /** Halts the clip for a transition — see [CanvasArtworkPlayer]'s own. */
    pausedForTransition: Boolean = false,
    /**
     * The sleeve's shape, asked for each frame: its corner rounds off into the
     * mini player's cover's as the player docks into it.
     */
    sleeveShape: () -> Shape = { LandscapeArtShape },
    /** How much of the sleeve's shadow is cast, 1 at rest. */
    shadowFraction: () -> Float = { 1f },
    fullBleed: Boolean = false,
    onFrameCaptured: (ImageBitmap) -> Unit = {},
    refreshFrameEveryMs: Long? = null,
    frameCapturePx: Int = 0,
    artworkOverlay: @Composable BoxScope.() -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val casts = !fullBleed && (artLoaded || canvasRendered)
    val canvasCover = remember(canvas?.url, playbackIdentity) { mutableFloatStateOf(0f) }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Update the shadow and clip together through the docking transition.
                    shadowElevation = if (casts) 14.dp.toPx() * shadowFraction() else 0f
                    shape = if (fullBleed) RectangleShape else sleeveShape()
                    clip = true
                    if (fullBleed) compositingStrategy = CompositingStrategy.Offscreen
                }
                .then(if (fullBleed) Modifier else Modifier.background(Color.Black.copy(alpha = 0.18f)))
                .then(
                    if (fullBleed) {
                        Modifier.drawWithContent {
                            drawContent()
                            if (size.width > 0f) {
                                drawRect(
                                    brush = horizontalFullBleedFadeBrush(size.width),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                    } else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!fullBleed && !artLoaded && !canvasRendered) {
                Icon(
                    imageVector = BitChordIcons.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxSize(0.36f),
                )
            }
            AsyncImage(
                model = artRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = onArtState,
                // Keep the sleeve available for the fade and fallback. An opaque
                // cropped clip already fills the same layer.
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        if (!canvasRendered || (artLoaded && canvasCover.floatValue < 1f)) drawContent()
                    },
            )
            canvas?.let { clip ->
                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = isPlaying,
                    pausedForTransition = pausedForTransition,
                    onRenderedChanged = onCanvasRenderedChange,
                    onFrameCaptured = onFrameCaptured,
                    refreshFrameEveryMs = refreshFrameEveryMs,
                    frameCapturePx = frameCapturePx,
                    onCoverChanged = { canvasCover.floatValue = it },
                    playbackIdentity = playbackIdentity,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            artworkOverlay()
        }
        overlay()
    }
}

/**
 * The landscape player's right column in its main state: where the session
 * came from, the credits, the current line, the scrubber, the transport and
 * the volume bar — the portrait half-player, less the row the left column
 * already has.
 *
 * Its parent places it beneath the persistent track header, independently of
 * the metadata's slide and the lyrics/queue transition.
 */
@Composable
internal fun LandscapeMainPane(
    compact: Boolean,
    /** The one-line lyric over the scrubber; null where synced lyrics are off. */
    lyricStrip: (@Composable () -> Unit)?,
    scrubber: @Composable () -> Unit,
    transport: @Composable () -> Unit,
    /** Null where Settings hides the volume bar. */
    volume: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    maxWidth: Dp = PLAYER_MAX_WIDTH,
) {
    Column(
        modifier = modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        lyricStrip?.invoke()
        scrubber()
        Spacer(Modifier.height(if (compact) 0.dp else 8.dp))
        transport()
        if (volume != null) {
            Spacer(Modifier.height(if (compact) 0.dp else 12.dp))
            volume()
        }
    }
}

/** A single snapshot keeps the playback origin and both credit lines on the same track. */
private data class LandscapeTrackMetadata(val song: Song, val caption: String?)

@Composable
internal fun LandscapeTrackHeader(
    compact: Boolean,
    song: Song,
    caption: String?,
    onOpenCaption: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    active: Boolean,
    reduceMotion: Boolean,
    actions: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LandscapeMetadataMotion(
            value = LandscapeTrackMetadata(song, caption),
            identity = { it.song.videoId },
            animate = active && !reduceMotion,
            modifier = Modifier.weight(1f).additiveChrome(LocalPlayerChrome.current),
        ) { displayed, moving, interactive ->
            Column {
                displayed.caption?.let { label ->
                    PlaybackOriginCaption(
                        text = label,
                        onClick = { if (interactive) onOpenCaption() },
                        textAlign = TextAlign.Start,
                        contentPadding = PaddingValues(vertical = 2.dp),
                    )
                    Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
                }
                LandscapeCreditsText(
                    song = displayed.song,
                    onOpenAlbum = { if (interactive) onOpenAlbum(it) },
                    onOpenArtist = { id, name -> if (interactive) onOpenArtist(id, name) },
                    marqueeEnabled = active && !reduceMotion,
                    marqueePaused = moving,
                )
            }
        }
        // These callbacks and icons always belong to the live track. They are outside the
        // moving/clipped metadata slot and never disappear with an outgoing title.
        actions()
    }
}

/** Credits in the music-video layout use the same motion without a second nested transition. */
/**
 * Android's narrow landscape layout keeps its compact 16sp artist line.
 * Desktop has the width for the 20sp portrait credit that the mobile screenshot
 * uses. Both keep upstream's logical W500 cut and the chosen SF Pro family.
 */
internal fun landscapeArtistTextStyle(
    mobilePortrait: TextStyle,
    compactLandscape: TextStyle,
    desktopPlayer: Boolean,
): TextStyle = if (desktopPlayer) {
    compactLandscape.copy(
        fontSize = 15.sp,
        fontWeight = FontWeight.W400,
        letterSpacing = 0.1.sp,
    )
} else {
    compactLandscape.copy(fontWeight = FontWeight.W500)
}

@Composable
internal fun LandscapeCredits(
    song: Song,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    showRevertCue: Boolean,
    onToggleLike: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    modifier: Modifier = Modifier,
    showActions: Boolean = true,
) {
    val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        LandscapeMetadataMotion(song, { it.videoId }, !reduceMotion, Modifier.weight(1f).additiveChrome(LocalPlayerChrome.current)) { displayed, moving, interactive ->
            LandscapeCreditsText(
                song = displayed,
                onOpenAlbum = { if (interactive) onOpenAlbum(it) },
                onOpenArtist = { id, name -> if (interactive) onOpenArtist(id, name) },
                marqueeEnabled = !reduceMotion,
                marqueePaused = moving,
            )
        }
        if (showActions) LandscapeTrackActions(song, signedIn, likeStatus, showRevertCue, onToggleLike, onOpenMenu)
    }
}

@Composable
private fun LandscapeCreditsText(
    song: Song,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    marqueeEnabled: Boolean,
    marqueePaused: Boolean,
) {
    val desktop = PlayerPlatform.host.mobileTextChrome
    Column {
        var titleOverflowing by remember(song.videoId) { mutableStateOf(false) }
        val artistColor = playerSecondaryColor(if (desktop) 0.50f else 0.55f)
        MarqueeText(
            text = song.title,
            style = if (desktop) {
                MaterialTheme.typography.titleLarge.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.W600,
                    letterSpacing = 0.sp,
                )
            } else {
                MaterialTheme.typography.titleLarge.copy(letterSpacing = 0.3.sp)
            },
            color = Color.White,
            enabled = marqueeEnabled,
            paused = marqueePaused,
            onOverflowChange = { titleOverflowing = it },
            trailing = if (song.isExplicit == true) ({ ExplicitBadge(artistColor) }) else null,
            modifier = Modifier.opensPage(song.albumId, onOpenAlbum),
        )
        Spacer(Modifier.height(if (desktop) 2.dp else 4.dp))
        ArtistCreditsMarquee(
            text = song.artist,
            credits = remember(song.artist, song.artists, song.artistId) {
                artistCredits(song.artist, song.artists, song.artistId)
            },
            style = landscapeArtistTextStyle(
                mobilePortrait = MaterialTheme.typography.titleLarge,
                compactLandscape = MaterialTheme.typography.titleMedium,
                desktopPlayer = desktop,
            ).let { if (desktop) it else it.copy(letterSpacing = 0.25.sp) },
            color = artistColor,
            enabled = marqueeEnabled,
            paused = marqueePaused,
            startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
            onOpenArtist = onOpenArtist,
            albumName = if (desktop) song.albumName?.takeIf { it.isNotBlank() } else null,
            albumId = song.albumId,
            onOpenAlbum = onOpenAlbum,
        )
    }
}

@Composable
internal fun LandscapeTrackActions(song: Song, signedIn: Boolean, likeStatus: LikeStatus,
    showRevertCue: Boolean, onToggleLike: () -> Unit, onOpenMenu: () -> Unit,
    desktop: Boolean = PlayerPlatform.host.musicVideoFullscreen != null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(10.dp))
        // The desktop keeps a local liked library even without YouTube sign-in.
        // Keep Android's existing guest behavior; never hide the desktop heart.
        if (landscapeLikeVisible(
                signedIn = signedIn,
                localSong = song.localUri != null,
                desktop = desktop,
            )) {
            val liked = likeStatus == LikeStatus.LIKE
            CircleGlyph(
                // Use the supplied bin_star / bin_star_fill vectors on desktop.
                // Preserve the existing icon selection on other platforms.
                icon = when {
                    desktop && liked -> SfStyleIcons.StarFilled
                    desktop -> SfStyleIcons.Star
                    PlayerPlatform.host.mobileTextChrome && liked -> BitChordIcons.StarFilled
                    PlayerPlatform.host.mobileTextChrome -> BitChordIcons.Star
                    liked -> BitChordIcons.HeartFilled
                    else -> BitChordIcons.Heart
                },
                contentDescription = stringResource(
                    if (liked) Res.string.remove_from_liked else Res.string.like,
                ),
                onClick = onToggleLike,
                active = liked,
                haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
            )
            Spacer(Modifier.width(8.dp))
        }
        CircleGlyph(
            icon = when {
                showRevertCue -> SfStyleIcons.Undo
                desktop -> SfStyleIcons.MoreHorizontalRounded
                else -> SfStyleIcons.MoreHorizontal
            },
            contentDescription = stringResource(Res.string.more),
            onClick = onOpenMenu,
        )
    }
}

/**
 * The landscape lyric sheet and its existing romanize / source / translate bar.
 * Desktop reveals the bar on hover and borrows space from the visible sheet;
 * touch and standalone sidebar callers keep their permanently visible bar.
 */
@Composable
internal fun LandscapeLyricsPane(
    hasLyrics: Boolean,
    /** Shown in place of the sheet while there are no lines to draw. */
    placeholder: String,
    status: String,
    onStatusClick: () -> Unit,
    /** Whether lines are being picked, which is what the bar stands in for. */
    picking: Boolean = false,
    /** The pick bar itself, drawn in place of the row below. */
    pickBar: @Composable () -> Unit = {},
    romanizationToggle: @Composable () -> Unit,
    translationToggle: @Composable () -> Unit,
    revealControlsOnHover: Boolean = false,
    controlsPinned: Boolean = false,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier,
    panel: @Composable (Modifier) -> Unit,
) {
    LandscapeLyricsFrame(
        revealControlsOnHover = revealControlsOnHover,
        controlsPinned = controlsPinned || picking,
        reduceMotion = reduceMotion,
        modifier = modifier,
        lyrics = {
            if (hasLyrics) {
                panel(Modifier.fillMaxSize())
            } else {
                // Held at a fixed line rather than through
                // [LyricsUnavailableLine] or [LyricsLoadingLine]: those fade
                // out after a few seconds, which here would leave the whole
                // column blank for as long as the track keeps playing.
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.titleMedium,
                    color = LocalLyricsPanelColors.current.secondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        },
        controls = {
            // While a pick is open the row below gives way to the bar: the two
            // toggles in it would redraw the very lines the pick is indexing, and
            // the status line is the one thing the bar's own Cancel and Share sit
            // where.
            if (picking) {
                Box(Modifier.fillMaxWidth()) { pickBar() }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Slots either side, two buttons wide whether or not the toggles are
                    // drawn, so the status line stays centred as lyrics arrive. Karaoke, on
                    // the right, is there with lyrics or without: it splits the audio itself.
                    Box(
                        Modifier.height(34.dp).widthIn(min = LYRICS_TOGGLE_SLOT),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (hasLyrics) romanizationToggle()
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        LyricsStatusWithChange(
                            status = status,
                            onStatusClick = onStatusClick,
                        )
                    }
                    Box(
                        Modifier.height(34.dp).widthIn(min = LYRICS_TOGGLE_SLOT),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        translationToggle()
                    }
                }
            }
        },
    )
}

private val LYRICS_TOGGLE_SLOT = 76.dp
