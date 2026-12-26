package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.desktop.icons.DesktopIcons

import com.music.bitchord.ui.screens.desktopTopScrollFade

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.music.bitchord.data.SongInfo
import com.music.bitchord.data.SongInfoRepository
import com.music.bitchord.data.compactCount
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.openableArtists
import com.music.bitchord.ui.icons.BitChordIcons
import kotlin.math.roundToInt

/** Carries the origin of a row menu without changing the player or other page menus. */
internal data class DesktopPageSongMenuTarget(val song: Song, val fromHome: Boolean = false)

/** The verbs the song menu needs that the player does not otherwise know about. */
internal data class DesktopSongActions(
    val signedIn: Boolean,
    val disliked: Boolean,
    val downloaded: Boolean,
    val downloadInProgress: Boolean,
    val sleepTimerMinutes: Int?,
    val sleepAfterTrack: Boolean,
    val onToggleDislike: (Song) -> Unit,
    val onAddToPlaylist: (Song) -> Unit,
    val onDownload: (Song) -> Unit,
    val onRemoveDownload: (Song) -> Unit,
    val onStartRadio: (Song) -> Unit,
    val onPlayNext: (Song) -> Unit,
    val onAddToQueue: (Song) -> Unit,
    val onOpenAlbum: (String) -> Unit,
    val onOpenArtist: (String) -> Unit,
    val onOpenArtistCredit: ((ArtistRef) -> Unit)? = null,
    val onOpenArtistPicker: ((Song, List<ArtistRef>) -> Unit)? = null,
    val onSleepTimer: (Int?) -> Unit,
    val onSleepAfterTrack: () -> Unit,
    val onShare: (Song) -> Unit,
    val onRemoveHistory: ((Song) -> Unit)? = null,
    val onSwitchMediaVersion: (() -> Unit)? = null,
    val onRemoveFromPlaylist: (() -> Unit)? = null,
)

/** The "…" beside the player's heart, and the menu it opens. */
@Composable
internal fun DesktopSongMenuAnchor(
    song: Song,
    liked: Boolean,
    actions: DesktopSongActions,
    onToggleLike: () -> Unit,
    onRevertToOriginal: (() -> Unit)?,
    onUpgradeQuality: (() -> Unit)?,
    modifier: Modifier = Modifier,
    buttonTint: Color = DesktopForeground.copy(alpha = 0.75f),
) {
    var open by remember(song.videoId) { mutableStateOf(false) }
    val anchorId = remember(song.videoId) { Any() }
    var buttonBounds by remember { mutableStateOf<Rect?>(null) }
    Box(modifier) {
        DesktopMoreButton(
            onClick = { open = true },
            modifier = Modifier.onGloballyPositioned { buttonBounds = it.boundsInRoot() },
            tint = buttonTint,
        )
        if (open) {
            DesktopSongMenuFor(
                song = song,
                liked = liked,
                actions = actions,
                onToggleLike = onToggleLike,
                onRevertToOriginal = onRevertToOriginal,
                onUpgradeQuality = onUpgradeQuality,
                onDismiss = { open = false },
                anchor = buttonBounds,
                overlayAnchor = true,
                anchorId = anchorId,
            )
        }
    }
}

/** The menu [DesktopSongMenuAnchor] opens, for a caller that has its own button. */
@Composable
internal fun DesktopSongMenuFor(
    song: Song,
    liked: Boolean,
    actions: DesktopSongActions,
    onToggleLike: () -> Unit,
    onRevertToOriginal: (() -> Unit)?,
    onUpgradeQuality: (() -> Unit)?,
    onDismiss: () -> Unit,
    miniPlayerActions: DesktopMiniPlayerMenuActions? = null,
    onAutomixOverview: (() -> Unit)? = null,
    showSleepTimer: Boolean = true,
    anchor: Rect? = null,
    overlayAnchor: Boolean = false,
    anchorId: Any? = null,
) {
    val close = onDismiss
    DesktopSongMenu(
        song = song,
        signedIn = actions.signedIn,
        likeStatus = when {
            liked -> LikeStatus.LIKE
            actions.disliked -> LikeStatus.DISLIKE
            else -> LikeStatus.INDIFFERENT
        },
        downloaded = actions.downloaded,
        downloadInProgress = actions.downloadInProgress,
        sleepTimerMinutes = actions.sleepTimerMinutes,
        sleepAfterTrack = actions.sleepAfterTrack,
        onRevertToOriginal = onRevertToOriginal?.let { { it(); close() } },
        onUpgradeQuality = onUpgradeQuality?.let { { it(); close() } },
        // Rating and downloads stay open: the menu reports the new state in place, and
        // closing it is the one way not to see that the action took effect.
        onToggleLike = onToggleLike,
        onToggleDislike = { actions.onToggleDislike(song) },
        onAddToPlaylist = { actions.onAddToPlaylist(song); close() },
        onDownload = { actions.onDownload(song) },
        onRemoveDownload = { actions.onRemoveDownload(song); close() },
        onStartRadio = { actions.onStartRadio(song); close() },
        onPlayNext = { actions.onPlayNext(song); close() },
        onAddToQueue = { actions.onAddToQueue(song); close() },
        onOpenAlbum = { id -> actions.onOpenAlbum(id); close() },
        onOpenArtist = { id -> actions.onOpenArtist(id); close() },
        onOpenArtistCredit = actions.onOpenArtistCredit?.let { cb -> { ref -> cb(ref); close() } },
        onOpenArtistPicker = actions.onOpenArtistPicker?.let { cb -> { s, list -> cb(s, list); close() } },
        onSleepTimer = { actions.onSleepTimer(it); close() },
        onSleepAfterTrack = { actions.onSleepAfterTrack(); close() },
        onShare = { actions.onShare(song); close() },
        onSwitchMediaVersion = actions.onSwitchMediaVersion?.let { { it(); close() } },
        onDismiss = close,
        onRemoveHistory = actions.onRemoveHistory?.let { remove -> { remove(song); close() } },
        onRemoveFromPlaylist = actions.onRemoveFromPlaylist?.let { remove -> { remove(); close() } },
        miniPlayerActions = miniPlayerActions,
        onAutomixOverview = onAutomixOverview?.let { { it(); close() } },
        showSleepTimer = showSleepTimer,
        anchor = anchor,
        overlayAnchor = overlayAnchor,
        anchorId = anchorId,
    )
}

/** In-place Add to playlist / New playlist callbacks for the song context menu. */
internal data class DesktopPlaylistMenuActions(
    val accountPlaylists: List<UserPlaylist>,
    val localPlaylists: List<DesktopPlaylist>,
    val signedIn: Boolean,
    val busy: Boolean,
    val error: String?,
    val onClearError: () -> Unit,
    val onPickAccount: (Song, UserPlaylist, () -> Unit) -> Unit,
    val onPickLocal: (Song, DesktopPlaylist, () -> Unit) -> Unit,
    val onCreate: (Song, String, PlaylistPrivacy, () -> Unit) -> Unit,
)

internal val LocalDesktopPlaylistMenuActions = compositionLocalOf<DesktopPlaylistMenuActions?> { null }

