package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.data.connect.CrossControlConnectionState
import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.audio_output_playing
import com.music.bitchord.sharedui.resources.audio_pipeline
import com.music.bitchord.sharedui.resources.cast
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.ThinSlider
import com.music.bitchord.ui.player.rememberAudioOutputGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal val DesktopAudioOutputButtonSize = 32.dp

@Composable
internal fun DesktopAudioOutputButton(
    onOpen: (Rect) -> Unit,
    iconSize: Dp = 18.dp,
    tint: Color = DesktopSecondary,
    interactive: Boolean = true,
) {
    val output = rememberAudioOutputGlyph(DesktopPlayerHost)
    val glyph: @Composable () -> Unit = {
        Icon(
            output.icon,
            if (interactive) DesktopStrings["audio_output", "Audio output"] else null,
            tint = tint,
            modifier = Modifier.size(output.sizeForAirPlay(iconSize).coerceAtMost(DesktopAudioOutputButtonSize)),
        )
    }
    if (interactive) {
        var anchor by remember { mutableStateOf<Rect?>(null) }
        DesktopToolbarButton(
            onClick = { anchor?.let(onOpen) },
            size = DesktopAudioOutputButtonSize,
            modifier = Modifier.onGloballyPositioned { anchor = it.boundsInRoot() },
            content = glyph,
        )
    } else {
        Box(Modifier.size(DesktopAudioOutputButtonSize), contentAlignment = Alignment.Center) { glyph() }
    }
}

