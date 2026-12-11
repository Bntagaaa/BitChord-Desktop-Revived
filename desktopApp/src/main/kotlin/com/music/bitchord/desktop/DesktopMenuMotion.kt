package com.music.bitchord.desktop

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin

/**
 * Piece-wise linear easing matching CSS `linear(...)` with uniformly spaced samples on `[0, 1]`.
 *
 * Used to reproduce the exact 61-point spring curves from BitChord Electron (`web/app/src/styles/tokens.css`).
 */
internal fun linearSpringEasing(points: FloatArray): Easing {
    require(points.size >= 2) { "Spring curve requires at least 2 sample points" }
    return Easing { fraction ->
        val clamped = fraction.coerceIn(0f, 1f)
        val scaled = clamped * (points.size - 1)
        val lower = scaled.toInt().coerceAtMost(points.size - 2)
        val t = scaled - lower
        val a = points[lower]
        val b = points[lower + 1]
        a + (b - a) * t
    }
}

internal enum class DesktopMenuCorner(
    val alignment: Alignment,
    val transformOrigin: TransformOrigin,
) {
    TOP_START(Alignment.TopStart, TransformOrigin(0f, 0f)),
    TOP_END(Alignment.TopEnd, TransformOrigin(1f, 0f)),
    BOTTOM_START(Alignment.BottomStart, TransformOrigin(0f, 1f)),
    BOTTOM_END(Alignment.BottomEnd, TransformOrigin(1f, 1f)),
}

/** Motion curves and timing constants ported 1:1 from BitChord Electron (`Menu.tsx` / `tokens.css`). */
internal object DesktopMenuMotion {
    val SpringHeroPoints = floatArrayOf(
        0f, 0.0111f, 0.0407f, 0.0844f, 0.1382f, 0.1988f, 0.2634f, 0.3297f, 0.3961f, 0.4611f,
        0.5236f, 0.5828f, 0.6381f, 0.6893f, 0.7361f, 0.7785f, 0.8165f, 0.8502f, 0.8799f, 0.9057f,
        0.928f, 0.9471f, 0.9632f, 0.9766f, 0.9877f, 0.9966f, 1.0037f, 1.0092f, 1.0133f, 1.0162f,
        1.0182f, 1.0194f, 1.0199f, 1.0199f, 1.0194f, 1.0186f, 1.0177f, 1.0165f, 1.0152f, 1.0139f,
        1.0126f, 1.0113f, 1.01f, 1.0088f, 1.0077f, 1.0066f, 1.0056f, 1.0048f, 1.004f, 1.0033f,
        1.0026f, 1.0021f, 1.0016f, 1.0012f, 1.0009f, 1.0006f, 1.0003f, 1.0001f, 1f, 0.9999f, 1f,
    )

    val SpringSoftPoints = floatArrayOf(
        0f, 0.0085f, 0.0314f, 0.0656f, 0.108f, 0.1564f, 0.2088f, 0.2634f, 0.319f, 0.3744f,
        0.4287f, 0.4814f, 0.5318f, 0.5796f, 0.6246f, 0.6666f, 0.7054f, 0.7412f, 0.774f, 0.8038f,
        0.8307f, 0.8549f, 0.8766f, 0.8959f, 0.9129f, 0.928f, 0.9411f, 0.9525f, 0.9624f, 0.9709f,
        0.9782f, 0.9843f, 0.9894f, 0.9937f, 0.9972f, 1f, 1.0023f, 1.004f, 1.0054f, 1.0064f,
        1.007f, 1.0075f, 1.0077f, 1.0077f, 1.0076f, 1.0074f, 1.0072f, 1.0068f, 1.0064f, 1.006f,
        1.0056f, 1.0052f, 1.0047f, 1.0043f, 1.0039f, 1.0035f, 1.0032f, 1.0028f, 1.0025f, 1.0022f, 1f,
    )

    val SpringClosePoints = floatArrayOf(
        0f, 0.0092f, 0.0338f, 0.0697f, 0.1139f, 0.1635f, 0.2165f, 0.2712f, 0.3261f, 0.3804f,
        0.4331f, 0.4837f, 0.5319f, 0.5772f, 0.6196f, 0.659f, 0.6953f, 0.7287f, 0.7592f, 0.787f,
        0.8121f, 0.8348f, 0.8552f, 0.8735f, 0.8898f, 0.9043f, 0.9172f, 0.9285f, 0.9386f, 0.9474f,
        0.9551f, 0.9618f, 0.9677f, 0.9728f, 0.9772f, 0.981f, 0.9842f, 0.987f, 0.9894f, 0.9914f,
        0.9931f, 0.9946f, 0.9958f, 0.9968f, 0.9976f, 0.9983f, 0.9988f, 0.9993f, 0.9996f, 0.9999f,
        1.0001f, 1.0003f, 1.0004f, 1.0005f, 1.0006f, 1.0006f, 1.0006f, 1.0006f, 1.0006f, 1.0006f, 1f,
    )

    val SpringHero: Easing = linearSpringEasing(SpringHeroPoints)
    val SpringSoft: Easing = linearSpringEasing(SpringSoftPoints)
    val SpringClose: Easing = linearSpringEasing(SpringClosePoints)
    val EaseOut: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)
    val EaseIn: Easing = CubicBezierEasing(0.42f, 0f, 1f, 1f)

    const val OPEN_SIZE_MS = 500
    const val OPEN_RADIUS_MS = 340
    const val OPEN_CONTENT_ALPHA_MS = 220
    const val OPEN_CONTENT_ALPHA_DELAY_MS = 60
    const val OPEN_CONTENT_SCALE_MS = 460
    const val OPEN_CONTENT_SCALE_DELAY_MS = 30
    const val OPEN_SETTLE_MS = 520

    const val CLOSE_SIZE_MS = 300
    const val CLOSE_RADIUS_MS = 260
    const val CLOSE_PANEL_ALPHA_MS = 100
    const val CLOSE_PANEL_ALPHA_DELAY_MS = 200
    const val CLOSE_CONTENT_ALPHA_MS = 100
    const val CLOSE_CONTENT_SCALE_MS = 220
    const val CLOSE_REVEAL_ANCHOR_MS = 190
    const val CLOSE_FINISH_MS = 310

    const val CONTENT_START_SCALE = 0.86f
    const val MENU_CORNER_RADIUS_DP = 16f
    const val DEFAULT_MORPH_START_DP = 34f
}