private enum class DesktopSongMenuPage {
    MAIN,
    SLEEP_TIMER,
    ADD_TO_PLAYLIST,
    NEW_PLAYLIST,
}

/** Everything the player can do to the track it is playing, in one menu. */
@Composable
internal fun DesktopSongMenu(
    song: Song,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    downloaded: Boolean,
    downloadInProgress: Boolean,
    onRemoveDownload: () -> Unit,
    sleepTimerMinutes: Int?,
    sleepAfterTrack: Boolean,
    /** Sends the playing track back to YouTube's own upload and keeps it there. */
    onRevertToOriginal: (() -> Unit)?,
    /** The way back from a revert, for a track pinned to YouTube's own upload. */
    onUpgradeQuality: (() -> Unit)?,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onStartRadio: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onOpenAlbum: ((String) -> Unit)?,
    onOpenArtist: ((String) -> Unit)?,
    onOpenArtistCredit: ((ArtistRef) -> Unit)? = null,
    onOpenArtistPicker: ((Song, List<ArtistRef>) -> Unit)? = null,
    onSleepTimer: (Int?) -> Unit,
    onSleepAfterTrack: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    onRemoveHistory: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onSwitchMediaVersion: (() -> Unit)? = null,
    miniPlayerActions: DesktopMiniPlayerMenuActions? = null,
    onAutomixOverview: (() -> Unit)? = null,
    showSleepTimer: Boolean = true,
    anchor: Rect? = null,
    overlayAnchor: Boolean = false,
    anchorId: Any? = null,
) {
    val modalPortal = LocalDesktopModalPortal.current
    val playlistMenu = LocalDesktopPlaylistMenuActions.current
    val activeDownloads by DesktopDownloadQueue.active.collectAsState()
    val downloadState = activeDownloads[song.videoId]?.state
    var menuPage by remember(song.videoId, showSleepTimer) { mutableStateOf(DesktopSongMenuPage.MAIN) }
    var customTimer by remember(song.videoId, showSleepTimer) { mutableStateOf(false) }
    if (showSleepTimer && customTimer) {
        DesktopCustomSleepTimerDialog(
            onSleepTimer = onSleepTimer,
            onDismiss = { customTimer = false },
        )
    }
    val liked = likeStatus == LikeStatus.LIKE
    val disliked = likeStatus == LikeStatus.DISLIKE
    var showingSongInfo by remember(song.videoId) { mutableStateOf(false) }
    if (showingSongInfo) {
        DesktopSongInfoDialog(
            song = song,
            onDismiss = { showingSongInfo = false },
        )
    }
    // A local file or a finished download has no YouTube identity behind it to rate, queue into a
    // playlist, fetch again, or share a link for.
    val isOffline = song.localUri != null
    val activePage = if (!showSleepTimer && menuPage == DesktopSongMenuPage.SLEEP_TIMER) {
        DesktopSongMenuPage.MAIN
    } else {
        menuPage
    }
    val isPlaylistPage =
        activePage == DesktopSongMenuPage.ADD_TO_PLAYLIST || activePage == DesktopSongMenuPage.NEW_PLAYLIST

    DesktopMenuSurface(
        onDismiss = onDismiss,
        anchor = anchor,
        maxWidth = if (isPlaylistPage) 292.dp else 248.dp,
        animateSize = false,
        overlayAnchor = overlayAnchor,
        anchorId = anchorId,
    ) {
        val reduceAnimation = DesktopAppearanceSettings.reduceAnimation.value
        AnimatedContent(
            targetState = activePage,
            transitionSpec = {
                if (reduceAnimation) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    val forward = when {
                        initialState == DesktopSongMenuPage.MAIN && targetState != DesktopSongMenuPage.MAIN -> true
                        initialState == DesktopSongMenuPage.ADD_TO_PLAYLIST && targetState == DesktopSongMenuPage.NEW_PLAYLIST -> true
                        else -> false
                    }
                    val slideIn = slideInHorizontally(
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    ) { if (forward) it / 4 else -it / 4 }
                    val slideOut = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                    ) { if (forward) -it / 4 else it / 4 }
                    (slideIn + fadeIn(tween(200))) togetherWith (slideOut + fadeOut(tween(130))) using
                        SizeTransform(clip = true) { _, _ ->
                            tween(durationMillis = 200, easing = FastOutSlowInEasing)
                        }
                }
            },
            label = "desktop-song-menu-submenu",
        ) { page ->
            Column(Modifier.fillMaxWidth()) {
                when (page) {
                    DesktopSongMenuPage.SLEEP_TIMER -> {
                        DesktopMenuHeader("Sleep timer") { menuPage = DesktopSongMenuPage.MAIN }
                        DesktopMenuDivider()
                        DesktopSleepTimer.presets.forEach { minutes ->
                            DesktopMenuRow(
                                icon = DesktopIcons.Player.SleepTimer,
                                label = "$minutes minutes",
                                selected = sleepTimerMinutes == minutes && !sleepAfterTrack,
                            ) { onSleepTimer(minutes) }
                        }
                        DesktopMenuRow(DesktopIcons.Player.SleepTimer, "Custom duration…") {
                            if (modalPortal != null) {
                                modalPortal.openDetached { dismiss ->
                                    DesktopCustomSleepTimerDialog(onSleepTimer = onSleepTimer, onDismiss = dismiss)
                                }
                                onDismiss()
                            } else {
                                customTimer = true
                            }
                        }
                        DesktopMenuRow(
                            icon = DesktopIcons.Player.SleepTimer,
                            label = DesktopStrings["d_end_of_this_track", "End of this track"],
                            selected = sleepAfterTrack,
                            onClick = onSleepAfterTrack,
                        )
                        if (sleepTimerMinutes != null || sleepAfterTrack) {
                            DesktopMenuDivider()
                            DesktopMenuRow(DesktopIcons.Player.SleepTimer, DesktopStrings["d_turn_off", "Turn off"]) { onSleepTimer(null) }
                        }
                        return@Column
                    }
                    DesktopSongMenuPage.ADD_TO_PLAYLIST -> {
                        if (playlistMenu != null) {
                            DesktopMenuAddToPlaylistView(
                                song = song,
                                actions = playlistMenu,
                                onBack = {
                                    playlistMenu.onClearError()
                                    menuPage = DesktopSongMenuPage.MAIN
                                },
                                onNewPlaylist = {
                                    playlistMenu.onClearError()
                                    menuPage = DesktopSongMenuPage.NEW_PLAYLIST
                                },
                                onDone = onDismiss,
                            )
                            return@Column
                        }
                    }
                    DesktopSongMenuPage.NEW_PLAYLIST -> {
                        if (playlistMenu != null) {
                            DesktopMenuNewPlaylistView(
                                song = song,
                                actions = playlistMenu,
                                onBack = {
                                    playlistMenu.onClearError()
                                    menuPage = DesktopSongMenuPage.ADD_TO_PLAYLIST
                                },
                                onDone = onDismiss,
                            )
                            return@Column
                        }
                    }
                    DesktopSongMenuPage.MAIN -> Unit
                }

                miniPlayerActions?.takeIf { it.hasOverflow }?.let { actions ->
                    DesktopMiniPlayerMenuItems(actions, onDismiss)
                    DesktopMenuDivider()
                }

                onRemoveFromPlaylist?.let { remove ->
                    DesktopMenuRow(
                        DesktopIcons.Actions.RemoveCircle,
                        DesktopStrings["d_remove_from_playlist", "Remove from playlist"],
                        onClick = remove,
                    )
                    DesktopMenuDivider()
                }
                onRemoveHistory?.let { remove ->
                    DesktopMenuRow(DesktopIcons.Player.SleepTimer, "Remove from history", onClick = remove)
                    DesktopMenuDivider()
                }
                onSwitchMediaVersion?.let { switch ->
                    DesktopMenuRow(DesktopIcons.Audio.HighQuality,
                        if (song.isVideo) "Switch to audio" else "Watch music video", onClick = switch)
                    DesktopMenuDivider()
                }
                // The two are never both offered.
                (onRevertToOriginal ?: onUpgradeQuality)?.let { action ->
                    DesktopMenuRow(
                        icon = if (onRevertToOriginal != null) DesktopIcons.Actions.Undo else DesktopIcons.Audio.HighQuality,
                        label = if (onRevertToOriginal != null) "Revert to original" else "Upgrade quality",
                        onClick = action,
                    )
                    DesktopMenuDivider()
                }

                // Mobile's three horizontal actions, using the native BitChord star glyphs.
                // Ratings stay open so a change can be reverted in the same menu.
                if (!isOffline) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 1.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (signedIn) {
                            DesktopMenuQuickAction(
                                if (liked) DesktopIcons.Player.LikeFilled else DesktopIcons.Player.Like,
                                "Like", liked, Modifier.weight(1f), onToggleLike)
                            DesktopMenuQuickAction(
                                if (disliked) DesktopIcons.Player.DislikeFilled else DesktopIcons.Player.Dislike,
                                "Dislike", disliked, Modifier.weight(1f), onToggleDislike)
                        }
                        DesktopMenuQuickAction(
                            DesktopIcons.Actions.Share, "Share", false, Modifier.weight(1f), onShare)
                    }
                    DesktopMenuDivider()
                }
                run {
                    DesktopMenuRow(DesktopIcons.Actions.AddToPlaylist, DesktopStrings["add_to_playlist", "Add to playlist"]) {
                        if (playlistMenu != null) {
                            playlistMenu.onClearError()
                            menuPage = DesktopSongMenuPage.ADD_TO_PLAYLIST
                        } else {
                            onAddToPlaylist()
                        }
                    }
                }
                if (signedIn || !isOffline) DesktopMenuDivider()

                DesktopMenuRow(DesktopIcons.Player.StartRadio, DesktopStrings["start_radio", "Start radio"], onClick = onStartRadio)
                DesktopMenuRow(DesktopIcons.Actions.PlayNext, DesktopStrings["play_next", "Play next"], onClick = onPlayNext)
                DesktopMenuRow(DesktopIcons.Actions.PlayLast, DesktopStrings["add_to_queue", "Add to queue"], onClick = onAddToQueue)

                // A saved copy is offered its own way out whatever the track is playing from — a download
                // being played *is* a local file, and hiding the row there left no way to remove it.
                // Only starting a new download needs a YouTube identity behind it.
                when {
                    downloadState is DesktopDownloadState.Queued -> DesktopMenuRow(
                        icon = DesktopIcons.Actions.Download,
                        label = DesktopStrings["queued", "Queued"],
                        value = DesktopStrings["cancel", "Cancel"],
                        busy = true,
                        onClick = onDownload,
                    )
                    downloadState is DesktopDownloadState.Running -> DesktopMenuRow(
                        icon = DesktopIcons.Actions.Download,
                        label = DesktopStrings["downloading", "Downloading"],
                        tint = DesktopAccent,
                        value = if (downloadState.fraction > 0f) "${(downloadState.fraction * 100).toInt()}%" else "",
                        busy = true,
                        onClick = onDownload,
                    )
                    downloadState is DesktopDownloadState.Failed -> DesktopMenuRow(
                        icon = DesktopIcons.Status.Error,
                        label = downloadState.reason,
                        tint = DesktopDestructive,
                        value = DesktopStrings["retry", "Retry"],
                        onClick = { DesktopDownloadQueue.retry(song.videoId) },
                    )
                    downloadInProgress -> DesktopMenuRow(
                        icon = DesktopIcons.Actions.Download,
                        label = DesktopStrings["downloading", "Downloading"],
                        tint = DesktopAccent,
                        value = DesktopStrings["cancel", "Cancel"],
                        busy = true,
                        onClick = onDownload,
                    )
                    downloaded -> DesktopMenuRow(
                        icon = DesktopIcons.Actions.Downloaded,
                        label = DesktopStrings["saved_to_downloads", "Saved to Downloads"],
                        tint = DesktopAccent,
                        value = DesktopStrings["delete", "Delete"],
                        onClick = onRemoveDownload,
                    )
                    !isOffline -> DesktopMenuRow(
                        icon = DesktopIcons.Actions.Download,
                        label = DesktopStrings["download", "Download"],
                        onClick = onDownload,
                    )
                }
                val albumId = song.albumId
                val artistId = song.artistId
                val creditedArtists = song.openableArtists()
                val canOpenArtist = (creditedArtists.isNotEmpty() && (onOpenArtistPicker != null || onOpenArtistCredit != null)) ||
                    (artistId != null && onOpenArtist != null)
                if ((albumId != null && onOpenAlbum != null) || canOpenArtist) {
                    DesktopMenuDivider()
                    if (albumId != null && onOpenAlbum != null) {
                        DesktopMenuRow(DesktopIcons.Actions.ViewAlbum, DesktopStrings["open_album", "Open album"], description = song.albumName) { onOpenAlbum(albumId) }
                    }
                    if (canOpenArtist) {
                        DesktopMenuRow(DesktopIcons.Actions.ViewArtist, DesktopStrings["open_artist", "Open artist"], description = song.artist) {
                            when {
                                creditedArtists.size > 1 && onOpenArtistPicker != null ->
                                    onOpenArtistPicker(song, creditedArtists)
                                creditedArtists.size == 1 && onOpenArtistCredit != null ->
                                    onOpenArtistCredit(creditedArtists.first())
                                creditedArtists.size == 1 && creditedArtists.first().browseId != null && onOpenArtist != null ->
                                    onOpenArtist(creditedArtists.first().browseId!!)
                                artistId != null && onOpenArtist != null ->
                                    onOpenArtist(artistId)
                            }
                        }
                    }
                }

                DesktopMenuDivider()
                DesktopMenuRow(
                    icon = DesktopIcons.Status.Info,
                    label = "Song Info",
                    onClick = {
                        if (modalPortal != null) {
                            modalPortal.openDetached { dismiss ->
                                DesktopSongInfoDialog(song = song, onDismiss = dismiss)
                            }
                            onDismiss()
                        } else {
                            showingSongInfo = true
                        }
                    },
                )
                if (showSleepTimer || onAutomixOverview != null) {
                    DesktopMenuDivider()
                }
                if (showSleepTimer) {
                    DesktopMenuRow(
                        icon = DesktopIcons.Player.SleepTimer,
                        label = DesktopStrings["sleep_timer", "Sleep timer"],
                        value = sleepTimerLabel(sleepTimerMinutes, sleepAfterTrack),
                    ) { menuPage = DesktopSongMenuPage.SLEEP_TIMER }
                }
                if (onAutomixOverview != null) {
                    DesktopMenuRow(
                        icon = DesktopIcons.Audio.GraphicEq,
                        label = DesktopStrings["automix_overview", "Automix overview"],
                        onClick = onAutomixOverview,
                    )
                }
            }
        }
    }
}

