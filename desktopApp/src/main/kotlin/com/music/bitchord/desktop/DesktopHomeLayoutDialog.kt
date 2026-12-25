package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.data.model.HomeLayout
import com.music.bitchord.data.model.HomeSectionPref
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.editableSections
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.screens.desktopTopScrollFade
import com.music.bitchord.ui.screens.isSpeedDialSource

internal fun naturalHomeSections(
    shelves: List<HomeShelf>,
    includeTopPicks: Boolean,
    includeMoods: Boolean,
    includeSpeedDial: Boolean = false,
): List<HomeSectionPref> = buildList {
    if (includeSpeedDial) {
        val speedDialShelf = shelves.firstOrNull { isSpeedDialSource(it.title) }
        val speedDialKey = speedDialShelf?.let { HomeLayout.keyForShelf(it.title, "Recents") }
            ?: HomeLayout.shelfKey("Speed dial")
        add(HomeSectionPref(speedDialKey, DesktopStrings["speed_dial", "Speed dial"]))
    }
    if (includeTopPicks) {
        add(HomeSectionPref(HomeLayout.TOP_PICKS, "Top Picks for You"))
    }
    shelves.forEachIndexed { index, shelf ->
        add(HomeSectionPref(HomeLayout.keyForShelf(shelf.title, "Recents"), shelf.title))
        if (index == 0 && includeMoods) {
            add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
        }
    }
    if (shelves.isEmpty() && includeMoods) {
        add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
    }
}.distinctBy { it.key }

internal fun moveHomeSection(
    sections: List<HomeSectionPref>,
    index: Int,
    delta: Int,
): List<HomeSectionPref> {
    val target = index + delta
    if (index !in sections.indices || target !in sections.indices) return sections
    return sections.toMutableList().apply {
        val moved = removeAt(index)
        add(target, moved)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopHomeLayoutDialog(
    currentLayout: HomeLayout,
    shelves: List<HomeShelf>,
    includeTopPicks: Boolean,
    includeMoods: Boolean,
    includeSpeedDial: Boolean = DesktopContentPreferences.homeSpeedDial,
    onSave: (HomeLayout) -> Unit,
    onDismiss: () -> Unit,
) {
    val natural = remember(shelves, includeTopPicks, includeMoods, includeSpeedDial) {
        naturalHomeSections(shelves, includeTopPicks, includeMoods, includeSpeedDial)
    }
    var draft by remember(currentLayout, natural) {
        mutableStateOf(currentLayout.editableSections(natural))
    }
    val scroll = rememberScrollState()

    DesktopModalPortal {
        DesktopDialogFrame(onDismiss = onDismiss, maxWidth = 400.dp, dismissOnEscape = true) {
            DesktopDialogHeading(
                title = DesktopStrings["customize_home", "Customize Home"],
                subtitle = DesktopStrings[
                    "customize_home_dialog_subtitle",
                    "Show, hide, or reorder the sections on your Home feed.",
                ],
            )
            HorizontalDivider(
                Modifier.padding(top = 12.dp),
                thickness = 0.5.dp,
                color = DesktopCardEdge,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .desktopTopScrollFade(scroll)
                    .verticalScroll(scroll),
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = DesktopStrings["customize_home_empty", "Open Home first to load your sections."],
                        style = MaterialTheme.typography.bodyMedium,
                        color = DesktopSecondary,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
                    )
                } else {
                    draft.forEachIndexed { index, section ->
                        if (index > 0) {
                            HorizontalDivider(
                                Modifier.padding(start = 22.dp),
                                thickness = 0.5.dp,
                                color = DesktopCardEdge,
                            )
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 22.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (section.visible) DesktopForeground else DesktopSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { draft = moveHomeSection(draft, index, -1) },
                                enabled = index > 0,
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = DesktopIcons.Window.ExpandLess,
                                    contentDescription = "Move up",
                                    tint = if (index > 0) DesktopSecondary else DesktopSecondary.copy(alpha = 0.3f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                onClick = { draft = moveHomeSection(draft, index, 1) },
                                enabled = index < draft.lastIndex,
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = DesktopIcons.Window.ExpandMore,
                                    contentDescription = "Move down",
                                    tint = if (index < draft.lastIndex) DesktopSecondary else DesktopSecondary.copy(alpha = 0.3f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            DesktopSettingsSwitch(
                                checked = section.visible,
                                onCheckedChange = { checked ->
                                    draft = draft.toMutableList().apply {
                                        this[index] = section.copy(visible = checked)
                                    }
                                },
                                label = section.title,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Start,
            ) {
                TextButton(
                    onClick = {
                        onSave(HomeLayout.Default)
                        onDismiss()
                    },
                ) {
                    Text(
                        DesktopStrings["reset_to_default", "Reset to default"],
                        color = DesktopForeground.copy(alpha = 0.72f),
                    )
                }
            }
            DesktopDialogButtons(
                confirmLabel = DesktopStrings["save", "Save"],
                dismissLabel = DesktopStrings["cancel", "Cancel"],
                onConfirm = {
                    onSave(HomeLayout(draft))
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }
    }
}
