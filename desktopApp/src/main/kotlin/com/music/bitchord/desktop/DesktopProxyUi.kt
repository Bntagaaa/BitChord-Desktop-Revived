package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.music.bitchord.data.proxy.ProxyConfig
import com.music.bitchord.data.proxy.ProxyProtocol
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.cursor.OutlinedButton
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.screens.desktopTopScrollFade
import kotlinx.coroutines.launch

@Composable
internal fun DesktopProxySettingsPage(bottomScrollInset: androidx.compose.ui.unit.Dp) {
    val stored by DesktopProxySettings.config.collectAsState()
    var enabled by remember(stored) { mutableStateOf(stored.enabled) }
    var protocol by remember(stored) { mutableStateOf(stored.protocol) }
    var host by remember(stored) { mutableStateOf(stored.host) }
    var portText by remember(stored) { mutableStateOf(if (stored.port > 0) stored.port.toString() else "") }
    var username by remember(stored) { mutableStateOf(stored.username) }
    var password by remember(stored) { mutableStateOf(stored.password) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun draft() = ProxyConfig(
        enabled = enabled,
        protocol = protocol,
        host = host.trim(),
        port = portText.trim().toIntOrNull() ?: 0,
        username = username.trim(),
        password = password,
    )

    DesktopSettingsPageFrame {
        DesktopSettingsPageTitle(DesktopStrings["network", "Network"])
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().desktopTopScrollFade(listState),
            contentPadding = PaddingValues(bottom = 28.dp + bottomScrollInset),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                DesktopSettingsGroup(
                    title = DesktopStrings["proxy", "Proxy"],
                    footer = DesktopStrings[
                        "proxy_credentials_hint",
                        "Only fill username/password if the proxy requires authentication. Saved passwords are stored encrypted where a keyring is available.",
                    ],
                ) {
                    DesktopSettingsRow(
                        title = DesktopStrings["proxy_enable", "Use a proxy"],
                        subtitle = DesktopStrings[
                            "proxy_enable_subtitle",
                            "Route YouTube, addons, artwork, lyrics, and scrobbling through the proxy below. Fail-closed when misconfigured.",
                        ],
                        checked = enabled,
                        onClick = { enabled = !enabled },
                    )
                    DesktopSettingsDivider()
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(DesktopStrings["proxy_protocol", "Protocol"], style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        DesktopSettingsSegmentedControl(
                            ProxyProtocol.entries,
                            protocol,
                            { it.name },
                            { protocol = it; status = null },
                        )
                    }
                    DesktopSettingsDivider()
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DesktopDialogField(
                            value = host,
                            onValueChange = { host = it; status = null },
                            placeholder = DesktopStrings["proxy_host_hint", "proxy.example.com or 192.0.2.10"],
                            imeAction = ImeAction.Next,
                        )
                        DesktopDialogField(
                            value = portText,
                            onValueChange = { portText = it.filter(Char::isDigit).take(5); status = null },
                            placeholder = DesktopStrings["proxy_port_hint", "Port (e.g. 8080 or 1080)"],
                            imeAction = ImeAction.Next,
                        )
                        DesktopDialogField(
                            value = username,
                            onValueChange = { username = it; status = null },
                            placeholder = DesktopStrings["proxy_username", "Username (optional)"],
                            imeAction = ImeAction.Next,
                        )
                        DesktopDialogField(
                            value = password,
                            onValueChange = { password = it; status = null },
                            placeholder = DesktopStrings["proxy_password", "Password (optional)"],
                            imeAction = ImeAction.Done,
                        )
                    }
                    status?.let { (msg, ok) ->
                        Text(
                            msg,
                            color = if (ok) DesktopAccent else DesktopDestructive,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (testing) return@OutlinedButton
                                testing = true
                                status = null
                                scope.launch {
                                    DesktopProxySettings.testConnection(draft()).fold(
                                        onSuccess = { msg -> status = msg to true },
                                        onFailure = { err -> status = (err.message ?: "Connection failed") to false },
                                    )
                                    testing = false
                                }
                            },
                            enabled = !testing && host.isNotBlank() && portText.isNotBlank(),
                        ) {
                            Text(if (testing) "Testing…" else DesktopStrings["proxy_test", "Test connection"])
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                DesktopProxySettings.reset()
                                status = "Proxy reset." to true
                            },
                        ) {
                            Text(DesktopStrings["proxy_reset", "Reset"], color = DesktopSecondary)
                        }
                        OutlinedButton(
                            onClick = {
                                DesktopProxySettings.save(draft())
                                status = "Proxy settings saved." to true
                                DesktopToast.show("Proxy settings saved")
                            },
                        ) {
                            Text(DesktopStrings["proxy_save", "Save"])
                        }
                    }
                }
            }
            item(key = "network:servers") {
                var editingWebDav by remember { mutableStateOf(false) }
                var editingSmb by remember { mutableStateOf(false) }
                val webDavCfg by DesktopWebDavRepository.config.collectAsState()
                val smbPath by DesktopSmbRepository.sharePath.collectAsState()
                if (editingWebDav) {
                    DesktopModalPortal {
                        DesktopWebDavConfigDialog(onDismiss = { editingWebDav = false })
                    }
                }
                if (editingSmb) {
                    DesktopModalPortal {
                        DesktopSmbShareDialog(onDismiss = { editingSmb = false })
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Network music servers",
                    style = MaterialTheme.typography.labelLarge,
                    color = DesktopSecondary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                )
                DesktopSettingsGroup {
                    DesktopSettingsRow(
                        title = "WebDAV music library",
                        subtitle = if (webDavCfg.isConfigured) webDavCfg.url else "Stream and upload tracks via Nextcloud, ownCloud, or WebDAV",
                        icon = DesktopIcons.Settings.Globe,
                        value = if (webDavCfg.isConfigured) "Connected" else "Off",
                        onClick = { editingWebDav = true },
                    )
                    DesktopSettingsRow(
                        title = "SMB / NAS share",
                        subtitle = smbPath.ifBlank { "Add a mounted network share or UNC path (e.g. \\\\server\\Music)" },
                        icon = DesktopIcons.Settings.NetworkDrive,
                        value = if (smbPath.isNotBlank()) "Connected" else "Off",
                        onClick = { editingSmb = true },
                    )
                }
            }
        }
    }
}
