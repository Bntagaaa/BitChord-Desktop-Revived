package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectPairingStatus
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.cursor.IconButton
import com.music.bitchord.ui.cursor.OutlinedButton
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.screens.desktopTopScrollFade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Settings & pairing page for BitChord Connect v1.11.
 *
 * Compatible with official BitChord Android v1.11+ (same protocol as BitChord Rust):
 * Android listens on `_bitchord._tcp` (port 47231), Desktop discovers via one-shot mDNS
 * or hotspot/USB-tether gateway, pairs via P-256 ECDH with a 6-digit verification code,
 * and exchanges AES-256-GCM encrypted playback frames.
 */
@Composable
internal fun DesktopConnectDialog(onDismiss: () -> Unit) {
    val enabled by DesktopConnectHost.enabled.collectAsState()
    val snap by DesktopConnectHost.snapshot.collectAsState()
    val remote by PhoneConnectController.remote.collectAsState()
    val scrollState = rememberScrollState()

    var nameDraft by remember(snap.deviceName) { mutableStateOf(snap.deviceName) }

    DisposableEffect(enabled) {
        if (enabled) DesktopConnectHost.rescan()
        onDispose {}
    }

    val pairedDevices = remember(snap.devices) { snap.devices.filter { it.paired } }
    val nearbyDevices = remember(snap.devices) { snap.devices.filter { !it.paired && it.reachable } }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 680) {
        Column(
            desktopPanelBody(cardMax = 680.dp)
                .desktopTopScrollFade(scrollState)
                .verticalScroll(scrollState)
                .padding(bottom = 112.dp),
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
                            DesktopSettingsPage.CONNECT.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = DesktopForeground,
                        )
                        Text(
                            "Encrypted two-way playback sync & handoff with BitChord Android v1.11+",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(DesktopIcons.Actions.Close, contentDescription = "Close", tint = DesktopSecondary)
                    }
                }
            }

            // Enable toggle, live status, device name & form
            ConnectCard {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val hasConnected = snap.connectedCount > 0
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (hasConnected) DesktopAccent.copy(alpha = 0.18f)
                                else DesktopForeground.copy(alpha = 0.08f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            DesktopIcons.Audio.Phone,
                            contentDescription = null,
                            tint = if (hasConnected) DesktopAccent else DesktopSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "BitChord Connect",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = DesktopForeground,
                        )
                        val statusText = when {
                            !enabled -> "Disabled — this PC won't look for or connect to phones"
                            snap.lastError != null -> "Error: ${snap.lastError}"
                            hasConnected -> {
                                val names = snap.devices.filter { it.connected }.joinToString(", ") { it.name }
                                "Connected: $names"
                            }
                            snap.scanning -> "Scanning Wi-Fi, hotspot, and USB tether for BitChord Android…"
                            else -> "Ready — open BitChord on Android (v1.11+) on the same network"
                        }
                        Text(
                            statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (snap.lastError != null) Color(0xFFFF6B63) else DesktopSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    DesktopSettingsSwitch(
                        checked = enabled,
                        onCheckedChange = DesktopConnectHost::setEnabled,
                    )
                }

                DesktopCardRule()

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it.take(64) },
                        label = { Text("Device name shown on phone") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = { DesktopConnectHost.setDeviceName(nameDraft) },
                        enabled = nameDraft.trim().isNotEmpty() && nameDraft.trim() != snap.deviceName,
                    ) {
                        Text("Save", color = DesktopForeground)
                    }
                }

                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Device icon",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = DesktopForeground,
                    )
                    Text(
                        "How this computer appears in BitChord Android",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                    DesktopSettingsSegmentedControl(
                        options = listOf("desktop", "laptop"),
                        selected = snap.form,
                        label = { if (it == "laptop") "Laptop" else "Desktop" },
                        onSelect = DesktopConnectHost::setDeviceForm,
                    )
                }
            }

            // Active pairing verification card (6-digit ECDH code)
            snap.pairing?.let { pairing ->
                ConnectPairingCard(
                    pairing = pairing,
                    onCancel = DesktopConnectHost::cancelPairing,
                    onDismiss = DesktopConnectHost::dismissPairingNotice,
                )
            }

            if (enabled) {
                // Paired phones
                ConnectCard {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            "Paired phones",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DesktopForeground,
                        )
                        Text(
                            if (pairedDevices.isEmpty()) "No paired phones yet"
                            else "${pairedDevices.count { it.connected }} of ${pairedDevices.size} connected",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                    }

                    if (pairedDevices.isNotEmpty()) {
                        DesktopCardRule()
                        pairedDevices.forEachIndexed { index, dev ->
                            if (index > 0) DesktopCardRule()
                            PairedPhoneRow(
                                device = dev,
                                isActiveOutput = remote.active && remote.deviceId == dev.id,
                                onPlayOnPhone = { PhoneConnectController.connect(dev.id) },
                                onSwitchToPc = { PhoneConnectController.selectLocalOutput() },
                                onReconnect = { DesktopConnectHost.pairDevice(dev.id) },
                                onForget = { DesktopConnectHost.forget(dev.id) },
                            )
                        }
                    }
                }

                // Nearby discovered phones (not yet paired)
                ConnectCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Nearby phones",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DesktopForeground,
                            )
                            Text(
                                "Enable BitChord Connect on Android over Wi-Fi, hotspot, or USB tethering",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopSecondary,
                            )
                        }
                        OutlinedButton(
                            onClick = DesktopConnectHost::rescan,
                            enabled = !snap.scanning,
                        ) {
                            if (snap.scanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = DesktopForeground.copy(alpha = 0.7f),
                                )
                            } else {
                                Text("Scan", color = DesktopForeground)
                            }
                        }
                    }

                    if (nearbyDevices.isEmpty()) {
                        Text(
                            if (snap.scanning) "Looking for BitChord Android devices on your network…"
                            else "No new phones found nearby. Make sure BitChord Connect is on in Android Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                    } else {
                        DesktopCardRule()
                        val onAccent = connectOnAccent()
                        nearbyDevices.forEachIndexed { index, dev ->
                            if (index > 0) DesktopCardRule()
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        dev.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DesktopForeground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val endpoint = dev.host?.let { "$it:${dev.port}" } ?: "Discovered nearby"
                                    Text(
                                        endpoint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DesktopSecondary,
                                    )
                                }
                                Button(
                                    onClick = { DesktopConnectHost.pairDevice(dev.id) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = DesktopAccent,
                                        contentColor = onAccent,
                                    ),
                                ) {
                                    Text("Pair", color = onAccent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectCard(content: @Composable () -> Unit) {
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
        content()
    }
}

@Composable
private fun ConnectPairingCard(
    pairing: ConnectPairingUiState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = when (pairing.status) {
        ConnectPairingStatus.PAIRED -> Color(0xFF4ADE80)
        ConnectPairingStatus.DECLINED, ConnectPairingStatus.FAILED -> Color(0xFFFF6B63)
        ConnectPairingStatus.CONNECTING, ConnectPairingStatus.WAITING -> DesktopAccent
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = panelInset(20.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.10f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    when (pairing.status) {
                        ConnectPairingStatus.CONNECTING -> "Connecting to ${pairing.name}…"
                        ConnectPairingStatus.WAITING -> "Verify code on ${pairing.name}"
                        ConnectPairingStatus.PAIRED -> "Connected to ${pairing.name}"
                        ConnectPairingStatus.DECLINED -> "Pairing declined"
                        ConnectPairingStatus.FAILED -> "Pairing failed"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopForeground,
                )
                pairing.message?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                }
            }
            if (pairing.status == ConnectPairingStatus.CONNECTING || pairing.status == ConnectPairingStatus.WAITING) {
                TextButton(onClick = onCancel) {
                    Text("Cancel", color = DesktopSecondary)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = DesktopSecondary)
                }
            }
        }

        val code = pairing.code
        if (!code.isNullOrBlank() && pairing.status == ConnectPairingStatus.WAITING) {
            val formatted = if (code.length == 6) "${code.substring(0, 3)} ${code.substring(3)}" else code
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(DesktopForeground.copy(alpha = 0.08f))
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatted,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    letterSpacing = 4.sp,
                    color = DesktopForeground,
                )
            }
            Text(
                "Compare this 6-digit code with the prompt on your phone, then tap Accept on Android.",
                style = MaterialTheme.typography.bodySmall,
                color = DesktopSecondary,
            )
        }
    }
}

