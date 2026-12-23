package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.desktop.icons.DesktopIcons

import com.music.bitchord.data.model.Song
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The two choices offered when removing a downloaded playlist or album:
 *
 * - [KeepFiles] removes only the playlist/album record while keeping every file on disk.
 * - [DeleteWithSongs] removes the record and deletes its songs from local disk along with
 *   their saved lyrics, animated artwork, and cached cover art (keeping songs still listed
 *   by another downloaded collection).
 */
internal enum class DesktopPlaylistRemovalChoice(
    /** Whether any audio comes off this computer. */
    val deletesSongs: Boolean,
    /** Whether songs another downloaded collection also lists come off too. */
    val deletesSharedSongs: Boolean,
    /** Whether the lyric sidecars, animated artwork, and cached covers go with deleted songs. */
    val deletesSideFiles: Boolean,
) {
    /** Removes only the playlist/album record; every file stays on local disk. */
    KeepFiles(deletesSongs = false, deletesSharedSongs = false, deletesSideFiles = false),

    /** Removes the record and deletes its songs along with their lyrics and artwork. */
    DeleteWithSongs(deletesSongs = true, deletesSharedSongs = false, deletesSideFiles = true),
}

/** What a collection is called in this dialog's own copy — a downloaded record can be either. */
internal fun DesktopPlaylistDownload.noun(): String = if (playlist) "playlist" else "album"

/**
 * The dialog's options, in order: keep files first, then delete with songs when anything is on disk.
 */
internal fun playlistRemovalOptions(outline: DesktopPlaylistRemovalOutline): List<DesktopPlaylistRemovalChoice> {
    if (outline.onDisk == 0) return listOf(DesktopPlaylistRemovalChoice.KeepFiles)
    return listOf(DesktopPlaylistRemovalChoice.KeepFiles, DesktopPlaylistRemovalChoice.DeleteWithSongs)
}

/** The row's headline. */
internal fun DesktopPlaylistRemovalChoice.title(kind: String): String = when (this) {
    DesktopPlaylistRemovalChoice.KeepFiles -> "Delete $kind only"
    DesktopPlaylistRemovalChoice.DeleteWithSongs -> "Delete $kind and songs from local disk"
}

/** The row's short explanation of what happens on disk. */
internal fun DesktopPlaylistRemovalChoice.subtitle(outline: DesktopPlaylistRemovalOutline): String {
    val own = outline.own.count { it.savedOffline }
    val shared = outline.shared.count { it.savedOffline }
    return when (this) {
        DesktopPlaylistRemovalChoice.KeepFiles ->
            "Removes only the record. Songs, lyrics, and artwork stay on your computer."
        DesktopPlaylistRemovalChoice.DeleteWithSongs -> if (shared > 0) {
            "Deletes $own ${noun(own, "song", "songs")} with ${possessive(own)} lyrics and artwork; " +
                "$shared shared ${noun(shared, "song", "songs")} ${be(shared)} kept."
        } else {
            "Deletes ${article(own)} $own ${noun(own, "song", "songs")} along with ${possessive(own)} " +
                "lyrics, animated artwork, and cached cover."
        }
    }
}

private fun noun(count: Int, one: String, many: String) = if (count == 1) one else many

private fun be(count: Int) = if (count == 1) "is" else "are"

private fun possessive(count: Int) = if (count == 1) "its" else "their"

private fun article(count: Int) = if (count == 1) "the" else "all"

/** Whether the listing counts [this] song as being on this computer, by the path it was saved under. */
internal val Song.savedOffline: Boolean get() = localPath != null || localUri != null

/** How many of the songs a removal is choosing between are really on this computer. */
internal val DesktopPlaylistRemovalOutline.onDisk: Int
    get() = (own + shared).count { it.savedOffline }

/** How many of the songs another download also lists are on this computer. */
internal val DesktopPlaylistRemovalOutline.sharedOnDisk: Int
    get() = shared.count { it.savedOffline }

/**
 * Confirmation dialog shown before removing a downloaded playlist or album.
 */
@Composable
internal fun DesktopPlaylistRemovalDialog(
    record: DesktopPlaylistDownload,
    onChoice: (DesktopPlaylistRemovalChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val kind = record.noun()
    val outline = DesktopPlaylistDownloads.removalOutline(record.id)
    val options = playlistRemovalOptions(outline)
    val onDisk = outline.onDisk
    DesktopDialogFrame(onDismiss = onDismiss, maxWidth = 424.dp, dismissOnEscape = true) {
        DesktopDialogHeading(
            "Remove “${record.title}” from Downloads?",
            "The $kind was downloaded whole. " +
                if (onDisk > 0) "$onDisk ${noun(onDisk, "song", "songs")} ${be(onDisk)} on this computer."
                else "Nothing from it is on this computer any more.",
        )
        Spacer(Modifier.height(10.dp))
        options.forEachIndexed { index, choice ->
            DesktopPlaylistRemovalOption(
                icon = choice.icon,
                title = choice.title(kind),
                subtitle = choice.subtitle(outline),
                destructive = choice == DesktopPlaylistRemovalChoice.DeleteWithSongs,
                onClick = { onChoice(choice) },
            )
            if (index == 0 && options.size > 1) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                    thickness = 0.5.dp,
                    color = DesktopCardEdge,
                )
            }
        }
        DesktopDialogButtons(
            confirmLabel = DesktopStrings["cancel", "Cancel"],
            confirmEnabled = true,
            dismissLabel = null,
            onConfirm = onDismiss,
            onDismiss = onDismiss,
        )
    }
}

private val DesktopPlaylistRemovalChoice.icon: ImageVector
    get() = when (this) {
        DesktopPlaylistRemovalChoice.KeepFiles -> DesktopIcons.Actions.Download
        DesktopPlaylistRemovalChoice.DeleteWithSongs -> DesktopIcons.Actions.DeleteSweep
    }

@Composable
private fun DesktopPlaylistRemovalOption(
    icon: ImageVector,
    title: String,
    subtitle: String,
    destructive: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (destructive) DesktopDestructive else DesktopForeground
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.size(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(2.dp))
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = tint,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DesktopSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
