package com.music.bitchord.ui.screens

import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.icons.SfStyleIcons

import com.music.bitchord.data.settings.LibraryViewType

import com.music.bitchord.ui.components.trackArtSize
import com.music.bitchord.ui.components.VideoThumbnails
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.AppUi
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.Image
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import com.music.bitchord.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.music.bitchord.ui.components.ShelfRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.icons.BitChordIcons
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.HomeChip
import com.music.bitchord.data.model.HomeLayout
import com.music.bitchord.data.model.HomeSectionPref
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.arrange
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.data.model.UiState
import java.util.Locale
import com.music.bitchord.data.model.artworkAt
import androidx.compose.material3.HorizontalDivider
import com.music.bitchord.ui.components.DESKTOP_PAGE_GUTTER
import com.music.bitchord.ui.components.DESKTOP_SECTION_BOTTOM_PADDING
import com.music.bitchord.ui.components.DESKTOP_SECTION_HEADER_BOTTOM_PADDING
import com.music.bitchord.ui.components.DESKTOP_SECTION_HEADER_TOP_PADDING
import com.music.bitchord.ui.components.DESKTOP_SHELF_SPACING
import com.music.bitchord.ui.components.HERO_CARD_RATIO
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.ArtworkHover
import com.music.bitchord.ui.components.ArtworkHoverMode
import com.music.bitchord.ui.components.ShelfArtwork
import com.music.bitchord.ui.components.shelfCollectionPlay
import com.music.bitchord.ui.components.RowMoreButton
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.SHELF_CARD_WIDTH
import com.music.bitchord.ui.components.SignInBanner
import com.music.bitchord.ui.components.desktopShelfCardWidth
import com.music.bitchord.ui.components.desktopTrackColumnWidth
import com.music.bitchord.ui.components.feedMoreSkeleton
import com.music.bitchord.ui.components.feedSkeleton
import com.music.bitchord.ui.components.recentlyPlayedSkeleton
import com.music.bitchord.ui.components.heroCardWidth
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.trackColumnWidth
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable as foundationClickable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import com.music.bitchord.ui.components.CAP_BRIM_WIDTH
import com.music.bitchord.ui.components.CAP_BRIM_X
import com.music.bitchord.ui.components.CAP_BRIM_Y
import com.music.bitchord.ui.components.CAP_UNITS_H
import com.music.bitchord.ui.components.CAP_UNITS_W
import com.music.bitchord.ui.components.SantaCap
import com.music.bitchord.ui.components.Snowfall
import com.music.bitchord.ui.components.isHolidaySeason
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.MeshPalette

/** Desktop-only typography; Android keeps the original larger styles. */
val LocalDesktopCompactHeadings = staticCompositionLocalOf { false }

/** True when a platform titlebar spacer already sits directly above desktop page content (e.g. Windows integrated caption). */
val LocalDesktopIntegratedTitleBar = staticCompositionLocalOf { false }

/** Top padding applied to desktop top-level page headings so they align vertically with sub-page headings on both Windows and Linux. */
val LocalDesktopPageTitleTopPadding = staticCompositionLocalOf { 8.dp }

/** Stable edge masking for desktop scrollable content. The mask is alpha-only, independent of the
 * foreground/background palette, and therefore looks correct in dark, light and Follow System.
 *
 * At the top only the bottom edge fades (there is more below); at the bottom only the top edge
 * fades (there is more above). When both directions scroll, both edges fade. A non-scrollable
 * list gets no mask, so static content keeps full contrast.
 */
fun Modifier.desktopTopScrollFade(state: LazyListState, topFadeHeight: Dp = TOP_SCROLL_FADE_HEIGHT): Modifier =
    desktopSmoothWheelScroll(state).desktopVerticalScrollFadeWhen(
        topFadeHeight = topFadeHeight,
        canScrollBackward = { state.canScrollBackward },
        canScrollForward = { state.canScrollForward },
    )

fun Modifier.desktopTopScrollFade(state: LazyGridState, topFadeHeight: Dp = TOP_SCROLL_FADE_HEIGHT): Modifier =
    desktopSmoothWheelScroll(state).desktopVerticalScrollFadeWhen(
        topFadeHeight = topFadeHeight,
        canScrollBackward = { state.canScrollBackward },
        canScrollForward = { state.canScrollForward },
    )

/** Regular ScrollState pages (dialogs, options, etc.) get exactly the same edge behavior. */
fun Modifier.desktopTopScrollFade(state: androidx.compose.foundation.ScrollState): Modifier =
    desktopSmoothWheelScroll(state).desktopVerticalScrollFadeWhen(
        canScrollBackward = { state.value > 0 },
        canScrollForward = { state.value < state.maxValue },
    )

private val TOP_SCROLL_FADE_HEIGHT = 34.dp

private fun Modifier.desktopVerticalScrollFadeWhen(
    topFadeHeight: Dp = TOP_SCROLL_FADE_HEIGHT,
    canScrollBackward: () -> Boolean,
    canScrollForward: () -> Boolean,
): Modifier = graphicsLayer {
    compositingStrategy = if (canScrollBackward() || canScrollForward()) {
        CompositingStrategy.Offscreen
    } else {
        CompositingStrategy.Auto
    }
}.drawWithCache {
    // Limit masks in small scrolling panels so the bands can never cover the entire viewport.
    // A zero top height turns the top band off without touching the bottom one.
    val topPx = minOf(topFadeHeight.toPx(), size.height / 3f).coerceAtLeast(0f)
    val bottomPx = minOf(54.dp.toPx(), size.height / 3f).coerceAtLeast(0f)
    val topBrush = if (topPx > 0f) {
        // A band tall enough to sit under a floating top bar eases in, so that rows are
        // nearly gone behind the pills and title rather than half visible.
        if (topFadeHeight > TOP_SCROLL_FADE_HEIGHT) {
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.45f to Color.Black.copy(alpha = 0.12f),
                1f to Color.Black,
                startY = 0f,
                endY = topPx,
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = 0f,
                endY = topPx,
            )
        }
    } else null
    val bottomBrush = if (bottomPx > 0f) {
        Brush.verticalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startY = size.height - bottomPx,
            endY = size.height,
        )
    } else null
    onDrawWithContent {
        drawContent()
        if (bottomPx <= 0f) return@onDrawWithContent
        if (topBrush != null && canScrollBackward()) {
            drawRect(
                brush = topBrush,
                blendMode = BlendMode.DstIn,
            )
        }
        if (bottomBrush != null && canScrollForward()) {
            drawRect(
                brush = bottomBrush,
                blendMode = BlendMode.DstIn,
            )
        }
    }
}

/** How far the Listen now heading and feed sit above the shared top inset. */
private val HOME_TITLE_LIFT = 28.dp

