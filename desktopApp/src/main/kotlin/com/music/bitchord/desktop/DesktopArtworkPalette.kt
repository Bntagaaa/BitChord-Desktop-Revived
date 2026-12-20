package com.music.bitchord.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import kotlin.math.abs

data class DesktopArtworkPalette(
    val primary: Color,
    val secondary: Color,
    val accent: Color? = null,
) {
    companion object {
        val Default = DesktopArtworkPalette(Color(0xFFFF375F), Color(0xFF4E6DFF))
    }
}

@Composable
fun rememberDesktopArtworkPalette(
    url: String?,
    bitmapOverride: ImageBitmap? = null,
): DesktopArtworkPalette {
    val palette by produceState(DesktopArtworkPalette.Default, key1 = url, key2 = bitmapOverride) {
        value = DesktopArtworkPalette.Default
        value = withContext(Dispatchers.IO) {
            DesktopArtworkPalette.fromBitmap(bitmapOverride ?: DesktopArtworkCache.load(url))
        }
    }
    return palette
}

/**
 * Same as [rememberDesktopArtworkPalette], but stays `null` until the image actually loads
 * instead of flashing [DesktopArtworkPalette.Default] (`#FF375F`) first.
 */
@Composable
fun rememberDesktopArtworkPaletteOrNull(
    url: String?,
    bitmapOverride: ImageBitmap? = null,
): DesktopArtworkPalette? {
    val palette by produceState<DesktopArtworkPalette?>(null, key1 = url, key2 = bitmapOverride) {
        value = null
        if (url == null && bitmapOverride == null) return@produceState
        value = withContext(Dispatchers.IO) {
            val bitmap = bitmapOverride ?: DesktopArtworkCache.load(url) ?: return@withContext null
            if (bitmap.width == 0 || bitmap.height == 0) null else DesktopArtworkPalette.fromBitmap(bitmap)
        }
    }
    return palette
}

internal fun extractArtworkPalette(
    pixels: IntArray,
    width: Int,
    height: Int,
): DesktopArtworkPalette {
    if (width <= 0 || height <= 0 || pixels.isEmpty()) return DesktopArtworkPalette.Default
    val step = if (pixels.size >= 256) 16 else 1
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0L
    val cellR = LongArray(64)
    val cellG = LongArray(64)
    val cellB = LongArray(64)
    val cellCount = IntArray(64)

    var index = 0
    while (index < pixels.size) {
        val y = index / width
        if (y >= height) break
        val x = index % width
        val pixel = pixels[index]
        val pr = (pixel shr 16) and 0xFF
        val pg = (pixel shr 8) and 0xFF
        val pb = pixel and 0xFF
        red += pr
        green += pg
        blue += pb
        count++
        val cx = (x * 8) / width
        val cy = (y * 8) / height
        val cell = cy * 8 + cx
        cellR[cell] += pr
        cellG[cell] += pg
        cellB[cell] += pb
        cellCount[cell]++
        index += step
    }
    if (count == 0L) return DesktopArtworkPalette.Default

    var bestScore = 0f
    var hasBest = false
    var bestR = 0
    var bestG = 0
    var bestB = 0
    for (cell in 0 until 64) {
        val c = cellCount[cell]
        if (c == 0) continue
        val cr = (cellR[cell] / c).toInt()
        val cg = (cellG[cell] / c).toInt()
        val cb = (cellB[cell] / c).toInt()
        val chroma = maxOf(cr, cg, cb) - minOf(cr, cg, cb)
        val luma = 0.2126f * cr + 0.7152f * cg + 0.0722f * cb
        if (chroma >= 24 && luma in 28f..232f) {
            val score = chroma * (1f - abs(luma - 130f) / 160f)
            if (score > bestScore) {
                bestScore = score
                hasBest = true
                bestR = cr
                bestG = cg
                bestB = cb
            }
        }
    }

    val avgR = (red / count).toInt()
    val avgG = (green / count).toInt()
    val avgB = (blue / count).toInt()
    val average = Color(
        red = avgR.toFloat() / 255f,
        green = avgG.toFloat() / 255f,
        blue = avgB.toFloat() / 255f,
    )
    val avgChroma = maxOf(avgR, avgG, avgB) - minOf(avgR, avgG, avgB)
    val accent = when {
        hasBest -> Color(bestR / 255f, bestG / 255f, bestB / 255f)
        avgChroma >= 20 -> average.copy(alpha = 1f)
        else -> null
    }
    return DesktopArtworkPalette(
        primary = average.copy(alpha = 1f),
        secondary = Color(
            red = (average.red * 0.55f + 0.22f).coerceAtMost(1f),
            green = (average.green * 0.45f + 0.18f).coerceAtMost(1f),
            blue = (average.blue * 0.70f + 0.24f).coerceAtMost(1f),
        ),
        accent = accent,
    )
}

internal fun DesktopArtworkPalette.Companion.fromBitmap(bitmap: ImageBitmap?): DesktopArtworkPalette {
    if (bitmap == null || bitmap.width == 0 || bitmap.height == 0) return DesktopArtworkPalette.Default
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.readPixels(pixels)
    return extractArtworkPalette(pixels, bitmap.width, bitmap.height)
}
