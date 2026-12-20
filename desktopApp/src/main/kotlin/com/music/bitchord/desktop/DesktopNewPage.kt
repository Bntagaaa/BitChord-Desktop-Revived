package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.screens.desktopSmoothWheelScroll
import com.music.bitchord.ui.cursor.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.components.ShelfArtwork
import com.music.bitchord.ui.components.shelfCollectionPlay
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.DESKTOP_PAGE_GUTTER
import com.music.bitchord.ui.components.DESKTOP_SECTION_BOTTOM_PADDING
import com.music.bitchord.ui.components.DESKTOP_SHELF_SPACING
import com.music.bitchord.ui.components.ShelfRow
import com.music.bitchord.ui.components.desktopShelfCardWidth
import com.music.bitchord.ui.components.desktopTrackColumnCount
import com.music.bitchord.ui.components.desktopVideoCardWidth
import com.music.bitchord.ui.screens.CompactTrackRow
import com.music.bitchord.ui.screens.appleHeadingText
import com.music.bitchord.ui.screens.LocalDesktopCompactHeadings
import com.music.bitchord.ui.screens.LocalDesktopIntegratedTitleBar
import com.music.bitchord.ui.screens.LocalDesktopPageTitleTopPadding
import com.music.bitchord.ui.icons.BitChordIcons

/**
 * The desktop version of YouTube Music's New page: new releases, a compact
 * multi-column trending list, and wide music-video artwork. It intentionally
 * uses the desktop theme and existing shelf data instead of embedding the web UI.
 */