/** Keeps the floating player's desktop tools available without crowding its compact action row. */
@Composable
internal fun DesktopMiniPlayerMenuItems(
    actions: DesktopMiniPlayerMenuActions,
    onDismiss: () -> Unit,
) {
    fun dispatch(action: () -> Unit) {
        onDismiss()
        action()
    }

    if (actions.transportInMenu) {
        DesktopMenuRow(
            icon = DesktopIcons.Player.Shuffle,
            label = "Shuffle",
            selected = actions.shuffle,
        ) { dispatch { actions.onShuffleChange(!actions.shuffle) } }
        DesktopMenuRow(
            icon = if (actions.repeatMode == DesktopRepeatMode.ONE) DesktopIcons.Player.RepeatOne else DesktopIcons.Player.Repeat,
            label = "Repeat ${actions.repeatMode.label()}",
            selected = actions.repeatMode != DesktopRepeatMode.OFF,
        ) { dispatch { actions.onRepeatModeChange(actions.repeatMode.next()) } }
        if (actions.panelsInMenu || actions.secondaryInMenu) DesktopMenuDivider()
    }
    if (actions.panelsInMenu) {
        DesktopMenuRow(
            icon = DesktopIcons.Player.Lyrics,
            label = "Lyrics",
            selected = actions.sidePanel == DesktopSidePanel.LYRICS,
        ) { dispatch(actions.onOpenLyrics) }
        DesktopMenuRow(
            icon = DesktopIcons.Player.QueueMusic,
            label = "Queue",
            selected = actions.sidePanel == DesktopSidePanel.QUEUE,
        ) { dispatch(actions.onOpenQueue) }
        if (actions.secondaryInMenu) DesktopMenuDivider()
    }
    if (actions.secondaryInMenu) {
        DesktopMenuRow(
            icon = DesktopIcons.Window.PictureInPicture,
            label = "Picture in picture",
            enabled = actions.enabled,
        ) { dispatch(actions.onOpenPip) }
        DesktopMenuRow(
            icon = DesktopIcons.Player.NowPlayingDetails,
            label = "Now playing details",
            selected = actions.sidePanel == DesktopSidePanel.DETAILS,
        ) { dispatch(actions.onOpenDetails) }
    }
}


