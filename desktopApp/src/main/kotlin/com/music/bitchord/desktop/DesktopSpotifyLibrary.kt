package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.cursor.OutlinedButton
import com.music.bitchord.ui.cursor.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.DESKTOP_PAGE_GUTTER
import com.music.bitchord.ui.screens.LibraryGridPage
import com.music.bitchord.ui.screens.LocalDesktopIntegratedTitleBar
import com.music.bitchord.ui.screens.LocalDesktopPageTitleTopPadding
import com.music.bitchord.sharedui.resources.Res as SharedUiRes
import com.music.bitchord.sharedui.resources.spotify_logo
import org.jetbrains.compose.resources.painterResource

import com.music.bitchord.data.model.SPOTIFY_MISSING_PREFIX
import com.music.bitchord.data.model.SPOTIFY_PENDING_PREFIX
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.data.spotify.SpotifyImporter
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.data.spotify.SpotifyPlaylist
import com.music.bitchord.data.spotify.SpotifyTrack
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The Library row that opens the Spotify account's playlists; the phone's browse id. */
internal const val SPOTIFY_LIBRARY_ID = "app:spotify"

/** The Library grid's title for those playlists, which is also how the grid is told apart. */
internal const val SPOTIFY_SHELF = "Spotify"

/** Matches looked up at once; the phone's figure, gentle enough on YouTube Music's search. */
private const val MATCH_PARALLELISM = 4

internal const val SPOTIFY_SEARCHING_MESSAGE = "Searching YouTube Music for this track…"

internal fun spotifyFindingMessage(title: String): String = "Finding $title on YouTube Music…"

internal fun isSpotifySearchProgressMessage(message: String?): Boolean =
    message == SPOTIFY_SEARCHING_MESSAGE ||
        (message?.startsWith("Finding ") == true && message.endsWith(" on YouTube Music…"))

internal fun shouldStartResolvedSpotifyPlayback(
    requestGenerationAtTap: Long,
    currentPlaybackGeneration: Long,
): Boolean = requestGenerationAtTap == currentPlaybackGeneration

/** A card on the Spotify grid, opening a [DesktopCollection] of its tracks. */
internal fun SpotifyPlaylist.toShelfItem() = ShelfItem(
    title = name,
    subtitle = owner.orEmpty(),
    thumbnailUrl = imageUrl,
    videoId = null,
    browseId = SPOTIFY_PAGE_PREFIX + id,
)

/** A row for a Spotify track whose YouTube Music version has not been found yet. */
internal fun SpotifyTrack.asPendingSong() = Song(
    videoId = SPOTIFY_PENDING_PREFIX + id,
    title = title,
    artist = artist,
    thumbnailUrl = imageUrl,
    durationText = durationMs.takeIf { it > 0 }?.let { ms -> "%d:%02d".format(ms / 60000, ms / 1000 % 60) },
    albumName = album,
)

/**
 * A placeholder shown while Spotify tracks are being matched to YouTube Music.
 * The original metadata is retained, so tapping a row can resolve it immediately instead
 * of accidentally sending its Spotify id to the YouTube playback engine.
 */
