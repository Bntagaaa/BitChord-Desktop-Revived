package com.music.bitchord.data.connect

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** A missing pause receipt leaves the returning output silent. */
suspend fun confirmHandoff(pauseAndFlush: suspend () -> Unit, close: suspend () -> Unit): Boolean =
    try {
        val paused = withTimeoutOrNull(2_000L) {
            pauseAndFlush()
            true
        } ?: false
        if (paused) {
            withTimeoutOrNull(500L) { runCatching { close() } }
        }
        paused
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

/** A broken write invalidates the socket immediately. Caller cancellation belongs to the route lifecycle. */
suspend fun sendOnSession(send: suspend () -> Unit, onFailure: (Exception) -> Unit) {
    try {
        send()
    } catch (error: Exception) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        onFailure(error)
    }
}
