package com.music.bitchord.desktop

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.Options
import com.music.bitchord.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.Path.Companion.toOkioPath

/**
 * Serves covers cached by [DesktopOfflineArtwork] directly to Coil so the fullscreen
 * player and other AsyncImage surfaces render downloaded artwork offline even when
 * animated artwork is disabled.
 */
private class OfflineArtworkFetcher(
    private val url: String,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val bytes = withContext(Dispatchers.IO) { DesktopOfflineArtwork.read(url) } ?: return null
        val buffer = Buffer().write(bytes)
        return SourceFetchResult(
            source = ImageSource(buffer, options.fileSystem),
            mimeType = null,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val raw = data.toString()
            if (!raw.startsWith("http://") && !raw.startsWith("https://")) return null
            if (!DesktopOfflineArtwork.has(raw)) return null
            return OfflineArtworkFetcher(raw, options)
        }
    }
}

/**
 * Global Coil [ImageLoader] configuration for Desktop.
 *
 * Prevents native off-heap Skia memory ballooning by strictly capping the
 * in-memory bitmap cache and disabling weak references (which prevent GC from
 * reclaiming Skia image buffers under native memory pressure).
 *
 * Evicted bitmaps fall back to a 100 MiB local disk cache on SSD, ensuring
 * that re-visiting screens does not require network re-fetches.
 */
internal object DesktopImageLoader {
    const val MAX_MEMORY_CACHE_BYTES = 16L * 1024 * 1024 // 16 MiB
    const val MAX_DISK_CACHE_BYTES = 64L * 1024 * 1024    // 64 MiB

    fun install() {
        SingletonImageLoader.setSafe { context ->
            createImageLoader(context)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun createImageLoader(context: PlatformContext): ImageLoader {
        val cacheDir = DesktopMediaCache.directory.resolve("coil_cache")
        return ImageLoader.Builder(context)
            .fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(6))
            .decoderCoroutineContext(Dispatchers.Default.limitedParallelism(2))
            .components {
                add(OfflineArtworkFetcher.Factory())
                add(OkHttpNetworkFetcherFactory(callFactory = { Http.imageClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizeBytes(MAX_MEMORY_CACHE_BYTES)
                    .strongReferencesEnabled(true)
                    .weakReferencesEnabled(false)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.toOkioPath())
                    .maxSizeBytes(MAX_DISK_CACHE_BYTES)
                    .build()
            }
            .build()
    }

    fun trimMemory() {
        runCatching {
            SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache?.clear()
        }
    }
}