@Composable
internal fun DesktopAudioOutputMenu(
    onDismiss: () -> Unit,
    anchor: Rect? = null,
    onOpenPipeline: (() -> Unit)? = null,
    onOpenCast: (() -> Unit)? = null,
) {
    if (LocalDesktopMenuPortal.current == null) return

    val cast by DesktopPlayerHost.castState.collectAsState()
    val mode by DesktopAudioOutputSettings.mode.collectAsState()
    val bitPerfect by DesktopAudioOutputSettings.bitPerfect.collectAsState()
    val activeOutput by DesktopAudioOutputSettings.activeState.collectAsState()
    val phoneConnect by PhoneConnectController.state.collectAsState()
    val hostState by DesktopConnectHost.state.collectAsState()
    val diagResult by CrossControlDiagnosticsManager.result.collectAsState()
    val openConnect = DesktopPlayerHost.onOpenConnect
    val pairedPhones = phoneConnect.devices.filter { it.paired }
    val remote by PhoneConnectController.remote.collectAsState()
    val remoteActive = remote.active
    val panelScope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        val stop = PhoneConnectController.discover()
        onDispose(stop)
    }

    LaunchedEffect(Unit) {
        CrossControlDiagnosticsManager.runDiagnostics(force = false)
    }

    DesktopMenuSurface(
        onDismiss = onDismiss,
        anchor = anchor,
        maxHeight = if (DesktopPlatform.isWindows) 520.dp else 460.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                DesktopStrings["audio_output", "Audio output"],
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DesktopForeground,
            )
            if (DesktopPlatform.isWindows) {
                Text(
                    activeOutput.shortSummary(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (activeOutput.isFallbackToShared) Color(0xFFFF9F0A) else DesktopSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AudioOutputSectionLabel("THIS DEVICE")
        if (DesktopPlatform.isWindows) {
            CompactOutputModeStrip(
                mode = mode,
                onSelect = { chosen ->
                    if (remoteActive) PhoneConnectController.selectLocalOutput()
                    DesktopAudioOutputSettings.selectMode(chosen)
                },
            )
            if (activeOutput.isFallbackToShared) {
                FallbackNoticeBanner(
                    reason = activeOutput.fallbackReason.orEmpty(),
                    compact = true,
                    onRetry = { DesktopAudioOutputSettings.requestRetry() },
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        if (DesktopPlatform.isWindows && mode == DesktopOutputMode.ASIO) {
            AsioDriverRows(
                page = false,
                onDismiss = onDismiss,
                onOpenPanel = { driverId ->
                    panelScope.launch(Dispatchers.IO) {
                        DesktopWindowsNativeAudio.openAsioPanel(driverId).onFailure { err ->
                            DesktopPlayerHost.showMessage(err.message ?: "Unable to open ASIO control panel")
                        }
                    }
                },
            )
        } else {
            AudioOutputDeviceRows(onDismiss)
        }
        if (DesktopPlatform.isWindows && mode.isExclusiveHardware) {
            AudioOutputMenuDivider()
            AudioOutputMenuRow(
                name = DesktopStrings["d_bit_perfect_mode", "Bit-perfect mode"],
                description = when {
                    !bitPerfect -> "EQ and effects allowed"
                    activeOutput.bitPerfectActive -> "Verified bit-perfect (exact rate, depth & unity gain)"
                    !activeOutput.bitPerfectIssue.isNullOrBlank() -> "DSP bypassed · ${activeOutput.bitPerfectIssue}"
                    else -> "DSP bypassed on hardware path"
                },
                icon = DesktopIcons.Audio.HighQuality,
                chosen = bitPerfect,
            ) {
                DesktopAudioOutputSettings.setBitPerfect(!bitPerfect)
            }
        }
        if (pairedPhones.isNotEmpty() || openConnect != null) {
            AudioOutputMenuDivider()
            AudioOutputSectionLabel("CROSS CONTROL")
        }
        pairedPhones.forEach { phone ->
            key(phone.id) {
                CrossControlDeviceMenuRow(
                    phone = phone,
                    controlsThisPc = hostState.connectedClients.any { it.receiverId == phone.id },
                    onConnect = { PhoneConnectController.connect(phone.id) },
                    onCancel = onDismiss,
                    onAlreadyConnected = onDismiss,
                )
            }
        }
        if (openConnect != null) {
            val fw = diagResult?.firewall
            val showFwTroubleshoot = fw != null &&
                (fw.outcome == FirewallOutcome.BLOCKED || fw.outcome == FirewallOutcome.POTENTIALLY_BLOCKED) &&
                hostState.connectedClients.isEmpty() &&
                !phoneConnect.connected
            if (showFwTroubleshoot || phoneConnect.error != null) {
                AudioOutputMenuRow(
                    name = "Troubleshoot Cross Control",
                    description = phoneConnect.error ?: fw?.summary.orEmpty(),
                    icon = DesktopIcons.Status.Error,
                    arrow = true,
                ) {
                    onDismiss()
                    openConnect()
                }
            }
            AudioOutputMenuRow(
                name = DesktopSettingsPage.CONNECT.title,
                icon = DesktopIcons.Audio.Phone,
                arrow = true,
            ) {
                onDismiss()
                openConnect()
            }
        }
        if (onOpenCast != null && cast.supported) {
            AudioOutputMenuRow(
                name = cast.connectedName ?: stringResource(Res.string.cast),
                icon = if (cast.connectedName != null) DesktopIcons.Audio.CastConnected else DesktopIcons.Audio.Cast,
                arrow = true,
            ) {
                onDismiss()
                onOpenCast()
            }
        }
        if (onOpenPipeline != null) {
            AudioOutputMenuDivider()
            AudioOutputVolume(locked = activeOutput.lockVolumeActive)
            AudioOutputMenuRow(
                name = stringResource(Res.string.audio_pipeline),
                icon = DesktopIcons.Audio.GraphicEq,
                arrow = true,
            ) {
                onDismiss()
                onOpenPipeline()
            }
        }
    }
}

@Composable
internal fun DesktopAudioOutputPage(onBack: () -> Unit) {
    val scroll = rememberScrollState()
    val mode by DesktopAudioOutputSettings.mode.collectAsState()
    val bitPerfect by DesktopAudioOutputSettings.bitPerfect.collectAsState()
    val lockVolume by DesktopAudioOutputSettings.lockVolume.collectAsState()
    val activeOutput by DesktopAudioOutputSettings.activeState.collectAsState()
    val panelScope = rememberCoroutineScope()

    DesktopSettingsPageFrame {
        DesktopSettingsPageTitle(DesktopSettingsPage.AUDIO_OUTPUT.title)
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (DesktopPlatform.isWindows) {
                DesktopSettingsGroup {
                    DesktopSettingsControl(
                        title = DesktopStrings["d_output_mode", "Output mode"],
                        subtitle = when (mode) {
                            DesktopOutputMode.SHARED -> "Routes through the Windows mixer so other apps remain audible."
                            DesktopOutputMode.WASAPI_EXCLUSIVE -> "Direct exclusive DAC access. Bypasses Windows mixer and mutes other apps."
                            DesktopOutputMode.ASIO -> "Direct Steinberg ASIO hardware driver path with dedicated low-latency buffers."
                        },
                        icon = DesktopIcons.Audio.HighQuality,
                    ) {
                        DesktopSettingsSegmentedControl(
                            options = DesktopOutputMode.entries,
                            selected = mode,
                            label = { it.displayName() },
                            onSelect = { chosen ->
                                if (PhoneConnectController.remote.value.active) {
                                    PhoneConnectController.selectLocalOutput()
                                }
                                DesktopAudioOutputSettings.selectMode(chosen)
                            },
                        )
                    }
                }

                DesktopSettingsGroup {
                    val activeSubtitle = buildString {
                        append(activeOutput.shortSummary())
                        if (activeOutput.isHardwareOpen && activeOutput.bufferMs > 0) {
                            append(" · ${activeOutput.bufferMs} ms DAC")
                            if (activeOutput.ringMs > 0) append(" / ${activeOutput.ringMs} ms ring")
                        }
                        if (activeOutput.effectiveMode.isExclusiveHardware &&
                            !activeOutput.bitPerfectActive &&
                            !activeOutput.bitPerfectIssue.isNullOrBlank()
                        ) {
                            append(" · ${activeOutput.bitPerfectIssue}")
                        }
                    }
                    DesktopSettingsRow(
                        title = "Active output",
                        subtitle = activeSubtitle,
                        icon = DesktopIcons.Audio.GraphicEq,
                        value = activeOutput.deviceName.takeIf { it.isNotBlank() },
                    )
                    if (activeOutput.isFallbackToShared) {
                        DesktopSettingsDivider(insetForIcon = true)
                        FallbackNoticeBanner(
                            reason = activeOutput.fallbackReason.orEmpty(),
                            compact = false,
                            onRetry = { DesktopAudioOutputSettings.requestRetry() },
                        )
                    }
                }
            }

            DesktopSettingsGroup {
                if (DesktopPlatform.isWindows && mode == DesktopOutputMode.ASIO) {
                    AsioDriverRows(
                        page = true,
                        onDismiss = {},
                        onOpenPanel = { driverId ->
                            panelScope.launch(Dispatchers.IO) {
                                DesktopWindowsNativeAudio.openAsioPanel(driverId).onFailure { err ->
                                    DesktopPlayerHost.showMessage(err.message ?: "Unable to open ASIO control panel")
                                }
                            }
                        },
                    )
                } else {
                    AudioOutputDeviceRows(onBack, page = true)
                }
            }

            if (DesktopPlatform.isWindows) {
                DesktopSettingsGroup {
                    DesktopSettingsRow(
                        title = DesktopStrings["d_bit_perfect_mode", "Bit-perfect mode"],
                        subtitle = when {
                            activeOutput.bitPerfectActive ->
                                "Verified bit-perfect — exact sample rate, channels, bit depth, and unity gain with all DSP bypassed."
                            bitPerfect && activeOutput.effectiveMode.isExclusiveHardware && !activeOutput.bitPerfectIssue.isNullOrBlank() ->
                                "DSP bypassed, but not bit-perfect: ${activeOutput.bitPerfectIssue}."
                            else ->
                                "Bypass all DSP, transitions, and resampling effects whenever hardware matches source format at unity gain."
                        },
                        icon = DesktopIcons.Audio.HighQuality,
                        checked = bitPerfect,
                        onClick = { DesktopAudioOutputSettings.setBitPerfect(!bitPerfect) },
                    )
                    DesktopSettingsDivider(insetForIcon = true)
                    DesktopSettingsRow(
                        title = DesktopStrings["d_lock_exclusive_volume", "Lock volume at 100%"],
                        subtitle = if (activeOutput.lockVolumeActive) {
                            "Active — outputting unity 100% digital gain. Control loudness on your DAC or amplifier."
                        } else {
                            "Bypass app volume attenuation in WASAPI Exclusive and ASIO modes for unscaled bit-perfect output."
                        },
                        icon = DesktopIcons.Settings.Lock,
                        checked = lockVolume,
                        onClick = { DesktopAudioOutputSettings.setLockVolume(!lockVolume) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactOutputModeStrip(
    mode: DesktopOutputMode,
    onSelect: (DesktopOutputMode) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(DesktopForeground.copy(alpha = 0.06f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        DesktopOutputMode.entries.forEach { entry ->
            val selected = entry == mode
            val label = when (entry) {
                DesktopOutputMode.SHARED -> "Shared"
                DesktopOutputMode.WASAPI_EXCLUSIVE -> "Exclusive"
                DesktopOutputMode.ASIO -> "ASIO"
            }
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (selected) DesktopForeground.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { if (!selected) onSelect(entry) }
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) DesktopForeground else DesktopSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FallbackNoticeBanner(
    reason: String,
    compact: Boolean,
    onRetry: () -> Unit,
) {
    val warningColor = Color(0xFFFF9F0A)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (compact) 12.dp else 16.dp,
                vertical = if (compact) 4.dp else 10.dp,
            )
            .clip(RoundedCornerShape(10.dp))
            .background(warningColor.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            DesktopIcons.Status.Error,
            contentDescription = null,
            tint = warningColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Using Shared fallback",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = DesktopForeground,
            )
            if (reason.isNotBlank()) {
                Text(
                    reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                    maxLines = if (compact) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TextButton(onClick = onRetry) {
            Text("Retry", color = warningColor, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AsioDriverRows(
    page: Boolean,
    onDismiss: () -> Unit,
    onOpenPanel: (String) -> Unit,
) {
    val selected by DesktopAudioOutputSettings.asioDevice.collectAsState()
    val activeOutput by DesktopAudioOutputSettings.activeState.collectAsState()
    val changes by DesktopAudioDevices.changes.collectAsState()
    val drivers = remember(changes) { DesktopAudioDevices.asioDrivers() }
    val remote by PhoneConnectController.remote.collectAsState()
    val remoteActive = remote.active

    if (drivers.isEmpty()) {
        AudioOutputDeviceRow(
            page = page,
            divider = false,
            name = "No ASIO drivers found",
            description = "Install your DAC's ASIO driver or switch to WASAPI Exclusive",
            icon = DesktopIcons.Status.Info,
            chosen = false,
            onClick = {},
        )
        return
    }

    val effectiveSelectedId = selected
        .takeIf { it.isNotBlank() }
        ?.let { id -> drivers.firstOrNull { it.id.equals(id, ignoreCase = true) }?.id }
        ?: activeOutput.deviceId
            .takeIf { activeOutput.effectiveMode == DesktopOutputMode.ASIO && it.isNotBlank() }
            ?.let { id -> drivers.firstOrNull { it.id.equals(id, ignoreCase = true) }?.id }
        ?: drivers.first().id

    drivers.forEachIndexed { index, driver ->
        val chosen = !remoteActive && driver.id.equals(effectiveSelectedId, ignoreCase = true)
        key(driver.id) {
            AudioOutputDeviceRow(
                page = page,
                divider = index > 0,
                name = driver.name,
                description = if (chosen) stringResource(Res.string.audio_output_playing) else driver.id.removePrefix("asio:"),
                icon = DesktopIcons.Audio.Usb,
                chosen = chosen,
            ) {
                if (remoteActive) PhoneConnectController.selectLocalOutput()
                DesktopAudioOutputSettings.selectAsioDevice(driver.id, driver.name)
                if (!page) onDismiss()
            }
        }
    }

    if (page) DesktopSettingsDivider(insetForIcon = true) else AudioOutputMenuDivider()
    val panelTarget = effectiveSelectedId
    val panelTitle = DesktopStrings["asio_control_panel", "Open ASIO control panel"]
    if (page) {
        DesktopSettingsRow(
            title = panelTitle,
            subtitle = "Configure buffer size and sample rate in the vendor driver window",
            icon = DesktopIcons.Settings.Sliders,
            onClick = { onOpenPanel(panelTarget) },
        )
    } else {
        AudioOutputMenuRow(
            name = panelTitle,
            icon = DesktopIcons.Settings.Sliders,
            arrow = true,
        ) {
            onDismiss()
            onOpenPanel(panelTarget)
        }
    }
}

@Composable
private fun AudioOutputDeviceRows(onDismiss: () -> Unit, page: Boolean = false) {
    val selected by DesktopAudioDevices.selected.collectAsState()
    val changes by DesktopAudioDevices.changes.collectAsState()
    val remote by PhoneConnectController.remote.collectAsState()
    val remoteActive = remote.active
    val devices = remember(changes) { DesktopAudioDevices.available() }
    var showAdvanced by remember { mutableStateOf(false) }
    val advanced = devices.count(DesktopAudioDevices::isAdvancedDevice)

    val systemChosen = !remoteActive && selected == DesktopAudioDevices.SYSTEM_DEFAULT
    AudioOutputDeviceRow(
        page, false,
        DesktopStrings["d_system_default", "System default"],
        if (systemChosen) stringResource(Res.string.audio_output_playing) else "",
        DesktopIcons.Audio.Speaker,
        systemChosen,
    ) {
        if (remoteActive) PhoneConnectController.selectLocalOutput()
        DesktopAudioDevices.select(DesktopAudioDevices.SYSTEM_DEFAULT)
        if (!page) onDismiss()
    }
    devices.forEach { device ->
        if (showAdvanced || device.id == selected || !DesktopAudioDevices.isAdvancedDevice(device)) {
            key(device.id) {
                val chosen = !remoteActive && device.id == selected
                AudioOutputDeviceRow(
                    page, true,
                    name = device.name,
                    description = if (chosen) stringResource(Res.string.audio_output_playing) else device.description,
                    icon = audioOutputIcon(device.name),
                    chosen = chosen,
                ) {
                    if (remoteActive) PhoneConnectController.selectLocalOutput()
                    DesktopAudioDevices.select(device.id)
                    if (!page) onDismiss()
                }
            }
        }
    }
    if (advanced > 0) {
        if (!page) AudioOutputMenuDivider()
        val label = if (showAdvanced) "Hide advanced audio devices" else "Show advanced audio devices ($advanced)"
        val icon = if (showAdvanced) DesktopIcons.Window.ExpandLess else DesktopIcons.Window.ExpandMore
        if (page) {
            DesktopSettingsDivider(insetForIcon = true)
            DesktopSettingsRow(label, icon = icon, onClick = { showAdvanced = !showAdvanced })
        } else AudioOutputMenuRow(name = label, icon = icon) { showAdvanced = !showAdvanced }
    }
}

@Composable
private fun AudioOutputDeviceRow(
    page: Boolean,
    divider: Boolean,
    name: String,
    description: String,
    icon: ImageVector,
    chosen: Boolean,
    onClick: () -> Unit,
) {
    if (page) {
        if (divider) DesktopSettingsDivider(insetForIcon = true)
        DesktopSettingsRow(name, description, icon, selected = chosen, onClick = onClick)
    } else {
        AudioOutputMenuRow(name, description = description, icon = icon, chosen = chosen, onClick = onClick)
    }
}

@Composable
private fun AudioOutputSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = DesktopSecondary,
        modifier = Modifier.padding(start = 18.dp, end = 16.dp, top = 4.dp, bottom = 3.dp),
    )
}

internal fun crossControlMenuStatusLabel(
    phone: PhoneConnectDevice,
    controlsThisPc: Boolean,
): String = when {
    controlsThisPc -> "Connected · Controlling this PC"
    phone.connected -> phone.connectionState.statusLabel()
    phone.connectionState.isInProgress || phone.connectionState == CrossControlConnectionState.FAILED ->
        phone.connectionState.statusLabel()
    phone.paired && phone.online -> "Paired · Online"
    else -> phone.connectionState.statusLabel()
}

@Composable
private fun CrossControlDeviceMenuRow(
    phone: PhoneConnectDevice,
    controlsThisPc: Boolean,
    onConnect: () -> Unit,
    onCancel: () -> Unit,
    onAlreadyConnected: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val selected = phone.connected
    val fill by animateColorAsState(
        targetValue = when {
            hovered && selected -> DesktopForeground.copy(alpha = 0.15f)
            hovered -> DesktopForeground.copy(alpha = 0.09f)
            selected -> DesktopForeground.copy(alpha = 0.085f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 170),
        label = "desktop-crosscontrol-hover",
    )
    val actionLabel = when (phone.connectionState) {
        CrossControlConnectionState.DISCONNECTED,
        CrossControlConnectionState.DISCOVERING -> if (controlsThisPc) "Play here" else "Connect"
        CrossControlConnectionState.CONNECTING,
        CrossControlConnectionState.AUTHENTICATING,
        CrossControlConnectionState.SYNCHRONIZING,
        CrossControlConnectionState.RECONNECTING -> "Connecting…"
        CrossControlConnectionState.FAILED -> "Retry"
        CrossControlConnectionState.CONNECTED -> null
    }
    val onRowAction = {
        when (phone.connectionState) {
            CrossControlConnectionState.DISCONNECTED,
            CrossControlConnectionState.DISCOVERING,
            CrossControlConnectionState.FAILED -> onConnect()
            CrossControlConnectionState.CONNECTING,
            CrossControlConnectionState.AUTHENTICATING,
            CrossControlConnectionState.SYNCHRONIZING,
            CrossControlConnectionState.RECONNECTING -> onCancel()
            CrossControlConnectionState.CONNECTED -> onAlreadyConnected()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(fill)
            .hoverable(interaction)
            .semantics { this.selected = selected }
            .clickable(interactionSource = interaction, indication = null, onClick = onRowAction)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(DesktopForeground.copy(alpha = if (selected) 0.15f else 0.075f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(DesktopIcons.Audio.Phone, null, tint = DesktopForeground.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                phone.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = DesktopForeground,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                crossControlMenuStatusLabel(phone, controlsThisPc),
                color = if (phone.connectionState == CrossControlConnectionState.FAILED) {
                    Color(0xFFFF6B63)
                } else if (selected) {
                    DesktopAccent
                } else {
                    DesktopSecondary
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (selected) {
            Icon(BitChordIcons.Check, null, tint = DesktopForeground, modifier = Modifier.size(18.dp))
        } else if (actionLabel != null) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DesktopForeground.copy(alpha = 0.10f))
                    .clickable(onClick = onRowAction)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopForeground,
                )
            }
        }
    }
}

@Composable
private fun AudioOutputMenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        color = DesktopCardEdge,
        thickness = 0.5.dp,
    )
}

@Composable
private fun AudioOutputVolume(locked: Boolean = false) {
    val volume = DesktopPlayerHost.volume
    val systemLevel by volume.level.collectAsState()
    var level by remember(volume, locked) { mutableFloatStateOf(if (locked) 1f else systemLevel) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(systemLevel, dragging, locked) {
        if (locked) level = 1f
        else if (!dragging) level = systemLevel
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp)
                .heightIn(min = 40.dp)
                .alpha(if (locked) 0.55f else 1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (locked) DesktopIcons.Settings.Lock else if (level > 0f) DesktopIcons.Audio.VolumeUp else DesktopIcons.Audio.VolumeOff,
                contentDescription = null,
                tint = DesktopSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(12.dp))
            ThinSlider(
                value = level,
                onValueChange = {
                    if (!locked) {
                        dragging = true
                        level = it
                        volume.set(it)
                    }
                },
                onValueChangeFinished = { dragging = false },
                idleHeight = 4.dp,
                activeHeight = 7.dp,
                modifier = Modifier.weight(1f),
            )
        }
        if (locked) {
            Text(
                "Locked at 100% (Bit-perfect unity gain)",
                color = DesktopSecondary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(start = 48.dp, end = 16.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun AudioOutputMenuRow(
    name: String,
    description: String = "",
    icon: ImageVector,
    chosen: Boolean? = null,
    arrow: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val selected = chosen == true
    val fill by animateColorAsState(
        targetValue = when {
            hovered && selected -> DesktopForeground.copy(alpha = 0.15f)
            hovered -> DesktopForeground.copy(alpha = 0.09f)
            selected -> DesktopForeground.copy(alpha = 0.085f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 170),
        label = "desktop-audio-output-hover",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(fill)
            .hoverable(interaction)
            .semantics { if (chosen != null) this.selected = chosen }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .heightIn(min = 46.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(DesktopForeground.copy(alpha = if (selected) 0.15f else 0.075f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = DesktopForeground.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = DesktopForeground,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (description.isNotBlank()) {
                Text(
                    description,
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(BitChordIcons.Check, null, tint = DesktopForeground, modifier = Modifier.size(18.dp))
        } else if (arrow) {
            Icon(DesktopIcons.Navigation.ChevronRight, null, tint = DesktopSecondary, modifier = Modifier.size(17.dp))
        }
    }
}

private fun audioOutputIcon(name: String): ImageVector {
    val n = name.lowercase()
    return when {
        "bluetooth" in n || "buds" in n || "airpods" in n -> DesktopIcons.Audio.Bluetooth
        "headphone" in n || "headset" in n || "earpods" in n -> DesktopIcons.Audio.Headphones
        "usb" in n || "dac" in n -> DesktopIcons.Audio.Usb
        "hdmi" in n || "display" in n -> DesktopIcons.Audio.Tv
        else -> DesktopIcons.Audio.Speaker
    }
}
