package com.music.bitchord.ui.player

import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.icons.SfStyleIcons
import com.music.bitchord.ui.screens.desktopSmoothWheelScroll

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.music.bitchord.ui.components.trackArtSize
import androidx.compose.ui.layout.ContentScale
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.components.ExplicitSongTitle
import com.music.bitchord.ui.components.ArtworkHover
import com.music.bitchord.ui.components.ArtworkHoverMode

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.abs
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import com.music.bitchord.ui.components.RetryableAsyncImage
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.autoplaySectionStart
import kotlin.math.abs
import kotlin.math.roundToInt

/** Queue colors are overridable in the desktop sidebar; Android and the fullscreen player stay white. */
data class QueuePanelColors(
    val primary: Color = Color.White,
    val secondary: Color = Color.White.copy(alpha = 0.55f),
    val heading: Color = Color.White.copy(alpha = 0.75f),
    val muted: Color = Color.White.copy(alpha = 0.40f),
)

val LocalQueuePanelColors = staticCompositionLocalOf { QueuePanelColors() }

/** Desktop injects its actual Settings switch; mobile keeps its existing queue presentation. */
val LocalDesktopQueueAutoplaySwitch =
    staticCompositionLocalOf<(@Composable (Boolean, Boolean, Boolean) -> Unit)?> { null }

/** Desktop Queue Redesign pill controls state (Layout A: AutoPlay/AutoMix; Layout B: Shuffle/Repeat/AutoPlay/AutoMix). */
data class DesktopQueueControls(
    val autoplayEnabled: Boolean,
    val onToggleAutoplay: () -> Unit,
    val automixEnabled: Boolean,
    val onToggleAutomix: () -> Unit,
    val shuffleEnabled: Boolean,
    val onToggleShuffle: () -> Unit,
    val repeatMode: Int,
    val onCycleRepeat: () -> Unit,
    val controlsLocked: Boolean,
)

val LocalDesktopQueueControls = staticCompositionLocalOf<DesktopQueueControls?> { null }

/**
 * Swallows whatever scroll the queue list itself didn't use. The player is a
 * ModalBottomSheet, and the sheet's own nested-scroll handler reads that
 * leftover as "drag me down" — so scrolling the queue would slide the player
 * away. Consuming it here keeps the gesture inside the list.
 *
 * A downward *fling* has to be caught in the pre-phase, before the sheet sees
 * it, but only at the top of the list — otherwise the queue could never fling.
 */
internal fun keepScrollInList(listState: LazyListState) = object : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available

    override suspend fun onPreFling(available: Velocity): Velocity =
        if (available.y > 0f && !listState.canScrollBackward) available else Velocity.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/**
 * How a queue row moves when the running order changes under it.
 *
 * Placement only — the fades are off deliberately. A row Compose treats as
 * removed or inserted goes on being drawn at the slot it used to hold for as
 * long as it takes to fade, and a queue row's background is transparent: the
 * fading copy and whichever row is sliding through that slot both draw their
 * title and artist into the same few pixels, which reads as one song's name
 * printed over another's rather than as anything moving. Without the fades a
 * row that leaves is gone the moment it leaves, so movement is the only thing
 * left to see.
 *
 * Bounded rather than the default spring for a related reason: every track
 * change moves the section boundary — see [autoplaySectionStart] — so the
 * newly current row and the AutoPlay heading trade places, and a low-stiffness
 * spring is still visibly settling that trade long after the track changed.
 */
private val QUEUE_ROW_MOTION = tween<IntOffset>(durationMillis = 200, easing = FastOutSlowInEasing)

/** Softens the list where it meets the header and the scrubber. */
internal fun Modifier.fadingEdges(): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val fade = 28.dp.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = 0f,
                endY = fade,
            ),
            blendMode = BlendMode.DstIn,
        )
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startY = size.height - fade,
                endY = size.height,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/** One track in [InlineQueue], and where it sits in the player's timeline. */
private data class QueueTrack(val timelineIndex: Int, val song: Song, val key: String)

/** The groups a queue row can be dragged within; a drag never leaves its own. */
private enum class QueueSection { USER, CONTEXT, AUTOPLAY }

