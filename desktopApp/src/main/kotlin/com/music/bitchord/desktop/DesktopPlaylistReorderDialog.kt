package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.cursor.IconButton
import kotlinx.coroutines.launch

/**
 * Modal editor for reordering a YouTube Music playlist using existing
 * [YtMusicRepository.reorderPlaylist] endpoint.
 */
@Composable
internal fun DesktopPlaylistReorderDialog(
    playlistId: String,
    playlistTitle: String,
    songs: List<Song>,
    onSaved: (List<Song>) -> Unit,
    onDismiss: () -> Unit,
) {
    val originalIds = remember(songs) { songs.mapNotNull { it.setVideoId } }
    val draft = remember(songs) { mutableStateListOf<Song>().apply { addAll(songs) } }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val canSave = !saving && draft.size == originalIds.size && originalIds.isNotEmpty()

    DesktopDialogFrame(onDismiss = { if (!saving) onDismiss() }) {
        DesktopDialogHeading("Reorder · $playlistTitle")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(draft, key = { idx, s -> s.setVideoId ?: "${s.videoId}:$idx" }) { index, song ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(DesktopForeground.copy(alpha = 0.05f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = DesktopSecondary,
                        modifier = Modifier.width(24.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            song.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = DesktopForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            if (index > 0) {
                                val moved = draft.removeAt(index)
                                draft.add(index - 1, moved)
                            }
                        },
                        enabled = index > 0 && !saving,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            DesktopIcons.Window.ExpandLess,
                            contentDescription = "Move up",
                            tint = if (index > 0) DesktopForeground else DesktopSecondary.copy(alpha = 0.35f),
                        )
                    }
                    IconButton(
                        onClick = {
                            if (index < draft.lastIndex) {
                                val moved = draft.removeAt(index)
                                draft.add(index + 1, moved)
                            }
                        },
                        enabled = index < draft.lastIndex && !saving,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            DesktopIcons.Window.ExpandMore,
                            contentDescription = "Move down",
                            tint = if (index < draft.lastIndex) DesktopForeground else DesktopSecondary.copy(alpha = 0.35f),
                        )
                    }
                }
            }
        }
        error?.let {
            Text(
                it,
                color = DesktopDestructive,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        DesktopDialogButtons(
            busy = saving,
            confirmLabel = DesktopStrings["save", "Save"],
            confirmEnabled = canSave,
            dismissLabel = DesktopStrings["cancel", "Cancel"],
            onConfirm = {
                val targetIds = draft.mapNotNull { it.setVideoId }
                if (targetIds == originalIds) {
                    onDismiss()
                    return@DesktopDialogButtons
                }
                saving = true
                error = null
                scope.launch {
                    YtMusicRepository.reorderPlaylist(playlistId, originalIds, targetIds).fold(
                        onSuccess = {
                            saving = false
                            DesktopToast.show("Playlist order saved")
                            onSaved(draft.toList())
                        },
                        onFailure = { err ->
                            saving = false
                            error = err.message ?: "Could not reorder playlist"
                        },
                    )
                }
            },
            onDismiss = onDismiss,
        )
    }
}