internal fun Song.unresolvedSpotifyTrack(): SpotifyTrack? {
    val spotifyId = when {
        videoId.startsWith(SPOTIFY_PENDING_PREFIX) -> videoId.removePrefix(SPOTIFY_PENDING_PREFIX)
        videoId.startsWith(SPOTIFY_MISSING_PREFIX) -> videoId.removePrefix(SPOTIFY_MISSING_PREFIX)
        else -> return null
    }
    if (spotifyId.isBlank()) return null
    val parts = durationText.orEmpty().split(':').map(String::toIntOrNull)
    val seconds = if (parts.size in 2..3 && parts.all { it != null }) {
        parts.fold(0L) { acc, piece -> acc * 60L + piece!! }
    } else 0L
    return SpotifyTrack(
        id = spotifyId,
        title = title,
        artist = artist,
        album = albumName,
        durationMs = (seconds * 1_000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        imageUrl = thumbnailUrl,
    )
}

/**
 * Fills a Spotify playlist page the way the phone's `MainViewModel` does: Spotify's tracks as each
 * page of them arrives, then every row swapped in place for its YouTube Music match, or marked as
 * having none. [update] applies a change to the page if it is still the one open.
 */
internal suspend fun loadSpotifyPlaylist(
    playlistId: String,
    isOpen: () -> Boolean,
    update: ((DesktopCollection) -> DesktopCollection) -> Unit,
) = coroutineScope {
    launch {
        // The library card only had a thumbnail.
        runCatching { SpotifyLibrary.cover(playlistId) }.getOrNull()
            ?.let { cover -> update { it.copy(thumbnailUrl = cover) } }
    }
    // SpotifyLibrary calls onPage from its IO dispatcher. Forward those snapshots through a
    // channel so Compose state is only changed on the desktop UI coroutine.
    val pages = Channel<List<SpotifyTrack>>(Channel.UNLIMITED)
    val pageConsumer = launch {
        for (soFar in pages) {
            if (!isOpen()) {
                pages.cancel()
                break
            }
            update { it.copy(songs = soFar.map(SpotifyTrack::asPendingSong), loading = false) }
        }
    }
    val tracks = try {
        SpotifyLibrary.tracks(playlistId) { soFar ->
            pages.trySend(soFar.toList())
        }
    } finally {
        pages.close()
        pageConsumer.join()
    }
    check(tracks.isNotEmpty()) { "This Spotify playlist has no tracks." }
    val gate = Semaphore(MATCH_PARALLELISM)
    tracks.forEachIndexed { index, track ->
        launch {
            gate.withPermit {
                if (!isOpen()) return@withPermit
                val match = runCatching {
                    SpotifyImporter.matchTrack(track, DesktopSpotifyImportPrefs.languagePreference)
                }.getOrNull()
                val row = match?.copy(thumbnailUrl = match.thumbnailUrl ?: track.imageUrl)
                    ?: track.asPendingSong().copy(videoId = SPOTIFY_MISSING_PREFIX + track.id)
                update { page ->
                    if (index < page.songs.size) {
                        page.copy(songs = page.songs.toMutableList().also { it[index] = row })
                    } else {
                        page
                    }
                }
            }
        }
    }
}


/**
 * Desktop counterpart of the mobile v1.8.1 Spotify library route. Authentication is separate from
 * the YouTube Music account; playlist cards open the same Spotify-backed detail pages.
 */
@Composable
internal fun DesktopSpotifyLibraryPage(
    playlists: List<SpotifyPlaylist>,
    connected: Boolean,
    loading: Boolean,
    error: String?,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    onConnect: () -> Unit,
    onManageAccount: () -> Unit,
    onRetry: () -> Unit,
    onOpenPlaylist: (SpotifyPlaylist) -> Unit,
    onImport: suspend (String, Boolean, (String) -> Unit) -> String,
) {
    var showImport by remember { mutableStateOf(false) }
    val integratedTitleBar = LocalDesktopIntegratedTitleBar.current
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (linuxHeaderActive) Modifier.heightIn(min = linuxImmersive.titleBarHeight) else Modifier)
                .padding(
                    start = DESKTOP_PAGE_GUTTER + if (linuxHeaderActive) linuxImmersive.contentLeadingInset else 0.dp,
                    end = DESKTOP_PAGE_GUTTER + if (linuxHeaderActive) linuxImmersive.pageTrailingInset else 0.dp,
                    top = if (linuxHeaderActive) 0.dp else LocalDesktopPageTitleTopPadding.current,
                    bottom = if (integratedTitleBar) 12.dp else if (linuxHeaderActive) 8.dp else 16.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(SharedUiRes.drawable.spotify_logo),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(28.dp),
            )
            Text("Spotify", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.registerTitleBarInteractive("spotify_header_actions"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { showImport = true }) { Text("Import playlist") }
                TextButton(onClick = onManageAccount) {
                    Text("Account & integrations")
                }
                if (connected) {
                    TextButton(onClick = onRetry, enabled = !loading) {
                        Text(if (loading) "Refreshing..." else "Refresh")
                    }
                }
            }
        }
        when {
            !connected -> Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = DESKTOP_PAGE_GUTTER, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Connect your Spotify account to browse playlists and Liked Songs.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onConnect) { Text("Connect Spotify") }
            }
            loading && playlists.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            error != null && playlists.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = DESKTOP_PAGE_GUTTER, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(error, color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onRetry, enabled = !loading) { Text("Retry") }
                    OutlinedButton(onClick = onConnect) { Text("Reconnect Spotify") }
                }
            }
            else -> {
                if (error != null) {
                    Text(
                        error,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = DESKTOP_PAGE_GUTTER, vertical = 4.dp),
                    )
                }
                LibraryGridPage(
                    shelf = HomeShelf(SPOTIFY_SHELF, playlists.map(SpotifyPlaylist::toShelfItem)),
                    gridState = gridState,
                    onItemClick = { item ->
                        playlists.firstOrNull { (SPOTIFY_PAGE_PREFIX + it.id) == item.browseId }
                            ?.let(onOpenPlaylist)
                    },
                    onItemLongPress = {},
                    contentPadding = contentPadding,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (showImport) {
            DesktopSpotifyImportDialog(onImport = onImport, onDismiss = { showImport = false })
        }
    }
}