/** The queue as [InlineQueue] lists it: history, what's playing, then each section in running order. */
private class QueueTracks(
    val nowPlaying: QueueTrack?,
    val user: List<QueueTrack>,
    val context: List<QueueTrack>,
    val autoplay: List<QueueTrack>,
    val history: List<QueueTrack> = emptyList(),
) {
    operator fun get(section: QueueSection): List<QueueTrack> = when (section) {
        QueueSection.USER -> user
        QueueSection.CONTEXT -> context
        QueueSection.AUTOPLAY -> autoplay
    }

    companion object {
        val EMPTY = QueueTracks(null, emptyList(), emptyList(), emptyList(), emptyList())
    }
}

private const val MAX_QUEUE_HISTORY = 25

private fun splitQueue(queue: List<Song>, currentIndex: Int, showHistory: Boolean = false): QueueTracks {
    if (currentIndex !in queue.indices) return QueueTracks.EMPTY
    val seen = HashMap<String, Int>()
    val occurrence = IntArray(queue.size) { i ->
        val id = queue[i].videoId
        seen.getOrDefault(id, 0).also { seen[id] = it + 1 }
    }
    fun track(index: Int, prefix: String): QueueTrack {
        val song = queue[index]
        return QueueTrack(index, song, prefix + "_" + (song.queueEntryId ?: "${song.videoId}#${occurrence[index]}"))
    }
    val history = if (showHistory && currentIndex > 0) {
        val from = (currentIndex - MAX_QUEUE_HISTORY).coerceAtLeast(0)
        (from until currentIndex).map { idx -> track(idx, "history") }
    } else {
        emptyList()
    }
    val user = ArrayList<QueueTrack>()
    val context = ArrayList<QueueTrack>()
    val autoplay = ArrayList<QueueTrack>()
    for (index in currentIndex + 1 until queue.size) {
        when (queue[index].queueTier) {
            QueueTier.USER_QUEUE -> user += track(index, "user")
            QueueTier.CONTEXT -> context += track(index, "context")
            QueueTier.AUTOPLAY -> autoplay += track(index, "autoplay")
        }
    }
    return QueueTracks(track(currentIndex, "np"), user, context, autoplay, history)
}

/** Placement-only item motion; see [QUEUE_ROW_MOTION]. */
private fun LazyItemScope.queueMotion(): Modifier =
    Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = QUEUE_ROW_MOTION)

/** The live queue, in the player itself. */
@Composable
fun DesktopVideoQueue(
    queue: List<Song>, currentIndex: Int, autoplayEnabled: Boolean, controlsLocked: Boolean,
    onJumpTo: (Int) -> Unit, onRemove: (Int) -> Unit, onMove: (Int, Int) -> Unit,
    onClear: () -> Unit, onDragActiveChange: (Boolean) -> Unit = {}, modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
) = InlineQueue(queue, currentIndex, autoplayEnabled, controlsLocked, onJumpTo, onRemove,
    onMove, onClear, onDragActiveChange = onDragActiveChange,
    modifier = modifier.padding(horizontal = 18.dp), showTitle = false, edgeToEdge = false, isPlaying = isPlaying)

