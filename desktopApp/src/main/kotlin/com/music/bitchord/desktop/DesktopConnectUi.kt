package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.cursor.IconButton
import com.music.bitchord.ui.cursor.OutlinedButton
import com.music.bitchord.ui.cursor.Switch
import com.music.bitchord.ui.cursor.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.connect.ConnectFailureReason
import com.music.bitchord.data.connect.CrossControlConnectionState
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.screens.desktopTopScrollFade
import kotlinx.coroutines.launch

/**
 * Settings page & pairing screen for BitChord LAN Connect.
 *
 * Lets Android BitChord discover this PC over Wi-Fi (mDNS) or pair via PIN / manual IP
 * (including Tailscale) and control playback directly on this computer.
 */
@Composable
internal fun DesktopConnectDialog(onDismiss: () -> Unit) {
    val enabled by DesktopConnectHost.enabled.collectAsState()
    val state by DesktopConnectHost.state.collectAsState()
    val phoneConnect by PhoneConnectController.state.collectAsState()
    val autoReconnect by PhoneConnectController.autoReconnect.collectAsState()
    val diagResult by CrossControlDiagnosticsManager.result.collectAsState()
    val diagBusy by CrossControlDiagnosticsManager.busy.collectAsState()
    val repairMessage by CrossControlDiagnosticsManager.repairMessage.collectAsState()
    val clipboard = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var nameDraft by remember(state.deviceName) { mutableStateOf(state.deviceName) }
    var pinDraft by remember(state.pin) { mutableStateOf(state.pin) }
    var pinFeedback by remember { mutableStateOf<String?>(null) }
    var copiedNotice by remember { mutableStateOf<String?>(null) }
    var showDiagDetails by remember { mutableStateOf(phoneConnect.error != null || diagResult?.firewall?.repairSupported == true) }
    LaunchedEffect(showDiagDetails) { if (showDiagDetails) scrollState.animateScrollTo(scrollState.maxValue) }
    var dismissedFwOutcome by remember { mutableStateOf<FirewallOutcome?>(null) }

    DisposableEffect(enabled) {
        val stop = if (enabled) PhoneConnectController.discover() else ({})
        onDispose(stop)
    }

    LaunchedEffect(enabled) {
        if (enabled) {
            DesktopConnectHost.refreshNetwork()
            CrossControlDiagnosticsManager.runDiagnostics(force = false)
        }
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 680) {
        Column(
            desktopPanelBody(cardMax = 680.dp)
                .desktopTopScrollFade(scrollState)
                .verticalScroll(scrollState)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (LocalDesktopPanelIsPage.current) {
                DesktopSettingsPageTitle(DesktopSettingsPage.CONNECT.title)
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = panelInset(20.dp), end = panelInset(12.dp), top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Cross Control Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = DesktopForeground,
                        )
                        Text(
                            "Control playback on this PC from BitChord Android on the same network",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(DesktopIcons.Actions.Close, contentDescription = "Close", tint = DesktopSecondary)
                    }
                }
            }

            // Enable toggle & live status
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = panelInset(20.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(DesktopCardFill)
                    .border(1.dp, DesktopCardEdge, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.connectedClients.isNotEmpty()) DesktopAccent.copy(alpha = 0.18f)
                                else DesktopForeground.copy(alpha = 0.08f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            DesktopIcons.Audio.Phone,
                            contentDescription = null,
                            tint = if (state.connectedClients.isNotEmpty()) DesktopAccent else DesktopSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Allow remote control on local network",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = DesktopForeground,
                        )
                        val statusText = when {
                            !enabled -> "Disabled — phone cannot discover or control this PC"
                            state.error != null -> "Error: ${state.error}"
                            !state.running -> "Starting local receiver…"
                            state.connectedClients.isNotEmpty() -> {
                                val names = state.connectedClients.joinToString(", ") { it.clientName }
                                "Connected: $names"
                            }
                            state.primaryAddress != null -> {
                                val mdns = if (state.mdnsActive) "mDNS active" else "manual IP ready"
                                "Listening on ${state.primaryAddress}:${state.port} · $mdns"
                            }
                            else -> "Listening on port ${state.port} (no LAN IPv4 detected)"
                        }
                        Text(
                            statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.error != null) Color(0xFFFF6B63) else DesktopSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = DesktopConnectHost::setEnabled,
                    )
                }

                DesktopCardRule()

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Auto-reconnect on disconnect",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = DesktopForeground,
                        )
                        Text(
                            "Automatically retry if an active Cross Control session drops unexpectedly",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                    }
                    Switch(
                        checked = autoReconnect,
                        onCheckedChange = PhoneConnectController::setAutoReconnect,
                    )
                }

                // Editable device name
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it.take(64) },
                        label = { Text("PC name shown on Android") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = { DesktopConnectHost.setDeviceName(nameDraft) },
                        enabled = nameDraft.trim().isNotEmpty() && nameDraft.trim() != state.deviceName,
                    ) {
                        Text("Save")
                    }
                }
            }

            if (enabled && state.running) {
                // Pairing card (PIN + QR + Manual address)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = panelInset(20.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(DesktopCardFill)
                        .border(1.dp, DesktopCardEdge, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Pair a new Android device",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DesktopForeground,
                            )
                            Text(
                                "Open BitChord Android → Settings → Cross Control Settings or Player → Audio Output → Cross Control Settings, then enter this PIN.",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopSecondary,
                            )
                        }
                        IconButton(onClick = { DesktopConnectHost.refreshNetwork() }) {
                            Icon(DesktopIcons.Actions.Refresh, contentDescription = "Refresh network", tint = DesktopSecondary)
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                "PAIRING PIN (SAVED ACROSS RESTARTS)",
                                style = MaterialTheme.typography.labelSmall,
                                color = DesktopSecondary,
                                letterSpacing = 1.sp,
                            )
                            Text(
                                text = if (state.pin.length == 6) state.pin.chunked(3).joinToString(" ") else state.pin,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = DesktopForeground,
                                letterSpacing = 3.sp,
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = pinDraft,
                                    onValueChange = {
                                        pinDraft = it.filter(Char::isDigit).take(DesktopConnectServer.MAX_PIN_LENGTH)
                                        pinFeedback = null
                                    },
                                    label = { Text("Custom PIN (${DesktopConnectServer.MIN_PIN_LENGTH}–${DesktopConnectServer.MAX_PIN_LENGTH} digits)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = {
                                        DesktopConnectHost.setCustomPin(pinDraft)
                                            .onSuccess { pinFeedback = "PIN saved" }
                                            .onFailure { pinFeedback = it.message }
                                    },
                                    enabled = pinDraft.length >= DesktopConnectServer.MIN_PIN_LENGTH && pinDraft != state.pin,
                                ) {
                                    Text("Save")
                                }
                                OutlinedButton(
                                    onClick = {
                                        DesktopConnectHost.rotatePin()
                                        pinFeedback = "Generated new saved PIN"
                                    },
                                ) {
                                    Text("Random")
                                }
                            }
                            pinFeedback?.let { msg ->
                                Text(msg, style = MaterialTheme.typography.labelSmall, color = DesktopAccent)
                            }
                            val autoRotate by DesktopConnectHost.autoRotatePin.collectAsState()
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "Auto-rotate PIN after each pairing",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopSecondary,
                                )
                                Switch(
                                    checked = autoRotate,
                                    onCheckedChange = { DesktopConnectHost.setAutoRotatePin(it) },
                                )
                            }
                            if (state.shortFingerprint.isNotBlank()) {
                                Text(
                                    "Device key: ${state.shortFingerprint}",
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DesktopSecondary,
                                )
                            }

                            if (state.addresses.isNotEmpty()) {
                                Text(
                                    "Manual address (LAN / Tailscale):",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DesktopSecondary,
                                )
                                state.addresses.take(4).forEach { ip ->
                                    val endpoint = "$ip:${state.port}"
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            endpoint,
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DesktopForeground,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(endpoint))
                                                copiedNotice = "Copied $endpoint"
                                            },
                                        ) {
                                            Text("Copy", color = DesktopAccent)
                                        }
                                    }
                                }
                            }

                            state.pairLink?.let { link ->
                                Button(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(link))
                                        copiedNotice = "Copied pairing link"
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DesktopAccent),
                                ) {
                                    Icon(DesktopIcons.Actions.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Copy pairing link")
                                }
                            }

                            copiedNotice?.let { notice ->
                                Text(notice, style = MaterialTheme.typography.labelSmall, color = DesktopAccent)
                            }
                        }

                        state.pairLink?.let { link ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                DesktopQrCode(content = link, size = 128.dp)
                                Text(
                                    "Pairing QR",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DesktopSecondary,
                                )
                            }
                        }
                    }
                }
            }

            // Paired devices list
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = panelInset(20.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(DesktopCardFill)
                    .border(1.dp, DesktopCardEdge, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Paired devices (${state.pairedClients.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopForeground,
                )
                state.connectedClients.forEach { peer ->
                    TextButton(onClick = { DesktopConnectHost.disconnectSession(peer.sessionId) }) {
                        Text("Disconnect ${peer.clientName}", color = DesktopAccent)
                    }
                }
                if (state.pairedClients.isEmpty()) {
                    Text(
                        "No phones paired yet. Once paired, your phone reconnects automatically without entering the PIN again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                } else {
                    val onlineIds = state.connectedClients.mapTo(HashSet()) { it.clientId }
                    state.pairedClients.forEachIndexed { idx, client ->
                        if (idx > 0) DesktopCardRule()
                        val online = client.clientId in onlineIds
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (online) Color(0xFF34C759) else DesktopSecondary.copy(alpha = 0.35f)),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    client.clientName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = DesktopForeground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    when {
                                        online -> "Connected now"
                                        client.requiresRepair -> "Update & pair again required (v1)"
                                        else -> "Paired · offline"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        online -> Color(0xFF34C759)
                                        client.requiresRepair -> Color(0xFFFFB74D)
                                        else -> DesktopSecondary
                                    },
                                )
                            }
                            TextButton(onClick = { DesktopConnectHost.revokeClient(client.clientId) }) {
                                Text("Unpair", color = Color(0xFFFF6B63))
                            }
                        }
                    }
                }
            }

            // Discovered / paired phones that Laptop can play to
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DesktopCardFill)
                    .border(1.dp, DesktopCardEdge, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                    Text(
                        "Play on Phone",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopForeground,
                    )
                    phoneConnect.error?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = Color(0xFFFF6B63))
                        TextButton(onClick = { showDiagDetails = true }) { Text("Troubleshoot") }
                    }
                    if (phoneConnect.devices.isEmpty()) {
                        Text(
                            if (phoneConnect.discovering) "Looking for BitChord Android on this network…" else "No phones found yet. Open BitChord on your phone on the same Wi-Fi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                    } else {
                        phoneConnect.devices.forEach { phone ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(if (phone.connected || phone.online) Color(0xFF34C759) else DesktopSecondary.copy(alpha = 0.35f)),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        phone.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = DesktopForeground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        when {
                                            phone.connectionState.isInProgress -> phone.connectionState.statusLabel()
                                            phone.connectionState == CrossControlConnectionState.FAILED -> "Connection failed · ${phone.host}"
                                            phone.connected -> "Playing on phone"
                                            state.connectedClients.any { it.receiverId == phone.id } -> "Connected · Controlling this PC"
                                            phone.paired && phone.online -> "${phone.host} · Paired"
                                            phone.paired -> "${phone.host} · Disconnected"
                                            else -> "${phone.host} · Ready to pair"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            phone.connected -> Color(0xFF34C759)
                                            phone.connectionState == CrossControlConnectionState.FAILED -> Color(0xFFFF6B63)
                                            else -> DesktopSecondary
                                        },
                                    )
                                }
                                if (phone.connected || (PhoneConnectController.remote.value.active && PhoneConnectController.remote.value.deviceId == phone.id)) {
                                    TextButton(onClick = { PhoneConnectController.selectLocalOutput() }) {
                                        Text("Play here", color = DesktopAccent)
                                    }
                                    TextButton(onClick = { PhoneConnectController.disconnect(resumeHere = false) }) {
                                        Text("Disconnect", color = DesktopSecondary)
                                    }
                                } else if (phone.connectionState.isInProgress) {
                                    OutlinedButton(onClick = { PhoneConnectController.cancelConnect() }) {
                                        Text("Cancel")
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            if (phone.paired) PhoneConnectController.connect(phone.id)
                                            else PhoneConnectController.pairWithPrompt(phone.host, phone.port, phone.name)
                                        },
                                        enabled = !phoneConnect.pairing,
                                    ) {
                                        Text(
                                            when {
                                                phone.connectionState == CrossControlConnectionState.FAILED -> "Retry"
                                                phone.paired -> "Connect"
                                                else -> "Pair"
                                            },
                                        )
                                    }
                                    if (phone.paired) {
                                        TextButton(onClick = { PhoneConnectController.forgetDevice(phone.id) }) {
                                            Text("Forget", color = Color(0xFFFF6B63))
                                        }
                                    }
                                }
                            }
                        }
                    }
            }

            // Contextual Firewall & Network Diagnostics
            val fw = diagResult?.firewall
            val showFirewallWarning = enabled && fw != null &&
                (fw.outcome == FirewallOutcome.BLOCKED || fw.outcome == FirewallOutcome.POTENTIALLY_BLOCKED) &&
                dismissedFwOutcome != fw.outcome &&
                state.connectedClients.isEmpty() &&
                !phoneConnect.connected
            if (showFirewallWarning && fw != null) {
                val isConfirmed = fw.outcome == FirewallOutcome.BLOCKED
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = panelInset(20.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFFF9F0A).copy(alpha = 0.12f))
                        .border(1.dp, Color(0xFFFF9F0A).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isConfirmed) "Firewall is blocking Cross Control" else "Firewall may be blocking Cross Control",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopForeground,
                    )
                    Text(
                        text = fw.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showDiagDetails = true },
                            enabled = !diagBusy,
                        ) {
                            Text("Troubleshoot")
                        }
                        if (fw.repairSupported) {
                            val isPublic = fw.activeProfileOrZone?.contains("Public") == true
                            var confirmPublic by remember { mutableStateOf(false) }
                            Button(
                                onClick = {
                                    if (isPublic) {
                                        confirmPublic = true
                                    } else {
                                        coroutineScope.launch {
                                            CrossControlDiagnosticsManager.repairFirewall(allowPublicProfile = false)
                                        }
                                    }
                                },
                                enabled = !diagBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = DesktopAccent),
                            ) {
                                Text(if (isPublic) "Allow BitChord on Public LAN" else fw.repairLabel)
                            }
                            if (confirmPublic) {
                                Dialog(
                                    onDismissRequest = { confirmPublic = false },
                                    properties = desktopDialogProperties(),
                                ) {
                                    DesktopMinimalGlassDialogFrame(
                                        onDismiss = { confirmPublic = false },
                                        maxWidth = 380.dp,
                                    ) { requestDismiss ->
                                        Text(
                                            "Allow on Public network?",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = DesktopForeground,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "Your network is currently set to Public. Adding a firewall rule for Public networks exposes Cross Control on untrusted Wi-Fi. Prefer switching your home Wi-Fi to Private in Windows Settings, or continue to allow on Public networks.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DesktopForeground.copy(alpha = 0.78f),
                                        )
                                        Spacer(Modifier.height(16.dp))
                                        DesktopMinimalGlassDialogButtons(
                                            confirmLabel = "Allow anyway",
                                            dismissLabel = DesktopStrings["cancel", "Cancel"],
                                            onConfirm = {
                                                confirmPublic = false
                                                coroutineScope.launch {
                                                    CrossControlDiagnosticsManager.repairFirewall(allowPublicProfile = true)
                                                }
                                            },
                                            onDismiss = requestDismiss,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { dismissedFwOutcome = fw.outcome }) {
                            Text("Dismiss", color = DesktopSecondary)
                        }
                    }
                }
            }

            // Network Diagnostics & Export card
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = panelInset(20.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(DesktopCardFill)
                    .border(1.dp, DesktopCardEdge, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Network Diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopForeground,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = {
                            showDiagDetails = !showDiagDetails
                            if (showDiagDetails) {
                                coroutineScope.launch { CrossControlDiagnosticsManager.runDiagnostics(force = true) }
                            }
                        },
                        enabled = !diagBusy,
                    ) {
                        Text(if (showDiagDetails) "Hide Details" else "Troubleshoot")
                    }
                    TextButton(
                        onClick = {
                            val export = CrossControlDiagnosticsManager.formatDiagnosticExport()
                            clipboard.setText(AnnotatedString(export))
                            copiedNotice = "Copied network diagnostics"
                        },
                    ) {
                        Text("Copy Network Diagnostics", color = DesktopAccent)
                    }
                }

                repairMessage?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = DesktopAccent)
                }

                if (showDiagDetails) {
                    Text("Live Status Check", color = DesktopForeground)
                    TextButton(onClick = { coroutineScope.launch { CrossControlDiagnosticsManager.runDiagnostics(force = true) } }) { Text("Re-check") }
                    Text("Tips & Tricks", color = DesktopForeground)
                    Text("Use the same Wi-Fi subnet and check guest or client isolation. On a trusted Windows LAN, use a Private network profile and check third-party firewalls. For VPN or Tailscale, pair manually using the reachable IP and port. On Android, check Unrestricted battery usage if the screen turns off.", color = DesktopSecondary)
                    val diag = diagResult
                    if (diag != null && diag.listeningPort != com.music.bitchord.data.connect.ConnectProtocol.DEFAULT_PORT) {
                        Text("The listener uses TCP ${diag.listeningPort}. Use this port when pairing manually. Another app may be using the preferred port.", color = DesktopSecondary)
                    }
                    diag?.firewall?.manualInstructions?.let { instructions ->
                        TextButton(onClick = { clipboard.setText(AnnotatedString(instructions)) }) { Text("Copy firewall instructions") }
                    }
                    if (diag == null) {
                        Text("Inspecting network and firewall…", style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                    } else {
                        val rows = listOf(
                            "Network interface" to if (diag.interfaceAvailable) "Available (${diag.localAddresses.size})" else "Unavailable",
                            "Local listener" to if (diag.listenerRunning) "Running (TCP ${diag.listeningPort})" else "Stopped",
                            "Device discovery" to if (diag.mdnsActive) "Available (mDNS + UDP)" else "Manual IP / UDP",
                            "Local addresses" to diag.localAddresses.joinToString(),
                            "Discovery port" to "UDP 17421",
                            "Active profile / zone" to (diag.firewall.activeProfileOrZone ?: "Unknown"),
                            "Firewall manager" to diag.firewall.managerName,
                            "Firewall policy" to diag.firewall.outcome.label(),
                            "Last failure" to if (diag.failureCategory == ConnectFailureReason.NONE) "None" else diag.failureCategory.name,
                        )
                        rows.forEach { (k, v) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(k, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                                Text(v, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = DesktopForeground)
                            }
                        }
                        diag.firewall.manualInstructions?.takeIf { !diag.firewall.repairSupported && diag.firewall.outcome != FirewallOutcome.ALLOWED }?.let { instr ->
                            Text(
                                instr,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                color = DesktopSecondary,
                            )
                        }
                    }
                }
            }
        }

        if (!LocalDesktopPanelIsPage.current) {
            DesktopCardRule()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = panelInset(16.dp), vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(DesktopStrings["done", "Done"], color = DesktopAccent)
                }
            }
        }
    }
}

