package com.music.bitchord.ui.screens

import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicTextField
import com.music.bitchord.ui.components.ShelfRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.settings.LibrarySort
import com.music.bitchord.ui.AppUi
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.components.DESKTOP_PAGE_GUTTER
import com.music.bitchord.ui.components.DESKTOP_SECTION_BOTTOM_PADDING
import com.music.bitchord.ui.components.DESKTOP_SHELF_SPACING
import com.music.bitchord.ui.components.desktopPageGutter
import com.music.bitchord.ui.components.LIBRARY_GRID_SPACING
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.SHELF_CARD_WIDTH
import com.music.bitchord.ui.components.desktopShelfCardCount
import com.music.bitchord.ui.components.libraryGrid
import com.music.bitchord.ui.components.librarySkeleton

/**
 * The signed-in library: the saved collections, as shelves of cards.
 *
 * Deliberately only the collections. This page used to end with two runs of
 * track rows — "Liked Music" and "Songs" — which are two overlapping answers
 * to the same question and read as one list that couldn't make up its mind: a
 * track that stopped being liked didn't leave the page, it moved down it, into
 * a section most people had taken for more of the same. Liked Music is a
 * playlist, and it is reached the way every other playlist here is, by opening
 * its card.
 *
 * The liked list is still fetched — it is what the rest of the app reads a
 * track's rating off (see MainViewModel's `likeStatuses`); it just isn't a
 * second place to browse it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    signedIn: Boolean,
    state: UiState<LibraryPage>,
    listState: LazyListState,
    onShelfItemClick: (ShelfItem) -> Unit,
    onShelfItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    /**
     * A shelf's "Show all" opens the full grid. Playlists also scroll horizontally
     * after the initial four-card viewport, like shelves on Home.
     */
    onShowAll: (HomeShelf) -> Unit,
    /**
     * The way in to Replay at the head of the page — the row of Replay cards,
     * their placeholders while the history is read, or nothing at all.
     */
    replay: @Composable () -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /**
     * The device's folders — downloads, local files, the remote libraries this
     * build supports — drawn as a list under the Replay cards. Built by the
     * app, since which of those exist is the platform's business.
     */
    links: List<LibraryLink>,
    /**
     * The "On device" shelf under that list: the releases kept on this device
     * whole. Left off the page entirely while there are none.
     */
    deviceItems: List<ShelfItem>,
    /** The big "Library" heading; the desktop's pages carry none. */
    showTitle: Boolean = true,
    animateHover: Boolean = true,
) {
    val pinnedPlaylists by AppUi.host.pinnedPlaylists.collectAsStateWithLifecycle()
    val compactHeadings = LocalDesktopCompactHeadings.current
    val onDevice = stringResource(Res.string.on_device)
    if (compactHeadings) {
        DesktopTabbedLibrary(
            signedIn = signedIn,
            state = state,
            onShelfItemClick = onShelfItemClick,
            onShelfItemLongPress = onShelfItemLongPress,
            onNewPlaylist = onNewPlaylist,
            onImportSpotifyPlaylist = onImportSpotifyPlaylist,
            replay = replay,
            onSignIn = onSignIn,
            onRetry = onRetry,
            contentPadding = contentPadding,
            pinnedPlaylists = pinnedPlaylists,
            showTitle = showTitle,
            modifier = modifier,
        )
        return
    }
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                .then(if (compactHeadings) Modifier.desktopTopScrollFade(listState) else Modifier),
            contentPadding = contentPadding,
        ) {
            if (showTitle) {
                item {
                    val gutter = desktopPageGutter()
                    Text(
                        text = stringResource(Res.string.library),
                        style = if (compactHeadings) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(
                            start = gutter,
                            end = gutter,
                            top = if (compactHeadings) LocalDesktopPageTitleTopPadding.current else 8.dp,
                            bottom = 8.dp,
                        ),
                    )
                }
            }
            item(key = "replay") { replay() }
            if (links.isNotEmpty()) {
                item(key = "links") { LibraryLinkList(links = links, onClick = onShelfItemClick, animateHover = animateHover) }
            }
            if (deviceItems.isNotEmpty()) {
                item(key = "shelf:$onDevice") {
                    val onDeviceShelf = HomeShelf(title = onDevice, items = deviceItems)
                    LibraryGridShelf(
                        shelf = onDeviceShelf,
                        onItemClick = onShelfItemClick,
                        onItemLongPress = onShelfItemLongPress,
                        onShowAll = { onShowAll(onDeviceShelf) },
                    )
                }
            }
            if (!signedIn) {
                item(key = "shelf:$PLAYLISTS") {
                    val emptyPlaylists = HomeShelf(PLAYLISTS, emptyList())
                    PlaylistShelf(
                        shelf = emptyPlaylists,
                        onItemClick = onShelfItemClick,
                        onItemLongPress = onShelfItemLongPress,
                        onNewPlaylist = onNewPlaylist,
                        onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                        onShowAll = { onShowAll(emptyPlaylists) },
                    )
                }
                item {
                    MessageState(
                        message = stringResource(Res.string.library_sign_in_description),
                        actionLabel = stringResource(Res.string.sign_in),
                        onAction = onSignIn,
                    )
                }
                return@LazyColumn
            }
            when (state) {
                is UiState.Loading -> librarySkeleton()
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    // A fresh account has no Playlists shelf at all, and that
                    // is exactly the account most in need of the button that
                    // makes one — so the row is drawn either way, empty but
                    // for the tile that creates the first playlist.
                    val shelves = state.data.shelves
                    if (shelves.none { it.title == PLAYLISTS }) {
                        item(key = "shelf:$PLAYLISTS") {
                            val emptyPlaylists = HomeShelf(PLAYLISTS, emptyList())
                            PlaylistShelf(
                                shelf = emptyPlaylists,
                                onItemClick = onShelfItemClick,
                                onItemLongPress = onShelfItemLongPress,
                                onNewPlaylist = onNewPlaylist,
                                onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                                onShowAll = { onShowAll(emptyPlaylists) },
                            )
                        }
                    }
                    shelves.forEach { shelf ->
                        item(key = "shelf:${shelf.title}") {
                            if (shelf.title == PLAYLISTS) {
                                val pinnedFirst = shelf.pinnedFirst(pinnedPlaylists)
                                PlaylistShelf(
                                    shelf = pinnedFirst,
                                    onItemClick = onShelfItemClick,
                                    onItemLongPress = onShelfItemLongPress,
                                    onNewPlaylist = onNewPlaylist,
                                    onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                                    onShowAll = { onShowAll(pinnedFirst) },
                                    pinnedPlaylists = pinnedPlaylists,
                                )
                            } else {
                                LibraryGridShelf(
                                    shelf = shelf,
                                    onItemClick = onShelfItemClick,
                                    onItemLongPress = onShelfItemLongPress,
                                    onShowAll = { onShowAll(shelf) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One of the Library's folder rows: the page [item] opens, behind [icon]. */
/** [logo], when set, is drawn in place of [icon] — a service's own mark. */
data class LibraryLink(val item: ShelfItem, val icon: ImageVector, val logo: DrawableResource? = null)

/**
 * The folders as a plain list — icon, name, chevron, hairlines between — the
 * way a music app's library has always opened, rather than as cards that all
 * look alike because none of them has artwork.
 */
@Composable
private fun LibraryLinkList(links: List<LibraryLink>, onClick: (ShelfItem) -> Unit, animateHover: Boolean) {
    Column(Modifier.padding(top = 4.dp, bottom = 22.dp)) {
        links.forEachIndexed { index, link ->
            val interaction = remember(link.item.browseId) { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val background by animateColorAsState(
                targetValue = if (hovered) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.065f) else Color.Transparent,
                animationSpec = tween(durationMillis = if (animateHover) 150 else 0),
                label = "library-link-hover",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .background(background, RoundedCornerShape(8.dp))
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null) { onClick(link.item) }
                    .padding(horizontal = PAGE_GUTTER),
            ) {
                if (link.logo != null) {
                    // A mark, not a glyph: white on dark, black on light, with
                    // its cut-outs left clear.
                    Icon(
                        painter = painterResource(link.logo),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(LINK_ICON_SIZE),
                    )
                } else {
                    Icon(
                        imageVector = link.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(LINK_ICON_SIZE),
                    )
                }
                Spacer(Modifier.width(LINK_ICON_GAP))
                Text(
                    text = link.item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = BitChordIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f),
                    modifier = Modifier.size(20.dp),
                )
            }
            if (index < links.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = PAGE_GUTTER + LINK_ICON_SIZE + LINK_ICON_GAP),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

private val LINK_ICON_SIZE = 24.dp
private val LINK_ICON_GAP = 16.dp

/**
 * The one shelf on this page that can be written to: it leads with the tile
 * that creates a playlist, and holding a card gets rename and delete on top of
 * the queue actions every other shelf's menu offers.
 */
@Composable
private fun PlaylistShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    onShowAll: () -> Unit,
    pinnedPlaylists: List<String> = emptyList(),
) {
    val creationCards: @Composable (Dp) -> Unit = { cardWidth ->
        Row(horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING)) {
            NewShelfCard(
                icon = BitChordIcons.Plus,
                label = stringResource(Res.string.new_playlist),
                subtitle = stringResource(Res.string.saved_to_youtube_music),
                onClick = onNewPlaylist,
                modifier = Modifier.width(cardWidth),
            )
            if (onImportSpotifyPlaylist != null) {
                NewShelfCard(
                    icon = BitChordIcons.Download,
                    label = stringResource(Res.string.import_spotify),
                    subtitle = stringResource(Res.string.import_spotify_subtitle),
                    onClick = onImportSpotifyPlaylist,
                    logo = Res.drawable.spotify_logo,
                    modifier = Modifier.width(cardWidth),
                )
            }
        }
    }

    val hasPlaylists = shelf.items.isNotEmpty()

    LibraryGridShelf(
        shelf = shelf,
        onItemClick = onItemClick,
        onItemLongPress = onItemLongPress,
        onShowAll = onShowAll,
        pinnedPlaylists = pinnedPlaylists,
        leadingCard = if (!hasPlaylists) creationCards else null,
        trailingCard = if (hasPlaylists) creationCards else null,
    )
}

/** Desktop Library uses smaller playlist artwork than the global 150.dp shelf cards. */
private val LIBRARY_DESKTOP_PLAYLIST_CARD_WIDTH = 112.dp

/** Only the desktop Library's Playlists row changes size; Android and other shelves stay put. */
internal fun libraryShelfCardWidth(shelfTitle: String, desktop: Boolean): Dp =
    if (desktop && shelfTitle == PLAYLISTS) LIBRARY_DESKTOP_PLAYLIST_CARD_WIDTH else SHELF_CARD_WIDTH

/** Preview cap used to decide whether Library needs a Show all link. */
private const val LIBRARY_PLAYLIST_VISIBLE_CARDS = 4
/** Other shelves keep their existing compact previews. */
private const val LIBRARY_ROW_MAX_ITEMS = 5

/**
 * Playlist rows use the same lazy horizontal carousel and mouse-wheel/arrow controls as Home.
 * On desktop the Library playlist cards are 112.dp (other shelves and Android stay at 150.dp).
 * Remaining playlists stay reachable by scrolling; Show all still opens the full grid.
 */
@Composable
internal fun LibraryGridShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onShowAll: () -> Unit,
    leadingCard: (@Composable (Dp) -> Unit)? = null,
    trailingCard: (@Composable (Dp) -> Unit)? = null,
    pinnedPlaylists: List<String> = emptyList(),
) {
    // Keep mobile's existing five-card preview; the four-card carousel is desktop-only.
    val desktop = LocalDesktopCompactHeadings.current
    val isPlaylist = shelf.title == PLAYLISTS && desktop
    val cardWidth = libraryShelfCardWidth(shelf.title, desktop)
    val extraCount = (if (leadingCard != null) 1 else 0) + (if (trailingCard != null) 1 else 0)
    val previewCount = if (isPlaylist) LIBRARY_PLAYLIST_VISIBLE_CARDS else LIBRARY_ROW_MAX_ITEMS
    val visibleItems = if (isPlaylist) shelf.items
        else shelf.items.take((previewCount - extraCount).coerceAtLeast(0))
    val gutter = desktopPageGutter()
    val spacing = if (desktop) DESKTOP_SHELF_SPACING else LIBRARY_GRID_SPACING
    val bottomPadding = if (desktop) DESKTOP_SECTION_BOTTOM_PADDING else 26.dp
    Column(Modifier.padding(bottom = bottomPadding)) {
        SectionHeader(
            title = shelf.title,
            subtitle = shelf.subtitle,
            onShowAll = onShowAll.takeIf { shelf.items.size + extraCount > previewCount },
        )
        // Compact only the desktop Library playlist row, including its new-playlist tile.
        // Keep fixed sizes and horizontal scrolling instead of stretching with the window.
        ShelfRow(
            contentPadding = if (desktop) PaddingValues(0.dp) else PaddingValues(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (desktop) Modifier.padding(horizontal = gutter) else Modifier),
        ) {
            leadingCard?.let { card -> item(key = "leading") { card(cardWidth) } }
            itemsIndexed(visibleItems, key = { index, item -> item.browseId ?: "${item.title}:$index" }) { _, item ->
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    modifier = Modifier.width(cardWidth),
                    isPinned = item.browseId != null && item.browseId in pinnedPlaylists,
                )
            }
            trailingCard?.let { card -> item(key = "trailing") { card(cardWidth) } }
        }
    }
}

/**
 * Everything a Library shelf's "Show all" opens onto — the same cards, at the
 * same [libraryGrid] width, run down the screen instead of stopping at one row.
 */
@Composable
fun LibraryGridPage(
    shelf: HomeShelf,
    gridState: LazyGridState,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onNewPlaylist: (() -> Unit)? = null,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    title: String? = null,
    topFadeHeight: Dp = 34.dp,
    headerTrailing: (@Composable () -> Unit)? = null,
) {
    // Re-read live rather than trusting [shelf] to already be sorted: this page
    // is opened from a snapshot (see `libraryShowAll` in MainActivity), and a
    // pin toggled from this page's own long-press menu must move the card
    // immediately rather than waiting for the row underneath to be revisited.
    val pinnedPlaylists by AppUi.host.pinnedPlaylists.collectAsStateWithLifecycle()
    val librarySort by AppUi.host.librarySort.collectAsStateWithLifecycle()
    // Pinning wins over the default order, but an explicit sort is a stronger,
    // more deliberate signal than a pin and is left to reorder the whole grid,
    // pinned cards included.
    val sortedShelf = shelf.pinnedFirst(pinnedPlaylists).sortedForLibrary(librarySort)
    val desktop = LocalDesktopCompactHeadings.current
    val gutter = if (desktop) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    val spacing = if (desktop) DESKTOP_SHELF_SPACING else LIBRARY_GRID_SPACING
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = if (desktop) desktopShelfCardCount(maxWidth) else libraryGrid(maxWidth - gutter * 2).columns
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement = Arrangement.spacedBy(if (desktop) 24.dp else 20.dp),
            modifier = Modifier.padding(horizontal = gutter)
                .then(if (desktop) Modifier.desktopTopScrollFade(gridState, topFadeHeight) else Modifier),
        ) {
            if (!title.isNullOrBlank()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "library-grid-title") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = title,
                            style = if (desktop) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displayLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        headerTrailing?.invoke()
                    }
                }
            }
            if (onNewPlaylist != null) {
                item(key = "leading") {
                    NewShelfCard(
                        icon = BitChordIcons.Plus,
                        label = stringResource(Res.string.new_playlist),
                        subtitle = stringResource(Res.string.saved_to_youtube_music),
                        onClick = onNewPlaylist,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (onImportSpotifyPlaylist != null) {
                item(key = "import-spotify") {
                    NewShelfCard(
                        icon = BitChordIcons.Download,
                        label = stringResource(Res.string.import_spotify),
                        subtitle = stringResource(Res.string.import_spotify_subtitle),
                        onClick = onImportSpotifyPlaylist,
                        logo = Res.drawable.spotify_logo,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            items(sortedShelf.items, key = { it.browseId ?: it.title }) { item ->
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    modifier = Modifier.fillMaxWidth(),
                    isPinned = item.browseId != null && item.browseId in pinnedPlaylists,
                )
            }
        }
    }
}

/**
 * Moves whichever of this shelf's cards are in [pinned] to the front, in the
 * order they were pinned, leaving everything else in its existing order behind
 * them.
 *
 * A no-op on any shelf that isn't Playlists: [pinned] only ever holds playlist
 * browse ids, so an album or artist shelf never has a card that matches.
 */
private fun HomeShelf.pinnedFirst(pinned: List<String>): HomeShelf {
    if (pinned.isEmpty()) return this
    val byId = items.filter { it.browseId != null }.associateBy { it.browseId }
    val pinnedItems = pinned.mapNotNull { byId[it] }
    if (pinnedItems.isEmpty()) return this
    val pinnedSet = pinnedItems.toSet()
    return copy(items = pinnedItems + items.filter { it !in pinnedSet })
}

/**
 * A card's title is all a Library shelf carries, so [LibrarySort.DEFAULT] is
 * the only option that isn't alphabetical — everything else sorts on it.
 */
private fun HomeShelf.sortedForLibrary(sort: LibrarySort): HomeShelf = when (sort) {
    LibrarySort.DEFAULT -> this
    LibrarySort.TITLE_ASC -> copy(items = items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }))
    LibrarySort.TITLE_DESC -> copy(
        items = items.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title }),
    )
}

