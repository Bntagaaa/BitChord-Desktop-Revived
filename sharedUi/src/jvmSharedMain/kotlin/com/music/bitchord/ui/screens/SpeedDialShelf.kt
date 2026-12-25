package com.music.bitchord.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.DESKTOP_PAGE_GUTTER
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.SectionHeaderSkeleton
import com.music.bitchord.ui.components.ShelfRow
import com.music.bitchord.ui.components.ShimmerBox
import com.music.bitchord.ui.components.TrackPlayingBars
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.thumbnailBorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Tiles stacked in each column of the Speed Dial grid. */
private const val SPEED_DIAL_ROWS = 2

/** Columns shown on narrow viewports (3 whole + sliver of 4th). */
private const val SPEED_DIAL_COLUMNS_IN_VIEW = 3.35f

private val SPEED_DIAL_GAP = 10.dp
private val SPEED_DIAL_TILE_SHAPE = RoundedCornerShape(12.dp)
private val SPEED_DIAL_TILE_MAX_COMPACT = 132.dp
private val SPEED_DIAL_TILE_MIN_WIDE = 128.dp
private val SPEED_DIAL_TILE_MAX_WIDE = 176.dp

private val SPEED_DIAL_SOURCE_TITLES = listOf(
    "Speed dial",
    "Panggilan cepat",
    "Quay số nhanh",
    "スピードダイヤル",
    "스피드 다이얼",
    "Listen again",
    "Nghe lại",
    "もう一度聴く",
    "Dengarkan lagi",
    "Putar ulang",
    "다시 듣기",
)

/** Whether a Home shelf is the one Speed dial is drawn from. */
fun isSpeedDialSource(title: String): Boolean {
    val trimmed = title.trim()
    return SPEED_DIAL_SOURCE_TITLES.any { it.equals(trimmed, ignoreCase = true) }
}

private fun speedDialMetrics(maxWidth: Dp, gutter: Dp): Pair<Dp, Int> {
    if (maxWidth >= 600.dp) {
        val available = (maxWidth - gutter * 2).coerceAtLeast(1.dp)
        val colsInView = ((available + SPEED_DIAL_GAP) / 164.dp).toInt().coerceIn(4, 6)
        val tile = ((available - SPEED_DIAL_GAP * (colsInView - 1)) / colsInView)
            .coerceIn(SPEED_DIAL_TILE_MIN_WIDE, SPEED_DIAL_TILE_MAX_WIDE)
        return tile to colsInView
    }
    val inView = maxWidth - gutter - SPEED_DIAL_GAP * SPEED_DIAL_COLUMNS_IN_VIEW
    return minOf(inView / SPEED_DIAL_COLUMNS_IN_VIEW, SPEED_DIAL_TILE_MAX_COMPACT) to 4
}

/**
 * Speed dial: YouTube's picks of what the account plays most, as a balanced
 * 2-row horizontal grid that fills desktop rows cleanly without a ragged tail.
 */
@Composable
internal fun SpeedDialShelf(
    shelf: HomeShelf,
    title: String,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    val gutter = if (LocalDesktopCompactHeadings.current) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
    val balancedItems = remember(shelf.items) {
        if (shelf.items.size >= SPEED_DIAL_ROWS * 2) {
            shelf.items.take((shelf.items.size / SPEED_DIAL_ROWS) * SPEED_DIAL_ROWS)
        } else {
            shelf.items
        }
    }
    val columns = remember(balancedItems) { balancedItems.chunked(SPEED_DIAL_ROWS) }
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(title)
        BoxWithConstraints {
            val (tile, _) = speedDialMetrics(maxWidth, gutter)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(SPEED_DIAL_GAP),
            ) {
                items(columns, contentType = { "speed-dial-column" }) { column ->
                    Column(verticalArrangement = Arrangement.spacedBy(SPEED_DIAL_GAP)) {
                        column.forEach { item ->
                            SpeedDialTile(
                                item = item,
                                size = tile,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                                showPlaying = item.matchesCurrentlyPlaying(currentSong) && isPlaying,
                            )
                        }
                    }
                }
            }
        }
    }
}

fun LazyListScope.speedDialSkeleton() {
    item(key = "skeleton:speed-dial") {
        Column(Modifier.padding(bottom = 26.dp)) {
            SectionHeaderSkeleton()
            val gutter = if (LocalDesktopCompactHeadings.current) DESKTOP_PAGE_GUTTER else PAGE_GUTTER
            BoxWithConstraints {
                val (tile, cols) = speedDialMetrics(maxWidth, gutter)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = gutter),
                    horizontalArrangement = Arrangement.spacedBy(SPEED_DIAL_GAP),
                    userScrollEnabled = false,
                ) {
                    items(cols) {
                        Column(verticalArrangement = Arrangement.spacedBy(SPEED_DIAL_GAP)) {
                            repeat(SPEED_DIAL_ROWS) {
                                ShimmerBox(Modifier.size(tile), SPEED_DIAL_TILE_SHAPE)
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
private fun SpeedDialTile(
    item: ShelfItem,
    size: Dp,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    showPlaying: Boolean,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(SPEED_DIAL_TILE_SHAPE)
            .thumbnailBorder(SPEED_DIAL_TILE_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        AsyncImage(
            model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                    ),
                )
                .padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 7.dp),
        )
        if (showPlaying) TrackPlayingBars(Modifier.align(Alignment.Center))
    }
}

/**
 * The Speed dial switch in Content Preferences, plugged in by the platform host.
 */
object SpeedDialSetting {
    var enabled: StateFlow<Boolean> = MutableStateFlow(false)
}
