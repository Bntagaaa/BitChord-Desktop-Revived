package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.proxy.ProxyConfig
import com.music.bitchord.data.proxy.ProxyMode
import com.music.bitchord.data.proxy.ProxyProtocol
import com.music.bitchord.data.proxy.ProxyTester
import com.music.bitchord.data.proxy.ProxyValidationError
import com.music.bitchord.data.proxy.SourceProxy
import com.music.bitchord.ui.cursor.TextButton
import kotlinx.coroutines.launch

@Composable
internal fun DesktopProxyDialog(
    initial: ProxyConfig,
    onDismiss: () -> Unit,
    onSave: (ProxyConfig) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var enabled by remember(initial) { mutableStateOf(initial.enabled) }
    var protocol by remember(initial) { mutableStateOf(initial.protocol) }
    var host by remember(initial) { mutableStateOf(initial.host) }
    var portText by remember(initial) { mutableStateOf(if (initial.port > 0) initial.port.toString() else "") }
    var username by remember(initial) { mutableStateOf(initial.username) }
    var password by remember(initial) { mutableStateOf(initial.password) }
    var testing by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val draft = ProxyConfig(
        enabled = enabled,
        protocol = protocol,
        host = host,
        port = portText.trim().toIntOrNull() ?: 0,
        username = username,
        password = password,
    ).normalized()

    val validation = draft.validationError(requireConfigured = enabled)
    val portError = if (enabled && portText.isNotBlank() && portText.trim().toIntOrNull() == null) {
        ProxyValidationError.PORT_INVALID
    } else {
        validation
    }
    val canSave = !testing && portError == null
    val canTest = canSave && enabled

    DesktopDialogFrame(onDismiss = { if (!testing) onDismiss() }, maxWidth = 440.dp) {
        DesktopDialogHeading(
            DesktopStrings["proxy", "Proxy"],
            DesktopStrings["proxy_subtitle", "Route network traffic through an HTTP or SOCKS5 proxy"],
        )
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 430.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    DesktopStrings["proxy_enable", "Use proxy"],
                    style = MaterialTheme.typography.bodyLarge,
                    color = DesktopForeground,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        testStatus = null
                    },
                    enabled = !testing,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = DesktopOnAccent,
                        checkedTrackColor = DesktopAccent,
                    ),
                )
            }
            ProxyEndpointInputs(
                protocol = protocol,
                onProtocol = { protocol = it; testStatus = null },
                host = host,
                onHost = { host = it; testStatus = null },
                portText = portText,
                onPortText = { portText = it.filter(Char::isDigit).take(5); testStatus = null },
                username = username,
                onUsername = { username = it; testStatus = null },
                password = password,
                onPassword = { password = it; testStatus = null },
                fieldsEnabled = !testing,
            )
            portError?.let { err ->
                DesktopDialogError(proxyValidationMessage(err))
            }
            testStatus?.let { (message, isError) ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) DesktopDestructive else DesktopAccent,
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 8.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {
                    testing = true
                    testStatus = null
                    scope.launch {
                        val result = ProxyTester.test(draft)
                        testing = false
                        testStatus = result.fold(
                            onSuccess = { DesktopStrings["proxy_test_ok", "Proxy connection succeeded"] to false },
                            onFailure = { (it.message ?: DesktopStrings["proxy_test_failed", "Proxy connection failed"]) to true },
                        )
                    }
                },
                enabled = canTest,
            ) {
                Text(
                    if (testing) DesktopStrings["proxy_testing", "Testing…"] else DesktopStrings["proxy_test", "Test"],
                    color = if (canTest) DesktopAccent else DesktopSecondary,
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDismiss, enabled = !testing) {
                Text(DesktopStrings["cancel", "Cancel"], color = DesktopSecondary)
            }
            TextButton(
                onClick = { onSave(draft) },
                enabled = canSave,
            ) {
                Text(
                    DesktopStrings["save", "Save"],
                    color = if (canSave) DesktopAccent else DesktopSecondary,
                )
            }
        }
    }
}