private const val LOCAL_PLAYLIST_ITEM_PREFIX = "local-playlist:"

@Composable
internal fun DesktopAllPlaylistsPage(
    accountPlaylists: List<ShelfItem>,
    localPlaylists: List<DesktopPlaylist>,
    loading: Boolean,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: () -> Unit,
    onReload: () -> Unit,
    onOpenAccountPlaylist: (ShelfItem) -> Unit,
    onOpenLocalPlaylist: (DesktopPlaylist) -> Unit,
) {
    val integratedTitleBar = LocalDesktopIntegratedTitleBar.current
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    val combinedItems = remember(accountPlaylists, localPlaylists) {
        accountPlaylists + localPlaylists.map { playlist ->
            ShelfItem(
                title = playlist.title,
                subtitle = "${playlist.songs.size} ${if (playlist.songs.size == 1) "song" else "songs"}",
                thumbnailUrl = playlist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                videoId = null,
                browseId = LOCAL_PLAYLIST_ITEM_PREFIX + playlist.id,
            )
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (linuxHeaderActive) Modifier.heightIn(min = linuxImmersive.titleBarHeight) else Modifier)
                .padding(
                    start = DESKTOP_PAGE_GUTTER + if (linuxHeaderActive) linuxImmersive.contentLeadingInset else 0.dp,
                    end = DESKTOP_PAGE_GUTTER + if (linuxHeaderActive) linuxImmersive.pageTrailingInset else 0.dp,
                    top = if (linuxHeaderActive) 0.dp else LocalDesktopPageTitleTopPadding.current,
                    bottom = if (integratedTitleBar) 12.dp else if (linuxHeaderActive) 8.dp else 16.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = DesktopIcons.Navigation.AllPlaylistsGrid,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(28.dp),
            )
            Text("All Playlists", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.registerTitleBarInteractive("all_playlists_header_actions"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onNewPlaylist) { Text("New playlist") }
                TextButton(onClick = onImportSpotifyPlaylist) { Text("Import Spotify") }
                TextButton(onClick = onReload, enabled = !loading) {
                    Text(if (loading) "Refreshing..." else "Refresh")
                }
            }
        }
        when {
            loading && combinedItems.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            else -> LibraryGridPage(
                shelf = HomeShelf("Playlists", combinedItems),
                gridState = gridState,
                onItemClick = { item ->
                    val browseId = item.browseId
                    val local = if (browseId != null && browseId.startsWith(LOCAL_PLAYLIST_ITEM_PREFIX)) {
                        localPlaylists.firstOrNull { it.id == browseId.removePrefix(LOCAL_PLAYLIST_ITEM_PREFIX) }
                    } else {
                        null
                    }
                    if (local != null) onOpenLocalPlaylist(local) else onOpenAccountPlaylist(item)
                },
                onItemLongPress = {},
                contentPadding = contentPadding,
                modifier = Modifier.weight(1f),
                onNewPlaylist = onNewPlaylist,
                onImportSpotifyPlaylist = onImportSpotifyPlaylist,
            )
        }
    }
}

