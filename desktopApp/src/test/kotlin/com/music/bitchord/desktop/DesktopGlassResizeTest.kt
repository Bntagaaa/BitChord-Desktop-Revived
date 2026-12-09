package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertTrue

class DesktopGlassResizeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun menuGlassCoversExpandedAndShrunkPanel() = verifyResize { modifier, shape ->
        modifier.desktopMenuGlass(shape)
    }

    @Test
    fun flyoutGlassCoversExpandedAndShrunkPanel() = verifyResize { modifier, shape ->
        modifier.desktopBarGlass(shape, DesktopBlurArea.QUICK_SEARCH)
    }

    private fun verifyResize(decorate: @androidx.compose.runtime.Composable (Modifier, RoundedCornerShape) -> Modifier) {
        val height = mutableIntStateOf(72)
        val generation = mutableIntStateOf(0)
        compose.setContent {
            val haze = remember { HazeState() }
            CompositionLocalProvider(LocalDensity provides Density(1.5f), LocalDesktopHaze provides haze) {
                Box(Modifier.size(420.dp, 330.dp).background(Color.Red)) {
                    Box(Modifier.fillMaxSize().hazeSource(haze).background(Color.Blue))
                    key(generation.intValue) {
                        val panel = Modifier.offset(42.dp, 26.dp).size(272.dp, height.intValue.dp)
                        Box(decorate(panel, RoundedCornerShape(14.dp)).testTag("glass"))
                    }
                }
            }
        }

        fun column(): List<Color> {
            val picture = compose.onNodeWithTag("glass").captureToImage().toPixelMap()
            return (0 until picture.height).map { y -> picture[picture.width / 2, y] }
        }
        fun verifyFreshGeometry(newHeight: Int) {
            compose.runOnIdle { height.intValue = newHeight }
            val resized = column()
            compose.runOnIdle { generation.intValue++ }
            val fresh = column()
            assertTrue(resized.size == fresh.size)
            assertTrue(fresh[fresh.size / 2].blue > fresh[fresh.size / 2].red + 0.12f)
            val difference = (20 until resized.size - 20).maxOf { y ->
                val current = resized[y]
                val expected = fresh[y]
                maxOf(abs(current.red - expected.red), abs(current.green - expected.green), abs(current.blue - expected.blue))
            }
            assertTrue(difference < 0.02f, "Glass at ${newHeight}dp diverged from a fresh panel by $difference")
        }

        column()
        verifyFreshGeometry(252)
        verifyFreshGeometry(108)
    }
}
