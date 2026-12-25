package com.music.bitchord.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import com.music.bitchord.data.Http
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.Request
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import kotlin.math.min
import kotlin.math.roundToInt

/** Pre-decoded, downsampled, ink-converted signature with precomputed opaque bounds (zero UI readback). */
internal data class ResolvedSignature(
    val bitmap: ImageBitmap,
    val bounds: OpaqueBounds,
)

/**
 * User-configured artist-signature service settings.
 *
 * Empty URL or disabled toggle means zero network requests.
 */
internal object DesktopSignatureSettings {

    const val KEY = "artist_signature_api"
    const val KEY_ENABLED = "artist_signatures_enabled"

    private val persistence = DesktopPersistence()
    private val _url = MutableStateFlow(signatureEndpoint(persistence.string(KEY, "")))
    private val _enabled = MutableStateFlow(persistence.boolean(KEY_ENABLED, true))

    val url: StateFlow<String> = _url
    val enabled: StateFlow<Boolean> = _enabled

    fun setUrl(value: String) {
        val endpoint = signatureEndpoint(value)
        persistence.saveString(KEY, endpoint)
        _url.value = endpoint
        DesktopArtistSignatures.clear()
    }

    fun setEnabled(value: Boolean) {
        persistence.saveBoolean(KEY_ENABLED, value)
        _enabled.value = value
        DesktopArtistSignatures.clear()
    }
}

/** First HTTP(S) address in whatever was pasted, or blank. */
internal fun signatureEndpoint(raw: String): String =
    SIGNATURE_URL.find(raw)?.value?.trimEnd('/', '.', ',', ';', ':').orEmpty()

private val SIGNATURE_URL = Regex("""https?://[^\s<>"'\\]+""")

/**
 * Builds the request URL matching BitChord Original (`GET base/v1/signatures?artist=<name>`),
 * while still honoring explicit `{artist}` templates.
 */
internal fun signatureRequestUrl(endpoint: String, encodedName: String): String {
    val path = endpoint.substringAfter("://", "").substringBefore('?').trimEnd('/')
    return when {
        endpoint.contains("{artist}") -> endpoint.replace("{artist}", encodedName)
        path.contains('/').not() -> "${endpoint.trimEnd('/')}/v1/signatures?artist=$encodedName"
        else -> endpoint + (if (endpoint.contains('?')) "&" else "?") + "artist=$encodedName"
    }
}

/**
 * Handwritten signature repository using shared OkHttp [Http.client] (Proxy-aware),
 * in-flight request coalescing, off-thread downsampling, SignatureInk white-paper removal,
 * and precomputed [OpaqueBounds].
 */
internal object DesktopArtistSignatures {

    private const val USER_AGENT = "BitChord-Desktop/1.11.1"
    private const val CACHE_SIZE = 64
    private const val MAX_WIDTH = 640
    private const val MAX_HEIGHT = 320
    private const val PAPER_LUMINANCE = 0.92f
    private const val SCAN_WHITE_FRACTION = 0.55f

    private class Entry(val signature: ResolvedSignature?, val time: Long = System.currentTimeMillis()) {
        fun reusable(): Boolean = signature != null || System.currentTimeMillis() - time < 60_000L
    }