private const val RECENTS_TITLE = "Recents"
private const val RECENT_TRACKS_PER_COLUMN = 4

fun ShelfItem.matchesCurrentlyPlaying(song: Song?): Boolean {
    song ?: return false
    if (videoId == null) return false
    return videoId == song.videoId || (title == song.title && subtitle == song.artist)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    /** The tapped item and the recommendation shelf it came from. */
    onItemClick: (ShelfItem, String) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /** The page's heading, or null for none — the desktop's pages carry no heading. */
    title: String?,
    signedIn: Boolean = true,
    onSignIn: (() -> Unit)? = null,
    /**
     * Holding a card rather than tapping it. Every card on the feed answers,
     * whichever kind it is: the caller reads the item the same way it does for
     * a tap, so a track card opens the track menu and a card that points at a
     * collection opens the album / playlist one.
     */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    // Explore doesn't page — only Home has a continuation worth following.
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    recentlyPlayedLoading: Boolean = false,
    /**
     * Whether the feed's first shelf gets the big full-bleed cards. The phone
     * leads with them; on a window as wide as a desktop's they are posters, so
     * there every shelf is the ordinary row.
     */
    leadHero: Boolean = true,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /** Opens a shelf's See All destination when the feed supplies one. */
    onShelfOpen: ((HomeShelf) -> Unit)? = null,
    /**
     * The "Top Picks for You" row above Recents. Null while it has not been
     * built yet, empty when there is nothing to pick from. The row is only
     * drawn by a caller that can act on it, i.e. passes [onTopPickClick].
     */
    topPicks: List<TopPick>? = null,
    topPicksLoading: Boolean = false,
    /** The signed-in account's name, for the personal station's "Name's Station". */
    listenerName: String? = null,
    onTopPickClick: ((TopPick, String) -> Unit)? = null,
    onTopPickLongPress: ((TopPick) -> Unit)? = null,
    /** A Find Your Mood tile, and its name. The shelf is only drawn when this is set. */
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    /** Find Your Mood's Show all: every mood and activity. */
    onMoodsShowAll: () -> Unit = {},
    /** Whether the Top Picks and mood artwork may animate — see [LocalArtworkMotion]. */
    artworkMotion: Boolean = true,
    /**
     * The listener's own order and visibility for Home's rows. An empty layout is
     * the default: the feed's order, every row shown.
     */
    homeLayout: HomeLayout = HomeLayout.Default,
    /** YouTube Music's category chips across the top of Home. */
    chips: List<HomeChip> = emptyList(),
    selectedChip: HomeChip? = null,
    onChipSelect: ((HomeChip?) -> Unit)? = null,
    /**
     * Over the holidays the wordmark wears a Santa cap, and tapping it calls
     * this (the caller plays something festive) while snow falls over Home.
     * Null for no cap, whatever the date.
     */
    onSantaCapTap: (() -> Unit)? = null,
) {
    // Read once: the season does not turn over while Home is on screen.
    val holiday = remember { isHolidaySeason() }
    // Each tap of the cap starts a fresh flurry.
    var snowBurst by remember { mutableIntStateOf(0) }
    val capTap: (() -> Unit)? = onSantaCapTap?.takeIf { holiday }?.let { tap ->
        {
            snowBurst++
            tap()
        }
    }
    val recentsViewType by AppUi.host.homeRecentsViewType.collectAsStateWithLifecycle()
    val speedDialOn by SpeedDialSetting.enabled.collectAsStateWithLifecycle()
    val chipFeed = selectedChip != null
    val compactHeadings = LocalDesktopCompactHeadings.current
    // Top Picks' pictures and motion wait for the feed — see LocalArtworkImages.
    val feedReady = state !is UiState.Loading
    CompositionLocalProvider(
        LocalArtworkMotion provides (artworkMotion && feedReady),
        LocalArtworkImages provides feedReady,
    ) {
    // The loops also hold still while the feed is being scrolled — see
    // LocalArtworkScrolling for why that is asked rather than provided.
    PausedWhileScrolling(listState) {


    Box(modifier) {
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                .then(if (compactHeadings) Modifier.desktopTopScrollFade(listState) else Modifier),
            // The heading sits higher than the other tabs' first row: pull the
            // whole feed up by [HOME_TITLE_LIFT] with it.
            contentPadding = if (title != null) {
                PaddingValues(
                    top = (contentPadding.calculateTopPadding() - HOME_TITLE_LIFT).coerceAtLeast(0.dp),
                    bottom = contentPadding.calculateBottomPadding(),
                )
            } else {
                contentPadding
            },
        ) {
            if (title != null) {
                item { HomeTitle(title, onSantaCapTap = capTap) }
            }
            if (onChipSelect != null && chips.isNotEmpty()) {
                item(key = "home-chips") {
                    HomeChipRow(chips = chips, selected = selectedChip, onSelect = onChipSelect)
                }
            }
            if (!signedIn && onSignIn != null) {
                item {
                    // Read in this item, so a scroll starting or ending
                    // recomposes the banner alone.
                    SignInBanner(
                        onSignIn = onSignIn,
                        modifier = Modifier.padding(bottom = 8.dp),
                        motion = LocalArtworkMotion.current && !listState.isScrollInProgress,
                    )
                }
            }
            if (state is UiState.Loading && speedDialOn && !chipFeed) {
                speedDialSkeleton()
            }
            if (state !is UiState.Success && onTopPickClick != null && !chipFeed && homeLayout.isVisible(HomeLayout.TOP_PICKS)) {
                when {
                    !topPicks.isNullOrEmpty() -> item(key = "top-picks") {
                        TopPicksShelf(
                            picks = topPicks,
                            listenerName = listenerName,
                            onClick = onTopPickClick,
                            onLongPress = onTopPickLongPress,
                        )
                    }
                    topPicks == null && topPicksLoading -> topPicksSkeleton()
                }
            }
            when (state) {
                is UiState.Loading -> {
                    if (recentlyPlayedLoading && !chipFeed) {
                        recentlyPlayedSkeleton()
                        // Recents owns the leading layout while its request is
                        // pending, so the feed behind it starts with ordinary
                        // shelf placeholders rather than another hero card.
                        feedSkeleton(firstIsHero = false)
                    } else {
                        feedSkeleton(firstIsHero = leadHero && !chipFeed)
                    }
                }
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    if (recentlyPlayedLoading && !chipFeed) {
                        recentlyPlayedSkeleton()
                    }
                    if (chipFeed && state.data.isEmpty()) {
                        item(key = "home-chip-empty") {
                            MessageState(stringResource(Res.string.home_chip_empty))
                        }
                    }
                    // A chip's feed is YouTube's category page: Top Picks, Moods,
                    // Speed Dial and the listener's Home order step aside.
                    homeRows(
                        shelves = state.data,
                        layout = if (chipFeed) HomeLayout.Default else homeLayout,
                        topPicks = topPicks,
                        topPicksLoading = topPicksLoading,
                        listenerName = listenerName,
                        onTopPickClick = onTopPickClick.takeUnless { chipFeed },
                        onTopPickLongPress = onTopPickLongPress,
                        onMoodClick = onMoodClick.takeUnless { chipFeed },
                        onMoodsShowAll = onMoodsShowAll,
                        onItemClick = onItemClick,
                        onItemLongPress = onItemLongPress,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        firstIsHero = leadHero && !recentlyPlayedLoading && !chipFeed,
                        recentsViewType = recentsViewType,
                        onRecentsViewTypeToggle = {
                            AppUi.host.setHomeRecentsViewType(
                                if (recentsViewType == LibraryViewType.LIST) {
                                    LibraryViewType.GRID
                                } else {
                                    LibraryViewType.LIST
                                },
                            )
                        },
                        onShelfOpen = onShelfOpen,
                        speedDialGrid = speedDialOn && !chipFeed,
                    )
                    if (loadingMore) feedMoreSkeleton()
                }
            }
        }
    }
    // Over the feed; draws only, so taps and scrolls pass through it.
    Snowfall(snowBurst)
    }

    }
    }

    if (onLoadMore != null && state is UiState.Success) {
        val loadMore by rememberUpdatedState(onLoadMore)
        // Re-checked on every layout change, rather than on the rising edge of
        // "the tail is in view". A page that appends only a shelf or two leaves
        // the list still near its end, so an edge-triggered effect would never
        // fire a second time: the feed dead-ended at the bottom with no
        // skeleton and no request in flight to explain it. Restarting on
        // [loadingMore] re-checks the moment a page settles, so the next one is
        // asked for while the tail is still on screen to show it loading.
        LaunchedEffect(listState, loadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (!loadingMore && total > 0 && lastVisible >= total - 3) loadMore()
            }
        }
    }
}

