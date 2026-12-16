package com.music.bitchord.playback.connect

import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.BindException

internal suspend fun startConnectCio(
    preferredPort: Int,
    create: (Int) -> EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>,
): Pair<EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>, Int> {
    suspend fun bind(port: Int): Pair<EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>, Int> {
        val server = create(port)
        try {
            server.startSuspend()
            val connector = server.engine.resolvedConnectors().single()
            check(connector.port > 0) { "Cross Control did not resolve its listening port" }
            return server to connector.port
        } catch (failure: Throwable) {
            try {
                stopConnectCio(server)
            } catch (cleanup: Exception) {
                if (cleanup !== failure) failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    return try {
        bind(preferredPort)
    } catch (failure: Exception) {
        // CIO may propagate a failed accept job as a cancellation with a bind cause.
        // A caller that actually canceled must never start another listener.
        currentCoroutineContext().ensureActive()
        if (preferredPort == 0 || !failure.isConnectBindFailure()) throw failure
        bind(0)
    }
}

internal fun Throwable.isConnectBindFailure(): Boolean =
    generateSequence(this) { it.cause }.take(8).any { it is BindException }

internal suspend fun stopConnectCio(
    server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>,
) = withContext(NonCancellable) {
    server.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 800)
}
