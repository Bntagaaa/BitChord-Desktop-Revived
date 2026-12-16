package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.playback.connect.AndroidConnectHost
import com.music.bitchord.ui.screens.DesktopConnectScreen
import dev.chrisbanes.haze.HazeState

@Composable
fun DesktopConnectDialog(hazeState: HazeState, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(modifier = modifier) {
            DesktopConnectScreen(contentPadding = PaddingValues(12.dp))
        }
    }
}

@Composable
fun AndroidConnectPairApprovalDialog() {
    val pending by AndroidConnectHost.pendingPairRequest.collectAsStateWithLifecycle()
    val req = pending ?: return
    AlertDialog(
        onDismissRequest = { AndroidConnectHost.respondToPairRequest(req.requestId, allow = false) },
        title = { Text("Connect request") },
        text = {
            val fpLine = req.clientFingerprint.takeIf { it.isNotBlank() }?.let { "\nDevice key: $it" }.orEmpty()
            Text("${req.clientName} (${req.remoteAddress}) wants to connect to BitChord on this phone.$fpLine")
        },
        confirmButton = {
            Button(onClick = { AndroidConnectHost.respondToPairRequest(req.requestId, allow = true) }) {
                Text("Allow")
            }
        },
        dismissButton = {
            TextButton(onClick = { AndroidConnectHost.respondToPairRequest(req.requestId, allow = false) }) {
                Text("Decline")
            }
        },
    )
}
