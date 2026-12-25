package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.Song
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.icons.BitChordIcons

/**
 * Multi-select state holder for Queue bulk actions (Add to playlist, Download, Remove).
 */
internal class DesktopQueueSelectionState {
    var active by mutableStateOf(false)
        private set
    private var selectedKeys by mutableStateOf(emptySet<String>())

    fun keyOf(song: Song, index: Int): String = song.queueEntryId?.let { "e:$it" } ?: "i:$index:${song.videoId}"

    fun start() {
        active = true
        selectedKeys = emptySet()
    }

    fun close() {
        active = false
        selectedKeys = emptySet()
    }

    fun isSelected(song: Song, index: Int): Boolean = keyOf(song, index) in selectedKeys

    fun toggle(song: Song, index: Int) {
        val key = keyOf(song, index)
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
    }

    fun selectAll(songs: List<Song>) {
        selectedKeys = songs.mapIndexedTo(HashSet()) { index, song -> keyOf(song, index) }
    }

    fun selectedSongs(songs: List<Song>): List<Song> =
        songs.filterIndexed { index, song -> keyOf(song, index) in selectedKeys }

    val count: Int get() = selectedKeys.size
}

@Composable
internal fun DesktopQueueBulkActionBar(
    count: Int,
    onSelectAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DesktopForeground.copy(alpha = 0.08f))
            .border(0.5.dp, DesktopForeground.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = DesktopStrings.format("queue_selected_count", count, fallback = "$count selected"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = DesktopForeground,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = DesktopStrings["queue_select_all", "Select all"],
            style = MaterialTheme.typography.labelMedium,
            color = DesktopAccent,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onSelectAll)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        if (count > 0) {
            Icon(
                imageVector = BitChordIcons.Plus,
                contentDescription = DesktopStrings["queue_add_to_playlist", "Playlist"],
                tint = DesktopForeground,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onAddToPlaylist)
                    .padding(4.dp),
            )
            Icon(
                imageVector = BitChordIcons.Download,
                contentDescription = DesktopStrings["queue_download", "Download"],
                tint = DesktopForeground,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDownload)
                    .padding(4.dp),
            )
            Icon(
                imageVector = DesktopIcons.Actions.Delete,
                contentDescription = DesktopStrings["queue_selection_remove", "Remove"],
                tint = DesktopDestructive,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onRemove)
                    .padding(4.dp),
            )
        }
        Icon(
            imageVector = DesktopIcons.Actions.Close,
            contentDescription = DesktopStrings["queue_close_selection", "Close selection mode"],
            tint = DesktopSecondary,
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClose)
                .padding(4.dp),
        )
    }
}
