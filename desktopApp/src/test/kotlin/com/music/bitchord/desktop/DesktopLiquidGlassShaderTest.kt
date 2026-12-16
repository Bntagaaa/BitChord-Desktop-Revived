package com.music.bitchord.desktop

import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import com.music.bitchord.desktop.backdrop.RuntimeShader
import com.music.bitchord.desktop.backdrop.asComposeShader
import com.music.bitchord.desktop.backdrop.internal.AmbientHighlightShaderString
import com.music.bitchord.desktop.backdrop.internal.DefaultHighlightShaderString
import com.music.bitchord.desktop.backdrop.internal.MicaEdgeGlowShaderString
import com.music.bitchord.desktop.backdrop.internal.RoundedRectRefractionShaderString
import com.music.bitchord.desktop.backdrop.internal.RoundedRectRefractionWithDispersionShaderString
import com.music.bitchord.desktop.backdrop.internal.RuntimeShaderEffect
import com.music.bitchord.desktop.backdrop.internal.blur
import com.music.bitchord.desktop.backdrop.internal.chain
import com.music.bitchord.desktop.backdrop.internal.compatSkiaImageFilter
import com.music.bitchord.desktop.backdrop.isRuntimeShaderSupported
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color as SkiaColor
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
            MicaEdgeGlowShaderString,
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
        assertNotNull(shader.asComposeShader())
        androidx.compose.ui.graphics.Paint().blur(4f)
        val blur = BlurEffect(4f, 4f, TileMode.Clamp)
        val chained = blur.chain(RuntimeShaderEffect(shader, "content"))
        val surface = Surface.makeRasterN32Premul(64, 64)
        try {
            val canvas = surface.canvas
            val paint = Paint().apply {
                color = SkiaColor.makeARGB(255, 220, 60, 100)
                imageFilter = chained.compatSkiaImageFilter()
            }
            canvas.drawRect(Rect.makeWH(64f, 64f), paint)
            paint.close()
        } finally {
            surface.close()
        }
    }

    @Test
    fun micaEdgeGlowDoesNotDarkenNeutralGroundAndGlowsForColorfulCards() {
        fun renderMicaEdgeGlow(argbColor: Int, isDark: Float): Bitmap {
            val width = 100
            val height = 64
            val shader = RuntimeShader(MicaEdgeGlowShaderString).apply {
                setFloatUniform("size", width.toFloat(), height.toFloat())
                setFloatUniform("offset", 0f, 0f)
                setFloatUniform("isDark", isDark)
            }
            val surface = Surface.makeRasterN32Premul(width, height)
            val bitmap = Bitmap().apply {
                allocPixels(ImageInfo.makeN32Premul(width, height))
            }
            val paint = Paint().apply {
                color = argbColor
                imageFilter = RuntimeShaderEffect(shader, "content").compatSkiaImageFilter()
            }
            try {
                surface.canvas.drawRect(Rect.makeWH(width.toFloat(), height.toFloat()), paint)
                assertTrue(surface.readPixels(bitmap, 0, 0))
            } finally {
                paint.close()
                surface.close()
            }
            return bitmap
        }

        val neutralDark = renderMicaEdgeGlow(0xFF202020.toInt(), isDark = 1f)
        val neutralLight = renderMicaEdgeGlow(0xFFF7F8FB.toInt(), isDark = 0f)
        val colorfulDark = renderMicaEdgeGlow(SkiaColor.makeARGB(255, 240, 60, 80), isDark = 1f)
        val colorfulLight = renderMicaEdgeGlow(SkiaColor.makeARGB(255, 240, 60, 80), isDark = 0f)

        try {
            for (x in listOf(2, 50, 95)) {
                val darkPixel = neutralDark.getColor(x, 32)
                assertEquals("Neutral dark ground must stay un-tinted at x=$x", 0, (darkPixel ushr 24) and 0xFF)

                val lightPixel = neutralLight.getColor(x, 32)
                assertEquals("Neutral light ground must stay un-tinted at x=$x", 0, (lightPixel ushr 24) and 0xFF)
            }

            for ((label, bitmap) in listOf("dark" to colorfulDark, "light" to colorfulLight)) {
                val leftPixel = bitmap.getColor(2, 32)
                assertEquals("Vibrant glow must be transparent at left edge ($label)", 0, (leftPixel ushr 24) and 0xFF)

                val rightPixel = bitmap.getColor(95, 32)
                val alpha = (rightPixel ushr 24) and 0xFF
                val red = (rightPixel ushr 16) and 0xFF
                val blue = rightPixel and 0xFF
                assertTrue("Expected non-zero right-edge glow alpha ($label), got $alpha", alpha > 0)
                assertTrue("Expected red ($red) > blue ($blue) for red card glow ($label)", red > blue)
            }
        } finally {
            neutralDark.close()
            neutralLight.close()
            colorfulDark.close()
            colorfulLight.close()
        }
    }
}
