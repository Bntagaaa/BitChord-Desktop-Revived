package com.music.bitchord.ui.player

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FullArtworkBlurCacheTest {
    @Test
    fun concurrentConsumersSharePreparedArtwork() = runTest {
        val cache = FullArtworkBlurCache()
        val ready = CompletableDeferred<Unit>()
        val bitmap = ImageBitmap(1, 1)
        var preparations = 0
        val first = async {
            cache.prepare("cover-a") {
                preparations++
                ready.await()
                bitmap
            }
        }
        val second = async { cache.prepare("cover-a") { error("duplicate preparation") } }
        runCurrent()
        ready.complete(Unit)
        assertSame(bitmap, first.await())
        assertSame(bitmap, second.await())
        assertSame(bitmap, cache.prepare("cover-a") { error("cache miss") })
        val next = ImageBitmap(1, 1)
        assertSame(next, cache.prepare("cover-b") { next })
        assertEquals(1, preparations)
    }

    @Test
    fun cancellationHandsOffToRemainingConsumer() = runTest {
        val cache = FullArtworkBlurCache()
        val neverReady = CompletableDeferred<Unit>()
        val first = async { cache.prepare("cover") { neverReady.await(); error("unexpected completion") } }
        runCurrent()
        val next = ImageBitmap(1, 1)
        val second = async { cache.prepare("cover") { next } }
        runCurrent()
        first.cancelAndJoin()
        assertSame(next, second.await())
    }
}
