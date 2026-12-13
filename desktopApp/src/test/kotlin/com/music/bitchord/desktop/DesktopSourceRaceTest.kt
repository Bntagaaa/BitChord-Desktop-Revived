package com.music.bitchord.desktop

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DesktopSourceRaceTest {
    private val youtube = DesktopStream("youtube", DesktopStreamFormat(codec = "opus", kbps = 160))
    private val lossyAddon = DesktopStream("lossy", DesktopStreamFormat(codec = "aac", kbps = 320))
    private val losslessAddon = DesktopStream("lossless", DesktopStreamFormat(codec = "flac"))

    @Test
    fun `a fast lossy addon can start while another addon resolves lossless`() = runBlocking {
        withTimeout(5_000) {
            val slow = CompletableDeferred<DesktopStream?>()
            val live = DesktopSourceRegistry.raceLiveSources(
                youtube = { awaitCancellation() },
                substitutes = listOf({ lossyAddon }, { slow.await() }),
                preferLossless = true,
            )
            try {
                assertEquals(lossyAddon, live.stream)
                slow.complete(losslessAddon)
                assertEquals(losslessAddon, assertNotNull(live.pendingSubstitute).await())
            } finally {
                slow.cancel()
                live.pendingSubstitute?.cancel()
            }
        }
    }

    @Test
    fun `a lossy answer after YouTube does not end the lossless lookup`() = runBlocking {
        withTimeout(5_000) {
            val fast = CompletableDeferred<DesktopStream?>()
            val slow = CompletableDeferred<DesktopStream?>()
            val live = DesktopSourceRegistry.raceLiveSources(
                youtube = { youtube },
                substitutes = listOf({ fast.await() }, { slow.await() }),
                preferLossless = true,
            )
            try {
                assertEquals(youtube, live.stream)
                fast.complete(lossyAddon)
                slow.complete(losslessAddon)
                assertEquals(losslessAddon, assertNotNull(live.pendingSubstitute).await())
            } finally {
                fast.cancel()
                slow.cancel()
                live.pendingSubstitute?.cancel()
            }
        }
    }

    @Test
    fun `YouTube fallback keeps an upgrade handle after the sources miss`() = runBlocking {
        withTimeout(5_000) {
            val live = DesktopSourceRegistry.raceLiveSources(
                youtube = { youtube },
                substitutes = listOf({ null }),
                preferLossless = true,
            )
            assertEquals(youtube, live.stream)
            assertNull(assertNotNull(live.pendingSubstitute).await())
        }
    }
}
