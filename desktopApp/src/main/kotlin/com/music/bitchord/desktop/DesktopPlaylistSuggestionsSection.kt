package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.cursor.IconButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.icons.BitChordIcons

/**
 * Renders up to 10 radio-seeded suggestions for a playlist via [PlaylistSuggestions].
 */
@Composable
internal fun DesktopPlaylistSuggestionsSection(
    playlistId: String,
    songs: List<Song>,
    onPlaySong: (Song) -> Unit,
    onAddSong: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    var suggestions by remember(playlistId, songs.size) { mutableStateOf<List<Song>>(emptyList()) }
    var addedIds by remember(playlistId) { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(playlistId, songs.size) {
        if (songs.isEmpty()) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        suggestions = runCatching {
            PlaylistSuggestions.pick(songs) { videoId ->
                YtMusicRepository.radio(videoId).getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    val visible = suggestions.filterNot { it.videoId in addedIds }
    if (visible.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "Recommended based on this playlist",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = DesktopForeground,
        )
        Spacer(Modifier.height(2.dp))
        visible.forEach { song ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(DesktopForeground.copy(alpha = 0.04f))
                    .clickable { onPlaySong(song) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DesktopArtwork(
                    url = song.thumbnailUrl,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)),
                    px = 120,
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
                        addedIds = addedIds + song.videoId
                        onAddSong(song)
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        BitChordIcons.Plus,
                        contentDescription = "Add to playlist",
                        tint = DesktopAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