/**
 * Album, YouTube and Spotify playlist overflow. All visible actions are functional.
 * Unmatched Spotify tracks must never enter the YouTube Music queue as Spotify IDs.
 */
internal data class DesktopCollectionMenuActions(
    val onShuffle: () -> Unit,
    val onFind: () -> Unit,
    val onStartMix: (() -> Unit)?,
    val onPlayNext: (() -> Unit)?,
    val onAddToQueue: (() -> Unit)?,
    val onAddToPlaylist: (() -> Unit)? = null,
    val onDownloadAll: (() -> Unit)?,
    val onShare: (() -> Unit)?,
    val onSaveToLibrary: (() -> Unit)? = null,
    val savedToLibrary: Boolean = false,
    val onPin: (() -> Unit)? = null,
    val pinned: Boolean = false,
    val onRename: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
    /** Whole-collection download state, when the page has been asked for as a whole. */
    val playlistProgress: DesktopPlaylistDownloadProgress? = null,
    /** The snapshot no longer matches the live listing — the download row becomes an update. */
    val playlistStale: Boolean = false,
    /** Throws the whole-collection download away; offered when one exists. */
    val onRemovePlaylistDownload: (() -> Unit)? = null,
    val onAlbumInfo: (() -> Unit)? = null,
)

@Composable
internal fun DesktopCollectionContextMenu(
    actions: DesktopCollectionMenuActions,
    onDismiss: () -> Unit,
) {
    DesktopMenuSurface(onDismiss = onDismiss) {
        DesktopMenuRow(BitChordIcons.Shuffle, "Shuffle") { onDismiss(); actions.onShuffle() }
        DesktopMenuRow(BitChordIcons.Search, "Find in playlist") { onDismiss(); actions.onFind() }
        actions.onStartMix?.let { mix ->
            DesktopMenuRow(DesktopIcons.Player.StartRadio, "Start mix") { onDismiss(); mix() }
        }
        DesktopMenuDivider()
        actions.onPlayNext?.let { next ->
            DesktopMenuRow(DesktopIcons.Actions.PlayNext, "Play next") { onDismiss(); next() }
        }
        actions.onAddToQueue?.let { queue ->
            DesktopMenuRow(DesktopIcons.Actions.PlayLast, "Add to queue") { onDismiss(); queue() }
        }
        actions.onAddToPlaylist?.let { add ->
            DesktopMenuRow(DesktopIcons.Actions.PlaylistAdd, DesktopStrings["add_to_playlist", "Add to playlist"]) {
                onDismiss()
                add()
            }
        }
        actions.onSaveToLibrary?.let { save ->
            DesktopMenuRow(
                icon = if (actions.savedToLibrary) BitChordIcons.Check else DesktopIcons.Actions.PlaylistAdd,
                label = if (actions.savedToLibrary) "Remove from library" else "Save to library",
            ) { onDismiss(); save() }
        }
        actions.onPin?.let { pin ->
            DesktopMenuRow(
                icon = DesktopIcons.Actions.Pin,
                label = if (actions.pinned) "Unpin playlist" else "Pin playlist",
                selected = actions.pinned,
            ) { onDismiss(); pin() }
        }
        DesktopMenuDivider()
        actions.onDownloadAll?.let { download ->
            val progress = actions.playlistProgress
            when {
                progress == null -> DesktopMenuRow(DesktopIcons.Actions.Download, "Download all") { onDismiss(); download() }
                progress.downloading -> DesktopMenuRow(BitChordIcons.Clock, "Downloading · ${progress.done + progress.active} of ${progress.total}") { onDismiss(); download() }
                actions.playlistStale -> DesktopMenuRow(DesktopIcons.Actions.Refresh, "Update download") { onDismiss(); download() }
                else -> DesktopMenuRow(BitChordIcons.Check, "Downloaded") { onDismiss(); download() }
            }
        }
        actions.onRemovePlaylistDownload?.let { remove ->
            DesktopMenuRow(DesktopIcons.Actions.Delete, "Remove playlist download") { onDismiss(); remove() }
        }
        actions.onShare?.let { share ->
            DesktopMenuRow(DesktopIcons.Actions.Share, "Share") { onDismiss(); share() }
        }
        actions.onAlbumInfo?.let { info ->
            DesktopMenuRow(DesktopIcons.Status.Info, DesktopStrings["album_info", "Album Info"]) { onDismiss(); info() }
        }
        if (actions.onRename != null || actions.onDelete != null) {
            DesktopMenuDivider()
            actions.onRename?.let { rename ->
                DesktopMenuRow(DesktopIcons.Actions.Edit, "Rename") { onDismiss(); rename() }
            }
            actions.onDelete?.let { delete ->
                DesktopMenuRow(DesktopIcons.Actions.Delete, "Delete playlist") { onDismiss(); delete() }
            }
        }
    }
}

