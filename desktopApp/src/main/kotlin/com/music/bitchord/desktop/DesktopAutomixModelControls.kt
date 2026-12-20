package com.music.bitchord.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import com.music.bitchord.desktop.icons.DesktopIcons

@Composable
internal fun DesktopAutomixModelControls(onDelete: () -> Unit) {
    val automixManager = DesktopAutomixModels.manager
    val karaokeManager = DesktopKaraokeModels.manager
    val automixState by automixManager.state.collectAsState()
    val karaokeState by karaokeManager.state.collectAsState()
    LaunchedEffect(automixManager, karaokeManager) {
        automixManager.inspect()
        karaokeManager.inspect()
    }

    var confirmDelete by remember { mutableStateOf(false) }

    val downloading = automixState is DesktopAutomixModelState.Downloading ||
        karaokeState is DesktopAutomixModelState.Downloading
    val failed = !downloading && (
        automixState is DesktopAutomixModelState.Failed ||
            karaokeState is DesktopAutomixModelState.Failed
        )
    val allReady = automixState == DesktopAutomixModelState.Ready &&
        karaokeState == DesktopAutomixModelState.Ready

    val totalBytes = automixManager.totalBytes + karaokeManager.totalBytes
    val presentBytes = automixManager.presentBytes + karaokeManager.presentBytes
    val missingBytes = (totalBytes - presentBytes).coerceAtLeast(0L)
    val totalMb = (totalBytes / 1_000_000L).toInt().coerceAtLeast(1)
    val presentMb = (presentBytes / 1_000_000L).toInt()
    val missingMb = (missingBytes / 1_000_000L).toInt().coerceAtLeast(1)

    val completedBytes = when (val s = automixState) {
        is DesktopAutomixModelState.Downloading -> s.completed
        DesktopAutomixModelState.Ready -> automixManager.totalBytes
        else -> 0L
    } + when (val s = karaokeState) {
        is DesktopAutomixModelState.Downloading -> s.completed
        DesktopAutomixModelState.Ready -> karaokeManager.totalBytes
        else -> 0L
    }
    val downloadFraction = (completedBytes.toFloat() / totalBytes.coerceAtLeast(1L)).coerceIn(0f, 1f)

    val icon = if (allReady) DesktopIcons.Actions.CheckCircle else DesktopIcons.Actions.Download
    val actionClick: (() -> Unit)? = when {
        downloading -> null
        failed -> {
            {
                if (automixState !is DesktopAutomixModelState.Ready) automixManager.download()
                if (karaokeState !is DesktopAutomixModelState.Ready) karaokeManager.download()
            }
        }
        allReady -> {
            { confirmDelete = true }
        }
        else -> {
            {
                if (automixState != DesktopAutomixModelState.Ready) automixManager.download()
                if (karaokeState != DesktopAutomixModelState.Ready) karaokeManager.download()
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (actionClick != null) {
                    Modifier
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = actionClick,
                        )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = DesktopForeground, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Automix and Karaoke models",
                color = DesktopForeground,
                style = MaterialTheme.typography.bodyLarge,
            )
            when {
                downloading -> {
                    Text(
                        "Downloading models ($totalMb MB)… ${(downloadFraction * 100).toInt()}%",
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { downloadFraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                failed -> {
                    Text(
                        "Couldn't download the models. Check your connection and retry.",
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Retry",
                        color = DesktopAccent,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                allReady -> {
                    Text(
                        "Downloaded, using $presentMb MB on this device.",
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Delete",
                        color = DesktopDestructive,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                else -> {
                    Text(
                        "Not all downloaded. Automix and Karaoke fetch what they need when you turn them on, or download everything now.",
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Download ($missingMb MB)",
                        color = DesktopAccent,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        DesktopDialogFrame(onDismiss = { confirmDelete = false }) {
            DesktopDialogHeading("Delete Automix and Karaoke models?")
            Text(
                "This frees $presentMb MB and turns Automix and Karaoke off. Turning either on again downloads what it needs.",
                color = DesktopForeground.copy(alpha = 0.78f),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
            )
            Spacer(Modifier.height(6.dp))
            DesktopDialogButtons(
                confirmLabel = "Delete",
                destructive = true,
                onConfirm = {
                    confirmDelete = false
                    onDelete()
                    automixManager.delete()
                    karaokeManager.delete()
                },
                onDismiss = { confirmDelete = false },
            )
        }
    }
}
