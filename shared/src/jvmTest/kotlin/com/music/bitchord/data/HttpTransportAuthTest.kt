package com.music.bitchord.data

import com.music.bitchord.data.webdav.WebDavAuth
import com.sun.net.httpserver.HttpServer
import okhttp3.Request
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class HttpTransportAuthTest {

    @Test
    fun `transportClient omits WebDAV credentials while client authenticates and shares pools`() {
        val lastAuth = AtomicReference<String?>(null)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            lastAuth.set(exchange.requestHeaders.getFirst("Authorization"))
            exchange.sendResponseHeaders(200, 2)
            exchange.responseBody.use { it.write("{}".toByteArray()) }
        }
        server.start()
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        WebDavAuth.update("127.0.0.1", "Basic dXNlcjpwYXNz")
        try {
            Http.transportClient
                .newCall(Request.Builder().url("$baseUrl/addon").build())
                .execute()
                .use { assertEquals(200, it.code) }
            assertNull(lastAuth.get(), "transportClient must not send WebDAV Authorization headers")

            Http.client
                .newCall(Request.Builder().url("$baseUrl/webdav").build())
                .execute()
                .use { assertEquals(200, it.code) }
            assertEquals("Basic dXNlcjpwYXNz", lastAuth.get())

            assertSame(Http.transportClient.dispatcher, Http.client.dispatcher)
            assertSame(Http.transportClient.connectionPool, Http.client.connectionPool)
        } finally {
            WebDavAuth.update(null, null)
            server.stop(0)
        }
    }
}