@Composable
private fun DesktopCustomSleepTimerDialog(
    onSleepTimer: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var customMinutes by remember { mutableStateOf("30") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val parsed = DesktopSleepTimer.customMinutes(customMinutes)
    val submit = {
        parsed?.let {
            onSleepTimer(it)
            onDismiss()
        }
    }
    DesktopDialogFrame(onDismiss = onDismiss, maxWidth = 368.dp) {
        DesktopDialogHeading("Custom sleep timer", "Minutes (5–720)")
        Spacer(Modifier.height(16.dp))
        DesktopDialogField(
            value = customMinutes,
            onValueChange = { customMinutes = it },
            placeholder = "Minutes (5–720)",
            onSubmit = { submit() },
            modifier = Modifier.focusRequester(focusRequester),
        )
        if (customMinutes.isNotBlank() && parsed == null) {
            DesktopDialogError("Enter a number between 5 and 720.")
        }
        Spacer(Modifier.height(6.dp))
        DesktopDialogButtons(
            confirmLabel = "Start",
            confirmEnabled = parsed != null,
            onConfirm = { submit() },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun DesktopSongInfoDialog(
    song: Song,
    onDismiss: () -> Unit,
) {
    val info by produceState<SongInfo?>(initialValue = null, song.videoId) {
        value = SongInfoRepository.load(song)
    }
    val infoScroll = rememberScrollState()
    DesktopDialogFrame(onDismiss = onDismiss, maxWidth = 380.dp) {
        DesktopDialogHeading(DesktopStrings["song_info", "Song Info"])
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 14.dp)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = DesktopForeground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = DesktopSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
        Box(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .desktopTopScrollFade(infoScroll)
                    .verticalScroll(infoScroll),
            ) {
                val unavailable = DesktopStrings["song_info_unavailable", "Unavailable"]
                val loading = info == null
                val standardRows = listOf(
                    DesktopStrings["song_info_album", "Album"] to (info?.album ?: song.albumName),
                    DesktopStrings["song_info_release_date", "Release date"] to (info?.releaseDate ?: info?.releaseYear),
                    DesktopStrings["song_info_views", "Views"] to info?.views?.let(::compactCount),
                    DesktopStrings["song_info_likes", "Likes"] to info?.likes,
                    DesktopStrings["song_info_comments", "Comments"] to info?.comments,
                    "Type" to if (song.isVideo) "Music video" else "Song",
                )
                standardRows.forEachIndexed { index, (label, value) ->
                    if (index > 0) HorizontalDivider(
                        Modifier.padding(start = 22.dp),
                        thickness = 0.5.dp,
                        color = DesktopCardEdge,
                    )
                    SongInfoRow(
                        label = label,
                        value = value ?: unavailable.takeIf { !loading },
                        loading = loading && value == null,
                    )
                }
                val credits = info?.credits.orEmpty()
                if (credits.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                    Text(
                        text = DesktopStrings["song_info_credits", "Credits"],
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopSecondary,
                        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 4.dp),
                    )
                    credits.forEachIndexed { index, credit ->
                        if (index > 0) HorizontalDivider(
                            Modifier.padding(start = 22.dp),
                            thickness = 0.5.dp,
                            color = DesktopCardEdge,
                        )
                        SongInfoCreditRow(role = credit.role, names = credit.text)
                    }
                }
                if (info?.failed == true) {
                    Text(
                        text = DesktopStrings["song_info_error", "Some details could not be loaded."],
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 6.dp, bottom = 12.dp),
                    )
                }
            }
            if (infoScroll.canScrollForward) {
                Icon(
                    imageVector = DesktopIcons.Window.ExpandMore,
                    contentDescription = null,
                    tint = DesktopSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp).size(16.dp),
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
        DesktopDialogButtons(
            confirmLabel = DesktopStrings["done", "Done"],
            dismissLabel = null,
            onConfirm = onDismiss,
            onDismiss = onDismiss,
        )
    }
}

/** Album information is available from the release overflow menu. */
@Composable
internal fun DesktopAlbumInfoDialog(
    title: String,
    artist: String,
    metadata: String,
    description: String?,
    releaseDate: String?,
    copyright: String?,
    onDismiss: () -> Unit,
) {
    DesktopModalPortal {
        DesktopDialogFrame(onDismiss = onDismiss, maxWidth = 420.dp) {
            DesktopDialogHeading(DesktopStrings["album_info", "Album Info"])
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = DesktopForeground)
                if (artist.isNotBlank()) Text(artist, style = MaterialTheme.typography.bodyLarge, color = DesktopForeground)
                if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                releaseDate?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary) }
                description?.let {
                    HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = DesktopForeground)
                }
                copyright?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary) }
            }
            DesktopDialogButtons(
                confirmLabel = DesktopStrings["done", "Done"],
                dismissLabel = null,
                onConfirm = onDismiss,
                onDismiss = onDismiss,
            )
        }
    }
}

/**
 * The Downloads page's playlist-download menu: open it, update it when stale,
 * or throw the record away.
 */
@Composable
internal fun DesktopPlaylistDownloadRowMenu(
    onOpen: () -> Unit,
    onUpdate: (() -> Unit)?,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    DesktopMenuSurface(onDismiss = onDismiss) {
        DesktopMenuRow(DesktopIcons.Player.Play, "Open") { onDismiss(); onOpen() }
        onUpdate?.let { update ->
            DesktopMenuRow(DesktopIcons.Actions.Refresh, "Update download") { onDismiss(); update() }
        }
        DesktopMenuRow(DesktopIcons.Actions.Delete, "Remove download") { onDismiss(); onRemove() }
    }
}

/** An unmatched Spotify row offers a real resolution action, not broken YouTube verbs. */
@Composable
internal fun DesktopSpotifyPendingSongMenu(
    buttonTint: Color = DesktopForeground.copy(alpha = 0.75f),
    onResolveAndPlay: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val anchorId = remember { Any() }
    var buttonBounds by remember { mutableStateOf<Rect?>(null) }
    Box {
        DesktopMoreButton(
            onClick = { open = true },
            modifier = Modifier.onGloballyPositioned { buttonBounds = it.boundsInRoot() },
            tint = buttonTint,
        )
        if (open) {
            DesktopMenuSurface(
                onDismiss = { open = false },
                anchor = buttonBounds,
                overlayAnchor = true,
                anchorId = anchorId,
            ) {
                DesktopMenuRow(DesktopIcons.Player.Play, "Find & play on YouTube Music") {
                    open = false
                    onResolveAndPlay()
                }
                DesktopMenuDivider()
                DesktopMenuRow(
                    DesktopIcons.Player.QueueMusic,
                    "More actions available after matching",
                    enabled = false,
                ) {}
            }
        }
    }
}

