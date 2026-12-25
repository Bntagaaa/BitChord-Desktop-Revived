package com.music.bitchord.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class OpaqueBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

internal fun computeOpaqueBounds(
    pixels: IntArray,
    width: Int,
    height: Int,
    alphaThreshold: Int = 12,
): OpaqueBounds {
    if (width <= 0 || height <= 0 || pixels.size < width * height) {
        return OpaqueBounds(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
    }
    var minX = width
    var minY = height
    var maxX = -1
    var maxY = -1
    for (y in 0 until height) {
        val rowOffset = y * width
        for (x in 0 until width) {
            val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
            if (alpha > alphaThreshold) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
    }
    if (maxX < minX || maxY < minY) {
        return OpaqueBounds(0, 0, width, height)
    }
    return OpaqueBounds(
        left = minX,
        top = minY,
        width = maxX - minX + 1,
        height = maxY - minY + 1,
    )
}

/**
 * Scales an artist wordmark proportionally inside ([maxBoxWidthDp], [maxBoxHeightDp]) using its
 * trimmed opaque bounds so wide horizontal pill logos stay compact while tall monograms keep balanced height.
 */
internal fun computeAppleLogoDisplaySize(
    trimmedWidth: Int,
    trimmedHeight: Int,
    maxBoxWidthDp: Float,
    maxBoxHeightDp: Float,
): Pair<Float, Float> {
    val safeW = trimmedWidth.coerceAtLeast(1).toFloat()
    val safeH = trimmedHeight.coerceAtLeast(1).toFloat()
    val aspect = safeW / safeH
    val safeMaxW = maxBoxWidthDp.coerceAtLeast(1f)
    val safeMaxH = maxBoxHeightDp.coerceAtLeast(1f)
    val widthDp = minOf(safeMaxW, safeMaxH * aspect)
    val heightDp = widthDp / aspect
    return widthDp to heightDp
}

private data class ResolvedArtistLogo(
    val bitmap: ImageBitmap? = null,
    val bounds: OpaqueBounds? = null,
    val isSignature: Boolean = false,
    val settled: Boolean = false,
)

/**
 * Revived's full-bleed Apple artist still + YouTube Music artwork fallback.
 */
@Composable
internal fun DesktopAppleArtistHero(
    fallbackUrl: String?,
    appleUrl: String?,
    fallbackPx: Int?,
    modifier: Modifier,
    fallbackAlignment: Alignment = Alignment.Center,
    appleAlignment: Alignment = Alignment.Center,
) {
    val appleBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = appleUrl,
    ) {
        value = if (appleUrl.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            DesktopArtworkCache.load(appleUrl)
        }
    }
    DesktopArtwork(fallbackUrl, modifier, alignment = fallbackAlignment, px = fallbackPx)
    if (appleBitmap != null) {
        Image(
            painter = BitmapPainter(appleBitmap!!),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = appleAlignment,
            modifier = modifier,
        )
    }
}

@Composable
internal fun DesktopAppleArtistLogo(
    url: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    artistName: String = contentDescription,
    maxBoxWidthDp: Float = 256f,
    maxBoxHeightDp: Float = 100f,
    fallback: @Composable () -> Unit,
) {
    val resolved by produceState(
        initialValue = ResolvedArtistLogo(settled = url.isNullOrBlank()),
        key1 = url,
        key2 = artistName,
    ) {
        value = ResolvedArtistLogo(settled = url.isNullOrBlank())
        val loaded = if (url.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            DesktopArtworkCache.load(url)
        }
        if (loaded != null) {
            val bounds = withContext(Dispatchers.Default) {
                val pixels = IntArray(loaded.width * loaded.height)
                loaded.readPixels(pixels, 0, 0, loaded.width, loaded.height)
                computeOpaqueBounds(pixels, loaded.width, loaded.height)
            }
            value = ResolvedArtistLogo(bitmap = loaded, bounds = bounds, isSignature = false, settled = true)
            return@produceState
        }
        val cachedSig = if (artistName.isNotBlank()) DesktopArtistSignatures.cached(artistName) else null
        if (cachedSig != null) {
            value = ResolvedArtistLogo(bitmap = cachedSig.bitmap, bounds = cachedSig.bounds, isSignature = true, settled = true)
            return@produceState
        }
        val sig = if (artistName.isNotBlank()) DesktopArtistSignatures.resolveFor(artistName) else null
        if (sig != null) {
            value = ResolvedArtistLogo(bitmap = sig.bitmap, bounds = sig.bounds, isSignature = true, settled = true)
            return@produceState
        }
        value = ResolvedArtistLogo(settled = true)
    }

    val bitmap = resolved.bitmap
    val bounds = resolved.bounds
    if (bitmap != null && bounds != null) {
        val (w, h) = computeAppleLogoDisplaySize(bounds.width, bounds.height, maxBoxWidthDp, maxBoxHeightDp)
        Image(
            painter = BitmapPainter(
                image = bitmap,
                srcOffset = IntOffset(bounds.left, bounds.top),
                srcSize = IntSize(bounds.width, bounds.height),
            ),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            colorFilter = if (resolved.isSignature) ColorFilter.tint(Color.White, BlendMode.SrcIn) else null,
            modifier = modifier.size(w.dp, h.dp),
        )
    } else if (!resolved.settled) {
        Spacer(Modifier.height(64.dp))
    } else {
        fallback()
    }
}
