package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.desktop.backdrop.backdrops.layerBackdrop
import com.music.bitchord.desktop.backdrop.backdrops.rememberLayerBackdrop
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopPlayerDialogBackdropTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun songInfoDialogBlursNowPlayingAndMatchesDimmedScrimInLiquidGlassAndHazeModes() {
        val prevThemeMode = DesktopTheme.mode
        val prevLiquidGlass = DesktopAppearanceSettings.liquidGlass.value
        val prevReduceBlur = DesktopAppearanceSettings.reduceDynamicBlur.value
        val prevAppChromeBlur = DesktopAppearanceSettings.blurPreference(DesktopBlurArea.APP_CHROME).value
        try {
            DesktopTheme.selectMode(DesktopThemeMode.DARK)
            DesktopAppearanceSettings.setReduceDynamicBlur(false)
            DesktopAppearanceSettings.setBlurPreference(DesktopBlurArea.APP_CHROME, true)

            val showPlayer = mutableStateOf(true)
            val showDialog = mutableStateOf(true)
            val liquidGlass = mutableStateOf(true)
            var flyoutOpenSeen = false
            val brightPlayerBlue = Color(0xFF4090FF)

            compose.setContent {
                DesktopAppearanceSettings.setLiquidGlass(liquidGlass.value)
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    DesktopFlyoutHost {
                        flyoutOpenSeen = isDesktopFlyoutOpen()
                        val pageHaze = remember { HazeState() }
                        val pageBackdrop = rememberLayerBackdrop {
                            drawRect(Color.Black)
                            drawContent()
                        }
                        val playerHaze = remember { HazeState() }
                        val playerBackdrop = rememberLayerBackdrop {
                            drawRect(Color.Black)
                            drawContent()
                        }
                        val capturePlayer = showPlayer.value && flyoutOpenSeen
                        val activeHaze = if (capturePlayer) playerHaze else pageHaze
                        val activeBackdrop = if (capturePlayer) playerBackdrop else pageBackdrop

                        CompositionLocalProvider(
                            LocalDesktopHaze provides pageHaze,
                            LocalDesktopBackdrop provides pageBackdrop,
                        ) {
                            Box(Modifier.size(640.dp, 480.dp).testTag("scene")) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .hazeSource(pageHaze)
                                        .layerBackdrop(pageBackdrop)
                                        .background(Color.Red),
                                )
                                DesktopPlayerSheet(
                                    visible = showPlayer.value,
                                    onDismiss = { showPlayer.value = false },
                                    dragToDismiss = false,
                                    modifier = if (capturePlayer) {
                                        Modifier.hazeSource(playerHaze).layerBackdrop(playerBackdrop)
                                    } else {
                                        Modifier
                                    },
                                ) { _, _ ->
                                    Box(Modifier.fillMaxSize().background(brightPlayerBlue))
                                }
                                if (showDialog.value) {
                                    CompositionLocalProvider(
                                        LocalDesktopHaze provides activeHaze,
                                        LocalDesktopBackdrop provides activeBackdrop,
                                    ) {
                                        Dialog(
                                            onDismissRequest = { showDialog.value = false },
                                            properties = desktopDialogProperties(),
                                        ) {
                                            DesktopDialogFrame(
                                                onDismiss = { showDialog.value = false },
                                                maxWidth = 320.dp,
                                            ) {
                                                Box(
                                                    Modifier
                                                        .width(280.dp)
                                                        .height(160.dp)
                                                        .testTag("dialog-body"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            fun sampleDialogPixel(): Color {
                val image = compose.onNodeWithTag("dialog-body").captureToImage().toPixelMap()
                return image[image.width / 2, image.height / 2]
            }

            fun sampleScrimPixel(): Color {
                val image = compose.onNodeWithTag("scene").captureToImage().toPixelMap()
                return image[16, 16]
            }

            compose.waitForIdle()
            assertEquals(true, flyoutOpenSeen)

            // Liquid Glass (LayerBackdrop) mode over Now Playing must blur blue, not red,
            // and must be dimmed rather than glowing at full undimmed brightness inside the scrim.
            val liquidOverPlayer = sampleDialogPixel()
            val liquidScrim = sampleScrimPixel()
            assertTrue(
                liquidOverPlayer.blue > liquidOverPlayer.red + 0.05f,
                "Liquid Glass dialog over Now Playing should blur blue player instead of red page: $liquidOverPlayer",
            )
            assertTrue(
                liquidOverPlayer.blue <= liquidScrim.blue + 0.02f,
                "Liquid Glass dialog should be attenuated like the scrim ($liquidScrim), not undimmed: $liquidOverPlayer",
            )

            // Haze fallback mode (liquidGlass = false) over Now Playing must also blur blue and stay dimmed.
            compose.runOnIdle {
                liquidGlass.value = false
                DesktopAppearanceSettings.setLiquidGlass(false)
            }
            compose.waitForIdle()
            val hazeOverPlayer = sampleDialogPixel()
            val hazeScrim = sampleScrimPixel()
            assertTrue(
                hazeOverPlayer.blue > hazeOverPlayer.red + 0.05f,
                "Haze dialog over Now Playing should blur blue player instead of red page: $hazeOverPlayer",
            )
            assertTrue(
                hazeOverPlayer.blue <= hazeScrim.blue + 0.02f,
                "Haze dialog should be attenuated like the scrim ($hazeScrim), not undimmed: $hazeOverPlayer",
            )

            // When Now Playing is closed, the same dialog blurs the underlying red page again.
            compose.runOnIdle {
                liquidGlass.value = true
                DesktopAppearanceSettings.setLiquidGlass(true)
                showPlayer.value = false
            }
            compose.mainClock.advanceTimeBy(400)
            compose.waitForIdle()
            val liquidOverPage = sampleDialogPixel()
            assertTrue(
                liquidOverPage.red > liquidOverPage.blue + 0.05f,
                "Dialog after Now Playing closes should blur red page again: $liquidOverPage",
            )

            // Dismissing the dialog resets isDesktopFlyoutOpen() to false.
            compose.runOnIdle { showDialog.value = false }
            compose.waitForIdle()
            assertEquals(false, flyoutOpenSeen)
        } finally {
            DesktopTheme.selectMode(prevThemeMode)
            DesktopAppearanceSettings.setLiquidGlass(prevLiquidGlass)
            DesktopAppearanceSettings.setReduceDynamicBlur(prevReduceBlur)
            DesktopAppearanceSettings.setBlurPreference(DesktopBlurArea.APP_CHROME, prevAppChromeBlur)
        }
    }

    @Test
    fun accountSheetOverTransparentSidebarBlursLayer2SidebarInLiquidGlassAndHazeModes() {
        val prevThemeMode = DesktopTheme.mode
        val prevTransparentSidebar = DesktopAppearanceSettings.transparentSidebar.value
        val prevLiquidGlass = DesktopAppearanceSettings.liquidGlass.value
        val prevReduceBlur = DesktopAppearanceSettings.reduceDynamicBlur.value
        val prevAppChromeBlur = DesktopAppearanceSettings.blurPreference(DesktopBlurArea.APP_CHROME).value
        val prevMenusBlur = DesktopAppearanceSettings.blurPreference(DesktopBlurArea.MENUS_POPUPS).value
        try {
            DesktopTheme.selectMode(DesktopThemeMode.DARK)
            DesktopAppearanceSettings.setTransparentSidebar(true)
            DesktopAppearanceSettings.setReduceDynamicBlur(false)
            DesktopAppearanceSettings.setBlurPreference(DesktopBlurArea.APP_CHROME, true)
            DesktopAppearanceSettings.setBlurPreference(DesktopBlurArea.MENUS_POPUPS, true)

            val liquidGlass = mutableStateOf(true)

            compose.setContent {
                DesktopAppearanceSettings.setLiquidGlass(liquidGlass.value)
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    DesktopFlyoutHost {
                        Box(Modifier.size(800.dp, 500.dp).testTag("frame-root")) {
                            DesktopFrame(
                                containerColor = Color(0xFF202020),
                                hasFloatingPlayer = false,
                                homePanelOverlay = false,
                                menuPortal = remember { DesktopMenuPortalState() },
                                onMenuClosed = {},
                                sidebarCollapsed = false,
                                sidebarDrawerOpen = false,
                                onSidebarCollapsedChange = {},
                                onSidebarDrawerOpenChange = {},
                                backdrop = {},
                                sidebar = { _, _, _ ->
                                    Box(Modifier.width(220.dp).fillMaxHeight().background(Color.Green))
                                },
                                bottomBar = {},
                                topBar = {},
                                overlay = {
                                    DesktopAccountSelector(
                                        accounts = emptyList(),
                                        activeAccountId = null,
                                        activeProfileId = null,
                                        busy = false,
                                        onSelect = { _, _ -> },
                                        onAddAccount = {},
                                        onRemoveAccount = {},
                                        onDismiss = {},
                                    )
                                },
                            ) {
                                Box(Modifier.fillMaxSize().background(Color.Red))
                            }
                        }
                    }
                }
            }

            fun sampleAccountSheetOverSidebar(): Color {
                val headingBounds = compose.onNodeWithText("Accounts").fetchSemanticsNode().boundsInRoot
                val scene = compose.onNodeWithTag("frame-root").captureToImage().toPixelMap()
                // Sample inside the account sheet header spacer (x=180 is within the 0..220dp green sidebar).
                val sampleX = 180
                val sampleY = headingBounds.center.y.toInt().coerceIn(0, scene.height - 1)
                return scene[sampleX, sampleY]
            }

            compose.waitForIdle()
            val liquidPixel = sampleAccountSheetOverSidebar()
            assertTrue(liquidPixel.alpha > 0.99f, "Expected opaque pixel in Liquid Glass account sheet: $liquidPixel")
            assertTrue(
                liquidPixel.green > liquidPixel.red + 0.05f,
                "Liquid Glass account sheet over green sidebar should blur green sidebar, not red/black page: $liquidPixel",
            )

            compose.runOnIdle {
                liquidGlass.value = false
                DesktopAppearanceSettings.setLiquidGlass(false)
            }
            compose.waitForIdle()
            val hazePixel = sampleAccountSheetOverSidebar()
            assertTrue(hazePixel.alpha > 0.99f, "Expected opaque pixel in Haze account sheet: $hazePixel")
            assertTrue(
                hazePixel.green > hazePixel.red + 0.05f,
                "Haze account sheet over green sidebar should blur green sidebar, not red/black page: $hazePixel",
            )
        } finally {
            DesktopTheme.selectMode(prevThemeMode)
            DesktopAppearanceSettings.setTransparentSidebar(prevTransparentSidebar)
            DesktopAppearanceSettings.setLiquidGlass(prevLiquidGlass)
            DesktopAppearanceSettings.setReduceDynamicBlur(prevReduceBlur)
            DesktopAppearanceSettings.setBlurPreference(DesktopBlurArea.APP_CHROME, prevAppChromeBlur)
            DesktopAppearanceSettings.setBlurPreference(DesktopBlurArea.MENUS_POPUPS, prevMenusBlur)
        }
    }
}
