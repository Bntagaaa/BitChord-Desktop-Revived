package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.openableArtists
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.screens.desktopTopScrollFade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal sealed interface DesktopArtistOpenDecision {
    data class OpenDirect(val artist: ArtistRef) : DesktopArtistOpenDecision
    data class PickFromList(val artists: List<ArtistRef>) : DesktopArtistOpenDecision
    data class SearchByName(val name: String) : DesktopArtistOpenDecision
    data object None : DesktopArtistOpenDecision
}

internal fun resolveArtistOpenDecision(song: Song): DesktopArtistOpenDecision {
    val credited = song.openableArtists()
    return when {
        credited.size > 1 -> DesktopArtistOpenDecision.PickFromList(credited)
        credited.size == 1 -> DesktopArtistOpenDecision.OpenDirect(credited.first())
        song.artist.isNotBlank() -> DesktopArtistOpenDecision.SearchByName(song.artist)
        else -> DesktopArtistOpenDecision.None
    }
}

/**
 * Caches artist header portrait URLs for the credited-artist picker so an artist
 * looked up once is immediately available on subsequent menu opens.
 */
internal object DesktopArtistPortraits {
    private const val CACHE_SIZE = 64

    private val cache = object : LinkedHashMap<String, String?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>): Boolean =
            size > CACHE_SIZE
    }

    fun cached(browseId: String): String? = synchronized(cache) { cache[browseId] }

    suspend fun load(browseId: String): String? {
        synchronized(cache) {
            if (cache.containsKey(browseId)) return cache[browseId]
        }
        val page = withContext(Dispatchers.IO) { YtMusicRepository.artistLanding(browseId) }
        val url = if (page.isSuccess) page.getOrNull()?.thumbnailUrl else null
        if (page.isSuccess) {
            synchronized(cache) { cache[browseId] = url }
        }
        return url
    }
}

/**
 * Centered dialog listing each credited artist on a collaboration so the user
 * can choose which artist page to open.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopArtistPickerDialog(
    song: Song,
    artists: List<ArtistRef>,
    onPick: (ArtistRef) -> Unit,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    var picked by remember(song.videoId) { mutableStateOf(false) }
    val pick: (ArtistRef) -> Unit = { artist ->
        if (!picked) {
            picked = true
            onPick(artist)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, scrimColor = Color.Transparent),
    ) {
        DesktopDialogFrame(onDismiss = onDismiss, maxWidth = 400.dp, dismissOnEscape = true) {
            val subtitle = buildString {
                append(song.title)
                if (song.artist.isNotBlank()) {
                    append(" — ")
                    append(song.artist)
                }
            }
            DesktopDialogHeading(DesktopStrings["open_artist", "Open artist"], subtitle)
            Spacer(Modifier.heightIn(min = 12.dp))
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .desktopTopScrollFade(scroll)
                    .verticalScroll(scroll),
            ) {
                artists.forEachIndexed { index, artist ->
                    if (index > 0) {
                        HorizontalDivider(
                            Modifier.padding(start = 68.dp),
                            thickness = 0.5.dp,
                            color = DesktopCardEdge,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = { pick(artist) })
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DesktopArtistAvatar(artist, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = DesktopForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(DesktopStrings["done", "Done"], color = DesktopAccent)
                }
            }
        }
    }
}

@Composable
private fun DesktopArtistAvatar(artist: ArtistRef, size: Dp) {
    val browseId = artist.browseId
    val portrait by produceState(
        initialValue = browseId?.let(DesktopArtistPortraits::cached),
        browseId,
    ) {
        if (browseId != null && value == null) value = DesktopArtistPortraits.load(browseId)
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(DesktopSurface),
        contentAlignment = Alignment.Center,
    ) {
        val url = portrait
        if (url != null) {
            DesktopArtwork(
                url = url,
                px = ROW_ART_PX,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = DesktopIcons.Actions.ViewArtist,
                contentDescription = null,
                tint = DesktopSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