@Composable
private fun PairedPhoneRow(
    device: ConnectDeviceSnapshot,
    isActiveOutput: Boolean,
    onPlayOnPhone: () -> Unit,
    onSwitchToPc: () -> Unit,
    onReconnect: () -> Unit,
    onForget: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isActiveOutput -> DesktopAccent
                        device.connected -> Color(0xFF4ADE80)
                        else -> DesktopSecondary.copy(alpha = 0.4f)
                    },
                ),
        )
        Column(Modifier.weight(1f)) {
            Text(
                device.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = DesktopForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = when {
                isActiveOutput -> {
                    val track = device.state?.track?.title?.takeIf { it.isNotBlank() }
                    if (track != null) "Playing on phone · $track" else "Playing on phone"
                }
                device.connected -> {
                    val track = device.state?.takeIf { it.active }?.track?.title?.takeIf { it.isNotBlank() }
                    if (track != null) "Connected · $track" else "Connected · ready for handoff"
                }
                else -> {
                    device.host?.let { "Offline · $it:${device.port}" } ?: "Offline"
                }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isActiveOutput) DesktopAccent else DesktopSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val onAccent = connectOnAccent()
        when {
            isActiveOutput -> {
                OutlinedButton(onClick = onSwitchToPc) {
                    Text("Switch to PC", color = DesktopForeground)
                }
            }
            device.connected -> {
                Button(
                    onClick = onPlayOnPhone,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DesktopAccent,
                        contentColor = onAccent,
                    ),
                ) {
                    Text("Play on phone", color = onAccent)
                }
            }
            else -> {
                OutlinedButton(onClick = onReconnect) {
                    Text("Connect", color = DesktopForeground)
                }
            }
        }
        IconButton(onClick = onForget) {
            Icon(
                DesktopIcons.Actions.Delete,
                contentDescription = "Forget phone",
                tint = Color(0xFFFF6B63),
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

private fun connectOnAccent(): Color =
    if (DesktopAccent.luminance() > 0.45f) Color.Black else Color.White