private fun sleepTimerLabel(minutes: Int?, afterTrack: Boolean): String = when {
    afterTrack -> "End of track"
    minutes != null -> "$minutes min"
    else -> ""
}

/** The panel a menu is drawn in: a floating card in the app's own glass. */
@Composable
internal fun DesktopMenuSurface(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    anchor: Rect? = null,
    maxHeight: Dp = 520.dp,
    minWidth: Dp = 216.dp,
    maxWidth: Dp = 248.dp,
    animateSize: Boolean = true,
    overlayAnchor: Boolean = false,
    anchorId: Any? = null,
    content: @Composable () -> Unit,
) {
    val menuScrollState = rememberScrollState()
    val portal = LocalDesktopMenuPortal.current
    val owner = remember { Any() }
    val horizontalBias = LocalDesktopMenuHorizontalBias.current
    val density = LocalDensity.current
    val horizontalBiasPx = with(density) { horizontalBias.roundToPx() }
    val pressAnchor = remember(owner) { portal?.recentPress() }
    val latestContent = rememberUpdatedState(content)
    val latestDismiss = rememberUpdatedState(onDismiss)
    val menuContent: @Composable () -> Unit = remember(owner, modifier, maxHeight, minWidth, maxWidth, animateSize) {
        { MenuCard(menuScrollState, modifier, maxHeight, minWidth, maxWidth, animateSize) { latestContent.value() } }
    }
    if (portal != null) {
        Spacer(Modifier.size(1.dp).onGloballyPositioned {
            val bounds = anchor ?: pressAnchor ?: (it.parentLayoutCoordinates?.boundsInRoot() ?: it.boundsInRoot())
            portal.show(DesktopMenuPortalEntry(
                owner = owner,
                horizontalBiasPx = horizontalBiasPx,
                anchor = bounds,
                onDismiss = { latestDismiss.value() },
                content = menuContent,
                keepAdjacent = anchor != null && !overlayAnchor,
                overlayAnchor = overlayAnchor,
                anchorId = anchorId,
            ))
        })
        DisposableEffect(portal, owner) {
            onDispose {
                portal.requestClose(owner, fromDispose = true)
            }
        }
    } else Popup(
        popupPositionProvider = remember { DesktopMenuPosition() },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) { menuContent() }
}

private fun lerpFloat(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction

private class MorphGlassShape(
    private val morph: DesktopMenuMorphState,
    private val fullRadiusPx: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val radius = if (morph.settled && !morph.isClosing) {
            fullRadiusPx
        } else {
            lerpFloat(morph.startRadiusPx, fullRadiusPx, morph.radiusProgress)
        }.coerceIn(0f, minOf(size.width, size.height) / 2f)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(radius, radius),
            ),
        )
    }
}

private class MorphContentClipShape(
    private val morph: DesktopMenuMorphState,
    private val fullRadiusPx: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        if (morph.settled && !morph.isClosing) {
            val r = fullRadiusPx.coerceIn(0f, minOf(size.width, size.height) / 2f)
            return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r)))
        }
        val progress = morph.sizeProgress
        val startW = morph.startWidthPx
        val startH = morph.startHeightPx
        val w = (startW + (size.width - startW) * progress).coerceAtLeast(1f)
        val h = (startH + (size.height - startH) * progress).coerceAtLeast(1f)
        val r = lerpFloat(morph.startRadiusPx, fullRadiusPx, morph.radiusProgress).coerceIn(0f, minOf(w, h) / 2f)
        val left = (size.width - w) * morph.pivotX
        val top = (size.height - h) * morph.pivotY
        return Outline.Rounded(RoundRect(left, top, left + w, top + h, CornerRadius(r, r)))
    }
}

@Composable
private fun MenuCardContentColumn(
    menuScrollState: androidx.compose.foundation.ScrollState,
    maxHeight: Dp,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            // A menu with every optional row on it is taller than a small window; capped and
            // scrolled rather than run off the screen.
            .heightIn(max = maxHeight)
            .padding(vertical = 5.dp)
            .desktopTopScrollFade(menuScrollState)
            .verticalScroll(menuScrollState),
    ) {
        content()
    }
}

