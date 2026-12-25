package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.proxy.ProxyConfig
import com.music.bitchord.data.proxy.ProxyProtocol
import com.music.bitchord.data.proxy.ProxyRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Global proxy configuration persisted on desktop, keeping the password in [DesktopSecretStore]
 * when a platform keyring is available. Publishes immediately into [ProxyRouter] and evicts
 * pooled HTTP connections so changes take effect without restarting.
 */
internal object DesktopProxySettings {
    private val persistence = DesktopPersistence()

    private const val KEY_ENABLED = "proxy_enabled"
    private const val KEY_PROTOCOL = "proxy_protocol"
    private const val KEY_HOST = "proxy_host"
    private const val KEY_PORT = "proxy_port"
    private const val KEY_USERNAME = "proxy_username"
    private const val KEY_PASSWORD_FALLBACK = "proxy_password_fallback"

    private val SECRET_ATTRS = mapOf("application" to "bitchord", "credential" to "proxy_password")

    private val _config = MutableStateFlow(load())
    val config: StateFlow<ProxyConfig> = _config.asStateFlow()

    init {
        ProxyRouter.setGlobal(_config.value)
    }

    private fun load(): ProxyConfig {
        val enabled = persistence.boolean(KEY_ENABLED, false)
        val proto = runCatching {
            ProxyProtocol.valueOf(persistence.string(KEY_PROTOCOL, ProxyProtocol.HTTP.name))
        }.getOrDefault(ProxyProtocol.HTTP)
        val host = persistence.string(KEY_HOST, "")
        val port = persistence.string(KEY_PORT, "0").toIntOrNull() ?: 0
        val username = persistence.string(KEY_USERNAME, "")
        val password = DesktopSecretStore.lookup(SECRET_ATTRS)?.toString(Charsets.UTF_8)
            ?: persistence.string(KEY_PASSWORD_FALLBACK, "")
        return ProxyConfig(
            enabled = enabled,
            protocol = proto,
            host = host,
            port = port,
            username = username,
            password = password,
        )
    }

    fun save(updated: ProxyConfig) {
        persistence.saveBoolean(KEY_ENABLED, updated.enabled)
        persistence.saveString(KEY_PROTOCOL, updated.protocol.name)
        persistence.saveString(KEY_HOST, updated.host.trim())
        persistence.saveString(KEY_PORT, updated.port.toString())
        persistence.saveString(KEY_USERNAME, updated.username.trim())
        if (updated.password.isEmpty()) {
            DesktopSecretStore.remove(SECRET_ATTRS)
            persistence.saveString(KEY_PASSWORD_FALLBACK, "")
        } else {
            val stored = DesktopSecretStore.store(
                label = "BitChord — Proxy password",
                attributes = SECRET_ATTRS,
                secret = updated.password.toByteArray(Charsets.UTF_8),
            )
            persistence.saveString(KEY_PASSWORD_FALLBACK, if (stored) "" else updated.password)
        }
        _config.value = updated
        ProxyRouter.setGlobal(updated)
        Http.evictConnections()
    }

    fun reset() = save(ProxyConfig())

    suspend fun testConnection(candidate: ProxyConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedHost = candidate.host.trim()
            require(trimmedHost.isNotBlank()) { "Enter the proxy host." }
            require(candidate.port in 1..65535) { "Enter a port between 1 and 65535." }
            // First check TCP reachability directly to give a crisp diagnostic.
            Socket().use { socket ->
                socket.connect(InetSocketAddress(trimmedHost, candidate.port), 5_000)
            }
            val prev = _config.value
            try {
                ProxyRouter.setGlobal(candidate.copy(enabled = true, host = trimmedHost))
                Http.evictConnections()
                val req = Request.Builder().url("https://music.youtube.com/").head().build()
                Http.transportClient.newCall(req).execute().use { resp ->
                    when (resp.code) {
                        407 -> error("The proxy rejected the username or password.")
                        else -> "Connected (HTTP ${resp.code})."
                    }
                }
            } finally {
                ProxyRouter.setGlobal(prev)
                Http.evictConnections()
            }
        }
    }
}
