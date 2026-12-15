package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.cursor.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.screens.desktopTopScrollFade
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun DesktopDriveBackupPage(
    listState: LazyListState,
    bottomScrollInset: PaddingValues,
    onOpenDevices: () -> Unit,
) {
    val settings by DesktopDriveBackup.settings.collectAsState()
    val progress by DesktopDriveBackup.progress.collectAsState()
    val devices by DesktopDriveBackup.devices.collectAsState()
    val result by DesktopDriveBackup.result.collectAsState()
    val signingIn by DesktopDriveBackup.signingIn.collectAsState()
    val authUrl by DesktopDriveBackup.authUrl.collectAsState()
    var copiedSignInLink by remember { mutableStateOf(false) }

    var showDisconnectConfirm by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showFrequencyDialog by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<DesktopRemoteDevice?>(null) }

    LaunchedEffect(settings.account) {
        if (settings.account != null && devices is DesktopDriveBackup.Devices.Unknown) {
            DesktopDriveBackup.refreshDevices()
        }
    }

    DesktopSettingsPageFrame {
        DesktopSettingsPageTitle(DesktopSettingsPage.DRIVE_BACKUP.title)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().desktopTopScrollFade(listState),
            state = listState,
            contentPadding = PaddingValues(bottom = bottomScrollInset.calculateBottomPadding() + 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            if (!DesktopDriveAuth.isConfigured()) {
                item("unconfigured") {
                    DesktopSettingsGroup(
                        title = "Setup required",
                        footer = "Set DRIVE_CLIENT_ID (and DRIVE_CLIENT_SECRET) in local.properties or BITCHORD_DRIVE_CLIENT_ID in the environment to enable Google Drive OAuth.",
                    ) {
                        DesktopSettingsRow(
                            "Google Drive OAuth is not configured in this build",
                            subtitle = "Local JSON export and import still work without Google Drive.",
                            icon = DesktopIcons.Status.Info,
                        )
                    }
                }
            }

            item("account") {
                DesktopSettingsGroup(
                    title = "Google Account",
                    footer = if (settings.sessionOnly && !settings.needsSignIn) {
                        "Secure credential storage is unavailable. You are connected for this session only and will need to sign in again after restarting BitChord."
                    } else {
                        "Backups live in a hidden app folder in your Google Drive. BitChord cannot see any other files."
                    },
                ) {
                    if (settings.account == null) {
                        DesktopSettingsRow(
                            if (signingIn) "Waiting for browser sign-in…" else "Connect Google Drive",
                            subtitle = if (signingIn) {
                                "Finish signing in with your browser, or copy the sign-in link below"
                            } else {
                                "Back up settings and sync Replay across your devices"
                            },
                            icon = DesktopIcons.Settings.Account,
                            enabled = DesktopDriveAuth.isConfigured() && !signingIn,
                            onClick = {
                                copiedSignInLink = false
                                DesktopDriveBackup.signIn()
                            },
                        )
                        if (signingIn) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                authUrl?.let { url ->
                                    TextButton(onClick = {
                                        DesktopExternalLinks.copy(url)
                                        copiedSignInLink = true
                                    }) {
                                        Text(if (copiedSignInLink) "Copied link" else "Copy sign-in link")
                                    }
                                }
                                TextButton(onClick = { DesktopDriveBackup.cancelSignIn() }) {
                                    Text("Cancel")
                                }
                            }
                        }
                    } else {
                        DesktopSettingsRow(
                            settings.accountName?.takeIf(String::isNotBlank) ?: settings.account!!,
                            subtitle = settings.account,
                            icon = DesktopIcons.Settings.Account,
                            value = when {
                                settings.needsSignIn -> "Sign in again"
                                settings.sessionOnly -> "Session only"
                                else -> "Connected"
                            },
                            onClick = if (settings.needsSignIn) {
                                { DesktopDriveBackup.signIn() }
                            } else null,
                        )
                        DesktopSettingsDivider(insetForIcon = true)
                        DesktopSettingsRow(
                            "Disconnect",
                            subtitle = "Stops syncing on this PC; backups in Drive stay untouched",
                            icon = DesktopIcons.Actions.Close,
                            onClick = { showDisconnectConfirm = true },
                        )
                    }
                }
            }

            if (settings.account != null && settings.needsDevice) {
                item("choose_device") {
                    val loaded = (devices as? DesktopDriveBackup.Devices.Loaded)?.list.orEmpty()
                    DesktopSettingsGroup(
                        title = "Choose this device",
                        footer = "Pick an existing device to restore its settings and Replay, or start a new device entry.",
                    ) {
                        DesktopSettingsRow(
                            "Back up as new device",
                            subtitle = DesktopDriveBackup.deviceName(),
                            icon = DesktopIcons.Actions.Add,
                            onClick = { DesktopDriveBackup.chooseNewDevice() },
                        )
                        loaded.forEach { device ->
                            DesktopSettingsDivider(insetForIcon = true)
                            DesktopSettingsRow(
                                "Restore as ${device.name.ifBlank { "Unnamed device" }}",
                                subtitle = "${device.months} months · ${formatBytes(device.sizeBytes)} · ${formatTimestamp(device.updatedAt)}",
                                icon = DesktopIcons.Actions.Download,
                                onClick = { pendingRestore = device },
                            )
                        }
                    }
                }
            }

            if (settings.account != null && !settings.needsDevice) {
                item("sync") {
                    val isRunning = progress is DesktopDriveBackup.Progress.Running
                    val statusSubtitle = when (val p = progress) {
                        is DesktopDriveBackup.Progress.Running -> stepText(p.step)
                        DesktopDriveBackup.Progress.Idle -> when {
                            settings.needsSignIn -> "Sign-in expired. Reconnect above to resume syncing."
                            settings.lastError != null -> "Last error: ${settings.lastError}"
                            settings.lastSyncAt > 0L -> "Last synced ${formatTimestamp(settings.lastSyncAt)}"
                            else -> "Not synced yet"
                        }
                    }
                    DesktopSettingsGroup(title = "Sync") {
                        DesktopSettingsRow(
                            "Sync now",
                            subtitle = statusSubtitle,
                            icon = DesktopIcons.Actions.Refresh,
                            enabled = !isRunning && DesktopDriveAuth.isConfigured(),
                            onClick = { DesktopDriveBackup.syncNow() },
                        )
                        if (isRunning) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        DesktopSettingsDivider(insetForIcon = true)
                        DesktopSettingsRow(
                            "Auto backup",
                            subtitle = "Sync this device's listening and settings automatically",
                            icon = DesktopIcons.Status.Schedule,
                            value = settings.frequency.label,
                            onClick = { showFrequencyDialog = true },
                        )
                    }
                }

                item("device") {
                    val deviceCount = (devices as? DesktopDriveBackup.Devices.Loaded)?.list?.size
                    DesktopSettingsGroup(title = "This device") {
                        DesktopSettingsRow(
                            "Device name",
                            subtitle = settings.identity.deviceName.ifBlank { DesktopDriveBackup.deviceName() },
                            icon = DesktopIcons.Actions.Edit,
                            onClick = { showRenameDialog = true },
                        )
                        DesktopSettingsDivider(insetForIcon = true)
                        DesktopSettingsRow(
                            "Devices",
                            subtitle = "View, restore from, or remove device backups in Google Drive",
                            icon = DesktopIcons.Audio.Phone,
                            value = deviceCount?.toString(),
                            onClick = onOpenDevices,
                        )
                    }
                }
            }

            settings.forkedTo?.let { forkedName ->
                item("fork_notice") {
                    DesktopSettingsGroup(title = "Device updated") {
                        DesktopSettingsRow(
                            "Another device restored as your previous device",
                            subtitle = "This PC continued as \"$forkedName\" with its new listening.",
                            icon = DesktopIcons.Status.Info,
                            value = "Dismiss",
                            onClick = { DesktopDriveBackup.dismissForkNotice() },
                        )
                    }
                }
            }

            result?.let { r ->
                item("result") {
                    val (title, detail) = when (r) {
                        is DesktopDriveBackup.Result.Synced ->
                            "Sync complete" to "Uploaded ${r.uploaded} month(s), downloaded ${r.downloaded} month(s)."
                        is DesktopDriveBackup.Result.Restored ->
                            "Restored from ${r.device}" to "Restored ${r.summary.months} month(s) and ${r.summary.settings} setting(s)."
                        is DesktopDriveBackup.Result.Failed ->
                            (if (r.restoring) "Restore failed" else "Sync failed") to r.message
                    }
                    DesktopSettingsGroup(title = "Last action") {
                        DesktopSettingsRow(
                            title,
                            subtitle = detail,
                            icon = DesktopIcons.Status.Info,
                            value = "Dismiss",
                            onClick = { DesktopDriveBackup.clearResult() },
                        )
                    }
                }
            }
        }
    }

    if (showDisconnectConfirm) {
        Dialog(
            onDismissRequest = { showDisconnectConfirm = false },
            properties = desktopDialogProperties(),
        ) {
            DesktopMinimalGlassDialogFrame(
                onDismiss = { showDisconnectConfirm = false },
                maxWidth = 368.dp,
            ) { requestDismiss ->
                Text(
                    "Disconnect Google Drive?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DesktopForeground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "This PC will stop syncing and remove downloaded peer Replay data. Backups stored in your Google Drive will not be deleted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopForeground.copy(alpha = 0.78f),
                )
                Spacer(Modifier.height(16.dp))
                DesktopMinimalGlassDialogButtons(
                    confirmLabel = "Disconnect",
                    dismissLabel = DesktopStrings["cancel", "Cancel"],
                    destructive = true,
                    onConfirm = {
                        showDisconnectConfirm = false
                        DesktopDriveBackup.disconnect()
                    },
                    onDismiss = requestDismiss,
                )
            }
        }
    }

    if (showRenameDialog) {
        var name by remember(settings.identity.deviceName) {
            mutableStateOf(settings.identity.deviceName.ifBlank { DesktopDriveBackup.deviceName() })
        }
        Dialog(
            onDismissRequest = { showRenameDialog = false },
            properties = desktopDialogProperties(),
        ) {
            DesktopMinimalGlassDialogFrame(
                onDismiss = { showRenameDialog = false },
                maxWidth = 368.dp,
            ) { requestDismiss ->
                Text(
                    "Rename device",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DesktopForeground,
                )
                Spacer(Modifier.height(14.dp))
                DesktopDialogField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    placeholder = "Device name",
                    horizontalPadding = 0.dp,
                    onSubmit = {
                        if (name.isNotBlank()) {
                            DesktopDriveBackup.rename(name)
                            showRenameDialog = false
                        }
                    },
                )
                Spacer(Modifier.height(16.dp))
                DesktopMinimalGlassDialogButtons(
                    confirmLabel = "Save",
                    confirmEnabled = name.isNotBlank(),
                    dismissLabel = DesktopStrings["cancel", "Cancel"],
                    onConfirm = {
                        DesktopDriveBackup.rename(name)
                        showRenameDialog = false
                    },
                    onDismiss = requestDismiss,
                )
            }
        }
    }

    if (showFrequencyDialog) {
        Dialog(
            onDismissRequest = { showFrequencyDialog = false },
            properties = desktopDialogProperties(),
        ) {
            DesktopMinimalGlassDialogFrame(
                onDismiss = { showFrequencyDialog = false },
                maxWidth = 368.dp,
            ) { requestDismiss ->
                Text(
                    "Auto backup",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DesktopForeground,
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    DesktopBackupFrequency.entries.forEach { freq ->
                        DesktopSettingsRow(
                            freq.label,
                            selected = freq == settings.frequency,
                            onClick = {
                                DesktopDriveBackup.setFrequency(freq)
                                showFrequencyDialog = false
                            },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                DesktopMinimalGlassDialogButtons(
                    confirmLabel = "Close",
                    dismissLabel = null,
                    onConfirm = requestDismiss,
                    onDismiss = requestDismiss,
                )
            }
        }
    }

    pendingRestore?.let { device ->
        Dialog(
            onDismissRequest = { pendingRestore = null },
            properties = desktopDialogProperties(),
        ) {
            DesktopMinimalGlassDialogFrame(
                onDismiss = { pendingRestore = null },
                maxWidth = 368.dp,
            ) { requestDismiss ->
                Text(
                    "Restore as ${device.name.ifBlank { "this device" }}?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DesktopForeground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "This replaces your settings and listening history on this PC with the backup from ${device.name}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopForeground.copy(alpha = 0.78f),
                )
                Spacer(Modifier.height(16.dp))
                DesktopMinimalGlassDialogButtons(
                    confirmLabel = "Restore",
                    dismissLabel = DesktopStrings["cancel", "Cancel"],
                    onConfirm = {
                        pendingRestore = null
                        DesktopDriveBackup.restoreAs(device)
                    },
                    onDismiss = requestDismiss,
                )
            }
        }
    }
}

@Composable
internal fun DesktopDriveDevicesPage(
    listState: LazyListState,
    bottomScrollInset: PaddingValues,
) {
    val settings by DesktopDriveBackup.settings.collectAsState()
    val devices by DesktopDriveBackup.devices.collectAsState()
    var pendingRestore by remember { mutableStateOf<DesktopRemoteDevice?>(null) }
    var pendingRemove by remember { mutableStateOf<DesktopRemoteDevice?>(null) }

    LaunchedEffect(Unit) {
        DesktopDriveBackup.refreshDevices()
    }

    DesktopSettingsPageFrame {
        DesktopSettingsPageTitle(DesktopSettingsPage.DRIVE_DEVICES.title)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().desktopTopScrollFade(listState),
            state = listState,
            contentPadding = PaddingValues(bottom = bottomScrollInset.calculateBottomPadding() + 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item("refresh") {
                DesktopSettingsGroup {
                    DesktopSettingsRow(
                        "Refresh devices",
                        subtitle = when (devices) {
                            DesktopDriveBackup.Devices.Checking -> "Checking Google Drive…"
                            is DesktopDriveBackup.Devices.Failed -> (devices as DesktopDriveBackup.Devices.Failed).message
                            else -> "Look up device backups in your Google Drive"
                        },
                        icon = DesktopIcons.Actions.Refresh,
                        enabled = devices !is DesktopDriveBackup.Devices.Checking,
                        onClick = { DesktopDriveBackup.refreshDevicesAsync() },
                    )
                }
            }

            val list = (devices as? DesktopDriveBackup.Devices.Loaded)?.list.orEmpty()
            if (list.isNotEmpty()) {
                item("devices") {
                    DesktopSettingsGroup(title = "Backed-up devices") {
                        list.forEachIndexed { index, device ->
                            if (index > 0) DesktopSettingsDivider(insetForIcon = true)
                            val isMine = device.deviceId == settings.identity.deviceId
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                DesktopSettingsRow(
                                    device.name.ifBlank { "Unnamed device" } + if (isMine) " (This PC)" else "",
                                    subtitle = "${device.months} months · ${formatBytes(device.sizeBytes)} · ${formatTimestamp(device.updatedAt)}",
                                    icon = DesktopIcons.Audio.Phone,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, bottom = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (!isMine) {
                                        TextButton(onClick = { pendingRestore = device }) {
                                            Text("Restore as this device", fontWeight = FontWeight.Medium)
                                        }
                                    }
                                    TextButton(onClick = { pendingRemove = device }) {
                                        Text(
                                            "Remove backup",
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRestore?.let { device ->
        Dialog(
            onDismissRequest = { pendingRestore = null },
            properties = desktopDialogProperties(),
        ) {
            DesktopMinimalGlassDialogFrame(
                onDismiss = { pendingRestore = null },
                maxWidth = 368.dp,
            ) { requestDismiss ->
                Text(
                    "Restore as ${device.name.ifBlank { "this device" }}?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DesktopForeground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "This replaces your settings and listening history on this PC with the backup from ${device.name}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopForeground.copy(alpha = 0.78f),
                )
                Spacer(Modifier.height(16.dp))
                DesktopMinimalGlassDialogButtons(
                    confirmLabel = "Restore",
                    dismissLabel = DesktopStrings["cancel", "Cancel"],
                    onConfirm = {
                        pendingRestore = null
                        DesktopDriveBackup.restoreAs(device)
                    },
                    onDismiss = requestDismiss,
                )
            }
        }
    }

    pendingRemove?.let { device ->
        val isMine = device.deviceId == settings.identity.deviceId
        Dialog(
            onDismissRequest = { pendingRemove = null },
            properties = desktopDialogProperties(),
        ) {
            DesktopMinimalGlassDialogFrame(
                onDismiss = { pendingRemove = null },
                maxWidth = 368.dp,
            ) { requestDismiss ->
                Text(
                    "Remove ${device.name.ifBlank { "device" }} backup?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DesktopForeground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (isMine) {
                        "Deletes this PC's backup from Google Drive and turns off auto backup. Local Replay data stays on this PC."
                    } else {
                        "Deletes ${device.name}'s backup from Google Drive and removes its listening from your combined Replay."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopForeground.copy(alpha = 0.78f),
                )
                Spacer(Modifier.height(16.dp))
                DesktopMinimalGlassDialogButtons(
                    confirmLabel = "Remove",
                    dismissLabel = DesktopStrings["cancel", "Cancel"],
                    destructive = true,
                    onConfirm = {
                        pendingRemove = null
                        DesktopDriveBackup.remove(device)
                    },
                    onDismiss = requestDismiss,
                )
            }
        }
    }
}

private fun stepText(step: DesktopReplaySync.Step): String = when (step) {
    DesktopReplaySync.Step.Preparing -> "Preparing…"
    is DesktopReplaySync.Step.Uploading -> "Uploading (${step.done}/${step.total})…"
    is DesktopReplaySync.Step.Downloading -> "Downloading ${step.device} (${step.done}/${step.total})…"
    DesktopReplaySync.Step.Restoring -> "Restoring…"
}

private fun formatTimestamp(epochMillis: Long): String {
    if (epochMillis <= 0L) return "Unknown"
    return runCatching {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMillis))
    }.getOrDefault("Unknown")
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