    private val cache = object : LinkedHashMap<String, Entry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) = size > CACHE_SIZE
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<ResolvedSignature?>>()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun clear() {
        synchronized(cache) { cache.clear() }
        inFlight.clear()
    }

    /** Fast synchronous cache lookup — safe during composition, never blocks or hits network. */
    fun cached(artistName: String): ResolvedSignature? {
        if (!DesktopSignatureSettings.enabled.value || DesktopSignatureSettings.url.value.isBlank()) return null
        val key = canonicalAppleArtistName(artistName).key()
        if (key.isEmpty()) return null
        return synchronized(cache) { cache[key] }?.takeIf { it.reusable() }?.signature
    }

    /** Coalesced async lookup returning bitmap + precomputed opaque bounds, or null. */
    suspend fun resolveFor(artistName: String): ResolvedSignature? {
        if (!DesktopSignatureSettings.enabled.value) return null
        val endpoint = DesktopSignatureSettings.url.value
        val name = canonicalAppleArtistName(artistName)
        val key = name.key()
        if (endpoint.isBlank() || key.isEmpty()) return null

        synchronized(cache) { cache[key] }?.takeIf { it.reusable() }?.let { return it.signature }

        // Coalesce concurrent requests from Banner + Logo + Footer for the same artist.
        val mine = CompletableDeferred<ResolvedSignature?>()
        val existing = inFlight.putIfAbsent(key, mine)
        if (existing != null) return existing.await()

        return try {
            val resolved = withContext(Dispatchers.IO) {
                runCatching { lookup(endpoint, name) }
                    .onFailure {
                        DesktopTrackLog.log("Artist signature: lookup failed ${it.javaClass.simpleName} (${it.message})")
                    }
                    .getOrNull()
            }
            synchronized(cache) { cache[key] = Entry(resolved) }
            mine.complete(resolved)
            resolved
        } catch (t: Throwable) {
            mine.complete(null)
            null
        } finally {
            inFlight.remove(key, mine)
        }
    }

    suspend fun signatureFor(artistName: String): ImageBitmap? = resolveFor(artistName)?.bitmap

    private suspend fun lookup(endpoint: String, name: String): ResolvedSignature? {
        val requestUrl = signatureRequestUrl(endpoint, URLEncoder.encode(name, StandardCharsets.UTF_8))
        val body = get(requestUrl, "service")?.toString(StandardCharsets.UTF_8) ?: return null
        val root = json.parseToJsonElement(body) as? JsonObject ?: return null
        if (root["signatures"] == null && root["matches"] != null) return null
        val asset = pickSignatureUrl(root) ?: return null
        val encoded = get(asset, "asset") ?: return null
        return decodeAndPrepare(encoded)
    }

    private suspend fun decodeAndPrepare(bytes: ByteArray): ResolvedSignature? {
        val raw = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull() ?: return null
        if (raw.width <= 0 || raw.height <= 0) return null
        return withContext(Dispatchers.Default) {
            val scaled = downsampleArgb(raw, MAX_WIDTH, MAX_HEIGHT)
            val width = scaled.width
            val height = scaled.height
            val pixels = scaled.getRGB(0, 0, width, height, null, 0, width)
            convertWhitePaperToInk(pixels)
            val bounds = computeOpaqueBounds(pixels, width, height)
            scaled.setRGB(0, 0, width, height, pixels, 0, width)
            val pngOut = ByteArrayOutputStream()
            ImageIO.write(scaled, "png", pngOut)
            ResolvedSignature(bitmap = pngOut.toByteArray().decodeToImageBitmap(), bounds = bounds)
        }
    }

    private fun downsampleArgb(src: BufferedImage, maxW: Int, maxH: Int): BufferedImage {
        val scale = min(1.0, min(maxW.toDouble() / src.width, maxH.toDouble() / src.height))
        val targetW = (src.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (src.height * scale).roundToInt().coerceAtLeast(1)
        val out = BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(src, 0, 0, targetW, targetH, null)
        } finally {
            g.dispose()
        }
        return out
    }

    /**
     * Port of upstream `SignatureInkTransformation`: turns scanned dark ink on white paper
     * into white strokes on transparency while leaving photos untouched.
     */
    private fun convertWhitePaperToInk(pixels: IntArray) {
        if (pixels.isEmpty()) return
        var paper = 0
        for (pixel in pixels) {
            val r = ((pixel ushr 16) and 0xFF) / 255f
            val g = ((pixel ushr 8) and 0xFF) / 255f
            val b = (pixel and 0xFF) / 255f
            if (0.299f * r + 0.587f * g + 0.114f * b >= PAPER_LUMINANCE) paper++
        }
        if (paper.toFloat() / pixels.size < SCAN_WHITE_FRACTION) return
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val inAlpha = (pixel ushr 24) / 255f
            if (inAlpha <= 0f) continue
            val r = ((pixel ushr 16) and 0xFF) / 255f
            val g = ((pixel ushr 8) and 0xFF) / 255f
            val b = (pixel and 0xFF) / 255f
            val darkness = 1f - (0.299f * r + 0.587f * g + 0.114f * b)
            if (darkness <= 0f) {
                pixels[i] = 0
                continue
            }
            val outAlpha = (darkness * inAlpha * 255f).roundToInt().coerceIn(0, 255)
            pixels[i] = (outAlpha shl 24) or 0x00FFFFFF
        }
    }

    private fun get(url: String, stage: String): ByteArray? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                DesktopTrackLog.log("Artist signature: $stage answered ${response.code} for $url")
                return null
            }
            response.body?.bytes()
        }
    }.getOrElse {
        DesktopTrackLog.log("Artist signature: $stage failed (${it.javaClass.simpleName}: ${it.message})")
        null
    }

    private fun String.key(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
}

