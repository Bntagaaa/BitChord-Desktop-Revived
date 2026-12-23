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
 * What the listener agreed to about a downloaded collection's files, asked at the moment
 * the record is thrown away.
 *
 * The two extremes are the phone's own pair — `Downloads.forgetCollection`, which drops the
 * record and leaves every file alone, and `Downloads.deleteCollection`, which takes the files
 * with it. The middle rungs are that second one split by how far it reaches: the songs nothing
 * else downloaded claims, and the side files and shared songs those two verbs leave to one side.
 */
internal enum class DesktopPlaylistRemovalChoice(
    /** Whether any audio comes off this computer. */
    val deletesSongs: Boolean,
    /** Whether songs another downloaded collection also lists come off too. */
    val deletesSharedSongs: Boolean,
    /** Whether the lyric sidecars and cached covers saved for the deleted songs go with them. */
    val deletesSideFiles: Boolean,
) {
    /** The record goes and nothing else is touched — the phone's `forgetCollection`. */
    KeepFiles(deletesSongs = false, deletesSharedSongs = false, deletesSideFiles = false),

    /** The phone's `deleteCollection`: every song that no other record claims. */
    DeleteSongs(deletesSongs = true, deletesSharedSongs = false, deletesSideFiles = false),

    /** [DeleteSongs] plus the files those songs brought along — their lyrics and covers. */
    DeleteSongsWithSideFiles(deletesSongs = true, deletesSharedSongs = false, deletesSideFiles = true),

    /** Everything the listing named, shared songs included, and their side files too. */
    DeleteEverything(deletesSongs = true, deletesSharedSongs = true, deletesSideFiles = true),
}

/** What a collection is called in this dialog's own copy — a downloaded record can be either. */
internal fun DesktopPlaylistDownload.noun(): String = if (playlist) "playlist" else "album"

/**
 * The dialog's options, as rows in order, with the wording that fits this record.
 *
 * A rung that would do exactly what the rung above it does is left out rather than shown twice:
 * there is nothing to gain from a fourth button when no song is shared, and no deleting button at
 * all when nothing from the listing is on this computer to delete.
 */
internal fun playlistRemovalOptions(outline: DesktopPlaylistRemovalOutline): List<DesktopPlaylistRemovalChoice> {
    val choices = ArrayList<DesktopPlaylistRemovalChoice>(4)
    choices.add(DesktopPlaylistRemovalChoice.KeepFiles)
    if (outline.onDisk == 0) return choices
    choices.add(DesktopPlaylistRemovalChoice.DeleteSongs)
    choices.add(DesktopPlaylistRemovalChoice.DeleteSongsWithSideFiles)
    if (outline.sharedOnDisk > 0) choices.add(DesktopPlaylistRemovalChoice.DeleteEverything)
    return choices
}

/** The row's headline — what happens to the record, and then to the files under it. */
internal fun DesktopPlaylistRemovalChoice.title(kind: String): String = when (this) {
    DesktopPlaylistRemovalChoice.KeepFiles -> "Only remove the $kind"
    DesktopPlaylistRemovalChoice.DeleteSongs -> "Remove it and delete its songs"
    DesktopPlaylistRemovalChoice.DeleteSongsWithSideFiles -> "Remove it, its songs, and their lyric files and artwork"
    DesktopPlaylistRemovalChoice.DeleteEverything -> "Remove it and delete every song, shared ones too"
}

/**
 * The row's one clause of honesty about what the choice costs.
 *
 * Counts are of songs actually on this computer, not of the listing: a record can name 40 tracks
 * of which 12 have landed, and promising to delete 40 would be a lie about the other 28.
 */
internal fun DesktopPlaylistRemovalChoice.subtitle(outline: DesktopPlaylistRemovalOutline): String {
    val own = outline.own.count { it.savedOffline }
    val shared = outline.shared.count { it.savedOffline }
    val every = own + shared
    return when (this) {
        DesktopPlaylistRemovalChoice.KeepFiles -> "The record goes; every song stays on this computer."
        DesktopPlaylistRemovalChoice.DeleteSongs -> if (shared > 0) {
            "Deletes $own ${noun(own, "song", "songs")}; $shared " +
                "${noun(shared, "song", "songs")} another download also lists ${be(shared)} kept."
        } else {
            "Deletes ${article(own)} $own ${noun(own, "song", "songs")} on this computer."
        }
        DesktopPlaylistRemovalChoice.DeleteSongsWithSideFiles ->
            "Deletes $own ${noun(own, "song", "songs")} with ${possessive(own)} lyric files and " +
                "cached artwork."
        DesktopPlaylistRemovalChoice.DeleteEverything ->
            "Deletes all $every ${noun(every, "song", "songs")}, including $shared " +
                "${noun(shared, "song", "songs")} another download lists; those collections go partly offline."
    }
}

private fun noun(count: Int, one: String, many: String) = if (count == 1) one else many

private fun be(count: Int) = if (count == 1) "is" else "are"

private fun possessive(count: Int) = if (count == 1) "its" else "their"

/** One song is *the* song; a dozen of them are *all* the songs. */
private fun article(count: Int) = if (count == 1) "the" else "all"

/** Whether the listing counts [this] song as being on this computer, by the path it was saved under. */
internal val Song.savedOffline: Boolean get() = localPath != null || localUri != null

/** How many of the songs a removal is choosing between are really on this computer. */
internal val DesktopPlaylistRemovalOutline.onDisk: Int
    get() = (own + shared).count { it.savedOffline }

/** How many of the songs another download also lists are on this computer — what the last rung adds. */
internal val DesktopPlaylistRemovalOutline.sharedOnDisk: Int
    get() = shared.count { it.savedOffline }

/**
 * The confirmation the Downloads page asks before a downloaded collection is thrown away.
 *
 * Destructive choices are marked as such and the safe one is offered first, because the record can
 * always be made again by downloading the page, and a song cannot be un-deleted.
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
                destructive = choice == DesktopPlaylistRemovalChoice.DeleteEverything,
                onClick = { onChoice(choice) },
            )
            if (index == 0) {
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
        DesktopPlaylistRemovalChoice.DeleteSongs -> DesktopIcons.Actions.Delete
        DesktopPlaylistRemovalChoice.DeleteSongsWithSideFiles -> DesktopIcons.Player.Lyrics
        DesktopPlaylistRemovalChoice.DeleteEverything -> DesktopIcons.Actions.DeleteSweep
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
