package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.proxy.ProxyConfig
import com.music.bitchord.data.proxy.ProxyProtocol
import com.music.bitchord.data.proxy.ProxyRouter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Persists the app-wide proxy endpoint and publishes it to [ProxyRouter].
 *
 * Credentials travel alongside [ProxyConfig]; Windows seals the serialized blob
 * with DPAPI via [DesktopWindowsCrypto], and backup export excludes the key.
 */
internal object DesktopProxySettings {
    internal const val KEY_GLOBAL_PROXY = "proxy_global_config_v1"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _globalProxy = MutableStateFlow(loadFromPersistence())
    val globalProxy: StateFlow<ProxyConfig> = _globalProxy.asStateFlow()

    fun init() {
        val loaded = loadFromPersistence()
        _globalProxy.value = loaded
        ProxyRouter.setGlobal(loaded)
    }

    fun update(config: ProxyConfig) {
        val normalized = config.normalized()
        saveToPersistence(normalized)
        _globalProxy.value = normalized
        if (ProxyRouter.setGlobal(normalized)) {
            Http.evictConnections()
        }
    }

    fun reloadFromPersistence() {
        val loaded = loadFromPersistence()
        _globalProxy.value = loaded
        if (ProxyRouter.setGlobal(loaded)) {
            Http.evictConnections()
        }
    }

    fun summary(config: ProxyConfig = _globalProxy.value): String = when {
        !config.enabled -> DesktopStrings["proxy_status_off", "Off"]
        config.host.isBlank() || config.port <= 0 -> DesktopStrings["proxy_status_invalid", "Enabled (incomplete)"]
        else -> "${protocolLabel(config.protocol)} · ${config.host}:${config.port}"
    }

    fun protocolLabel(protocol: ProxyProtocol): String = when (protocol) {
        ProxyProtocol.HTTP -> "HTTP"
        ProxyProtocol.HTTPS -> "HTTPS (TLS unsupported — connects as HTTP)"
        ProxyProtocol.SOCKS5 -> "SOCKS5"
    }

    internal fun encodeConfig(config: ProxyConfig): String = json.encodeToString(config.normalized())

    internal fun decodeConfig(raw: String): ProxyConfig? =
        runCatching { json.decodeFromString<ProxyConfig>(raw).normalized() }.getOrNull()

    private fun loadFromPersistence(): ProxyConfig {
        val stored = DesktopPersistence().string(KEY_GLOBAL_PROXY).trim()
        if (stored.isBlank()) return ProxyConfig()
        val rawJson = if (stored.startsWith("dpapi:")) {
            val encoded = stored.removePrefix("dpapi:")
            runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
                ?.let(DesktopWindowsCrypto::unprotect)
                ?.toString(StandardCharsets.UTF_8)
                ?: return ProxyConfig()
        } else {
            stored
        }
        return decodeConfig(rawJson) ?: ProxyConfig()
    }

    private fun saveToPersistence(config: ProxyConfig) {
        val rawJson = encodeConfig(config)
        val payload = if (DesktopPlatform.isWindows) {
            val sealed = DesktopWindowsCrypto.protect(rawJson.toByteArray(StandardCharsets.UTF_8))
                ?: error("Windows could not protect the global proxy configuration")
            "dpapi:" + Base64.getEncoder().encodeToString(sealed)
        } else {
            rawJson
        }
        DesktopPersistence().saveString(KEY_GLOBAL_PROXY, payload)
    }
}
