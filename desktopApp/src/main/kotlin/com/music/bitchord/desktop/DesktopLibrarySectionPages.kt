package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.screens.LibraryGridPage
import com.music.bitchord.ui.screens.LocalDesktopPageTitleTopPadding
import com.music.bitchord.ui.screens.desktopTopScrollFade

/** Whether [this] destination belongs to the account's Library section and should trigger library loading. */
internal fun DesktopDestination.isLibrarySectionDestination(): Boolean = when (this) {
    DesktopDestination.LIBRARY,
    DesktopDestination.LIBRARY_ARTISTS,
    DesktopDestination.LIBRARY_ALBUMS,
    DesktopDestination.LIBRARY_SONGS,
    DesktopDestination.LIBRARY_MADE_FOR_YOU,
    DesktopDestination.PLAYLISTS,
    -> true
    else -> false
}

/**
 * A grid-based Library section page (Artists, Albums, Made for You), matching BitChord-PC's
 * `LibraryPage` layout with a consistent header, sort menu, and responsive card grid.
 */
@Composable
internal fun DesktopLibraryGridSectionPage(
    title: String,
    signedIn: Boolean,
    loading: Boolean,
    error: String?,
    items: List<ShelfItem>,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptyDescription: String,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    showSortMenu: Boolean = true,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
) {
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    val distinctItems = remember(items) {
        items.distinctBy { it.browseId ?: it.videoId ?: "${it.title}-${it.subtitle}" }
    }
    Column(Modifier.fillMaxSize()) {
        if (linuxHeaderActive) {
            DesktopImmersivePageHeader(title = title) {
                if (showSortMenu) DesktopLibrarySortMenu()
            }
        }
        when {
            !signedIn -> {
                if (!linuxHeaderActive) {
                    DesktopLibrarySimpleHeader(title = title)
                }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    MessageState(
                        message = "Sign in to see your library",
                        actionLabel = "Sign in",
                        onAction = onSignIn,
                    )
                }
            }
            loading && distinctItems.isEmpty() -> {
                if (!linuxHeaderActive) {
                    DesktopLibrarySimpleHeader(title = title)
                }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            error != null && distinctItems.isEmpty() -> {
                if (!linuxHeaderActive) {
                    DesktopLibrarySimpleHeader(title = title)
                }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    MessageState(
                        message = error,
                        actionLabel = "Retry",
                        onAction = onRetry,
                    )
                }
            }
            distinctItems.isEmpty() -> {
                if (!linuxHeaderActive) {
                    DesktopLibrarySimpleHeader(title = title)
                }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    DesktopEmptyPage(
                        icon = emptyIcon,
                        title = emptyTitle,
                        message = emptyDescription,
                    )
                }
            }
            else -> LibraryGridPage(
                shelf = HomeShelf(title, distinctItems),
                gridState = gridState,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
                contentPadding = PaddingValues(
                    top = if (linuxHeaderActive) 8.dp else LocalDesktopPageTitleTopPadding.current,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
                modifier = Modifier.weight(1f),
                title = if (linuxHeaderActive) null else title,
                topFadeHeight = if (linuxHeaderActive) 34.dp else desktopAppleTopBarFadeHeight(),
                headerTrailing = if (linuxHeaderActive || !showSortMenu) null else ({ DesktopLibrarySortMenu() }),
            )
        }
    }
}

@Composable
private fun DesktopLibrarySimpleHeader(
    title: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(
                start = DesktopPageGutter,
                end = DesktopPageGutter,
                top = LocalDesktopPageTitleTopPadding.current,
                bottom = 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = DesktopForeground,
        )
        Spacer(Modifier.weight(1f))
    }
}

/**
 * The Library Songs track list page, matching BitChord-PC's `LibraryPage` track list layout
 * (`TrackList` under a `PageHeader`).
 */
@Composable
internal fun DesktopLibrarySongsPage(
    signedIn: Boolean,
    loading: Boolean,
    error: String?,
    songs: List<Song>,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onSongClick: (Song) -> Unit,
    onToggleLike: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    menu: (@Composable (Song) -> Unit)? = null,
) {
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    val distinctSongs = remember(songs) { songs.distinctBy(Song::videoId) }
    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize()) {
            if (linuxHeaderActive) {
                DesktopImmersivePageHeader(title = "Songs")
            }
            when {
                !signedIn -> {
                    if (!linuxHeaderActive) DesktopLibrarySimpleHeader(title = "Songs")
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        MessageState(
                            message = "Sign in to see your library",
                            actionLabel = "Sign in",
                            onAction = onSignIn,
                        )
                    }
                }
                loading && distinctSongs.isEmpty() -> {
                    if (!linuxHeaderActive) DesktopLibrarySimpleHeader(title = "Songs")
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                error != null && distinctSongs.isEmpty() -> {
                    if (!linuxHeaderActive) DesktopLibrarySimpleHeader(title = "Songs")
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        MessageState(
                            message = error,
                            actionLabel = "Retry",
                            onAction = onRetry,
                        )
                    }
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f).desktopTopScrollFade(listState),
                    contentPadding = pagePadding(
                        start = DesktopPageGutter,
                        top = if (linuxHeaderActive) 4.dp else 0.dp,
                        end = DesktopPageGutter,
                        bottom = 32.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!linuxHeaderActive) {
                        item(key = "songs-heading") {
                            Text(
                                "Songs",
                                style = MaterialTheme.typography.headlineLarge,
                                color = DesktopForeground,
                                modifier = Modifier.padding(
                                    top = LocalDesktopPageTitleTopPadding.current,
                                    bottom = 12.dp,
                                ),
                            )
                        }
                    }
                    if (distinctSongs.isEmpty()) {
                        item(key = "songs-empty") {
                            DesktopEmptyPage(
                                icon = BitChordIcons.Library,
                                title = "Nothing here yet",
                                message = "Songs you like or add to your library will show up here.",
                            )
                        }
                    } else {
                        items(distinctSongs, key = Song::videoId) { song ->
                            DesktopSongRow(
                                song = song,
                                liked = song.videoId in likedIds,
                                onClick = onSongClick,
                                onToggleLike = onToggleLike,
                                onDownload = onDownload,
                                onAddToPlaylist = onAddToPlaylist,
                                downloaded = song.videoId in downloadedIds,
                                downloadInProgress = song.videoId in downloadInProgress,
                                menu = menu,
                            )
                        }
                    }
                }
            }
        }
    }
}
