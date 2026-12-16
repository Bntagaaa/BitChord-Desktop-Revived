package com.music.bitchord.playback.connect

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue

class ConnectCioListenerTest {
    @Test
    fun occupiedPortFallsBackToAnActualListener() {
        runBlocking {
            val engineFailures = ConcurrentLinkedQueue<Throwable>()
            val engineScope = CoroutineScope(
                SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, failure ->
                    engineFailures.add(failure)
                },
            )
            try {
                ServerSocket(0).use { occupied ->
                    val attemptedPorts = mutableListOf<Int>()
                    val (server, actualPort) = startConnectCio(occupied.localPort) { port ->
                        attemptedPorts.add(port)
                        engineScope.embeddedServer(
                            CIO, host = "127.0.0.1", port = port, watchPaths = emptyList(),
                        ) {}
                    }
                    try {
                        assertEquals(listOf(occupied.localPort, 0), attemptedPorts)
                        assertTrue(actualPort > 0 && actualPort != occupied.localPort)
                        Socket("127.0.0.1", actualPort).use { assertTrue(it.isConnected) }
                        assertTrue(engineFailures.all { it.isConnectBindFailure() })
                    } finally {
                        stopConnectCio(server)
                    }
                }
            } finally {
                engineScope.cancel()
            }
        }
    }
}
