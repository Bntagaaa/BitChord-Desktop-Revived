package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.settings.PlayAnimationTheme
import com.music.bitchord.ui.player.ThinSlider
import com.music.bitchord.ui.player.wavyPointerFraction
import com.music.bitchord.ui.player.wavyThumbCenterX
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopPlayAnimationThemeTest {
    @Test
    fun `wavy thumb center and pointer fraction stay clamped and invert cleanly`() {
        val width = 300f
        val radius = 6f
        assertEquals(radius, wavyThumbCenterX(0f, width, radius), 0.01f)
        assertEquals(width - radius, wavyThumbCenterX(1f, width, radius), 0.01f)
        assertEquals(width / 2f, wavyThumbCenterX(0.5f, width, radius), 0.01f)

        for (fraction in listOf(0f, 0.25f, 0.5f, 0.72f, 1f)) {
            val x = wavyThumbCenterX(fraction, width, radius)
            assertEquals(fraction, wavyPointerFraction(x, width, radius), 0.001f)
        }
    }

    @Test
    fun `wavy thin slider renders and seeks cleanly when playing and paused`() = runDesktopComposeUiTest(width = 420, height = 120) {
        mainClock.autoAdvance = false
        var value by mutableFloatStateOf(0.68f)
        val playing = mutableStateOf(true)
        var finishedCount = 0
        setContent {
            MaterialTheme(colorScheme = desktopColorScheme(), typography = desktopTypography()) {
                Box(Modifier.width(400.dp).background(Color(0xFF1A1D24)).padding(24.dp)) {
                    ThinSlider(
                        value = value,
                        onValueChange = { value = it },
                        onValueChangeFinished = { finishedCount++ },
                        playAnimationTheme = PlayAnimationTheme.WAVY,
                        isPlaying = playing.value,
                        reduceAnimation = false,
                        modifier = Modifier.fillMaxWidth().testTag("wavy-slider"),
                    )
                }
            }
        }
        mainClock.advanceTimeBy(600)
        DesktopPipUiTest.save(onRoot().captureToImage(), "thin-slider-wavy-playing.png")

        onNodeWithTag("wavy-slider").performTouchInput { click(center) }
        mainClock.advanceTimeBy(100)
        runOnIdle {
            assertEquals(1, finishedCount)
            assertTrue(value in 0.48f..0.52f, "Expected center tap ~0.5f, got $value")
            playing.value = false
        }
        mainClock.advanceTimeBy(600)
        DesktopPipUiTest.save(onRoot().captureToImage(), "thin-slider-wavy-paused.png")
    }
}
