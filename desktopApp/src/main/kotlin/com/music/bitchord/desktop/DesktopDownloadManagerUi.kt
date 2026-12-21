package com.music.bitchord.desktop

import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.cursor.IconButton
import com.music.bitchord.ui.screens.desktopTopScrollFade

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * What the download queue is doing, and the actions that can be applied to it.
 *
 * Uses the app's Minimal Glass dialog shell ([DesktopDialogFrame] + [DesktopDialogButtons])
 * to match newer desktop popups such as Open artist and Add to playlist.
 */
@Composable
internal fun DesktopDownloadManagerDialog(onDismiss: () -> Unit) {
    val active by DesktopDownloadQueue.active.collectAsState()
    val items = remember(active) { active.values.sortedBy(DesktopDownloadItem::sequence) }
    val failed = items.count { it.state is DesktopDownloadState.Failed }
    val busy = items.any { it.state !is DesktopDownloadState.Failed }
    val downloadListState = rememberLazyListState()

    DesktopDialogFrame(onDismiss = onDismiss, maxWidth = 500.dp, dismissOnEscape = true) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    DesktopStrings["downloads", "Downloads"],
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopForeground,
                )
                Text(
                    summary(items.size, failed, busy),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed > 0 && !busy) DesktopDestructive else DesktopSecondary,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            if (busy) {
                HeaderPillAction(
                    label = DesktopStrings["cancel_all", "Cancel all"],
                    onClick = DesktopDownloadQueue::cancelAll,
                )
            } else if (items.isNotEmpty()) {
                HeaderPillAction(
                    label = DesktopStrings["clear", "Clear"],
                    onClick = DesktopDownloadQueue::clearFinished,
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)

        if (items.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                Text(
                    DesktopStrings["nothing_downloading", "Nothing downloading."],
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                )
            }
        } else {
            LazyColumn(
                state = downloadListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .desktopTopScrollFade(downloadListState),
            ) {
                itemsIndexed(items, key = { _, item -> item.song.videoId }) { index, item ->
                    if (index > 0) {
                        HorizontalDivider(
                            Modifier.padding(start = 74.dp),
                            thickness = 0.5.dp,
                            color = DesktopCardEdge,
                        )
                    }
                    DownloadRow(item)
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)

        if (failed > 0) {
            DesktopDialogButtons(
                confirmLabel = DesktopStrings["retry_all", "Retry all"],
                dismissLabel = DesktopStrings["done", "Done"],
                onConfirm = DesktopDownloadQueue::retryAll,
                onDismiss = onDismiss,
            )
        } else {
            DesktopDialogButtons(
                confirmLabel = DesktopStrings["done", "Done"],
                dismissLabel = null,
                onConfirm = onDismiss,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun HeaderPillAction(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(DesktopForeground.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = DesktopForeground,
        )
    }
}

@Composable
private fun DownloadRow(item: DesktopDownloadItem) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopArtwork(
            item.song.thumbnailUrl,
            Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)),
            px = 120,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.song.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = DesktopForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (val state = item.state) {
                is DesktopDownloadState.Queued -> Text(
                    DesktopStrings["queued", "Queued"],
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                )
                is DesktopDownloadState.Running -> Column {
                    Text(
                        if (state.fraction > 0f) {
                            "Downloading · ${(state.fraction * 100).toInt()}%"
                        } else {
                            "Downloading"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    // A length the server never stated leaves the bar indeterminate rather than
                    // pinned at zero, which reads as stalled.
                    if (state.fraction > 0f) {
                        LinearProgressIndicator(
                            progress = { state.fraction },
                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                            color = DesktopAccent,
                            trackColor = DesktopForeground.copy(alpha = 0.15f),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                            color = DesktopAccent,
                            trackColor = DesktopForeground.copy(alpha = 0.15f),
                        )
                    }
                }
                is DesktopDownloadState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        DesktopIcons.Status.Error,
                        contentDescription = null,
                        tint = DesktopDestructive,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        state.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.state is DesktopDownloadState.Failed) {
                IconButton(onClick = { DesktopDownloadQueue.retry(item.song.videoId) }) {
                    Icon(
                        DesktopIcons.Actions.Refresh,
                        DesktopStrings["retry", "Retry"],
                        tint = DesktopSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            IconButton(onClick = { DesktopDownloadQueue.cancel(item.song.videoId) }) {
                Icon(
                    DesktopIcons.Actions.Close,
                    DesktopStrings["cancel", "Cancel"],
                    tint = DesktopSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

internal fun summary(total: Int, failed: Int, busy: Boolean): String = when {
    total == 0 -> "Nothing downloading"
    failed > 0 && !busy -> if (failed == 1) "1 download failed" else "$failed downloads failed"
    total == 1 -> "1 track"
    else -> "$total tracks"
}
