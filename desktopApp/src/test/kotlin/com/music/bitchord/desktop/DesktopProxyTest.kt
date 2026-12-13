package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.proxy.ProxyConfig
import com.music.bitchord.data.proxy.ProxyMode
import com.music.bitchord.data.proxy.ProxyProtocol
import com.music.bitchord.data.proxy.ProxyRouter
import com.music.bitchord.data.proxy.SourceProxy
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopProxyTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @AfterTest
    fun resetRouter() {
        ProxyRouter.setGlobal(ProxyConfig())
        ProxyRouter.setSourceRoutes(emptyList())
    }

    @Test
    fun `legacy source config without proxy field defaults to INHERIT`() {
        val legacyJson = """
            [
              {"id":"addon-1","kind":"ADDON","label":"My Addon","baseUrl":"https://addon.example","enabled":true,"allowDownloads":true},
              {"id":"youtube","kind":"YOUTUBE","label":"","baseUrl":"","enabled":true,"allowDownloads":true}
            ]
        """.trimIndent()

        val decoded = json.decodeFromString<List<DesktopSourceConfig>>(legacyJson)

        assertEquals(2, decoded.size)
        assertEquals(SourceProxy(), decoded[0].proxy)
        assertEquals(ProxyMode.INHERIT, decoded[0].proxy.mode)
        assertNull(decoded[0].proxy.customConfig())
    }

    @Test
    fun `source config with DIRECT and CUSTOM proxies round-trips cleanly`() {
        val configs = listOf(
            DesktopSourceConfig(
                id = "addon-direct",
                kind = DesktopSourceKind.ADDON,
                label = "Direct Addon",
                baseUrl = "https://direct.example",
                proxy = SourceProxy(mode = ProxyMode.DIRECT),
            ),
            DesktopSourceConfig(
                id = "addon-custom",
                kind = DesktopSourceKind.ADDON,
                label = "Custom Addon",
                baseUrl = "https://custom.example",
                proxy = SourceProxy(
                    mode = ProxyMode.CUSTOM,
                    protocol = ProxyProtocol.SOCKS5,
                    host = "127.0.0.1",
                    port = 1080,
                    username = "alice",
                    password = "secret",
                ),
            ),
        )

        val encoded = json.encodeToString(configs)
        val decoded = json.decodeFromString<List<DesktopSourceConfig>>(encoded)

        assertEquals(configs, decoded)
        assertEquals(ProxyMode.DIRECT, decoded[0].proxy.mode)
        val custom = decoded[1].proxy.customConfig()
        assertEquals(ProxyProtocol.SOCKS5, custom?.protocol)
        assertEquals(1080, custom?.port)
    }

    @Test
    fun `publishProxyRoutes honors per-source DIRECT, CUSTOM, INHERIT and remembered stream hosts`() {
        val global = ProxyConfig(enabled = true, protocol = ProxyProtocol.HTTP, host = "global.proxy.local", port = 8080)
        ProxyRouter.setGlobal(global)

        val configs = listOf(
            DesktopSourceConfig(
                id = "addon-inherit",
                kind = DesktopSourceKind.ADDON,
                baseUrl = "https://inherit.example",
                proxy = SourceProxy(mode = ProxyMode.INHERIT),
            ),
            DesktopSourceConfig(
                id = "addon-direct",
                kind = DesktopSourceKind.ADDON,
                baseUrl = "https://direct.example",
                proxy = SourceProxy(mode = ProxyMode.DIRECT),
            ),
            DesktopSourceConfig(
                id = "addon-custom",
                kind = DesktopSourceKind.ADDON,
                baseUrl = "https://custom.example",
                proxy = SourceProxy(
                    mode = ProxyMode.CUSTOM,
                    protocol = ProxyProtocol.SOCKS5,
                    host = "127.0.0.1",
                    port = 9050,
                ),
            ),
        )

        publishProxyRoutes(configs)
        ProxyRouter.rememberStreamHost("addon-custom", "https://cdn-flacs.example/track/123.flac")
        ProxyRouter.rememberStreamHost("addon-direct", "https://cdn-direct.example/track/456.flac")

        val inheritProxy = ProxyRouter.proxyFor(URI("https://inherit.example/manifest.json"))
        assertEquals(Proxy.Type.HTTP, inheritProxy.type())
        assertEquals("global.proxy.local", (inheritProxy.address() as InetSocketAddress).hostString)

        assertEquals(Proxy.NO_PROXY, ProxyRouter.proxyFor(URI("https://direct.example/manifest.json")))
        assertEquals(Proxy.NO_PROXY, ProxyRouter.proxyFor(URI("https://cdn-direct.example/track/456.flac")))

        val customProxy = ProxyRouter.proxyFor(URI("https://custom.example/stream/123"))
        assertEquals(Proxy.Type.SOCKS, customProxy.type())
        assertEquals(9050, (customProxy.address() as InetSocketAddress).port)

        val cdnCustomProxy = ProxyRouter.proxyFor(URI("https://cdn-flacs.example/track/123.flac"))
        assertEquals(Proxy.Type.SOCKS, cdnCustomProxy.type())
        assertEquals(9050, (cdnCustomProxy.address() as InetSocketAddress).port)
    }

    @Test
    fun `Http transportClient carries ProxyRouter and stays separate from WebDAV client`() {
        assertEquals(ProxyRouter.selector, Http.transportClient.proxySelector)
        assertEquals(ProxyRouter.selector, Http.imageClient.proxySelector)
        assertNotEquals(Http.client.interceptors.size, Http.transportClient.interceptors.size)
        assertTrue(Http.transportClient.interceptors.contains(ProxyRouter.failClosedInterceptor))
    }

    @Test
    fun `global proxy config JSON round-trip normalizes host and keeps enabled state`() {
        val raw = DesktopProxySettings.encodeConfig(
            ProxyConfig(
                enabled = true,
                protocol = ProxyProtocol.SOCKS5,
                host = " [::1] ",
                port = 1080,
                username = " user ",
                password = " pw ",
            ),
        )
        val decoded = DesktopProxySettings.decodeConfig(raw)
        assertEquals("::1", decoded?.host)
        assertEquals("user", decoded?.username)
        assertEquals(" pw ", decoded?.password)
        assertEquals(1080, decoded?.port)
    }
}
