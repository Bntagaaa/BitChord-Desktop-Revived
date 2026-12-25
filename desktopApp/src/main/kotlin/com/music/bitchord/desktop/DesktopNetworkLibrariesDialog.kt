package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun DesktopWebDavConfigDialog(onDismiss: () -> Unit) {
    val stored by DesktopWebDavRepository.config.collectAsState()
    var url by remember(stored) { mutableStateOf(stored.url) }
    var username by remember(stored) { mutableStateOf(stored.username) }
    var password by remember(stored) { mutableStateOf(stored.password) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val scope = rememberCoroutineScope()

    DesktopDialogFrame(onDismiss = { if (!testing) onDismiss() }) {
        DesktopDialogHeading("WebDAV music library")
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DesktopDialogField(
                value = url,
                onValueChange = { url = it; status = null },
                placeholder = "https://cloud.example.com/dav/Music",
                imeAction = ImeAction.Next,
            )
            DesktopDialogField(
                value = username,
                onValueChange = { username = it; status = null },
                placeholder = "Username (optional)",
                imeAction = ImeAction.Next,
            )
            DesktopDialogField(
                value = password,
                onValueChange = { password = it; status = null },
                placeholder = "Password (optional)",
                imeAction = ImeAction.Done,
            )
        }
        status?.let { (msg, ok) ->
            Text(
                msg,
                color = if (ok) DesktopAccent else DesktopDestructive,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        DesktopDialogButtons(
            busy = testing,
            confirmLabel = DesktopStrings["save", "Save"],
            confirmEnabled = !testing,
            dismissLabel = DesktopStrings["cancel", "Cancel"],
            onConfirm = {
                val cfg = DesktopWebDavRepository.Config(url, username, password)
                if (!cfg.isConfigured) {
                    DesktopWebDavRepository.save(cfg)
                    onDismiss()
                    return@DesktopDialogButtons
                }
                testing = true
                status = null
                scope.launch {
                    DesktopWebDavRepository.testConnection(cfg).fold(
                        onSuccess = {
                            testing = false
                            DesktopWebDavRepository.save(cfg)
                            DesktopToast.show("WebDAV library saved")
                            onDismiss()
                        },
                        onFailure = { err ->
                            testing = false
                            status = (err.message ?: "Could not connect") to false
                        },
                    )
                }
            },
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun DesktopSmbShareDialog(onDismiss: () -> Unit) {
    val stored by DesktopSmbRepository.sharePath.collectAsState()
    var path by remember(stored) { mutableStateOf(stored) }

    DesktopDialogFrame(onDismiss = onDismiss) {
        DesktopDialogHeading("SMB / NAS music share")
        Spacer(Modifier.height(10.dp))
        DesktopDialogField(
            value = path,
            onValueChange = { path = it },
            placeholder = if (DesktopPlatform.isWindows) """\\192.168.1.20\Music""" else "/mnt/nas/music",
            imeAction = ImeAction.Done,
            onSubmit = {
                DesktopSmbRepository.setSharePath(path)
                DesktopToast.show("SMB / NAS path saved")
                onDismiss()
            },
        )
        Text(
            "Enter a mounted network share or UNC path. Album artwork next to tracks (cover.jpg, folder.jpg) is detected automatically.",
            color = DesktopSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
        )
        DesktopDialogButtons(
            confirmLabel = DesktopStrings["save", "Save"],
            dismissLabel = DesktopStrings["cancel", "Cancel"],
            onConfirm = {
                DesktopSmbRepository.setSharePath(path)
                DesktopToast.show("SMB / NAS path saved")
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }
}