@Composable
private fun MenuCard(
    menuScrollState: androidx.compose.foundation.ScrollState,
    modifier: Modifier,
    maxHeight: Dp,
    minWidth: Dp,
    maxWidth: Dp,
    animateSize: Boolean,
    content: @Composable () -> Unit,
) {
    val morph = LocalDesktopMenuMorph.current
    val reduceAnimation = DesktopAppearanceSettings.reduceAnimation.value
    if (morph == null) {
        val shape = RoundedCornerShape(DesktopMenuMotion.MENU_CORNER_RADIUS_DP.dp)
        Box(
            modifier
                .widthIn(min = minWidth, max = maxWidth)
                .desktopMenuGlass(shape)
                .then(
                    if (animateSize) {
                        Modifier.animateContentSize(
                            animationSpec = if (reduceAnimation) snap()
                            else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            MenuCardContentColumn(menuScrollState, maxHeight, content)
        }
        return
    }

    val density = LocalDensity.current
    val fullRadiusPx = with(density) { DesktopMenuMotion.MENU_CORNER_RADIUS_DP.dp.toPx() }
    val glassShape = remember(morph, fullRadiusPx) { MorphGlassShape(morph, fullRadiusPx) }
    val contentClipShape = remember(morph, fullRadiusPx) { MorphContentClipShape(morph, fullRadiusPx) }

    Layout(
        modifier = modifier,
        content = {
            Box(
                Modifier
                    .graphicsLayer { alpha = morph.panelAlpha }
                    .desktopMenuGlass(glassShape),
            )
            val settled = morph.settled && !morph.isClosing
            Box(
                Modifier
                    .widthIn(min = minWidth, max = maxWidth)
                    .then(
                        if (settled && animateSize) {
                            Modifier.animateContentSize(
                                animationSpec = if (reduceAnimation) snap()
                                else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clip(contentClipShape)
                    .graphicsLayer {
                        alpha = morph.contentAlpha
                        scaleX = morph.contentScale
                        scaleY = morph.contentScale
                        transformOrigin = morph.transformOrigin
                    },
            ) {
                MenuCardContentColumn(menuScrollState, maxHeight, content)
            }
        },
    ) { measurables, constraints ->
        val contentPlaceable = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val fullW = contentPlaceable.width
        val fullH = contentPlaceable.height
        val settled = morph.settled && !morph.isClosing
        val currentW: Int
        val currentH: Int
        if (settled) {
            currentW = fullW
            currentH = fullH
        } else {
            val progress = morph.sizeProgress
            val startW = morph.startWidthPx
            val startH = morph.startHeightPx
            currentW = (startW + (fullW - startW) * progress).roundToInt().coerceAtLeast(1)
            currentH = (startH + (fullH - startH) * progress).roundToInt().coerceAtLeast(1)
        }
        val glassPlaceable = measurables[0].measure(Constraints.fixed(currentW, currentH))
        layout(fullW, fullH) {
            val glassX = ((fullW - currentW) * morph.pivotX).roundToInt()
            val glassY = ((fullH - currentH) * morph.pivotY).roundToInt()
            glassPlaceable.place(glassX, glassY)
            contentPlaceable.place(0, 0)
        }
    }
}

/** Where a menu hangs relative to the button that opened it. */
private class DesktopMenuPosition : PopupPositionProvider {

    private var above: Boolean? = null

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val margin = MENU_MARGIN
        val below = anchorBounds.bottom + margin
        val above = anchorBounds.top - popupContentSize.height - margin
        val fitsBelow = below + popupContentSize.height + margin <= windowSize.height
        val fitsAbove = above >= margin
        val placeAbove = this.above ?: (!fitsBelow && fitsAbove)
        if (this.above == null) this.above = placeAbove
        val y = when {
            placeAbove && fitsAbove -> above
            fitsBelow -> below
            // Neither side has room, so it is as tall as the window allows and sits between the
            // margins.
            else -> margin
        }
        val x = anchorBounds.left.coerceIn(
            margin,
            (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin),
        )
        return IntOffset(x, y.coerceAtMost((windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)))
    }
}

/** Air kept between a menu and the window's edges. */
private const val MENU_MARGIN = 12

/** A submenu's title, and the way back out of it. */
@Composable
private fun DesktopMenuHeader(title: String, onBack: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val reduceAnimation = DesktopAppearanceSettings.reduceAnimation.value
    val fill by animateColorAsState(
        targetValue = when {
            pressed -> DesktopForeground.copy(alpha = 0.16f)
            hovered -> DesktopForeground.copy(alpha = 0.10f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 95),
        label = "desktop-menu-header-hover",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduceAnimation) 0.985f else 1f,
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 90),
        label = "desktop-menu-header-press",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(8.dp))
            .background(fill)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onBack)
            .heightIn(min = 28.dp)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(DesktopIcons.Navigation.ArrowBack, DesktopStrings["back", "Back"], tint = DesktopSecondary, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
            fontWeight = FontWeight.SemiBold,
            color = DesktopForeground,
        )
    }
}

@Composable
private fun DesktopMenuDivider() {
    HorizontalDivider(
        Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        thickness = 0.5.dp,
        color = DesktopBarEdge,
    )
}

/** Tap targets mirror BitChord mobile's Like / Dislike / Share quick-action row. */
@Composable
private fun DesktopMenuQuickAction(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val reduceAnimation = DesktopAppearanceSettings.reduceAnimation.value
    val hoverFill by animateColorAsState(
        targetValue = when {
            pressed -> DesktopForeground.copy(alpha = 0.17f)
            hovered -> DesktopForeground.copy(alpha = 0.11f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 95),
        label = "desktop-menu-quick-action-hover",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduceAnimation) 0.96f else 1f,
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 90),
        label = "desktop-menu-quick-action-press",
    )
    Column(
        modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(8.dp))
            .background(hoverFill)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .heightIn(min = 38.dp)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, label, tint = if (selected) DesktopAccent else DesktopForeground,
            modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
            fontWeight = FontWeight.Medium, color = DesktopForeground,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One menu row. */
@Composable
private fun DesktopMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color? = null,
    value: String = "",
    description: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val reduceAnimation = DesktopAppearanceSettings.reduceAnimation.value
    val hoverColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            pressed -> DesktopForeground.copy(alpha = 0.17f)
            hovered -> DesktopForeground.copy(alpha = 0.11f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 95),
        label = "desktop-context-menu-hover",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduceAnimation) 0.985f else 1f,
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 90),
        label = "desktop-context-menu-press",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(8.dp))
            .background(hoverColor)
            .hoverable(interaction, enabled = enabled)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .heightIn(min = 28.dp)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(13.dp), color = DesktopAccent, strokeWidth = 1.75.dp)
        } else {
            Icon(
                icon,
                null,
                tint = tint ?: if (enabled) DesktopForeground.copy(alpha = 0.82f) else DesktopSecondary,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                fontWeight = FontWeight.SemiBold,
                color = tint ?: if (enabled) DesktopForeground else DesktopSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            description?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
                    color = DesktopSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (value.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Text(value, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 13.sp), color = DesktopSecondary)
        }
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Icon(BitChordIcons.Check, null, tint = DesktopAccent, modifier = Modifier.size(13.dp))
        }
    }
}

/** The "…" the menu hangs off, sized and tinted to sit beside the player's heart. */
@Composable
internal fun DesktopMoreButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = DesktopForeground.copy(alpha = 0.75f),
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val hoverColor by animateColorAsState(
        targetValue = if (hovered) DesktopForeground.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = tween(durationMillis = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 140),
        label = "desktop-more-button-hover",
    )
    Box(
        modifier
            .size(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(hoverColor)
            .hoverable(interaction)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "More options" },
        contentAlignment = Alignment.Center,
    ) {
        // Three dots drawn rather than taken from the icon set.
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(3) {
                Box(
                    Modifier
                        .size(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tint),
                )
            }
        }
    }
}

@Composable
private fun SongInfoRow(label: String, value: String?, loading: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = DesktopSecondary,
        )
        if (loading && value == null) {
            Spacer(Modifier.weight(1f))
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.75.dp,
                color = DesktopSecondary,
            )
        } else {
            Text(
                value.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = DesktopForeground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun SongInfoCreditRow(role: String, names: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 10.dp),
    ) {
        Text(
            text = role,
            style = MaterialTheme.typography.bodySmall,
            color = DesktopSecondary,
        )
        Text(
            text = names,
            modifier = Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = DesktopForeground,
        )
    }
}