/**
 * Shared import dialog for Spotify and Library entry points. It owns a single import
 * session and prevents dismissal while an account/local playlist is being written.
 */
@Composable
internal fun DesktopSpotifyImportDialog(
    onImport: suspend (String, Boolean, (String) -> Unit) -> String,
    onDismiss: () -> Unit,
) {
    val importScope = rememberCoroutineScope()
    var importUrl by remember { mutableStateOf("") }
    var importToAccount by remember { mutableStateOf(false) }
    var importBusy by remember { mutableStateOf(false) }
    var importProgress by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var importResult by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    val canImport = !importBusy && SpotifyImporter.extractPlaylistId(importUrl) != null
    val startImport = {
        if (canImport) {
            importBusy = true
            importError = null
            importResult = null
            importScope.launch {
                try {
                    importResult = onImport(importUrl, importToAccount) { message ->
                        importScope.launch { importProgress = message }
                    }
                    importUrl = ""
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    importError = error.message ?: "Import failed."
                } finally {
                    importBusy = false
                    importProgress = ""
                }
            }
        }
    }

    DesktopMinimalGlassDialogFrame(
        onDismiss = onDismiss,
        canDismiss = { !importBusy },
        maxWidth = 368.dp,
    ) { requestDismiss ->
        Text(
            "Import Spotify playlist",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = DesktopForeground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Paste a Spotify playlist link or Spotify URI. Songs will be matched on YouTube Music.",
            style = MaterialTheme.typography.bodySmall,
            color = DesktopForeground.copy(alpha = 0.78f),
        )
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (DesktopTheme.isDark) Color.Black.copy(alpha = 0.34f)
                    else DesktopForeground.copy(alpha = 0.08f),
                )
                .border(0.5.dp, DesktopForeground.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (importUrl.isEmpty()) {
                Text(
                    "Spotify playlist URL",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopForeground.copy(alpha = 0.62f),
                )
            }
            BasicTextField(
                value = importUrl,
                onValueChange = { importUrl = it; importError = null; importResult = null },
                enabled = !importBusy,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = DesktopForeground),
                cursorBrush = SolidColor(DesktopAccent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { startImport() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
        }
        Spacer(Modifier.height(12.dp))
        var langPref by remember { mutableStateOf(DesktopSpotifyImportPrefs.languagePreference) }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (DesktopTheme.isDark) Color.Black.copy(alpha = 0.34f)
                    else DesktopForeground.copy(alpha = 0.08f),
                )
                .border(0.5.dp, DesktopForeground.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (langPref.isEmpty()) {
                Text(
                    DesktopStrings["spotify_import_language_hint", "Language preference (optional, e.g. Korean, Indonesian)"],
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopForeground.copy(alpha = 0.62f),
                )
            }
            BasicTextField(
                value = langPref,
                onValueChange = {
                    langPref = it
                    DesktopSpotifyImportPrefs.languagePreference = it
                },
                enabled = !importBusy,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = DesktopForeground),
                cursorBrush = SolidColor(DesktopAccent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Save to YouTube Music account",
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopForeground,
                modifier = Modifier.weight(1f),
            )
            DesktopSettingsSwitch(
                checked = importToAccount,
                onCheckedChange = { importToAccount = it },
                enabled = !importBusy,
                label = "Save to YouTube Music account",
            )
        }
        if (importBusy) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(color = DesktopAccent, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(
                    importProgress.ifBlank { "Importing…" },
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopForeground.copy(alpha = 0.78f),
                )
            }
        }
        importError?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = DesktopDestructive,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        importResult?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = DesktopAccent,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        DesktopMinimalGlassDialogButtons(
            busy = importBusy,
            confirmLabel = "Import",
            confirmEnabled = canImport,
            dismissLabel = DesktopStrings["cancel", "Cancel"],
            onConfirm = startImport,
            onDismiss = requestDismiss,
        )
    }
}

internal object DesktopSpotifyImportPrefs {
    private const val KEY = "spotify_import_language_pref"
    private val persistence = DesktopPersistence()

    var languagePreference: String
        get() = persistence.string(KEY, "")
        set(value) { persistence.saveString(KEY, value.trim()) }
}