@Composable
internal fun DesktopSourceProxySection(
    value: SourceProxy,
    onChange: (SourceProxy) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var portText by remember(value.mode) {
        mutableStateOf(if (value.port > 0) value.port.toString() else "")
    }
    var testing by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    Column(modifier.fillMaxWidth()) {
        DesktopDialogSectionHeading(DesktopStrings["proxy", "Proxy"])
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProxyChoiceChip(
                label = DesktopStrings["proxy_inherit", "Inherit global"],
                selected = value.mode == ProxyMode.INHERIT,
                enabled = !testing,
                onClick = {
                    onChange(value.copy(mode = ProxyMode.INHERIT))
                    testStatus = null
                },
                modifier = Modifier.weight(1f),
            )
            ProxyChoiceChip(
                label = DesktopStrings["proxy_direct", "Direct"],
                selected = value.mode == ProxyMode.DIRECT,
                enabled = !testing,
                onClick = {
                    onChange(value.copy(mode = ProxyMode.DIRECT))
                    testStatus = null
                },
                modifier = Modifier.weight(1f),
            )
            ProxyChoiceChip(
                label = DesktopStrings["proxy_custom", "Custom"],
                selected = value.mode == ProxyMode.CUSTOM,
                enabled = !testing,
                onClick = {
                    onChange(value.copy(mode = ProxyMode.CUSTOM))
                    testStatus = null
                },
                modifier = Modifier.weight(1f),
            )
        }
        if (value.mode == ProxyMode.CUSTOM) {
            Spacer(Modifier.height(8.dp))
            ProxyEndpointInputs(
                protocol = value.protocol,
                onProtocol = {
                    onChange(value.copy(protocol = it))
                    testStatus = null
                },
                host = value.host,
                onHost = {
                    onChange(value.copy(host = it))
                    testStatus = null
                },
                portText = portText,
                onPortText = { next ->
                    val filtered = next.filter(Char::isDigit).take(5)
                    portText = filtered
                    onChange(value.copy(port = filtered.toIntOrNull() ?: 0))
                    testStatus = null
                },
                username = value.username,
                onUsername = {
                    onChange(value.copy(username = it))
                    testStatus = null
                },
                password = value.password,
                onPassword = {
                    onChange(value.copy(password = it))
                    testStatus = null
                },
                fieldsEnabled = !testing,
            )
            value.validationError()?.let { err ->
                DesktopDialogError(proxyValidationMessage(err))
            }
            val customConfig = value.customConfig()
            val canTest = !testing && customConfig != null && customConfig.validationError(requireConfigured = true) == null
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                testStatus?.let { (message, isError) ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) DesktopDestructive else DesktopAccent,
                        modifier = Modifier.weight(1f),
                    )
                } ?: Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        val cfg = customConfig ?: return@TextButton
                        testing = true
                        testStatus = null
                        scope.launch {
                            val result = ProxyTester.test(cfg)
                            testing = false
                            testStatus = result.fold(
                                onSuccess = { DesktopStrings["proxy_test_ok", "Proxy connection succeeded"] to false },
                                onFailure = { (it.message ?: DesktopStrings["proxy_test_failed", "Proxy connection failed"]) to true },
                            )
                        }
                    },
                    enabled = canTest,
                ) {
                    Text(
                        if (testing) DesktopStrings["proxy_testing", "Testing…"] else DesktopStrings["proxy_test", "Test proxy"],
                        color = if (canTest) DesktopAccent else DesktopSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProxyEndpointInputs(
    protocol: ProxyProtocol,
    onProtocol: (ProxyProtocol) -> Unit,
    host: String,
    onHost: (String) -> Unit,
    portText: String,
    onPortText: (String) -> Unit,
    username: String,
    onUsername: (String) -> Unit,
    password: String,
    onPassword: (String) -> Unit,
    fieldsEnabled: Boolean,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ProxyProtocol.entries.forEach { candidate ->
            val label = when (candidate) {
                ProxyProtocol.HTTP -> "HTTP"
                ProxyProtocol.HTTPS -> "HTTPS"
                ProxyProtocol.SOCKS5 -> "SOCKS5"
            }
            ProxyChoiceChip(
                label = label,
                selected = protocol == candidate,
                enabled = fieldsEnabled,
                onClick = { onProtocol(candidate) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (protocol == ProxyProtocol.HTTPS) {
        Text(
            DesktopStrings[
                "proxy_https_note",
                "OkHttp connects to HTTP proxies in plaintext; HTTPS selects HTTP proxy mode.",
            ],
            style = MaterialTheme.typography.bodySmall,
            color = DesktopSecondary,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DesktopDialogField(
            value = host,
            onValueChange = onHost,
            placeholder = DesktopStrings["proxy_host", "Host (e.g. 127.0.0.1)"],
            horizontalPadding = 0.dp,
            enabled = fieldsEnabled,
            imeAction = ImeAction.Next,
            modifier = Modifier.weight(2f),
        )
        DesktopDialogField(
            value = portText,
            onValueChange = onPortText,
            placeholder = DesktopStrings["proxy_port", "Port"],
            horizontalPadding = 0.dp,
            enabled = fieldsEnabled,
            imeAction = ImeAction.Next,
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DesktopDialogField(
            value = username,
            onValueChange = onUsername,
            placeholder = DesktopStrings["proxy_username", "Username (optional)"],
            horizontalPadding = 0.dp,
            enabled = fieldsEnabled,
            imeAction = ImeAction.Next,
            modifier = Modifier.weight(1f),
        )
        DesktopDialogField(
            value = password,
            onValueChange = onPassword,
            placeholder = DesktopStrings["proxy_password", "Password"],
            horizontalPadding = 0.dp,
            enabled = fieldsEnabled,
            isPassword = true,
            imeAction = ImeAction.Done,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ProxyChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) DesktopAccent.copy(alpha = 0.18f) else DesktopForeground.copy(alpha = 0.06f),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) DesktopAccent else DesktopSecondary,
        )
    }
}

private fun proxyValidationMessage(error: ProxyValidationError): String = when (error) {
    ProxyValidationError.HOST_REQUIRED -> DesktopStrings["proxy_host_required", "Enter a proxy host."]
    ProxyValidationError.HOST_INVALID -> DesktopStrings["proxy_host_invalid", "Enter a valid hostname or IP address."]
    ProxyValidationError.PORT_REQUIRED -> DesktopStrings["proxy_port_required", "Enter a proxy port."]
    ProxyValidationError.PORT_INVALID -> DesktopStrings["proxy_port_invalid", "Port must be between 1 and 65535."]
}