/** The library feed whose cards are the account's own — see [PlaylistShelf]. */
private const val PLAYLISTS = YtMusicRepository.PLAYLISTS_SHELF

private enum class DesktopLibraryTab(val label: String, val shelfTitle: String) {
    PLAYLISTS("Playlists", YtMusicRepository.PLAYLISTS_SHELF),
    ALBUMS("Albums", "Albums"),
    ARTISTS("Artists", "Artists"),
    SUBSCRIPTIONS("Subscriptions", "Subscriptions"),
}

@Composable
private fun DesktopTabbedLibrary(
    signedIn: Boolean,
    state: UiState<LibraryPage>,
    onShelfItemClick: (ShelfItem) -> Unit,
    onShelfItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: (() -> Unit)?,
    replay: @Composable () -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    pinnedPlaylists: List<String>,
    showTitle: Boolean,
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableStateOf(DesktopLibraryTab.PLAYLISTS) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var listView by rememberSaveable { mutableStateOf(false) }
    val globalSort by AppUi.host.librarySort.collectAsStateWithLifecycle()
    var localSort by rememberSaveable { mutableStateOf<LibrarySort?>(null) }
    val activeSort = localSort ?: globalSort
    val gridState = rememberLazyGridState()

    val shelves = (state as? UiState.Success)?.data?.shelves.orEmpty()
    val rawShelf = shelves.firstOrNull { it.title.equals(selectedTab.shelfTitle, ignoreCase = true) }
        ?: HomeShelf(selectedTab.shelfTitle, emptyList())
    val preparedShelf = rawShelf
        .let { if (selectedTab == DesktopLibraryTab.PLAYLISTS) it.pinnedFirst(pinnedPlaylists) else it }
        .sortedForLibrary(activeSort)
    val filteredItems = remember(preparedShelf.items, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) preparedShelf.items
        else preparedShelf.items.filter {
            it.title.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true)
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = if (listView) 1 else desktopShelfCardCount(maxWidth)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            contentPadding = PaddingValues(
                top = if (showTitle) LocalDesktopPageTitleTopPadding.current else 0.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(if (listView) 0.dp else DESKTOP_SHELF_SPACING),
            verticalArrangement = Arrangement.spacedBy(if (listView) 2.dp else 24.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = DESKTOP_PAGE_GUTTER)
                .desktopTopScrollFade(gridState),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "desktop-lib-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (showTitle) {
                        Text(
                            text = stringResource(Res.string.library),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        DesktopLibraryTab.entries.forEach { tab ->
                            val selected = tab == selectedTab
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent)
                                    .clickable { selectedTab = tab }
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Row(
                        modifier = Modifier
                            .width(180.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = BitChordIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp),
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (filterQuery.isEmpty()) {
                                Text(
                                    text = "Search...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                )
                            }
                            BasicTextField(
                                value = filterQuery,
                                onValueChange = { filterQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onBackground),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .clickable {
                                localSort = when (activeSort) {
                                    LibrarySort.DEFAULT -> LibrarySort.TITLE_ASC
                                    LibrarySort.TITLE_ASC -> LibrarySort.TITLE_DESC
                                    LibrarySort.TITLE_DESC -> LibrarySort.DEFAULT
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        val sortLabel = when (activeSort) {
                            LibrarySort.DEFAULT -> "Sort: Default"
                            LibrarySort.TITLE_ASC -> "Sort: A–Z"
                            LibrarySort.TITLE_DESC -> "Sort: Z–A"
                        }
                        Text(
                            text = sortLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .clickable { listView = !listView }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = if (listView) BitChordIcons.GridView else BitChordIcons.ListView,
                            contentDescription = stringResource(
                                if (listView) Res.string.library_view_grid else Res.string.library_view_list,
                            ),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }, key = "desktop-lib-replay") {
                Box(Modifier.padding(bottom = 2.dp)) {
                    replay()
                }
            }

            if (!signedIn) {
                if (selectedTab == DesktopLibraryTab.PLAYLISTS) {
                    item(key = "desktop-leading-new") {
                        NewShelfCard(
                            icon = BitChordIcons.Plus,
                            label = stringResource(Res.string.new_playlist),
                            subtitle = stringResource(Res.string.saved_to_youtube_music),
                            onClick = onNewPlaylist,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (onImportSpotifyPlaylist != null) {
                        item(key = "desktop-leading-spotify") {
                            NewShelfCard(
                                icon = BitChordIcons.Download,
                                label = stringResource(Res.string.import_spotify),
                                subtitle = stringResource(Res.string.import_spotify_subtitle),
                                onClick = onImportSpotifyPlaylist,
                                logo = Res.drawable.spotify_logo,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "desktop-lib-signin") {
                    MessageState(
                        message = stringResource(Res.string.library_sign_in_description),
                        actionLabel = stringResource(Res.string.sign_in),
                        onAction = onSignIn,
                    )
                }
                return@LazyVerticalGrid
            }

            when (state) {
                is UiState.Loading -> item(span = { GridItemSpan(maxLineSpan) }, key = "desktop-lib-loading") {
                    MessageState("Loading ${selectedTab.label.lowercase()}...")
                }
                is UiState.Error -> item(span = { GridItemSpan(maxLineSpan) }, key = "desktop-lib-error") {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    if (selectedTab == DesktopLibraryTab.PLAYLISTS) {
                        item(key = "desktop-leading-new") {
                            if (listView) {
                                SpotifyNewPlaylistRow(onClick = onNewPlaylist)
                            } else {
                                NewShelfCard(
                                    icon = BitChordIcons.Plus,
                                    label = stringResource(Res.string.new_playlist),
                                    subtitle = stringResource(Res.string.saved_to_youtube_music),
                                    onClick = onNewPlaylist,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        if (onImportSpotifyPlaylist != null && !listView) {
                            item(key = "desktop-leading-spotify") {
                                NewShelfCard(
                                    icon = BitChordIcons.Download,
                                    label = stringResource(Res.string.import_spotify),
                                    subtitle = stringResource(Res.string.import_spotify_subtitle),
                                    onClick = onImportSpotifyPlaylist,
                                    logo = Res.drawable.spotify_logo,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    if (filteredItems.isEmpty() && selectedTab != DesktopLibraryTab.PLAYLISTS) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "desktop-lib-empty") {
                            MessageState("No ${selectedTab.label.lowercase()} found.")
                        }
                    } else {
                        items(filteredItems, key = { it.browseId ?: it.videoId ?: "${it.title}-${it.subtitle}" }) { item ->
                            val pinned = item.browseId != null && item.browseId in pinnedPlaylists
                            if (listView) {
                                SpotifyLibraryRow(
                                    item = item,
                                    kindLabel = when (selectedTab) {
                                        DesktopLibraryTab.ALBUMS -> stringResource(Res.string.library_kind_album)
                                        DesktopLibraryTab.PLAYLISTS -> stringResource(Res.string.library_kind_playlist)
                                        DesktopLibraryTab.ARTISTS -> stringResource(Res.string.artists)
                                        DesktopLibraryTab.SUBSCRIPTIONS -> selectedTab.label
                                    },
                                    isPinned = pinned,
                                    onClick = { onShelfItemClick(item) },
                                    onLongPress = { onShelfItemLongPress(item) },
                                )
                            } else {
                                ShelfCard(
                                    item = item,
                                    onClick = { onShelfItemClick(item) },
                                    onLongPress = { onShelfItemLongPress(item) },
                                    modifier = Modifier.fillMaxWidth(),
                                    isPinned = pinned,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