@Composable
private fun DesktopMenuAddToPlaylistView(
    song: Song,
    actions: DesktopPlaylistMenuActions,
    onBack: () -> Unit,
    onNewPlaylist: () -> Unit,
    onDone: () -> Unit,
) {
    var query by remember(song.videoId) { mutableStateOf("") }
    val listState = rememberLazyListState()
    val canUseAccount = remember(song.videoId) { DesktopSearchClient.isVideoId(song.videoId) }
    val account = if (canUseAccount) actions.accountPlaylists else emptyList()

    Column(Modifier.fillMaxWidth()) {
        DesktopMenuHeader(DesktopStrings["add_to_playlist", "Add to playlist"], onBack = onBack)
        DesktopMenuDivider()
        actions.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 4.dp),
            )
        }
        DesktopMenuRow(
            icon = BitChordIcons.Plus,
            label = DesktopStrings["new_playlist", "New playlist"],
            enabled = !actions.busy,
            onClick = onNewPlaylist,
        )

        if (actions.signedIn && !canUseAccount) {
            Text(
                DesktopStrings["d_this_track_is_not_from_youtube_music_so_it_can_only_go_i", "This track is not from YouTube Music, so it can only go in a playlist kept here."],
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                color = DesktopSecondary,
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 4.dp),
            )
        }

        when {
            actions.busy && account.isEmpty() && actions.localPlaylists.isEmpty() -> Box(
                Modifier.fillMaxWidth().height(72.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = DesktopAccent, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            account.isEmpty() && actions.localPlaylists.isEmpty() -> Text(
                when {
                    !actions.signedIn -> "No playlists on this computer yet. Sign in to see the ones on your account."
                    !canUseAccount -> "No playlists on this computer yet. Make one and this track goes straight into it."
                    else -> "No playlists yet. Make one and this song goes straight into it."
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                color = DesktopSecondary,
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            )
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(DesktopForeground.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        BitChordIcons.Search,
                        contentDescription = null,
                        tint = DesktopSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                "Find a playlist",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = DesktopSecondary,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, color = DesktopForeground),
                            cursorBrush = SolidColor(DesktopAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            Modifier.size(18.dp).clip(CircleShape).clickable { query = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(DesktopIcons.Actions.Close, "Clear search", tint = DesktopSecondary, modifier = Modifier.size(13.dp))
                        }
                    }
                }

                val shownAccount = remember(account, query) { filterPlaylists(account, query) { it.title } }
                val shownLocal = remember(actions.localPlaylists, query) { filterPlaylists(actions.localPlaylists, query) { it.title } }
                if (shownAccount.isEmpty() && shownLocal.isEmpty() && query.isNotBlank()) {
                    Text(
                        "No playlists match \u201C${query.trim()}\u201D",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                        color = DesktopSecondary,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).desktopTopScrollFade(listState),
                    ) {
                        if (shownAccount.isNotEmpty()) {
                            item(key = "heading:account") {
                                Text(
                                    "ON YOUR ACCOUNT",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.6.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = DesktopSecondary,
                                    modifier = Modifier.padding(start = 13.dp, end = 13.dp, top = 6.dp, bottom = 3.dp),
                                )
                            }
                            items(shownAccount.size, key = { shownAccount[it].playlistId }) { index ->
                                val playlist = shownAccount[index]
                                DesktopMenuPlaylistRow(
                                    title = playlist.title,
                                    subtitle = playlist.subtitle,
                                    thumbnailUrl = playlist.thumbnailUrl,
                                    enabled = !actions.busy,
                                ) { actions.onPickAccount(song, playlist, onDone) }
                            }
                        }
                        if (shownLocal.isNotEmpty()) {
                            item(key = "heading:local") {
                                Text(
                                    "ON THIS COMPUTER",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.6.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = DesktopSecondary,
                                    modifier = Modifier.padding(start = 13.dp, end = 13.dp, top = 8.dp, bottom = 3.dp),
                                )
                            }
                            items(shownLocal.size, key = { shownLocal[it].id }) { index ->
                                val playlist = shownLocal[index]
                                DesktopMenuPlaylistRow(
                                    title = playlist.title,
                                    subtitle = "${playlist.songs.size} songs",
                                    thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                                    enabled = !actions.busy,
                                ) { actions.onPickLocal(song, playlist, onDone) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopMenuPlaylistRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val reduceAnimation = DesktopAppearanceSettings.reduceAnimation.value
    val hoverColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            pressed -> DesktopForeground.copy(alpha = 0.17f)
            hovered -> DesktopForeground.copy(alpha = 0.11f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 95),
        label = "desktop-menu-playlist-hover",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(hoverColor)
            .hoverable(interaction, enabled = enabled)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!thumbnailUrl.isNullOrBlank()) {
            DesktopArtwork(
                url = thumbnailUrl,
                px = 72,
                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)),
            )
        } else {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(DesktopForeground.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(BitChordIcons.Queue, null, tint = DesktopSecondary, modifier = Modifier.size(15.dp))
            }
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) DesktopForeground else DesktopSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
                    color = DesktopSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DesktopMenuNewPlaylistView(
    song: Song,
    actions: DesktopPlaylistMenuActions,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf(PlaylistPrivacy.PRIVATE) }
    val focusRequester = remember { FocusRequester() }
    val canUseAccount = remember(song.videoId) { DesktopSearchClient.isVideoId(song.videoId) }
    val showPrivacy = actions.signedIn && canUseAccount

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val submit = {
        if (name.isNotBlank() && !actions.busy) {
            actions.onCreate(song, name.trim(), privacy, onDone)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !actions.busy, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(DesktopIcons.Navigation.ArrowBack, DesktopStrings["back", "Back"], tint = DesktopForeground, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    DesktopStrings["new_playlist", "New playlist"],
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                    fontWeight = FontWeight.Bold,
                    color = DesktopForeground,
                )
                Text(
                    if (showPrivacy) "Saved to your YouTube Music account" else "Saved on this computer",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    color = DesktopForeground.copy(alpha = 0.72f),
                )
            }
        }

        actions.error?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp), color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (DesktopTheme.isDark) Color.Black.copy(alpha = 0.34f)
                    else DesktopForeground.copy(alpha = 0.08f),
                )
                .border(0.5.dp, DesktopForeground.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (name.isEmpty()) {
                    Text(
                        DesktopStrings["playlist_name", "Playlist name"],
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = DesktopForeground.copy(alpha = 0.58f),
                    )
                }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, color = DesktopForeground),
                    cursorBrush = SolidColor(DesktopAccent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            if (name.isNotEmpty()) {
                Box(
                    Modifier.size(18.dp).clip(CircleShape).clickable { name = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(DesktopIcons.Actions.Close, DesktopStrings["clear_name", "Clear name"], tint = DesktopSecondary, modifier = Modifier.size(13.dp))
                }
            }
        }

        if (showPrivacy) {
            Spacer(Modifier.height(10.dp))
            Text(
                "WHO CAN SEE IT",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.5.sp),
                fontWeight = FontWeight.SemiBold,
                color = DesktopForeground.copy(alpha = 0.70f),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                PlaylistPrivacy.entries.forEach { option ->
                    val selected = option == privacy
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(
                                when {
                                    selected -> DesktopForeground.copy(alpha = 0.24f)
                                    DesktopTheme.isDark -> Color.Black.copy(alpha = 0.28f)
                                    else -> DesktopForeground.copy(alpha = 0.08f)
                                },
                            )
                            .border(
                                0.5.dp,
                                if (selected) DesktopForeground.copy(alpha = 0.38f) else DesktopForeground.copy(alpha = 0.16f),
                                CircleShape,
                            )
                            .clickable(enabled = !actions.busy) { privacy = option }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            option.icon,
                            null,
                            tint = if (selected) DesktopForeground else DesktopForeground.copy(alpha = 0.78f),
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            option.label,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) DesktopForeground else DesktopForeground.copy(alpha = 0.78f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(DesktopForeground.copy(alpha = 0.12f))
                    .clickable(enabled = !actions.busy, onClick = onBack)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    DesktopStrings["cancel", "Cancel"],
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopForeground,
                )
            }
            val createEnabled = name.isNotBlank() && !actions.busy
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(
                        if (createEnabled) DesktopForeground.copy(alpha = 0.22f)
                        else DesktopForeground.copy(alpha = 0.08f),
                    )
                    .clickable(enabled = createEnabled, onClick = submit)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (actions.busy) {
                    CircularProgressIndicator(Modifier.size(14.dp), color = DesktopForeground, strokeWidth = 1.75.dp)
                } else {
                    Text(
                        DesktopStrings["create", "Create"],
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = if (createEnabled) DesktopForeground else DesktopSecondary,
                    )
                }
            }
        }
    }
}
