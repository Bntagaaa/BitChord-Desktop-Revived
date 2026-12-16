/*
 * Vendored backdrop support helper — adapts Skia interop across Compose Desktop
 * 1.10.3 (Windows) and 1.12.0 (Linux).
 */
package com.music.bitchord.desktop.backdrop.internal

import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shader
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.Shader as SkiaShader

/**
 * Bridges Skia accessors across the repo's two desktop Compose ABI pins:
 * Windows compiles against Compose 1.10.3 (`asFrameworkPaint()`, `asSkiaImageFilter()`,
 * `Shader` typealiased to `org.jetbrains.skia.Shader`) while Linux compiles against
 * Compose 1.12.0 (`skiaPaint`, `skiaImageFilter`, `asComposeShader()`).
 */
private val getSkiaPaintMethod = runCatching {
    Class.forName("androidx.compose.ui.graphics.SkiaBackedPaint_skikoKt")
        .getMethod("getSkiaPaint", Paint::class.java)
}.getOrNull()

private val asFrameworkPaintMethod by lazy {
    Paint::class.java.getMethod("asFrameworkPaint")
}

private val getSkiaImageFilterMethod = runCatching {
    Class.forName("androidx.compose.ui.graphics.SkiaBackedRenderEffect_skikoKt")
        .getMethod("getSkiaImageFilter", RenderEffect::class.java)
}.getOrNull()

private val asSkiaImageFilterMethod by lazy {
    RenderEffect::class.java.getMethod("asSkiaImageFilter")
}

private val asComposeShaderMethod = runCatching {
    Class.forName("androidx.compose.ui.graphics.SkiaShader_skikoKt")
        .getMethod("asComposeShader", SkiaShader::class.java)
}.getOrNull()

internal fun Paint.compatSkiaPaint(): SkiaPaint =
    if (getSkiaPaintMethod != null) {
        getSkiaPaintMethod.invoke(null, this) as SkiaPaint
    } else {
        asFrameworkPaintMethod.invoke(this) as SkiaPaint
    }

internal fun RenderEffect.compatSkiaImageFilter(): ImageFilter =
    if (getSkiaImageFilterMethod != null) {
        getSkiaImageFilterMethod.invoke(null, this) as ImageFilter
    } else {
        asSkiaImageFilterMethod.invoke(this) as ImageFilter
    }

internal fun SkiaShader.compatComposeShader(): Shader =
    if (asComposeShaderMethod != null) {
        asComposeShaderMethod.invoke(null, this) as Shader
    } else {
        (this as Any) as Shader
    }