@Composable
internal fun DesktopConnectPairApprovalDialog() {
    val pending by DesktopConnectHost.pendingPairRequest.collectAsState()
    val req = pending ?: return
    Dialog(
        onDismissRequest = { DesktopConnectHost.respondToPairRequest(req.requestId, allow = false) },
        properties = desktopDialogProperties(),
    ) {
        DesktopMinimalGlassDialogFrame(
            onDismiss = { DesktopConnectHost.respondToPairRequest(req.requestId, allow = false) },
            maxWidth = 368.dp,
        ) { requestDismiss ->
            Text(
                "Connect request",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = DesktopForeground,
            )
            Spacer(Modifier.height(6.dp))
            val fpLine = req.clientFingerprint.takeIf { it.isNotBlank() }?.let { "\nDevice key: $it" }.orEmpty()
            Text(
                "${req.clientName} (${req.remoteAddress}) wants to connect to BitChord on this PC.$fpLine",
                style = MaterialTheme.typography.bodySmall,
                color = DesktopForeground.copy(alpha = 0.78f),
            )
            Spacer(Modifier.height(16.dp))
            DesktopMinimalGlassDialogButtons(
                confirmLabel = "Allow",
                dismissLabel = "Decline",
                onConfirm = { DesktopConnectHost.respondToPairRequest(req.requestId, allow = true) },
                onDismiss = requestDismiss,
            )
        }
    }
}