/**
 * Home's rows in the listener's order, preserving desktop's Recents list/grid switcher,
 * optional hero lead shelf, and See All shelf headers.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.homeRows(
    shelves: List<HomeShelf>,
    layout: HomeLayout,
    topPicks: List<TopPick>?,
    topPicksLoading: Boolean,
    listenerName: String?,
    onTopPickClick: ((TopPick, String) -> Unit)?,
    onTopPickLongPress: ((TopPick) -> Unit)?,
    onMoodClick: ((TopPickMood, String) -> Unit)?,
    onMoodsShowAll: () -> Unit,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    firstIsHero: Boolean = true,
    recentsViewType: LibraryViewType,
    onRecentsViewTypeToggle: () -> Unit,
    onShelfOpen: ((HomeShelf) -> Unit)?,
    speedDialGrid: Boolean = false,
) {
    val speedDialKey = if (speedDialGrid) {
        shelves.firstOrNull { isSpeedDialSource(it.title) && it.items.isNotEmpty() }
            ?.let { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
    } else {
        null
    }
    val natural = buildList {
        if (onTopPickClick != null) {
            add(HomeSectionPref(HomeLayout.TOP_PICKS, "Top Picks"))
        }
        shelves.forEachIndexed { index, shelf ->
            add(HomeSectionPref(HomeLayout.keyForShelf(shelf.title, RECENTS_TITLE), shelf.title))
            // Find Your Mood follows the lead shelf, as on Apple Music's Home.
            if (index == 0 && onMoodClick != null) {
                add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
            }
        }
        if (shelves.isEmpty() && onMoodClick != null) {
            add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
        }
    }.distinctBy { it.key }
    val indexByKey = shelves.withIndex()
        .distinctBy { (_, shelf) -> HomeLayout.keyForShelf(shelf.title, RECENTS_TITLE) }
        .associate { (index, shelf) ->
            HomeLayout.keyForShelf(shelf.title, RECENTS_TITLE) to (index to shelf)
        }
    layout.arrange(natural).withSpeedDialLeading(speedDialKey, layout).forEach { section ->
        when (section.key) {
            HomeLayout.TOP_PICKS -> when {
                !topPicks.isNullOrEmpty() -> item(key = "top-picks") {
                    TopPicksShelf(
                        picks = topPicks,
                        listenerName = listenerName,
                        onClick = onTopPickClick!!,
                        onLongPress = onTopPickLongPress,
                    )
                }
                topPicks == null && topPicksLoading -> topPicksSkeleton()
            }
            HomeLayout.FIND_YOUR_MOOD -> item(key = "find-your-mood", contentType = "find-your-mood") {
                FindYourMoodShelf(onMoodClick!!, onMoodsShowAll)
            }
            else -> indexByKey[section.key]?.let { (index, shelf) ->
                val isListenAgain = isListenAgainTitle(shelf.title)
                val isRecentShelf = !isListenAgain && (shelf.layout == ShelfLayout.LIST ||
                    (index == 0 && shelf.title.equals(RECENTS_TITLE, ignoreCase = true)))
                val isHeroShelf = !isRecentShelf && !isListenAgain && index == 0 && firstIsHero &&
                    shelf.layout == ShelfLayout.CARDS && shelf.items.none { it.isVideo }
                val shelfContentType = when {
                    isRecentShelf -> "shelf-recent"
                    isHeroShelf -> "shelf-hero"
                    else -> "shelf-cards"
                }
                item(key = section.key, contentType = shelfContentType) {
                    val openItem: (ShelfItem) -> Unit = { item -> onItemClick(item, shelf.title) }
                    if (section.key == speedDialKey) {
                        SpeedDialShelf(
                            shelf = shelf,
                            title = stringResource(Res.string.speed_dial),
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    } else if (isRecentShelf) {
                        RecentShelf(
                            shelf = shelf,
                            viewType = recentsViewType,
                            onViewTypeToggle = onRecentsViewTypeToggle,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    } else if (isHeroShelf) {
                        HeroShelf(
                            shelf = shelf,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            onShelfOpen = onShelfOpen,
                        )
                    } else {
                        Shelf(
                            shelf = shelf,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            onShelfOpen = onShelfOpen,
                        )
                    }
                }
            }
        }
    }
}

private fun List<HomeSectionPref>.withSpeedDialLeading(key: String?, layout: HomeLayout): List<HomeSectionPref> {
    if (key == null || layout.sections.any { it.key == key }) return this
    val at = indexOfFirst { it.key == key }
    if (at <= 0) return this
    return toMutableList().also { it.add(0, it.removeAt(at)) }
}

@Composable
private fun HomeChipRow(
    chips: List<HomeChip>,
    selected: HomeChip?,
    onSelect: (HomeChip?) -> Unit,
) {
    val gutter = if (LocalDesktopCompactHeadings.current) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        contentPadding = PaddingValues(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(chips, key = { it.title }) { chip ->
            val isSelected = chip == selected
            val ink = MaterialTheme.colorScheme.onSurface
            val fill by animateColorAsState(if (isSelected) ink else ink.copy(alpha = 0.1f), label = "chipFill")
            val label by animateColorAsState(if (isSelected) MaterialTheme.colorScheme.surface else ink, label = "chipLabel")
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(fill)
                    .clickable { onSelect(if (isSelected) null else chip) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = chip.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = label,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The same four-rows-per-page treatment used by an artist's Top songs. */