@Composable
internal fun InlineQueue(
    queue: List<Song>,
    currentIndex: Int,
    autoplayEnabled: Boolean,
    /**
     * Read-only: the party's running order is the host's while this is set, so
     * the queue is here to be looked at and scrolled, not worked.
     */
    controlsLocked: Boolean,
    onJumpTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onClear: () -> Unit,
    onScrollingChange: (Boolean) -> Unit = {},
    onDragActiveChange: (Boolean) -> Unit = {},
    /** Phone only: let queue scrolling dismiss/restore the lower half player. */
    collapsePlayerOnScroll: Boolean = false,
    onRevealPlayer: () -> Unit = {},
    onHidePlayer: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** The desktop side panel supplies the shared Lyrics / Queue / Now playing header. */
    showTitle: Boolean = true,
    edgeToEdge: Boolean = true,
    isPlaying: Boolean? = null,
    translucentAutoplaySwitch: Boolean = true,
    showFourButtonControls: Boolean = false,
    selecting: Boolean = false,
    selectedIndices: Set<Int> = emptySet(),
    onToggleSelecting: (() -> Unit)? = null,
    onToggleSelect: ((Int) -> Unit)? = null,
    bottomOverlay: (@Composable () -> Unit)? = null,
) {
    val colors = LocalQueuePanelColors.current
    val showHistory by PlayerSettings.showQueueHistory.collectAsStateWithLifecycle()
    val autoplaySwitch = LocalDesktopQueueAutoplaySwitch.current
    val desktopControls = LocalDesktopQueueControls.current
    val listState = rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect(onScrollingChange)
    }
    val keepScroll = remember(listState) { keepScrollInList(listState) }
    val controlsOnScroll = rememberPlayerControlsOnScroll(
        enabled = collapsePlayerOnScroll,
        onReveal = onRevealPlayer,
        onHide = onHidePlayer,
    )
    val tracks = remember(queue, currentIndex, showHistory) { splitQueue(queue, currentIndex, showHistory) }
    val drag = rememberQueueDrag(listState, tracks, onMove, onDragActiveChange)
    val nowPlaying = tracks.nowPlaying
    val contextSong = tracks.context.firstOrNull()?.song
    val contextTitle = contextSong?.playbackSource?.takeIf { it.isNotBlank() }
        ?: contextSong?.albumName?.takeIf { it.isNotBlank() }
        ?: nowPlaying?.song?.playbackSource?.takeIf { it.isNotBlank() }
        ?: nowPlaying?.song?.albumName?.takeIf { it.isNotBlank() }
    val playingFrom = nowPlaying?.song?.let { song ->
        song.playbackSource?.takeIf { it.isNotBlank() }
            ?: song.radioName?.takeIf { it.isNotBlank() }
            ?: contextTitle
    }

    // Back to the top on a track change — snapped the first time, animated
    // after — but never mid-drag, which would pull the list from under the finger.
    var hasScrolledOnce by remember { mutableStateOf(false) }
    LaunchedEffect(currentIndex) {
        val scrolledAway = listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0
        if (drag.held == null && nowPlaying != null && scrolledAway) {
            if (hasScrolledOnce) {
                listState.animateScrollToItem(0)
            } else {
                listState.scrollToItem(0)
                hasScrolledOnce = true
            }
        }
    }

    val sourceLabel: @Composable () -> Unit = {
        if (autoplaySwitch != null && nowPlaying != null) {
            Text(
                text = stringResource(Res.string.playing_from, playingFrom ?: stringResource(Res.string.queue)),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
            )
        }
    }
    Column(modifier.fillMaxWidth()) {
        // The regular desktop sidebar already owns its Queue header.
        // Desktop Queue Redesign moves "Playing from ..." below "Continue Playing".
        if (desktopControls == null && !showTitle) sourceLabel()
        val hasUpcoming = tracks.user.isNotEmpty() || tracks.context.isNotEmpty() || tracks.autoplay.isNotEmpty()
        if (showTitle || tracks.user.isNotEmpty() || (onToggleSelecting != null && hasUpcoming)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (showTitle) {
                    Text(
                        text = stringResource(Res.string.queue),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (onToggleSelecting != null && (hasUpcoming || selecting) && !controlsLocked) {
                    Text(
                        text = if (selecting) "Done" else "Select",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selecting) colors.primary else colors.secondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onToggleSelecting)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                if (tracks.user.isNotEmpty() && !selecting) {
                    QueueClearButton(MaterialTheme.typography.titleMedium, controlsLocked, onClear)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        if (desktopControls == null && showTitle) sourceLabel()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = bottomOverlay != null)
                .then(if (edgeToEdge) Modifier.bleedHorizontally(PLAYER_GUTTER) else Modifier)
                .fadingEdges(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .desktopSmoothWheelScroll(listState)
                    // Without this the sheet treats the list's leftover scroll as a
                    // drag on itself and slides the whole player away.
                    .nestedScroll(keepScroll)
                    .then(if (collapsePlayerOnScroll) Modifier.nestedScroll(controlsOnScroll) else Modifier),
                contentPadding = PaddingValues(horizontal = if (edgeToEdge) PLAYER_GUTTER else 0.dp),
            ) {
                if (tracks.history.isNotEmpty()) {
                    item(key = "header-history") {
                        QueueHeading(
                            title = "History",
                            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
                        )
                    }
                    items(tracks.history, key = { it.key }) { track ->
                        InlineQueueRow(
                            song = track.song,
                            isCurrent = false,
                            onClick = { onJumpTo(track.timelineIndex) },
                            onRemove = { onRemove(track.timelineIndex) },
                            locked = controlsLocked,
                            modifier = Modifier.alpha(0.68f).then(queueMotion()),
                        )
                    }
                }
                if (nowPlaying != null) {
                    item(key = "header-now-playing") {
                        QueueHeading(
                            title = stringResource(Res.string.now_playing),
                            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                        )
                    }
                    item(key = nowPlaying.key) {
                        InlineQueueRow(
                            song = nowPlaying.song,
                            isCurrent = true,
                            isPlaying = isPlaying,
                            onClick = { onJumpTo(nowPlaying.timelineIndex) },
                            onRemove = { onRemove(nowPlaying.timelineIndex) },
                            locked = controlsLocked,
                            modifier = queueMotion(),
                        )
                    }
                }
                if (tracks.user.isNotEmpty()) {
                    item(key = "header-user-queue") {
                        QueueHeading(
                            title = stringResource(Res.string.next_in_queue),
                            modifier = Modifier.padding(top = 16.dp, bottom = 6.dp).then(queueMotion()),
                        ) {
                            if (!selecting) QueueClearButton(MaterialTheme.typography.labelLarge, controlsLocked, onClear)
                        }
                    }
                    queueSection(tracks.user, QueueSection.USER, drag, controlsLocked, onJumpTo, onRemove, selecting, selectedIndices, onToggleSelect)
                }
                if (tracks.context.isNotEmpty()) {
                    item(key = "header-context") {
                        QueueHeading(
                            title = if (contextTitle != null) {
                                stringResource(Res.string.next_from, contextTitle)
                            } else {
                                stringResource(Res.string.queue)
                            },
                            modifier = Modifier.padding(top = 16.dp, bottom = 6.dp).then(queueMotion()),
                        )
                    }
                    queueSection(tracks.context, QueueSection.CONTEXT, drag, controlsLocked, onJumpTo, onRemove, selecting, selectedIndices, onToggleSelect)
                }
                // Keep the desktop header visible when off so the setting is reversible.
                if (desktopControls != null || autoplaySwitch != null || autoplayEnabled || tracks.autoplay.isNotEmpty()) {
                    item(key = "autoplay-heading") {
                        if (desktopControls != null) {
                            ContinuePlayingSectionHeader(
                                controls = desktopControls,
                                showFourButtonControls = showFourButtonControls,
                                playingFrom = playingFrom,
                                modifier = queueMotion(),
                            )
                        } else {
                            AutoplayHeading(
                                hasTracks = tracks.autoplay.isNotEmpty(),
                                autoplayEnabled = autoplayEnabled,
                                modifier = queueMotion(),
                                toggle = if (autoplaySwitch != null) {
                                    { autoplaySwitch(autoplayEnabled, !controlsLocked, translucentAutoplaySwitch) }
                                } else null,
                            )
                        }
                    }
                    queueSection(tracks.autoplay, QueueSection.AUTOPLAY, drag, controlsLocked, onJumpTo, onRemove, selecting, selectedIndices, onToggleSelect)
                }
            }
            // The held row, drawn over the list where the finger is.
            drag.held?.let { held ->
                Box(Modifier.matchParentSize().padding(horizontal = PLAYER_GUTTER)) {
                    InlineQueueRow(
                        song = held.song,
                        isCurrent = false,
                        onClick = {},
                        onRemove = {},
                        draggable = true,
                        lifted = true,
                        modifier = Modifier.offset { IntOffset(0, drag.heldTop.roundToInt()) },
                    )
                }
            }
        }
        bottomOverlay?.invoke()
    }
}

private fun LazyListScope.queueSection(
    rows: List<QueueTrack>,
    section: QueueSection,
    drag: QueueDrag,
    locked: Boolean,
    onJumpTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    selecting: Boolean = false,
    selectedIndices: Set<Int> = emptySet(),
    onToggleSelect: ((Int) -> Unit)? = null,
) {
    items(rows, key = { it.key }) { track ->
        val held = drag.held?.key == track.key
        if (held) {
            DisposableEffect(Unit) { onDispose { drag.end(track.key) } }
        }
        val selected = selecting && track.timelineIndex in selectedIndices
        InlineQueueRow(
            song = track.song,
            isCurrent = false,
            onClick = {
                if (selecting && onToggleSelect != null) onToggleSelect(track.timelineIndex)
                else onJumpTo(track.timelineIndex)
            },
            onRemove = { onRemove(track.timelineIndex) },
            locked = locked,
            draggable = !locked && !selecting,
            selecting = selecting,
            selected = selected,
            onDragStart = { drag.start(track.key, section) },
            onDrag = drag::drag,
            onDragEnd = { drag.end(track.key) },
            modifier = if (held) Modifier.alpha(0f) else queueMotion(),
        )
    }
}

@Composable
private fun QueueHeading(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val colors = LocalQueuePanelColors.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.heading,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

@Composable
private fun QueueClearButton(style: TextStyle, locked: Boolean, onClear: () -> Unit) {
    val colors = LocalQueuePanelColors.current
    Text(
        text = stringResource(Res.string.clear),
        style = style,
        color = colors.primary.copy(alpha = if (locked) 0.25f else 0.75f),
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .clickable(enabled = !locked, onClick = onClear)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun ContinuePlayingSectionHeader(
    controls: DesktopQueueControls,
    showFourButtonControls: Boolean,
    playingFrom: String?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalQueuePanelColors.current
    val enabled = !controls.controlsLocked
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 10.dp),
    ) {
        if (showFourButtonControls) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QueueModePillButton(
                    icon = BitChordIcons.Shuffle,
                    label = null,
                    contentDescription = stringResource(
                        if (controls.shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off,
                    ),
                    active = controls.shuffleEnabled,
                    enabled = enabled,
                    onClick = controls.onToggleShuffle,
                    modifier = Modifier.weight(1f),
                )
                QueueModePillButton(
                    icon = if (controls.repeatMode == RepeatModes.ONE) BitChordIcons.RepeatOne else BitChordIcons.Repeat,
                    label = null,
                    contentDescription = when (controls.repeatMode) {
                        RepeatModes.ONE -> stringResource(Res.string.repeat_one)
                        RepeatModes.ALL -> stringResource(Res.string.repeat_all)
                        else -> stringResource(Res.string.repeat_off)
                    },
                    active = controls.repeatMode != RepeatModes.OFF,
                    enabled = enabled,
                    onClick = controls.onCycleRepeat,
                    modifier = Modifier.weight(1f),
                )
                QueueModePillButton(
                    icon = BitChordIcons.Infinity,
                    label = null,
                    contentDescription = stringResource(Res.string.autoplay),
                    active = controls.autoplayEnabled,
                    enabled = enabled,
                    onClick = controls.onToggleAutoplay,
                    modifier = Modifier.weight(1f),
                )
                QueueModePillButton(
                    icon = BitChordIcons.AutoMix,
                    label = null,
                    contentDescription = "AutoMix",
                    active = controls.automixEnabled,
                    enabled = enabled,
                    onClick = controls.onToggleAutomix,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QueueModePillButton(
                    icon = BitChordIcons.Infinity,
                    label = stringResource(Res.string.autoplay),
                    contentDescription = stringResource(Res.string.autoplay),
                    active = controls.autoplayEnabled,
                    enabled = enabled,
                    onClick = controls.onToggleAutoplay,
                    modifier = Modifier.weight(1f),
                )
                QueueModePillButton(
                    icon = BitChordIcons.AutoMix,
                    label = "AutoMix",
                    contentDescription = "AutoMix",
                    active = controls.automixEnabled,
                    enabled = enabled,
                    onClick = controls.onToggleAutomix,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Continue Playing",
            style = MaterialTheme.typography.titleMedium,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(Res.string.playing_from, playingFrom ?: stringResource(Res.string.queue)),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun QueueModePillButton(
    icon: ImageVector,
    label: String?,
    contentDescription: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalQueuePanelColors.current
    val bg by animateColorAsState(
        targetValue = if (active) Color(0xFFE5E0E0) else colors.primary.copy(alpha = 0.13f),
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "queueModePillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) Color(0xFF161414) else colors.primary.copy(alpha = 0.92f),
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "queueModePillContent",
    )
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = modifier
            .height(36.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(bg, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (label != null) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(18.dp),
        )
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AutoplayHeading(
    hasTracks: Boolean,
    modifier: Modifier = Modifier,
    autoplayEnabled: Boolean = true,
    toggle: (@Composable () -> Unit)? = null,
) {
    val colors = LocalQueuePanelColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            BitChordIcons.Infinity,
            contentDescription = null,
            tint = colors.heading,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = if (toggle != null) Modifier.weight(1f) else Modifier) {
            Text(
                text = stringResource(Res.string.autoplay),
                style = MaterialTheme.typography.titleMedium,
                color = colors.primary,
            )
            Text(
                text = stringResource(
                    when {
                        toggle != null && !autoplayEnabled -> Res.string.autoplay_off
                        hasTracks -> Res.string.autoplay_queue_description
                        else -> Res.string.autoplay_empty_description
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondary,
            )
        }
        if (toggle != null) {
            Spacer(Modifier.width(12.dp))
            toggle()
        }
    }
}

/**
 * How far in from either end of the queue a held row starts scrolling the list,
 * and how fast it scrolls once it is all the way at the edge.
 *
 * The zone is a shade deeper than the 28.dp the list fades out over, so the
 * list is already moving by the time the row begins to disappear into the fade
 * rather than only once it has. The speed at the edge is about six rows a
 * second: quick enough to cross a long queue without waiting on it, slow
 * enough to still read the titles going past and stop on the right one.
 */
private val QUEUE_EDGE_SCROLL_ZONE = 40.dp
private val QUEUE_EDGE_SCROLL_SPEED = 340.dp

/**
 * The pace, in pixels a second, to scroll a list at while a row occupying
 * [top] to [bottom] is held in a viewport spanning [viewportStart] to
 * [viewportEnd] — negative towards the start of the list, positive towards its
 * end, and zero while the row is clear of both edges.
 *
 * Ramped by how far into the [zone] the row has reached, so how fast the queue
 * goes by stays the user's to choose — but from a fifth of [speed] rather than
 * from nothing, since a row just inside the zone should visibly move the list
 * instead of creeping a pixel a second until it is pushed further. A viewport
 * too short to hold the row clear of both edges at once scrolls neither way,
 * rather than picking one arbitrarily and running away with it.
 */
fun edgeScrollSpeed(
    top: Float,
    bottom: Float,
    viewportStart: Int,
    viewportEnd: Int,
    zone: Float,
    speed: Float,
): Float {
    if (zone <= 0f) return 0f
    val intoStart = (viewportStart + zone) - top
    val intoEnd = bottom - (viewportEnd - zone)
    val reach = when {
        intoStart > 0f && intoEnd <= 0f -> -intoStart
        intoEnd > 0f && intoStart <= 0f -> intoEnd
        else -> return 0f
    }
    val ramp = speed * (0.2f + 0.8f * (abs(reach) / zone).coerceAtMost(1f))
    return if (reach < 0f) -ramp else ramp
}

@Composable
private fun rememberQueueDrag(
    listState: LazyListState,
    tracks: QueueTracks,
    onMove: (Int, Int) -> Unit,
    onActiveChange: (Boolean) -> Unit,
): QueueDrag {
    val drag = remember(listState) { QueueDrag(listState) }
    drag.tracks = tracks
    drag.onMove = onMove
    drag.onActiveChange = onActiveChange
    with(LocalDensity.current) {
        drag.edgeZone = QUEUE_EDGE_SCROLL_ZONE.toPx()
        drag.edgeSpeed = QUEUE_EDGE_SCROLL_SPEED.toPx()
    }
    // Held near either edge, the row scrolls the list under itself. The finger
    // stays put, so each frame's scroll is settled as if the list had moved and
    // the row hadn't — it swaps through the rows going past on the same terms.
    val direction = drag.autoScrollDir
    LaunchedEffect(drag, direction) {
        if (direction == 0) return@LaunchedEffect
        listState.scroll {
            var previous = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                // A dropped frame paid back in full lands as a lurch, so it isn't.
                val seconds = ((now - previous) / 1_000_000_000f).coerceAtMost(1f / 30f)
                previous = now
                // Nowhere left to scroll: let go of the list rather than spin.
                if (scrollBy(drag.autoScrollSpeed * seconds) == 0f) break
                drag.scrolled()
            }
        }
    }
    return drag
}

/**
 * The one drag [InlineQueue] can have at a time.
 *
 * Everything turns on [heldCenter], where the finger holds the row's centre in
 * the list's viewport. Only the finger moves it. Swaps are read off the live
 * layout against it, each sent to the player the moment the row crosses a
 * neighbour, and the row itself is drawn at [heldTop] by an overlay — never
 * from its own slot, which jumps a whole row the frame a swap lands.
 */
private class QueueDrag(private val listState: LazyListState) {
    var tracks = QueueTracks.EMPTY
    var onMove: (Int, Int) -> Unit = { _, _ -> }

    /** See [PartySync.beginQueueDrag]: a jam hears about the reorder once, on drop. */
    var onActiveChange: (Boolean) -> Unit = {}

    /** [QUEUE_EDGE_SCROLL_ZONE] and [QUEUE_EDGE_SCROLL_SPEED], in pixels. */
    var edgeZone = 0f
    var edgeSpeed = 0f

    /** The row being moved; null at rest. */
    var held by mutableStateOf<QueueTrack?>(null)
        private set

    /** Where the held row is drawn: its top in the viewport, kept on screen. */
    var heldTop by mutableFloatStateOf(0f)
        private set

    /** -1, 0 or 1 — state, because it starts and stops the scroll loop. */
    var autoScrollDir by mutableIntStateOf(0)
        private set

    /** Signed, px a second. Not state: only the loop reads it, once a frame. */
    var autoScrollSpeed = 0f
        private set

    private var section = QueueSection.USER
    private var heldCenter = 0f
    private var heldSize = 0

    /** Where the last swap sent will put the row, until the list shows it there. */
    private var awaiting: Int? = null

    fun start(key: String, section: QueueSection) {
        val track = tracks[section].firstOrNull { it.key == key } ?: return
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        this.section = section
        heldSize = item.size
        heldCenter = item.offset + item.size / 2f
        heldTop = item.offset.toFloat()
        awaiting = null
        held = track
        onActiveChange(true)
    }

    fun drag(deltaY: Float) = settle(deltaY)

    fun scrolled() = settle(0f)

    fun end(key: String) {
        if (held?.key != key) return
        held = null
        awaiting = null
        setAutoScroll(0f)
        onActiveChange(false)
    }

    private fun settle(deltaY: Float) {
        val key = held?.key ?: return
        val rows = tracks[section]
        val info = listState.layoutInfo
        val items = info.visibleItemsInfo
        val half = heldSize / 2f

        // Stopped at the ends of its own section where those are on screen,
        // rather than running on past them into rows it can't trade with.
        var center = heldCenter + deltaY
        rows.firstOrNull()?.let { first ->
            items.firstOrNull { it.key == first.key }?.let { center = center.coerceAtLeast(it.offset + half) }
        }
        rows.lastOrNull()?.let { last ->
            items.firstOrNull { it.key == last.key }?.let { center = center.coerceAtMost(it.offset + it.size - half) }
        }
        heldCenter = center
        val top = center - half
        val minTop = info.viewportStartOffset.toFloat()
        heldTop = top.coerceIn(minTop, (info.viewportEndOffset - heldSize).toFloat().coerceAtLeast(minTop))

        // Its slot is out of view: nothing to swap against until the list brings it back.
        val dragged = items.firstOrNull { it.key == key } ?: return setAutoScroll(0f)
        aimAutoScroll(top, key, rows)

        // A swap already sent but not laid out yet — deciding another off the
        // old layout would send the same one twice.
        awaiting?.let {
            if (dragged.index != it) return
            awaiting = null
        }
        val target = items
            .filter { item -> item.key != key && rows.any { it.key == item.key } }
            .minByOrNull { abs(it.offset + it.size / 2f - center) }
            ?: return
        // Half a row of overlap per swap, so a row isn't traded back and forth
        // over a single pixel of travel.
        if (abs(center - (target.offset + target.size / 2f)) > target.size / 2f) return
        // LazyColumn keeps its place by the key of its first visible row; move
        // that row while there's list above it and the whole list follows it
        // along by a row. Waiting a few frames for the scroll to bring in the
        // next row up avoids it.
        if (target.index == listState.firstVisibleItemIndex && listState.canScrollBackward) return
        val from = rows.firstOrNull { it.key == key }?.timelineIndex ?: return
        val to = rows.firstOrNull { it.key == target.key }?.timelineIndex ?: return
        onMove(from, to)
        awaiting = target.index
    }

    /** Only while there's a row that way to trade with, and list left to scroll. */
    private fun aimAutoScroll(top: Float, key: String, rows: List<QueueTrack>) {
        val info = listState.layoutInfo
        val speed = edgeScrollSpeed(
            top = top,
            bottom = top + heldSize,
            viewportStart = info.viewportStartOffset,
            viewportEnd = info.viewportEndOffset,
            zone = edgeZone,
            speed = edgeSpeed,
        )
        val blocked = when {
            speed < 0f -> rows.firstOrNull()?.key == key || !listState.canScrollBackward
            speed > 0f -> rows.lastOrNull()?.key == key || !listState.canScrollForward
            else -> true
        }
        setAutoScroll(if (blocked) 0f else speed)
    }

    private fun setAutoScroll(speed: Float) {
        autoScrollSpeed = speed
        val direction = when {
            speed > 0f -> 1
            speed < 0f -> -1
            else -> 0
        }
        if (autoScrollDir != direction) autoScrollDir = direction
    }
}

@Composable
private fun InlineQueueRow(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean? = null,
    /** @see InlineQueue */
    locked: Boolean = false,
    /** Shows the handle; drags on it go to the callbacks below. */
    draggable: Boolean = false,
    selecting: Boolean = false,
    selected: Boolean = false,
    /** The copy drawn under the finger while the row is being moved. */
    lifted: Boolean = false,
    onDragStart: () -> Unit = {},
    onDrag: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
) {
    val colors = LocalQueuePanelColors.current
    val rowHoverInteraction = remember { MutableInteractionSource() }
    val rowHovered by rowHoverInteraction.collectIsHoveredAsState()
    val rowBackground by animateColorAsState(
        targetValue = when {
            selected -> colors.primary.copy(alpha = 0.14f)
            lifted -> colors.primary.copy(alpha = 0.06f)
            rowHovered -> colors.primary.copy(alpha = 0.075f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
        label = "queue-row-hover-background",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hoverable(rowHoverInteraction)
            .clip(RoundedCornerShape(8.dp))
            .background(rowBackground, RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = rowHoverInteraction,
                indication = null,
                enabled = !locked,
                onClick = onClick,
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            if (selected) {
                Icon(
                    imageVector = SfStyleIcons.CheckCircle,
                    contentDescription = "Selected",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, colors.muted.copy(alpha = 0.7f), CircleShape),
                )
            }
            Spacer(Modifier.width(8.dp))
        } else if (draggable) {
            Icon(
                SfStyleIcons.DragHandle,
                contentDescription = stringResource(Res.string.drag_to_reorder),
                tint = colors.muted,
                modifier = Modifier
                    .size(20.dp)
                    // The glyph sits well inset in its own box; this pulls it
                    // back to the row's edge.
                    .offset(x = (-4).dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { onDragStart() },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() },
                            onDrag = { change, amount ->
                                change.consume()
                                onDrag(amount.y)
                            },
                        )
                    },
            )
            Spacer(Modifier.width(4.dp))
        }
        ArtworkHover(
            modifier = Modifier.trackArtSize(44.dp, song.isVideo).testTag("queue-art-${song.videoId}").thumbnailBorder(RoundedCornerShape(6.dp)),
            shape = RoundedCornerShape(6.dp),
            mode = ArtworkHoverMode.DARKEN_AND_PLAY,
            hovered = rowHovered && !locked,
            isPlaying = isCurrent && isPlaying == true,
        ) {
            val artUrl = rememberRemoteArtworkUrl(song)
            RetryableAsyncImage(
                url = artUrl,
                contentScale = ContentScale.Crop,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().background(colors.primary.copy(alpha = 0.08f)),
            )
        }

        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) colors.primary else colors.primary.copy(alpha = 0.92f),
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isCurrent && isPlaying == null) {
            Icon(
                SfStyleIcons.GraphicEq,
                contentDescription = stringResource(Res.string.now_playing),
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        if (!locked) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SfStyleIcons.Close,
                    contentDescription = stringResource(Res.string.remove_from_queue),
                    tint = colors.secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