/**
 * Matches BitChord Original `ArtistSignatureRepository.parse`:
 * tolerant of `asset.url`, bare string `asset`, top-level `url`, `original_url`, `originalUrl`.
 */
internal fun pickSignatureUrl(root: JsonObject): String? {
    val signatures = root["signatures"] as? JsonArray ?: return null
    return signatures.asSequence()
        .mapNotNull { it as? JsonObject }
        .mapNotNull { signature ->
            val assetObj = signature["asset"] as? JsonObject
            val rawUrl = assetObj?.text("url")?.takeIf { it.startsWith("http") }
                ?: signature.text("asset")?.takeIf { it.startsWith("http") }
                ?: signature.text("url")?.takeIf { it.startsWith("http") }
                ?: signature.text("original_url")?.takeIf { it.startsWith("http") }
                ?: signature.text("originalUrl")?.takeIf { it.startsWith("http") }
                ?: return@mapNotNull null
            val format = assetObj?.text("format")?.lowercase(Locale.ROOT)
                ?: signature.text("format")?.lowercase(Locale.ROOT)
                ?: rawUrl.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT)
            val formatScore = when (format) { "svg" -> 2; "png" -> 1; else -> 0 }
            val licenseScore = when ((signature["license"] as? JsonObject)?.text("status")?.lowercase(Locale.ROOT)) {
                "known" -> 2; "requires_review" -> 1; else -> 0
            }
            val verification = when (signature.text("verification")?.lowercase(Locale.ROOT)) {
                "artist_verified" -> 3; "verified" -> 2; "unverified" -> 1; else -> 0
            }
            val width = signature.int("width")?.takeIf { it > 0 } ?: assetObj?.int("width") ?: 0
            val height = signature.int("height")?.takeIf { it > 0 } ?: assetObj?.int("height") ?: 0
            val panoramic = if (height > 0 && width.toFloat() / height >= 1.4f) 1 else 0
            val score = licenseScore * 1000 + formatScore * 100 + verification * 10 + panoramic
            val raster = if (format == "svg") {
                wikimediaSvgRaster(rawUrl) ?: rawUrl
            } else {
                rawUrl
            }
            Triple(score, width.toLong() * height, raster)
        }
        .sortedWith(compareByDescending<Triple<Int, Long, String>> { it.first }.thenByDescending { it.second })
        .firstOrNull()?.third
}

/** Wikimedia renders SVGs to PNG thumbnails at standard widths. */
internal fun wikimediaSvgRaster(url: String): String? {
    val path = url.substringBefore('?')
    val prefix = "https://upload.wikimedia.org/wikipedia/commons/"
    if (!path.startsWith(prefix) || path.startsWith(prefix + "thumb/")) return null
    val file = path.substringAfterLast('/')
    return prefix + "thumb/" + path.removePrefix(prefix) + "/960px-" + file + ".png"
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