@Composable
private fun RecentShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    viewType: LibraryViewType,
    onViewTypeToggle: () -> Unit,
) {
    val desktop = LocalDesktopCompactHeadings.current
    val gutter = if (desktop) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    val bottomPadding = if (desktop) DESKTOP_SECTION_BOTTOM_PADDING else 26.dp
    Column(Modifier.padding(bottom = bottomPadding)) {
        RecentSectionHeader(
            title = shelf.title,
            subtitle = shelf.subtitle,
            viewType = viewType,
            onViewTypeToggle = onViewTypeToggle,
        )
        BoxWithConstraints {
            val columnWidth = if (desktop) desktopTrackColumnWidth(maxWidth, gutter) else trackColumnWidth(maxWidth)
            val columns = remember(shelf.items) { shelf.items.chunked(RECENT_TRACKS_PER_COLUMN) }
            ShelfRow(
                modifier = if (desktop) Modifier.padding(horizontal = gutter) else Modifier,
                contentPadding = if (desktop) PaddingValues(0.dp) else PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(if (desktop) DESKTOP_SHELF_SPACING else 12.dp),
            ) {
                itemsIndexed(
                    columns,
                    key = { colIdx, col ->
                        "$colIdx:${col.firstOrNull()?.let { it.videoId ?: it.browseId ?: it.title } ?: ""}"
                    },
                ) { _, column ->
                    Column(Modifier.width(columnWidth)) {
                        column.forEachIndexed { idx, item ->
                            RecentTrackRow(
                                item = item,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                                isCurrent = item.matchesCurrentlyPlaying(currentSong),
                                isPlaying = item.matchesCurrentlyPlaying(currentSong) && isPlaying,
                                showTopDivider = desktop && idx == 0,
                                showDivider = desktop && idx < column.lastIndex,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSectionHeader(
    title: String,
    subtitle: String,
    viewType: LibraryViewType,
    onViewTypeToggle: () -> Unit,
) {
    val desktop = LocalDesktopCompactHeadings.current
    val gutter = if (desktop) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    Row(
        modifier = Modifier
            .padding(
                start = gutter,
                end = gutter,
                top = if (desktop) DESKTOP_SECTION_HEADER_TOP_PADDING else 10.dp,
                bottom = if (desktop) DESKTOP_SECTION_HEADER_BOTTOM_PADDING else 10.dp,
            )
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = appleHeadingText(title),
                style = if (desktop) {
                    MaterialTheme.typography.titleLarge.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.W800,
                        letterSpacing = 0.25.sp,
                    )
                } else {
                    MaterialTheme.typography.headlineMedium
                },
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!desktop) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onViewTypeToggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (viewType == LibraryViewType.LIST) {
                        BitChordIcons.GridView
                    } else {
                        BitChordIcons.ListView
                    },
                    contentDescription = stringResource(
                        if (viewType == LibraryViewType.LIST) {
                            Res.string.switch_to_grid_view
                        } else {
                            Res.string.switch_to_list_view
                        },
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun RecentTrackRow(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    showTopDivider: Boolean = false,
    showDivider: Boolean = false,
) {
    CompactTrackRow(
        title = item.title,
        subtitle = item.subtitle,
        thumbnailUrl = item.thumbnailUrl,
        onClick = onClick,
        onLongPress = onLongPress,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isVideo = item.isVideo,
        showTopDivider = showTopDivider,
        showDivider = showDivider,
    )
}

/**
 * One row of Recents' four-to-a-column pager. Public so the desktop artist page
 * can list its top songs the same way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactTrackRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    /** A music video: its thumbnail at 16:9 rather than squared off. */
    isVideo: Boolean = false,
    showTopDivider: Boolean = false,
    showDivider: Boolean = false,
) {
    val desktop = LocalDesktopCompactHeadings.current
    val artSize = if (desktop) 40.dp else 48.dp
    val artCorner = if (desktop) 5.dp else 7.dp
    val rowHoverInteraction = remember { MutableInteractionSource() }
    val rowHovered by rowHoverInteraction.collectIsHoveredAsState()
    Column(Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.11f),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .hoverable(rowHoverInteraction)
                .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
                .contextClick(onLongPress)
                .padding(vertical = if (desktop) 6.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkHover(
                modifier = Modifier.size(artSize).thumbnailBorder(RoundedCornerShape(artCorner)),
                shape = RoundedCornerShape(artCorner),
                mode = ArtworkHoverMode.DARKEN_AND_PLAY,
                hovered = rowHovered,
                isPlaying = isCurrent && isPlaying,
            ) {
                RetryableHomeArtwork(
                    url = thumbnailUrl.artworkAt(ROW_ART_PX),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            Spacer(Modifier.width(if (desktop) 10.dp else 12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = if (desktop) {
                        desktopCompactTrackTitleStyle()
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = if (desktop) {
                        MaterialTheme.colorScheme.onBackground.copy(alpha = 0.94f)
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = if (desktop) {
                        MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                        )
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onLongPress != null) {
                // Compact rows are packed into 12dp-spaced columns on Home (and into
                // multi-column lists on New). The button's 36dp hit/hover area
                // must stay inside its own column instead of hanging 14dp into the next one.
                RowMoreButton(
                    onClick = onLongPress,
                    outset = 0.dp,
                    icon = if (desktop) SfStyleIcons.MoreHorizontalRounded else SfStyleIcons.MoreVertical,
                )
            }
        }
        if (showDivider) {
            CompactTrackDivider(if (desktop) Modifier.padding(start = artSize + 10.dp) else Modifier)
        }
    }
}

@Composable
fun desktopCompactTrackTitleStyle() = MaterialTheme.typography.bodyMedium.copy(
    fontSize = 13.5.sp,
    fontWeight = FontWeight.Normal,
    lineHeight = 17.sp,
)

/** The subtle separator used between compact track rows. */
@Composable
fun CompactTrackDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
    )
}

/**
 * Listen now's large heading, with the wordmark stacked above it.
 *
 * Only the home tab carries it — the top bar no longer shows the logo, so this
 * is where the app's mark lives. Its height is taken from the heading's own
 * font size rather than a fixed dp, so the two keep their proportion under the
 * system font scale.
 */
@Composable
private fun HomeTitle(
    title: String,
    /** The Santa cap is worn, and this is its tap. Null for no cap. */
    onSantaCapTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val compactHeadings = LocalDesktopCompactHeadings.current
    val gutter = if (compactHeadings) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    val style = if (compactHeadings) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displayLarge
    val logoHeight = with(LocalDensity.current) { (style.fontSize * LOGO_TO_FONT).toDp() }
    val capWidth = logoHeight * LOGO_ASPECT * (CAP_BRIM_TO_LOGO / CAP_BRIM_WIDTH)
    val capHeight = capWidth * (CAP_UNITS_H / CAP_UNITS_W)
    val capX = logoHeight * LOGO_ASPECT * CAP_ANCHOR_X - capWidth * CAP_BRIM_X
    val capY = logoHeight * CAP_ANCHOR_Y - capHeight * CAP_BRIM_Y
    val topPadding = when {
        compactHeadings -> LocalDesktopPageTitleTopPadding.current
        onSantaCapTap != null -> maxOf(8.dp, -capY + 4.dp)
        else -> 8.dp
    }
    Column(
        modifier = modifier.padding(
            start = gutter,
            end = gutter,
            top = topPadding,
            bottom = 8.dp,
        ),
    ) {
        if (!compactHeadings) {
            val scope = rememberCoroutineScope()
            val haptics = LocalHapticFeedback.current
            // A springy wobble on the cap's layer when it is tapped: only the
            // layer's rotation changes, nothing is recomposed or redrawn.
            val wobble = remember { Animatable(0f) }
            val capTap: (() -> Unit)? = onSantaCapTap?.let { tap ->
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    tap()
                    scope.launch {
                        wobble.snapTo(0f)
                        wobble.animateTo(0f, spring(dampingRatio = 0.28f, stiffness = 260f), initialVelocity = 420f)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .padding(bottom = 14.dp)
                    .height(logoHeight)
                    .aspectRatio(LOGO_ASPECT)
                    .then(
                        if (capTap != null) {
                            Modifier.foundationClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = capTap,
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.fillMaxSize(),
                )
                if (capTap != null) {
                    val label = stringResource(Res.string.santa_cap_play)
                    SantaCap(
                        Modifier
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .offset(capX, capY)
                            .size(capWidth, capHeight)
                            .graphicsLayer {
                                rotationZ = CAP_TILT + wobble.value
                                transformOrigin = TransformOrigin(CAP_BRIM_X, CAP_BRIM_Y)
                            }
                            .foundationClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = label,
                                onClick = capTap,
                            ),
                    )
                }
            }
        }
        Text(
            text = title,
            style = style,
            color = MaterialTheme.colorScheme.onBackground,
        )

    }
}

/** The wordmark's height against the heading's font size. */
private const val LOGO_TO_FONT = 0.9f

/** ic_logo's viewport, 730 x 484. */
private const val LOGO_ASPECT = 730f / 484f

/** The Santa cap's brim against the wordmark's width: about as long as its top stroke. */
private const val CAP_BRIM_TO_LOGO = 0.66f
private const val CAP_ANCHOR_X = 0.52f
private const val CAP_ANCHOR_Y = 0.21f
/** Worn at a jaunty angle, tipped to the left. */
private const val CAP_TILT = -18f

/**
 * Shared by the home feed, Explore and Library so headings line up across tabs.
 *
 * [onShowAll] is only ever set on Library, whose rows stop at five cards
 * rather than running the shelf's whole length — see [LibraryGridShelf].
 * Home and Explore never pass it, so their heading is unchanged.
 */
fun appleHeadingText(text: String) = buildAnnotatedString {
    val spaceStyle = SpanStyle(letterSpacing = 1.6.sp)
    text.forEach { ch ->
        if (ch == ' ') withStyle(spaceStyle) { append(ch) } else append(ch)
    }
}

@Composable
internal fun SectionHeader(
    title: String,
    subtitle: String = "",
    onShowAll: (() -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
) {
    val desktop = LocalDesktopCompactHeadings.current
    val gutter = if (desktop) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    val displayTitle = localizeShelfTitle(title)
    val displaySubtitle = localizeShelfSubtitle(subtitle)
    Row(
        modifier = Modifier
            .padding(
                start = gutter,
                end = gutter,
                top = if (desktop) 6.dp else 10.dp,
                bottom = if (desktop) 14.dp else 10.dp,
            )
            .fillMaxWidth()
            .then(
                if (onOpen != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpen,
                    )
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = appleHeadingText(displayTitle),
                    style = if (desktop) {
                        MaterialTheme.typography.titleLarge.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.W800,
                            letterSpacing = 0.25.sp,
                        )
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (desktop && onOpen != null) {
                    Icon(
                        imageVector = BitChordIcons.ChevronRight,
                        contentDescription = "Open $displayTitle",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp).size(15.dp),
                    )
                }
            }
            if (displaySubtitle.isNotBlank()) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!desktop && onOpen != null) {
            Icon(
                imageVector = BitChordIcons.ChevronRight,
                contentDescription = "Open $displayTitle",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp).size(20.dp),
            )
        } else if (onShowAll != null) {
            Text(
                text = stringResource(Res.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}
@Composable
internal fun localizeShelfTitle(title: String): String {
    val trimmed = title.trim()
    return when {
        trimmed.equals("Recents", ignoreCase = true) ||
            trimmed.equals("Recently played", ignoreCase = true) ||
            trimmed.equals("Gần đây", ignoreCase = true) ||
            trimmed.equals("最近", ignoreCase = true) ->
            stringResource(Res.string.shelf_recents)
        trimmed.equals("Playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát", ignoreCase = true) ||
            trimmed.equals("再生リスト", ignoreCase = true) ->
            stringResource(Res.string.playlists)
        trimmed.equals("Albums", ignoreCase = true) ||
            trimmed.equals("Album", ignoreCase = true) ||
            trimmed.equals("アルバム", ignoreCase = true) ->
            stringResource(Res.string.albums)
        trimmed.equals("Artists", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ", ignoreCase = true) ||
            trimmed.equals("アーティスト", ignoreCase = true) ->
            stringResource(Res.string.artists)
        trimmed.equals("Subscriptions", ignoreCase = true) ||
            trimmed.equals("Đã đăng ký", ignoreCase = true) ||
            trimmed.equals("登録チャンネル", ignoreCase = true) ->
            stringResource(Res.string.subscriptions)
        trimmed.equals("Trending community playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát cộng đồng thịnh hành", ignoreCase = true) ||
            trimmed.equals("Danh sách phát thịnh hành trong cộng đồng người dùng", ignoreCase = true) ||
            trimmed.equals("急上昇のコミュニティ再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending_community_playlists)
        trimmed.equals("Featured playlists for you", ignoreCase = true) ||
            trimmed.equals("Danh sách phát đề xuất cho bạn", ignoreCase = true) ||
            trimmed.equals("Danh sách phát nổi bật dành cho bạn", ignoreCase = true) ||
            trimmed.equals("おすすめの再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_featured_playlists_for_you)
        trimmed.equals("Quick picks", ignoreCase = true) ||
            trimmed.equals("Lựa chọn nhanh", ignoreCase = true) ||
            trimmed.equals("Chọn nhanh đài phát", ignoreCase = true) ||
            trimmed.equals("クイック ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_quick_picks)
        trimmed.equals("Listen again", ignoreCase = true) ||
            trimmed.equals("Nghe lại", ignoreCase = true) ||
            trimmed.equals("もう一度聴く", ignoreCase = true) ->
            stringResource(Res.string.shelf_listen_again)
        trimmed.equals("Mixed for you", ignoreCase = true) ||
            trimmed.equals("Dành riêng cho bạn", ignoreCase = true) ||
            trimmed.equals("ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_mixed_for_you)
        trimmed.startsWith("Similar to", ignoreCase = true) -> {
            val rest = trimmed.substring(10).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.startsWith("Tương tự như", ignoreCase = true) -> {
            val rest = trimmed.substring(12).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.equals("Forgotten favorites", ignoreCase = true) ||
            trimmed.equals("Giai điệu quen thuộc", ignoreCase = true) ||
            trimmed.equals("よく聴いたお気に入りの曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_forgotten_favorites)
        trimmed.equals("Recommended music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc đề xuất", ignoreCase = true) ||
            trimmed.equals("おすすめのミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_recommended_music_videos)
        trimmed.equals("From your library", ignoreCase = true) ||
            trimmed.equals("Từ thư viện của bạn", ignoreCase = true) ||
            trimmed.equals("ライブラリから", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_your_library)
        trimmed.equals("Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
            trimmed.equals("チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_charts)
        trimmed.equals("New releases", ignoreCase = true) ||
            trimmed.equals("Bản phát hành mới", ignoreCase = true) ||
            trimmed.equals("最新リリース", ignoreCase = true) ->
            stringResource(Res.string.shelf_new_releases)
        trimmed.equals("Top music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc hàng đầu", ignoreCase = true) ||
            trimmed.equals("人気のミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_music_videos)
        trimmed.equals("For you", ignoreCase = true) ||
            trimmed.equals("Dành cho bạn", ignoreCase = true) ||
            trimmed.equals("あなたへのおすすめ", ignoreCase = true) ->
            stringResource(Res.string.shelf_for_you)
        trimmed.equals("Hits today", ignoreCase = true) ||
            trimmed.equals("Today's Hits", ignoreCase = true) ||
            trimmed.equals("Bản hit hôm nay", ignoreCase = true) ||
            trimmed.equals("今日のヒット曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_hits_today)
        trimmed.equals("Artists on the rise", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ đang lên", ignoreCase = true) ->
            stringResource(Res.string.shelf_artists_on_the_rise)
        trimmed.equals("Concerts", ignoreCase = true) ||
            trimmed.equals("Buổi hòa nhạc", ignoreCase = true) ||
            trimmed.equals("コンサート", ignoreCase = true) ->
            stringResource(Res.string.shelf_concerts)
        trimmed.startsWith("Shorts", ignoreCase = true) ||
            trimmed.equals("Shorts nổi bật", ignoreCase = true) ||
            trimmed.equals("ショート", ignoreCase = true) ->
            stringResource(Res.string.shelf_shorts)
        trimmed.equals("Trending", ignoreCase = true) ||
            trimmed.equals("Thịnh hành", ignoreCase = true) ||
            trimmed.equals("急上昇", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending)
        else -> title
    }
}
@Composable
internal fun localizeShelfSubtitle(subtitle: String): String {
    val trimmed = subtitle.trim()
    return when {
        trimmed.equals("TOP TUNES RIGHT NOW", ignoreCase = true) ||
            trimmed.equals("Top tunes right now", ignoreCase = true) ||
            trimmed.equals("Giai điệu hàng đầu hiện nay", ignoreCase = true) ||
            trimmed.equals("注目の曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_tunes_right_now)
        trimmed.equals("From the community", ignoreCase = true) ||
            trimmed.equals("Từ cộng đồng", ignoreCase = true) ||
            trimmed.equals("コミュニティより", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_the_community)
        trimmed.equals("YouTube Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng YouTube", ignoreCase = true) ||
            trimmed.equals("YouTube チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_youtube_charts)
        else -> subtitle
    }
}

@Composable
fun localizeCardSubtitle(subtitle: String): String {
    if (subtitle.isBlank()) return subtitle
    val delimiter = " • "
    val parts = subtitle.split(delimiter)
    val songLabel = stringResource(Res.string.shelf_song_item)
    val singleLabel = stringResource(Res.string.shelf_single)
    val chartLabel = stringResource(Res.string.shelf_chart)
    val playlistLabel = stringResource(Res.string.playlist)
    val localizedParts = parts.map { part ->
        val trimmed = part.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        when {
            trimmed.equals("Song", ignoreCase = true) || trimmed.equals("Titre", ignoreCase = true) ||
                trimmed.equals("Bài hát", ignoreCase = true) || trimmed.equals("曲", ignoreCase = true) -> songLabel
            trimmed.equals("Single", ignoreCase = true) || trimmed.equals("Đĩa đơn", ignoreCase = true) ||
                trimmed.equals("シングル", ignoreCase = true) -> singleLabel
            trimmed.equals("Chart", ignoreCase = true) || trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
                trimmed.equals("チャート", ignoreCase = true) -> chartLabel
            trimmed.equals("Playlist", ignoreCase = true) || trimmed.equals("Danh sách phát", ignoreCase = true) ||
                trimmed.equals("再生リスト", ignoreCase = true) -> playlistLabel
            lower.endsWith(" views") || lower.endsWith(" view") || lower.endsWith(" lượt xem") ||
                lower.endsWith(" 回視聴") || lower.endsWith("回視聴") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_views_format, count) else part
            }
            lower.endsWith(" plays") || lower.endsWith(" play") || lower.endsWith(" lượt phát") ||
                lower.endsWith(" 回再生") || lower.endsWith("回再生") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_plays_format, count) else part
            }
            lower.endsWith(" songs") || lower.endsWith(" song") || lower.endsWith(" bài hát") ||
                lower.endsWith(" 曲") || lower.endsWith("曲") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_songs_format, count) else part
            }
            else -> part
        }
    }
    return localizedParts.joinToString(delimiter)
}

@Composable
private fun HeroShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    onShelfOpen: ((HomeShelf) -> Unit)? = null,
) {
    val openShelf = onShelfOpen?.takeIf { shelf.moreBrowseId != null || isListenAgainTitle(shelf.title) }
        ?.let { callback -> { callback(shelf) } }
    val desktop = LocalDesktopCompactHeadings.current
    val gutter = if (desktop) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    val spacing = if (desktop) DESKTOP_SHELF_SPACING else 14.dp
    val bottomPadding = if (desktop) DESKTOP_SECTION_BOTTOM_PADDING else 26.dp
    Column(Modifier.padding(bottom = bottomPadding)) {
        SectionHeader(shelf.title, shelf.subtitle, onOpen = openShelf)
        // Measured rather than taken as a share of the parent, because the card
        // has a ceiling as well as a fraction — see [heroCardWidth]. A fixed
        // width is also the only one of the two the aspect ratio below can turn
        // into a height, so the card keeps its shape however it was arrived at.
        BoxWithConstraints {
            val cardWidth = heroCardWidth(maxWidth)
            ShelfRow(
                state = rememberLazyListState(),
                modifier = if (desktop) Modifier.padding(horizontal = gutter) else Modifier,
                contentPadding = if (desktop) PaddingValues(0.dp) else PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                items(shelf.items) { item ->
                    HeroCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        modifier = Modifier.width(cardWidth),
                        isCurrent = item.matchesCurrentlyPlaying(currentSong),
                        isPlaying = item.matchesCurrentlyPlaying(currentSong) && isPlaying,
                    )
                }
            }
        }
    }
}

/** Big card: artwork with the caption laid over a scrim, as on Listen Now. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeroCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    val cardHoverInteraction = remember { MutableInteractionSource() }
    val cardHovered by cardHoverInteraction.collectIsHoveredAsState()
    Box(
        modifier = modifier
            .aspectRatio(HERO_CARD_RATIO)
            .clip(RoundedCornerShape(18.dp))
            .thumbnailBorder(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .hoverable(cardHoverInteraction)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress, hoverShape = RoundedCornerShape(18.dp))
            .contextClick(onLongPress),
    ) {
        ArtworkHover(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(18.dp),
            mode = ArtworkHoverMode.DARKEN_ONLY,
            hovered = cardHovered,
            isPlaying = isCurrent && isPlaying,
        ) {
            RetryableHomeArtwork(
                url = item.thumbnailUrl.artworkAt(HEADER_ART_PX),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                )
                .padding(start = 16.dp, end = 16.dp, top = 34.dp, bottom = 14.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                val displaySubtitle = localizeCardSubtitle(item.subtitle)
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * [leadingCard] rides at the head of the row, ahead of the content — the
 * Library tab's "New playlist" tile, which belongs among the playlists rather
 * than in a bar somewhere above them. [onItemLongPress] opens the album /
 * playlist menu, and is null only where a card points at something with no
 * track list behind it to act on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Shelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    leadingCard: (@Composable () -> Unit)? = null,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    onShelfOpen: ((HomeShelf) -> Unit)? = null,
) {
    val openShelf = onShelfOpen?.takeIf { shelf.moreBrowseId != null || isListenAgainTitle(shelf.title) }
        ?.let { callback -> { callback(shelf) } }
    val desktop = LocalDesktopCompactHeadings.current
    val gutter = if (desktop) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    val spacing = if (desktop) DESKTOP_SHELF_SPACING else 14.dp
    val bottomPadding = if (desktop) DESKTOP_SECTION_BOTTOM_PADDING else 26.dp
    Column(Modifier.padding(bottom = bottomPadding)) {
        SectionHeader(shelf.title, shelf.subtitle, onOpen = openShelf)
        BoxWithConstraints {
            val cardWidth = if (desktop) desktopShelfCardWidth(maxWidth, gutter) else SHELF_CARD_WIDTH
            ShelfRow(
                modifier = if (desktop) Modifier.padding(horizontal = gutter) else Modifier,
                contentPadding = if (desktop) PaddingValues(0.dp) else PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                leadingCard?.let { card -> item(key = "leading") { card() } }
                items(shelf.items) { item ->
                    if (item.isVideo) {
                        VideoShelfCard(
                            item = item,
                            onClick = { onItemClick(item) },
                            onLongPress = onItemLongPress?.let { { it(item) } },
                            isCurrent = item.matchesCurrentlyPlaying(currentSong),
                            isPlaying = item.matchesCurrentlyPlaying(currentSong) && isPlaying,
                        )
                    } else {
                        ShelfCard(
                            item = item,
                            onClick = { onItemClick(item) },
                            onLongPress = onItemLongPress?.let { { it(item) } },
                            modifier = Modifier.width(cardWidth),
                            isCurrent = item.matchesCurrentlyPlaying(currentSong),
                            isPlaying = item.matchesCurrentlyPlaying(currentSong) && isPlaying,
                        )
                    }

                }
            }
        }
    }
}

/**
 * A music video, as the web player lays one out: the thumbnail at its own
 * 16:9 rather than cropped into a square, the title and credit under it. About
 * as tall as the square cards, so a video shelf sits in the feed's rhythm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(VIDEO_CARD_WIDTH),
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val desktop = LocalDesktopCompactHeadings.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress, hoverHighlight = false)
            .contextClick(onLongPress),
    ) {
        ShelfArtwork(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(VIDEO_ASPECT).testTag("home-video-art-${item.videoId}")
                .thumbnailBorder(shape),
            shape = shape,
            onPlay = onClick,
            onMore = onLongPress,
            isPlaying = isCurrent && isPlaying,
        ) {
            RetryableHomeArtwork(
                // Video stills are not resizable googleusercontent art; the
                // largest the row listed is already about card size.
                url = item.thumbnailUrl,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().background(placeholderColor),
            )
        }
        Spacer(Modifier.height(if (desktop) 8.dp else 10.dp))
        Text(
            text = item.title,
            style = if (desktop) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = localizeCardSubtitle(item.subtitle),
            style = if (desktop) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A music video's frame. */
val VIDEO_ASPECT: Float get() = if (VideoThumbnails.square) 1f else 16f / 9f

/** Wide enough that a 16:9 card stands about as tall as a square [SHELF_CARD_WIDTH] one. */
val VIDEO_CARD_WIDTH get() = if (VideoThumbnails.square) SHELF_CARD_WIDTH else 248.dp

/**
 * A card that isn't a thing yet — the dashed "New playlist" tile at the head
 * of the Library's playlist row, sized to sit in line with the covers beside
 * it rather than as a button bolted above them.
 */
@Composable
internal fun NewShelfCard(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** A full-colour mark drawn in place of [icon], for a card that stands for a brand. */
    logo: DrawableResource? = null,
) {
    val desktop = LocalDesktopCompactHeadings.current
    val cardCorner = if (desktop) 10.dp else 12.dp
    val cardShape = RoundedCornerShape(cardCorner)
    val cardHoverInteraction = remember { MutableInteractionSource() }
    val cardHovered by cardHoverInteraction.collectIsHoveredAsState()
    val cardHoverBackground by animateColorAsState(
        targetValue = if (!desktop && cardHovered) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.075f) else Color.Transparent,
        animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
        label = "new-playlist-card-hover-background",
    )
    Column(
        modifier = modifier
            .hoverable(cardHoverInteraction)
            .then(if (desktop) Modifier else Modifier.background(cardHoverBackground, cardShape))
            .clickable(interactionSource = cardHoverInteraction, indication = null, onClick = onClick),
    ) {
        ArtworkHover(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).thumbnailBorder(cardShape),
            shape = cardShape,
            mode = ArtworkHoverMode.DARKEN_ONLY,
            hovered = cardHovered,
        ) {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (logo != null) {
                    // The mark is a disc with the bars cut out, so tinting it
                    // leaves the bars clear: white on dark, black on light.
                    Icon(
                        painter = painterResource(logo),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(44.dp),
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(if (desktop) 8.dp else 10.dp))
        Text(
            text = label,
            style = if (desktop) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = if (desktop) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A device-folder card: mesh gradient in the folder's colours with its glyph
 * on top. One composable for local music, WebDAV and SMB rather than three
 * copies of the same box.
 */
@Composable
private fun ServiceCard(colors: List<Color>, trackKey: String, icon: ImageVector, hovered: Boolean) {
    val palette = remember { MeshPalette(colors) }
    ArtworkHover(
        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        shape = RoundedCornerShape(12.dp),
        mode = ArtworkHoverMode.DARKEN_ONLY,
        hovered = hovered,
    ) {
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            MeshGradientBackground(
                palette = palette,
                trackKey = trackKey,
                continuous = hovered,
                blurRadius = 24.dp,
                paused = !hovered,
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** Set on a Library playlist card that's in [AppSettings.pinnedPlaylists][com.music.bitchord.data.settings.AppSettings.pinnedPlaylists]. */
    isPinned: Boolean = false,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    val desktop = LocalDesktopCompactHeadings.current
    val cardCorner = if (desktop) 10.dp else 12.dp
    val cardShape = RoundedCornerShape(cardCorner)
    val cardHoverInteraction = remember { MutableInteractionSource() }
    val cardHovered by cardHoverInteraction.collectIsHoveredAsState()
    Column(
        modifier = modifier
            .hoverable(cardHoverInteraction)
            .longPressMenuClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                hoverShape = cardShape,
                hoverHighlight = !desktop,
            )
            .contextClick(onLongPress),
    ) {
        when (item.browseId) {
            "local:downloads" -> {
                val palette = remember { MeshPalette(listOf(Color(0xFF1E3C72), Color(0xFF2A5298))) }
                ArtworkHover(
                    modifier = Modifier.fillMaxWidth().aspectRatio(if (item.isVideo) VIDEO_ASPECT else 1f),
                    shape = RoundedCornerShape(12.dp),
                    mode = ArtworkHoverMode.DARKEN_ONLY,
                    hovered = cardHovered,
                ) {
                    Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MeshGradientBackground(
                            palette = palette,
                            trackKey = "local:downloads",
                            continuous = cardHovered,
                            blurRadius = 24.dp,
                            paused = !cardHovered,
                        )
                        Icon(
                            imageVector = BitChordIcons.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
            }
            "local:all" -> ServiceCard(
                colors = listOf(Color(0xFF134E5E), Color(0xFF71B280)),
                trackKey = "local:all",
                icon = SfStyleIcons.LibraryMusic,
                hovered = cardHovered,
            )
            "local:cache" -> ServiceCard(
                colors = listOf(Color(0xFF42275A), Color(0xFF734B6D)),
                trackKey = "local:cache",
                icon = SfStyleIcons.Cached,
                hovered = cardHovered,
            )
            "local:webdav" -> ServiceCard(
                colors = listOf(Color(0xFF3A1C71), Color(0xFFD76D77)),
                trackKey = "local:webdav",
                icon = SfStyleIcons.Folder,
                hovered = cardHovered,
            )
            "local:smb" -> ServiceCard(
                colors = listOf(Color(0xFF0F2027), Color(0xFF2C5364)),
                trackKey = "local:smb",
                icon = SfStyleIcons.Storage,
                hovered = cardHovered,
            )
            else -> {
                val artwork: @Composable BoxScope.() -> Unit = {
                    RetryableHomeArtwork(
                        url = if (item.isVideo) item.thumbnailUrl else item.thumbnailUrl.artworkAt(CARD_ART_PX),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
                val artworkModifier = Modifier.fillMaxWidth()
                    .aspectRatio(if (item.isVideo) VIDEO_ASPECT else 1f)
                    .thumbnailBorder(cardShape)
                if (desktop) {
                    ShelfArtwork(
                        artworkModifier,
                        cardShape,
                        onPlay = shelfCollectionPlay(item, onClick),
                        onMore = onLongPress.takeIf { item.videoId != null },
                        onOpen = onClick.takeIf { item.browseId != null },
                        isPlaying = isCurrent && isPlaying,
                        content = artwork,
                    )
                } else {
                    ArtworkHover(
                        artworkModifier, cardShape, ArtworkHoverMode.DARKEN_ONLY,
                        hovered = cardHovered, isPlaying = isCurrent && isPlaying, content = artwork,
                    )
                }
            }
        }
        Spacer(Modifier.height(if (desktop) 8.dp else 10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPinned) {
                Icon(
                    imageVector = BitChordIcons.Pin,
                    contentDescription = stringResource(Res.string.pinned),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = item.title,
                style = if (desktop) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        val displaySubtitle = localizeCardSubtitle(item.subtitle)
        Text(
            text = displaySubtitle,
            style = if (desktop) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun isListenAgainTitle(title: String): Boolean {
    val trimmed = title.trim()
    return trimmed.equals("Listen again", ignoreCase = true) ||
        trimmed.equals("Dengarkan lagi", ignoreCase = true) ||
        trimmed.equals("Nghe lại", ignoreCase = true) ||
        trimmed.equals("もう一度聴く", ignoreCase = true)
}

@Composable
private fun RetryableHomeArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) = com.music.bitchord.ui.components.RetryableAsyncImage(
    url = url,
    modifier = modifier,
    contentScale = contentScale,
)
