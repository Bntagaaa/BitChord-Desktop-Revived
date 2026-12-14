/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Adapted for Compose Desktop (Skiko / Skia).
 */
package com.music.bitchord.desktop.backdrop.internal

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asSkiaColorFilter
import androidx.compose.ui.graphics.skiaImageFilter
import com.music.bitchord.desktop.backdrop.RuntimeShader
import com.music.bitchord.desktop.backdrop.asSkiaBuilder
import org.jetbrains.skia.ImageFilter

internal fun RenderEffect?.chain(other: RenderEffect): RenderEffect {
    return if (this != null) {
        ImageFilter.makeCompose(
            other.skiaImageFilter,
            this.skiaImageFilter,
        ).asComposeRenderEffect()
    } else {
        other
    }
}

internal fun RuntimeShaderEffect(
    runtimeShader: RuntimeShader,
    uniformShaderName: String
): RenderEffect {
    return ImageFilter.makeRuntimeShader(
        runtimeShader.asSkiaBuilder(),
        uniformShaderName,
        null,
    ).asComposeRenderEffect()
}

internal fun ColorFilterEffect(
    renderEffect: RenderEffect?,
    colorFilter: ColorFilter
): RenderEffect {
    return ImageFilter.makeColorFilter(
        colorFilter.asSkiaColorFilter(),
        renderEffect?.skiaImageFilter,
        null,
    ).asComposeRenderEffect()
}
