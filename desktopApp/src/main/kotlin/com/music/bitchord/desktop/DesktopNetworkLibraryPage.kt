package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.Song
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.cursor.IconButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.icons.BitChordIcons

internal enum class DesktopNetworkServerKind { WEBDAV, SMB }

/**
 * Dedicated Servers page for WebDAV and SMB / NAS music libraries.
 * Lives under the sidebar's "Servers" section rather than Library.
 */
@Composable
internal fun DesktopNetworkLibraryPage(
    kind: DesktopNetworkServerKind,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onOpenNetworkSettings: () -> Unit,
    contentPadding: PaddingValues,
) {
    val webDavCfg by DesktopWebDavRepository.config.collectAsState()
    val smbPath by DesktopSmbRepository.sharePath.collectAsState()
    val configured = when (kind) {
        DesktopNetworkServerKind.WEBDAV -> webDavCfg.isConfigured
        DesktopNetworkServerKind.SMB -> smbPath.isNotBlank()
    }
    val title = when (kind) {
        DesktopNetworkServerKind.WEBDAV -> "WebDAV"
        DesktopNetworkServerKind.SMB -> "SMB / NAS"
    }
    val subtitle = when (kind) {
        DesktopNetworkServerKind.WEBDAV -> webDavCfg.url.ifBlank { "No WebDAV server configured" }
        DesktopNetworkServerKind.SMB -> smbPath.ifBlank { "No SMB / NAS share configured" }
    }
    val icon = when (kind) {
        DesktopNetworkServerKind.WEBDAV -> DesktopIcons.Settings.Globe
        DesktopNetworkServerKind.SMB -> DesktopIcons.Settings.NetworkDrive
    }

    var songs by remember(kind) { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember(kind) { mutableStateOf(false) }
    var error by remember(kind) { mutableStateOf<String?>(null) }
    var query by remember(kind) { mutableStateOf("") }
    var refreshNonce by remember(kind) { mutableIntStateOf(0) }
    var editingDialog by remember(kind) { mutableStateOf(false) }

    if (editingDialog) {
        when (kind) {
            DesktopNetworkServerKind.WEBDAV -> DesktopWebDavConfigDialog(onDismiss = {
                editingDialog = false
                refreshNonce++
            })
            DesktopNetworkServerKind.SMB -> DesktopSmbShareDialog(onDismiss = {
                editingDialog = false
                refreshNonce++
            })
        }
    }

    LaunchedEffect(kind, configured, webDavCfg.url, smbPath, refreshNonce) {
        if (!configured) {
            songs = emptyList()
            error = null
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        val res = when (kind) {
            DesktopNetworkServerKind.WEBDAV -> DesktopWebDavRepository.listSongs()
            DesktopNetworkServerKind.SMB -> DesktopSmbRepository.listSongs()
        }
        res.fold(
            onSuccess = { songs = it },
            onFailure = { error = it.message ?: "Could not list tracks" },
        )
        loading = false
    }

    val filtered = remember(songs, query) {
        val q = query.trim()
        if (q.isEmpty()) songs else songs.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true) ||
                it.albumName.orEmpty().contains(q, ignoreCase = true)
        }
    }

    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize().padding(horizontal = DesktopPageGutter)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(icon, null, tint = DesktopAccent, modifier = Modifier.size(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = DesktopForeground,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (configured) {
                    IconButton(onClick = { refreshNonce++ }) {
                        Icon(DesktopIcons.Actions.Refresh, "Refresh", tint = DesktopForeground)
                    }
                }
                Text(
                    text = if (configured) "Configure" else "Connect",
                    style = MaterialTheme.typography.labelLarge,
                    color = DesktopAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(DesktopForeground.copy(alpha = 0.08f))
                        .clickable { editingDialog = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }

            if (configured && songs.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DesktopForeground.copy(alpha = 0.07f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BitChordIcons.Search, null, tint = DesktopSecondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("Filter $title tracks…", style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = DesktopForeground),
                            cursorBrush = SolidColor(DesktopAccent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            DesktopIcons.Actions.Close,
                            "Clear",
                            tint = DesktopSecondary,
                            modifier = Modifier.size(16.dp).clickable { query = "" },
                        )
                    }
                }
            }

            when {
                !configured -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(DesktopIcons.Settings.ServerRack, null, tint = DesktopSecondary, modifier = Modifier.size(40.dp))
                        Text("No $title server connected", style = MaterialTheme.typography.titleMedium, color = DesktopForeground)
                        Text(
                            "Connect a server to stream your collection directly from the Servers section.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Text(
                                text = "Configure $title",
                                style = MaterialTheme.typography.labelLarge,
                                color = DesktopBackground,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DesktopForeground)
                                    .clickable { editingDialog = true }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                            Text(
                                text = "Network settings",
                                style = MaterialTheme.typography.labelLarge,
                                color = DesktopForeground,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DesktopForeground.copy(alpha = 0.1f))
                                    .clickable(onClick = onOpenNetworkSettings)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = DesktopAccent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
                error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(DesktopIcons.Status.Error, null, tint = DesktopDestructive, modifier = Modifier.size(32.dp))
                        Text(error ?: "Failed to load", style = MaterialTheme.typography.bodyMedium, color = DesktopDestructive)
                        Text(
                            text = "Retry",
                            style = MaterialTheme.typography.labelLarge,
                            color = DesktopAccent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(DesktopForeground.copy(alpha = 0.08f))
                                .clickable { refreshNonce++ }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
                filtered.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (query.isBlank()) "No audio files found on this $title share." else "No tracks match \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DesktopSecondary,
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    itemsIndexed(filtered, key = { idx, s -> "${s.videoId}:$idx" }) { index, song ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onPlaySongs(filtered, index) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(BitChordIcons.MusicNote, null, tint = DesktopSecondary, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DesktopForeground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = listOfNotNull(song.artist.takeIf(String::isNotBlank), song.albumName?.takeIf(String::isNotBlank))
                                    .joinToString(" · ")
                                if (meta.isNotEmpty()) {
                                    Text(
                                        meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DesktopSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            song.sourceQuality?.let { q ->
                                Text(
                                    q,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DesktopAccent,
                                )
                            }
                        }
                        if (index < filtered.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopDivider.copy(alpha = 0.45f))
                        }
                    }
                }
            }
        }
    }
}
