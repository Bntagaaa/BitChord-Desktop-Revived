package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopFloatingSidebarGlassTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun narrowDrawerReceivesFloatingFlagAndRendersOpaqueBlurredGlassOverTransparentSidebar() {
        val prevTransparent = DesktopAppearanceSettings.transparentSidebar.value
        val prevLiquidGlass = DesktopAppearanceSettings.liquidGlass.value
        val prevReduceBlur = DesktopAppearanceSettings.reduceDynamicBlur.value
        val prevAppChromeBlur = DesktopAppearanceSettings.blurPreference(DesktopBlurArea.APP_CHROME).value
        try {
            DesktopAppearanceSettings.setTransparentSidebar(true)
            DesktopAppearanceSettings.setLiquidGlass(true)
            DesktopAppearanceSettings.setReduceDynamicBlur(false)
            DesktopAppearanceSettings.setBlurPreference(DesktopBlurArea.APP_CHROME, true)

            var dockedFloatingSeen: Boolean? = null
            var drawerFloatingSeen: Boolean? = null

            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Box(Modifier.size(800.dp, 400.dp)) {
                        DesktopFrame(
                            containerColor = Color(0xFF202020),
                            hasFloatingPlayer = false,
                            homePanelOverlay = false,
                            menuPortal = remember { DesktopMenuPortalState() },
                            onMenuClosed = {},
                            sidebarCollapsed = false,
                            sidebarDrawerOpen = true,
                            onSidebarCollapsedChange = {},
                            onSidebarDrawerOpenChange = {},
                            backdrop = {},
                            sidebar = { collapsed, _, _ ->
                                val floating = LocalDesktopSidebarFloating.current
                                if (floating) {
                                    drawerFloatingSeen = true
                                } else {
                                    dockedFloatingSeen = false
                                }
                                val mode = resolveDesktopSidebarSurfaceMode(
                                    floating = floating,
                                    transparentSidebar = true,
                                    liquidGlassAvailable = LocalDesktopBackdrop.current != null,
                                )
                                val surfaceMod = when (mode) {
                                    DesktopSidebarSurfaceMode.TRANSPARENT -> Modifier.background(Color.Transparent)
                                    DesktopSidebarSurfaceMode.FLOATING_GLASS -> Modifier
                                        .background(DesktopBackground)
                                        .desktopLiquidGlass(
                                            shape = RectangleShape,
                                            area = DesktopBlurArea.APP_CHROME,
                                            blurRadiusDp = 18f,
                                            surfaceOpacity = 0.58f,
                                            useLens = false,
                                            highlight = null,
                                            shadow = null,
                                            fallbackColor = Color(0xFF0D0D0F),
                                        )
                                    DesktopSidebarSurfaceMode.LIQUID_GLASS -> Modifier
                                    DesktopSidebarSurfaceMode.SOLID -> Modifier
                                }
                                Box(
                                    Modifier
                                        .width(if (collapsed) 72.dp else 220.dp)
                                        .fillMaxHeight()
                                        .then(surfaceMod)
                                        .then(if (floating) Modifier.testTag("floating-drawer") else Modifier),
                                )
                            },
                            bottomBar = {},
                            topBar = {},
                        ) {
                            Column(Modifier.fillMaxSize()) {
                                Box(Modifier.fillMaxWidth().weight(1f).background(Color.Blue))
                                Box(Modifier.fillMaxWidth().weight(1f).background(Color.Red))
                            }
                        }
                    }
                }
            }

            compose.mainClock.advanceTimeBy(400)
            compose.waitForIdle()

            assertEquals(false, dockedFloatingSeen)
            assertEquals(true, drawerFloatingSeen)

            val pixels = compose.onNodeWithTag("floating-drawer").captureToImage().toPixelMap()
            val sampleX = (pixels.width * 3) / 4 // ~165px, well inside the 72..220dp content-overlapping region
            val midY = pixels.height / 2

            // All sampled drawer pixels must be opaque (alpha == 1.0f), never transparent.
            for (y in 0 until pixels.height) {
                assertTrue(
                    pixels[sampleX, y].alpha > 0.99f,
                    "Expected opaque drawer pixel at y=$y, got alpha=${pixels[sampleX, y].alpha}",
                )
            }

            val topPixel = pixels[sampleX, 20]
            val bottomPixel = pixels[sampleX, pixels.height - 20]
            assertTrue(
                topPixel.blue > topPixel.red + 0.05f,
                "Expected blue-tinted blur over top half, got $topPixel",
            )
            assertTrue(
                bottomPixel.red > bottomPixel.blue + 0.05f,
                "Expected red-tinted blur over bottom half, got $bottomPixel",
            )

            // Verify the sharp blue/red seam at midY is blurred into a smooth transition rather than an unblurred hard edge.
            val aboveSeam = pixels[sampleX, midY - 2]
            val belowSeam = pixels[sampleX, midY + 2]
            val jump = maxOf(abs(aboveSeam.red - belowSeam.red), abs(aboveSeam.blue - belowSeam.blue))
            assertFalse(
                jump > 0.30f,
                "Expected blurred transition across seam at y=$midY, but color jumped by $jump (above=$aboveSeam, below=$belowSeam)",
            )
        } finally {
            DesktopAppearanceSettings.setTransparentSidebar(prevTransparent)
            DesktopAppearanceSettings.setLiquidGlass(prevLiquidGlass)
            DesktopAppearanceSettings.setReduceDynamicBlur(prevReduceBlur)
            DesktopAppearanceSettings.setBlurPreference(DesktopBlurArea.APP_CHROME, prevAppChromeBlur)
        }
    }
}
