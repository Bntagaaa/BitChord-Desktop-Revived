package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.ArtworkHover
import com.music.bitchord.ui.components.ArtworkHoverMode

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.decodeToImageBitmap
import com.music.bitchord.desktop.runtime.SharedLoadCache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Decoded artwork with a byte budget, shared producers and application ownership.
 * Native bitmap retention and decode concurrency are separate from the JVM heap limit.
 */
internal object DesktopArtworkCache {

    /**
     * A thirty-second of the heap, within reason.
     *
     * Derived rather than fixed so the budget still makes sense against whatever `-Xmx` the
     * launcher was given, and clamped at both ends so a small heap still caches something and a
     * large one does not decide it may hold half a gigabyte of thumbnails.
     */
    internal val budgetBytes: Long =
        (Runtime.getRuntime().maxMemory() / 48).coerceIn(12L * 1024 * 1024, 16L * 1024 * 1024)

    private val artworkHttp by lazy {
        Http.imageClient.newBuilder()
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /** Four bytes a pixel, which is what every format here decodes to. */
    private val images = lazy {
        val owner = DesktopApplicationResources.owner
        owner.own("artwork") {
            SharedLoadCache<String, ImageBitmap>(owner.scope, budgetBytes,
                sizeOf = { it.width.toLong() * it.height.toLong() * 4L },
                maxConcurrentLoads = 12)
        }
    }

    /** Caps concurrent CPU-heavy Skia bitmap decodes so fast scrolling never starves UI frames. */
    private val decodePermits = Semaphore(2)

    val heldBytes: Long get() = if (images.isInitialized()) images.value.heldBytes else 0

    /** Synchronous cache lookup for frame-0 rendering without placeholder flicker. */
    fun peek(url: String?): ImageBitmap? {
        if (url.isNullOrBlank() || !images.isInitialized()) return null
        return images.value.peek(url)
    }

    /** Everything held, dropped — what the Storage settings' "Clear image cache" does. */
    fun clear() { if (images.isInitialized()) images.value.clear() }

    suspend fun load(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        return images.value.load(url) {
            // Local file:// artwork URIs cannot go through OkHttp.
            if (url.startsWith("file:")) {
                return@load try {
                    val path = Path.of(URI(url))
                    if (!Files.isRegularFile(path)) return@load null
                    val bytes = withContext(Dispatchers.IO) { Files.readAllBytes(path) }
                    currentCoroutineContext().ensureActive()
                    decodePermits.withPermit {
                        withContext(Dispatchers.Default) {
                            currentCoroutineContext().ensureActive()
                            bytes.decodeToImageBitmap()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
            // Prefer the persistent offline cover cache so downloaded tracks & playlists
            // render instantly without waiting on network retries.
            val cachedBytes = withContext(Dispatchers.IO) { DesktopOfflineArtwork.read(url) }
            if (cachedBytes != null) {
                val cached = try {
                    currentCoroutineContext().ensureActive()
                    decodePermits.withPermit {
                        withContext(Dispatchers.Default) {
                            currentCoroutineContext().ensureActive()
                            cachedBytes.decodeToImageBitmap()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (cached != null) return@load cached
            }
            var loaded: ImageBitmap? = null
            for (attempt in 0 until ARTWORK_ATTEMPTS) {
                if (attempt > 0) delay(ARTWORK_RETRY_BASE_MS * attempt)
                loaded = try {
                    val bytes = fetchBytesCancellable(url)
                    if (bytes != null) {
                        currentCoroutineContext().ensureActive()
                        decodePermits.withPermit {
                            withContext(Dispatchers.Default) {
                                currentCoroutineContext().ensureActive()
                                bytes.decodeToImageBitmap()
                            }
                        }
                    } else null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (loaded != null) break
            }
            loaded
        }
    }

    private suspend fun fetchBytesCancellable(url: String): ByteArray? =
        suspendCancellableCoroutine { cont ->
            val call = artworkHttp.newCall(Request.Builder().url(url).build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        if (!res.isSuccessful) {
                            if (cont.isActive) cont.resume(null)
                            return
                        }
                        try {
                            val bytes = res.body?.bytes()
                            if (cont.isActive) cont.resume(bytes)
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                    }
                }
            })
        }

    private const val ARTWORK_ATTEMPTS = 3
    private const val ARTWORK_RETRY_BASE_MS = 400L
}

/** Artwork, fetched at the size the surface drawing it actually needs. */
@Composable
fun DesktopArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    contentDescription: String? = null,
    px: Int? = null,
    hoverMode: ArtworkHoverMode? = null,
    hovered: Boolean? = null,
    isPlaying: Boolean = false,
) {
    val sized = if (px != null) url.artworkAt(px) else url
    var attempt by remember(sized, url) { mutableIntStateOf(0) }
    var bitmap by remember(sized, url) {
        mutableStateOf(DesktopArtworkCache.peek(sized) ?: DesktopArtworkCache.peek(url))
    }

    LaunchedEffect(sized, url, attempt) {
        if (bitmap != null) return@LaunchedEffect
        val target = if (attempt >= ARTWORK_UI_RETRIES && !url.isNullOrBlank() && url != sized) url else sized
        if (target.isNullOrBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        // Short settle delay avoids starting network fetches for rows that only fly past
        // during a fast wheel scroll.
        if (attempt == 0) delay(ARTWORK_SCROLL_SETTLE_MS)
        val loaded = withContext(Dispatchers.IO) {
            DesktopArtworkCache.load(target)
        }
        if (loaded != null) {
            bitmap = loaded
        } else if (attempt < ARTWORK_UI_RETRIES) {
            delay(ARTWORK_UI_RETRY_DELAYS_MS[attempt])
            attempt++
        }
    }

    val loadedBitmap = bitmap
    val painter = remember(loadedBitmap) { loadedBitmap?.let(::BitmapPainter) }

    if (hoverMode == null) {
        if (painter == null) {
            Box(modifier.background(Color(0xFF2B2B35)))
        } else {
            Image(
                painter = painter,
                contentDescription = contentDescription,
                contentScale = contentScale,
                alignment = alignment,
                modifier = modifier,
            )
        }
    } else {
        ArtworkHover(
            modifier = modifier,
            shape = RectangleShape,
            mode = hoverMode,
            hovered = hovered,
            isPlaying = isPlaying,
        ) {
            if (painter == null) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2B2B35)))
            } else {
                Image(
                    painter = painter,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    alignment = alignment,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

private const val ARTWORK_SCROLL_SETTLE_MS = 24L
private const val ARTWORK_UI_RETRIES = 3
private val ARTWORK_UI_RETRY_DELAYS_MS = longArrayOf(800L, 2_000L, 4_000L)
