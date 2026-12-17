package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.cursor.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.DESKTOP_PAGE_GUTTER
import com.music.bitchord.ui.components.DESKTOP_SHELF_SPACING
import com.music.bitchord.ui.components.RetryableAsyncImage
import com.music.bitchord.ui.components.ShelfArtwork
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.desktopShelfCardCount
import com.music.bitchord.ui.components.shelfCollectionPlay
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.screens.desktopTopScrollFade
import com.music.bitchord.ui.screens.localizeCardSubtitle

/** Full grid opened by a shelf's chevron; playlist see-all targets use the collection page instead. */
@Composable
internal fun DesktopShelfBrowsePage(
    title: String,
    state: UiState<List<HomeShelf>>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    canGoBack: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    val shelfItems = (state as? UiState.Success)?.data.orEmpty()
        .flatMap(HomeShelf::items)
        .distinctBy { it.browseId ?: it.videoId ?: "${it.title}\n${it.subtitle}" }
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar

    val isScrolled by remember(gridState) {
        derivedStateOf {
            gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 8
        }
    }

    Box(modifier) {
        DesktopSubPageTopBarHost(
            title = title,
            canGoBack = canGoBack,
            onBack = onBack,
            scrolled = isScrolled,
            enabled = !linuxHeaderActive,
        ) {
            Column(Modifier.fillMaxSize()) {
                if (linuxHeaderActive) {
                    DesktopImmersivePageHeader(title = title)
                }
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                    val columns = desktopShelfCardCount(maxWidth)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = gridState,
                        modifier = Modifier.fillMaxSize().desktopTopScrollFade(
                            gridState,
                            if (linuxHeaderActive) 34.dp else desktopAppleTopBarFadeHeight(),
                        ),
                        contentPadding = PaddingValues(
                            start = DESKTOP_PAGE_GUTTER,
                            top = if (linuxHeaderActive) 8.dp else 68.dp,
                            end = DESKTOP_PAGE_GUTTER,
                            bottom = contentPadding.calculateBottomPadding() + 30.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(DESKTOP_SHELF_SPACING),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        if (!linuxHeaderActive) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "browse-title") {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.5).sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                when (state) {
                    is UiState.Loading -> item(span = { GridItemSpan(maxLineSpan) }, key = "browse-loading") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text("Loading more music...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    is UiState.Error -> item(span = { GridItemSpan(maxLineSpan) }, key = "browse-error") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = onRetry) { Text("Try again") }
                        }
                    }

                    is UiState.Success -> {
                        if (shelfItems.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "browse-empty") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(12.dp))
                                    Button(onClick = onRetry) { Text("Refresh") }
                                }
                            }
                        } else {
                            items(
                                items = shelfItems,
                                key = { it.browseId ?: it.videoId ?: "${it.title}-${it.subtitle}" },
                            ) { item ->
                                DesktopBrowseGridCard(
                                    item = item,
                                    onClick = { onItemClick(item) },
                                    onLongPress = onItemLongPress?.let { callback -> { callback(item) } },
                                )
                            }
                        }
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
private fun DesktopBrowseGridCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
) {
    val video = item.isVideo
    val cardShape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { onLongPress?.invoke() })
            .contextClick(onLongPress),
    ) {
        ShelfArtwork(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (video) 16f / 9f else 1f)
                .thumbnailBorder(cardShape),
            shape = cardShape,
            onPlay = shelfCollectionPlay(item, onClick),
            onMore = onLongPress.takeIf { item.videoId != null },
            onOpen = onClick.takeIf { item.browseId != null },
            isPlaying = item.hasActivePlayback(),
        ) {
            RetryableAsyncImage(
                url = if (video) item.thumbnailUrl else item.thumbnailUrl.artworkAt(CARD_ART_PX),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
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
        if (item.subtitle.isNotBlank()) {
            Text(
                text = localizeCardSubtitle(item.subtitle),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
