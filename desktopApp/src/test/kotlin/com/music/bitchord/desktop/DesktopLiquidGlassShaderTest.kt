package com.music.bitchord.desktop

import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.skiaImageFilter
import com.music.bitchord.desktop.backdrop.RuntimeShader
import com.music.bitchord.desktop.backdrop.internal.AmbientHighlightShaderString
import com.music.bitchord.desktop.backdrop.internal.DefaultHighlightShaderString
import com.music.bitchord.desktop.backdrop.internal.RoundedRectRefractionShaderString
import com.music.bitchord.desktop.backdrop.internal.RoundedRectRefractionWithDispersionShaderString
import com.music.bitchord.desktop.backdrop.internal.RuntimeShaderEffect
import com.music.bitchord.desktop.backdrop.internal.chain
import com.music.bitchord.desktop.backdrop.isRuntimeShaderSupported
import org.jetbrains.skia.Color as SkiaColor
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.Surface
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLiquidGlassShaderTest {

    @Test
    fun allLiquidGlassShadersCompileInSkia() {
        assertTrue(isRuntimeShaderSupported())
        listOf(
            RoundedRectRefractionShaderString,
            RoundedRectRefractionWithDispersionShaderString,
            DefaultHighlightShaderString,
            AmbientHighlightShaderString,
        ).forEach { source ->
            RuntimeEffect.makeForShader(source).close()
        }
    }

    @Test
    fun blurAndLensRefractionChainRendersOnSkiaSurface() {
        val shader = RuntimeShader(RoundedRectRefractionWithDispersionShaderString).apply {
            setFloatUniform("size", 64f, 64f)
            setFloatUniform("offset", 0f, 0f)
            setFloatUniform("cornerRadii", floatArrayOf(16f, 16f, 16f, 16f))
            setFloatUniform("refractionHeight", 12f)
            setFloatUniform("refractionAmount", -12f)
            setFloatUniform("depthEffect", 1f)
            setFloatUniform("chromaticAberration", 1f)
        }
        val blur = BlurEffect(4f, 4f, TileMode.Clamp)
        val chained = blur.chain(RuntimeShaderEffect(shader, "content"))
        val surface = Surface.makeRasterN32Premul(64, 64)
        try {
            val canvas = surface.canvas
            val paint = Paint().apply {
                color = SkiaColor.makeARGB(255, 220, 60, 100)
                imageFilter = chained.skiaImageFilter
            }
            canvas.drawRect(Rect.makeWH(64f, 64f), paint)
            paint.close()
        } finally {
            surface.close()
        }
    }
}