@Composable
internal fun DesktopNewPage(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onRetry: () -> Unit,
    onOpenMore: (HomeShelf) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val shelves = (state as? UiState.Success)?.data.orEmpty().filter { it.items.isNotEmpty() }

    val integratedTitleBar = LocalDesktopIntegratedTitleBar.current
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    Column(modifier.fillMaxSize()) {
        if (linuxHeaderActive) {
            DesktopImmersivePageHeader(title = "New")
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f).desktopSmoothWheelScroll(listState),
            contentPadding = PaddingValues(
                top = 0.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            if (!linuxHeaderActive) {
                item(key = "new-page-title") {
                    Text(
                        text = "New",
                        modifier = Modifier.padding(
                            start = DESKTOP_PAGE_GUTTER,
                            end = DESKTOP_PAGE_GUTTER,
                            top = LocalDesktopPageTitleTopPadding.current,
                            bottom = 8.dp,
                        ),
                        style = if (LocalDesktopCompactHeadings.current) {
                            MaterialTheme.typography.headlineLarge
                        } else {
                            MaterialTheme.typography.displayLarge
                        },
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                    )
                }
            }

        when (state) {
            is UiState.Loading -> item(key = "new-loading") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = DESKTOP_PAGE_GUTTER, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Finding new music...",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            is UiState.Error -> item(key = "new-error") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = DESKTOP_PAGE_GUTTER, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = state.message,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetry) { Text("Try again") }
                }
            }

            is UiState.Success -> {
                if (shelves.isEmpty()) {
                    item(key = "new-empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = DESKTOP_PAGE_GUTTER, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Nothing new to show right now.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = onRetry) { Text("Refresh") }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = shelves,
                        key = { index, shelf -> "${shelf.title}-$index" },
                    ) { _, shelf ->
                        when {
                            shelf.title.contains("trending", ignoreCase = true) ||
                                shelf.moreBrowseId?.startsWith("VL") == true ->
                                NewTrendingShelf(
                                    shelf = shelf,
                                    onItemClick = onItemClick,
                                    onItemLongPress = onItemLongPress,
                                    onOpenMore = onOpenMore,
                                )

                            shelf.title.contains("video", ignoreCase = true) ||
                                shelf.moreBrowseId == "FEmusic_new_releases_videos" ->
                                NewVideoShelf(
                                    shelf = shelf,
                                    onItemClick = onItemClick,
                                    onItemLongPress = onItemLongPress,
                                    onOpenMore = onOpenMore,
                                )

                            else -> NewAlbumShelf(
                                shelf = shelf,
                                onItemClick = onItemClick,
                                onItemLongPress = onItemLongPress,
                                onOpenMore = onOpenMore,
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewSectionHeader(
    shelf: HomeShelf,
    onOpenMore: (HomeShelf) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = DESKTOP_PAGE_GUTTER, end = DESKTOP_PAGE_GUTTER, top = 6.dp, bottom = 14.dp)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = shelf.moreBrowseId != null,
                onClick = { onOpenMore(shelf) },
                onLongClick = {},
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = appleHeadingText(shelf.title),
            style = if (LocalDesktopCompactHeadings.current) {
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
        if (shelf.moreBrowseId != null) {
            Icon(
                imageVector = BitChordIcons.ChevronRight,
                contentDescription = "Open ${shelf.title}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp).size(15.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewAlbumShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onOpenMore: (HomeShelf) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = DESKTOP_SECTION_BOTTOM_PADDING),
    ) {
        NewSectionHeader(shelf, onOpenMore)
        BoxWithConstraints {
            val cardWidth = desktopShelfCardWidth(maxWidth, DESKTOP_PAGE_GUTTER)
            ShelfRow(
                modifier = Modifier.padding(horizontal = DESKTOP_PAGE_GUTTER),
                contentPadding = PaddingValues(0.dp),
                horizontalArrangement = Arrangement.spacedBy(DESKTOP_SHELF_SPACING),
            ) {
                items(
                    items = shelf.items,
                    key = { it.browseId ?: it.videoId ?: "${it.title}-${it.subtitle}" },
                ) { item ->
                    val open = { onItemClick(item, shelf.title) }
                    val more = onItemLongPress?.takeIf { item.videoId != null }?.let { callback -> { callback(item) } }
                    Column(
                        modifier = Modifier.width(cardWidth)
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = open,
                                onLongClick = more,
                            )
                            .contextClick(more),
                    ) {
                        ShelfArtwork(
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                            shape = RoundedCornerShape(10.dp),
                            onPlay = shelfCollectionPlay(item, open),
                            onMore = more,
                            onOpen = open.takeIf { item.browseId != null },
                            isPlaying = item.hasActivePlayback(),
                        ) {
                            AsyncImage(
                                model = item.thumbnailUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = item.title,
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.subtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewTrendingShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onOpenMore: (HomeShelf) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = DESKTOP_SECTION_BOTTOM_PADDING),
    ) {
        NewSectionHeader(shelf, onOpenMore)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DESKTOP_PAGE_GUTTER),
        ) {
            val columnCount = desktopTrackColumnCount(maxWidth + DESKTOP_PAGE_GUTTER * 2).coerceAtMost(shelf.items.size.coerceAtLeast(1))
            val rowsPerColumn = (shelf.items.size + columnCount - 1) / columnCount
            val columns = shelf.items.chunked(rowsPerColumn)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DESKTOP_SHELF_SPACING),
            ) {
                columns.forEach { columnItems ->
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        columnItems.forEachIndexed { idx, item ->
                            val playing = item.hasActivePlayback()
                            CompactTrackRow(
                                title = item.title,
                                subtitle = item.subtitle,
                                thumbnailUrl = item.thumbnailUrl,
                                onClick = { onItemClick(item, shelf.title) },
                                onLongPress = onItemLongPress?.let { callback -> { callback(item) } },
                                isCurrent = playing,
                                isPlaying = playing,
                                isVideo = item.isVideo,
                                showTopDivider = idx == 0,
                                showDivider = idx < columnItems.lastIndex,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewVideoShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onOpenMore: (HomeShelf) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = DESKTOP_SECTION_BOTTOM_PADDING),
    ) {
        NewSectionHeader(shelf, onOpenMore)
        BoxWithConstraints {
            val cardWidth = desktopVideoCardWidth(maxWidth, DESKTOP_PAGE_GUTTER)
            ShelfRow(
                modifier = Modifier.padding(horizontal = DESKTOP_PAGE_GUTTER),
                contentPadding = PaddingValues(0.dp),
                horizontalArrangement = Arrangement.spacedBy(DESKTOP_SHELF_SPACING),
            ) {
                items(
                    items = shelf.items,
                    key = { it.browseId ?: it.videoId ?: "${it.title}-${it.subtitle}" },
                ) { item ->
                    val open = { onItemClick(item, shelf.title) }
                    val more = onItemLongPress?.takeIf { item.videoId != null }?.let { callback -> { callback(item) } }
                    Column(
                        modifier = Modifier.width(cardWidth)
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = open,
                                onLongClick = more,
                            )
                            .contextClick(more),
                    ) {
                        ShelfArtwork(
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                            shape = RoundedCornerShape(10.dp),
                            onPlay = shelfCollectionPlay(item, open),
                            onMore = more,
                            onOpen = open.takeIf { item.browseId != null },
                            isPlaying = item.hasActivePlayback(),
                        ) {
                            AsyncImage(
                                model = item.thumbnailUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = item.title,
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.subtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
