/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Adapted for Compose Desktop (Skiko / Skia).
 */
package com.music.bitchord.desktop.backdrop.internal

import androidx.compose.ui.graphics.Paint
import com.music.bitchord.desktop.backdrop.RuntimeShader
import com.music.bitchord.desktop.backdrop.asSkiaShader
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter

internal fun Paint.blur(radius: Float) {
    this.asFrameworkPaint().maskFilter =
        if (radius > 0f) MaskFilter.makeBlur(FilterBlurMode.NORMAL, radius / 2f)
        else null
}

internal fun Paint.setRuntimeShader(runtimeShader: RuntimeShader?) {
    this.asFrameworkPaint().shader = runtimeShader?.asSkiaShader()
}
