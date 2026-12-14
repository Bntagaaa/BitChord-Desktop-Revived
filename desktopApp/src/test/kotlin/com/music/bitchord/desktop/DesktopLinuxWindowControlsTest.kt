package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.music.bitchord.desktop.LinuxWindowControlButton.CLOSE
import com.music.bitchord.desktop.LinuxWindowControlButton.MAXIMIZE
import com.music.bitchord.desktop.LinuxWindowControlButton.MINIMIZE
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopLinuxWindowControlsTest {
    @Test
    fun `parses GTK button layouts for trailing, leading, split, and empty configurations`() {
        assertEquals(
            LinuxWindowControlLayout(emptyList(), listOf(MINIMIZE, CLOSE)),
            parseGtkButtonLayout("':minimize,close'"),
        )
        assertEquals(
            LinuxWindowControlLayout(emptyList(), listOf(CLOSE)),
            parseGtkButtonLayout("'appmenu:close'"),
        )
        assertEquals(
            LinuxWindowControlLayout(listOf(CLOSE, MINIMIZE, MAXIMIZE), emptyList()),
            parseGtkButtonLayout("close,minimize,maximize:"),
        )
        assertEquals(
            LinuxWindowControlLayout(listOf(CLOSE), listOf(MINIMIZE, MAXIMIZE)),
            parseGtkButtonLayout("icon,close:minimize,spacer,maximize,menu"),
        )
        assertEquals(
            LinuxWindowControlLayout(listOf(MINIMIZE, CLOSE), listOf(MAXIMIZE)),
            parseGtkButtonLayout("minimize,minimize,close:maximize,unknown"),
        )
        assertEquals(
            LinuxWindowControlLayout(listOf(CLOSE, MINIMIZE), emptyList()),
            parseGtkButtonLayout("close,minimize"),
        )
        assertEquals(LinuxWindowControlLayout.EMPTY, parseGtkButtonLayout(":"))
        assertEquals(LinuxWindowControlLayout.EMPTY, parseGtkButtonLayout(""))
    }

    @Test
    fun `parses KWin kdecoration2 button layouts and defaults`() {
        assertEquals(
            LinuxWindowControlLayout(emptyList(), listOf(MINIMIZE, MAXIMIZE, CLOSE)),
            parseKwinButtonLayout(null),
        )
        assertEquals(
            LinuxWindowControlLayout(emptyList(), listOf(MINIMIZE, CLOSE)),
            parseKwinButtonLayout(
                """
                [org.kde.kdecoration2]
                ButtonsOnLeft=M
                ButtonsOnRight=IX
                """.trimIndent(),
            ),
        )
        assertEquals(
            LinuxWindowControlLayout(listOf(CLOSE), listOf(MINIMIZE, MAXIMIZE)),
            parseKwinButtonLayout(
                """
                [org.kde.kdecoration2][${'$'}i]
                ButtonsOnLeft=MSX
                ButtonsOnRight=HIAFBL_
                """.trimIndent(),
            ),
        )
        assertEquals(
            LinuxWindowControlLayout.EMPTY,
            parseKwinButtonLayout(
                """
                [org.kde.kdecoration2]
                ButtonsOnLeft=
                ButtonsOnRight=
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `parses XFCE xfwm4 button layouts`() {
        assertEquals(
            LinuxWindowControlLayout(emptyList(), listOf(MINIMIZE, MAXIMIZE, CLOSE)),
            parseXfwmButtonLayout("O|SHMC"),
        )
        assertEquals(
            LinuxWindowControlLayout(listOf(CLOSE, MAXIMIZE, MINIMIZE), emptyList()),
            parseXfwmButtonLayout("CMH|"),
        )
        assertEquals(LinuxWindowControlLayout.EMPTY, parseXfwmButtonLayout("|"))
    }

    @Test
    fun `parses KDE negative color for Breeze close hover`() {
        val color = parseKdeNegativeColor(
            """
            [Colors:Window]
            ForegroundNegative=218,68,83
            """.trimIndent(),
        )
        assertEquals(Color(218 / 255f, 68 / 255f, 83 / 255f), color)
        assertNull(parseKdeNegativeColor("[Colors:Window]\nForegroundNegative=invalid"))
        assertNull(parseKdeNegativeColor(null))
    }

    @Test
    fun `detects GNOME and KDE Breeze styles with override support`() {
        assertEquals(
            LinuxWindowControlStyle.GNOME,
            detectLinuxWindowControlStyle("GNOME", "gnome", "gnome", null, null),
        )
        assertEquals(
            LinuxWindowControlStyle.KDE_BREEZE,
            detectLinuxWindowControlStyle("KDE", "plasma", "plasma", null, null),
        )
        assertEquals(
            LinuxWindowControlStyle.KDE_BREEZE,
            detectLinuxWindowControlStyle(null, null, null, "true", null),
        )
        assertEquals(
            LinuxWindowControlStyle.KDE_BREEZE,
            detectLinuxWindowControlStyle("GNOME", "gnome", "gnome", null, "kde"),
        )
        assertEquals(
            LinuxWindowControlStyle.GNOME,
            detectLinuxWindowControlStyle("KDE", "plasma", "plasma", "true", "gnome"),
        )
    }

    @Test
    fun `detects tiling window managers without false positives`() {
        assertTrue(isTilingWindowManager("niri", "niri", null))
        assertTrue(isTilingWindowManager("Hyprland", null, null))
        assertTrue(isTilingWindowManager("sway", null, null))
        assertFalse(isTilingWindowManager("GNOME", "gnome", "gnome"))
        assertFalse(isTilingWindowManager("KDE", "plasma", "plasma"))
    }

    @Test
    fun `computes Linux titlebar metrics and UI scale compensation`() {
        assertEquals(48.dp, DesktopLinuxCaptionMetrics.titleBarHeight(100))
        assertEquals(60.dp, DesktopLinuxCaptionMetrics.titleBarHeight(80))
        assertEquals(38.4.dp, DesktopLinuxCaptionMetrics.titleBarHeight(125))

        assertEquals(0.dp, DesktopLinuxCaptionMetrics.sideInset(0, LinuxWindowControlStyle.GNOME))
        // 10 + 28*2 + 6*1 + 8 = 80dp
        assertEquals(80.dp, DesktopLinuxCaptionMetrics.sideInset(2, LinuxWindowControlStyle.GNOME, 100))
        // 10 + 28*3 + 6*2 + 8 = 114dp
        assertEquals(114.dp, DesktopLinuxCaptionMetrics.sideInset(3, LinuxWindowControlStyle.GNOME, 100))
        // 10 + 28*3 + 4*2 + 8 = 110dp
        assertEquals(110.dp, DesktopLinuxCaptionMetrics.sideInset(3, LinuxWindowControlStyle.KDE_BREEZE, 100))
        // 80 * (100 / 80) = 100dp
        assertEquals(100.dp, DesktopLinuxCaptionMetrics.sideInset(2, LinuxWindowControlStyle.GNOME, 80))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `renders caption buttons in configured positions and registers interactive hit rects`() = runDesktopComposeUiTest {
        val registry = DesktopTitleBarHitTestRegistry()
        var minimized = 0
        var maximized = 0
        var closed = 0

        setContent {
            CompositionLocalProvider(LocalDesktopTitleBarHitTestRegistry provides registry) {
                Box(Modifier.fillMaxWidth()) {
                    DesktopLinuxCaptionButtonCluster(
                        buttons = listOf(CLOSE),
                        style = LinuxWindowControlStyle.GNOME,
                        isMaximized = false,
                        isLeading = true,
                        forceLightContent = false,
                        kdeCloseHoverColor = DEFAULT_KDE_CLOSE_COLOR,
                        onMinimize = { minimized++ },
                        onToggleMaximize = { maximized++ },
                        onClose = { closed++ },
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                    DesktopLinuxCaptionButtonCluster(
                        buttons = listOf(MINIMIZE, MAXIMIZE),
                        style = LinuxWindowControlStyle.KDE_BREEZE,
                        isMaximized = false,
                        isLeading = false,
                        forceLightContent = false,
                        kdeCloseHoverColor = DEFAULT_KDE_CLOSE_COLOR,
                        onMinimize = { minimized++ },
                        onToggleMaximize = { maximized++ },
                        onClose = { closed++ },
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
            }
        }

        val closeNode = onNodeWithContentDescription(DesktopStrings["close", "Close"])
        val minimizeNode = onNodeWithContentDescription("Minimize")
        val maximizeNode = onNodeWithContentDescription("Maximize")

        closeNode.assertIsDisplayed().performClick()
        minimizeNode.assertIsDisplayed().performClick()
        maximizeNode.assertIsDisplayed().performClick()

        runOnIdle {
            assertEquals(1, closed)
            assertEquals(1, minimized)
            assertEquals(1, maximized)
            assertTrue(registry.interactiveRects.containsKey("linux_caption_lead_0"))
            assertTrue(registry.interactiveRects.containsKey("linux_caption_trail_0"))
            assertTrue(registry.interactiveRects.containsKey("linux_caption_trail_1"))
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `aligns Now Playing top controls with Linux caption buttons at non-100 percent UI scale`() = runDesktopComposeUiTest {
        DesktopWindowMode.exit()
        val uiScalePercent = 90
        val leadingButtons = listOf(CLOSE)
        val trailingButtons = listOf(MINIMIZE, MAXIMIZE)
        val style = LinuxWindowControlStyle.GNOME
        val immersiveState = DesktopLinuxImmersiveState(
            active = true,
            legacyTopBar = false,
            theme = LinuxWindowControlTheme(
                style = style,
                layout = LinuxWindowControlLayout(leadingButtons, trailingButtons),
            ),
            titleBarHeight = DesktopLinuxCaptionMetrics.titleBarHeight(uiScalePercent),
            leadingInset = DesktopLinuxCaptionMetrics.sideInset(leadingButtons.size, style, uiScalePercent),
            trailingInset = DesktopLinuxCaptionMetrics.sideInset(trailingButtons.size, style, uiScalePercent),
            contentLeadingInset = 0.dp,
            pageTrailingInset = DesktopLinuxCaptionMetrics.sideInset(trailingButtons.size, style, uiScalePercent),
        )

        setContent {
            CompositionLocalProvider(
                LocalDesktopSystemDensity provides Density(2f, 1f),
                LocalDensity provides Density(1.8f, 1f),
                LocalDesktopLinuxImmersive provides immersiveState,
            ) {
                Box(Modifier.size(600.dp, 300.dp)) {
                    DesktopPlayerSheet(
                        visible = true,
                        onDismiss = {},
                        dragToDismiss = false,
                        onOpenPip = {},
                    ) { _, _ -> }
                    DesktopLinuxCaptionButtonCluster(
                        buttons = leadingButtons,
                        style = style,
                        isMaximized = false,
                        isLeading = true,
                        forceLightContent = true,
                        kdeCloseHoverColor = DEFAULT_KDE_CLOSE_COLOR,
                        onMinimize = {},
                        onToggleMaximize = {},
                        onClose = {},
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                    DesktopLinuxCaptionButtonCluster(
                        buttons = trailingButtons,
                        style = style,
                        isMaximized = false,
                        isLeading = false,
                        forceLightContent = true,
                        kdeCloseHoverColor = DEFAULT_KDE_CLOSE_COLOR,
                        onMinimize = {},
                        onToggleMaximize = {},
                        onClose = {},
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
            }
        }

        val closeBounds = onNodeWithContentDescription(DesktopStrings["close", "Close"])
            .fetchSemanticsNode().boundsInRoot
        val minimizeCaptionBounds = onNodeWithContentDescription("Minimize")
            .fetchSemanticsNode().boundsInRoot
        val dismissBounds = onNodeWithContentDescription("Minimize player")
            .fetchSemanticsNode().boundsInRoot
        val pipBounds = onNodeWithContentDescription("Picture in picture")
            .fetchSemanticsNode().boundsInRoot
        val fullscreenBounds = onNodeWithContentDescription("Toggle fullscreen")
            .fetchSemanticsNode().boundsInRoot

        val captionCenterY = (closeBounds.top + closeBounds.bottom) / 2f
        val minimizeCaptionCenterY = (minimizeCaptionBounds.top + minimizeCaptionBounds.bottom) / 2f
        val dismissCenterY = (dismissBounds.top + dismissBounds.bottom) / 2f
        val pipCenterY = (pipBounds.top + pipBounds.bottom) / 2f
        val fullscreenCenterY = (fullscreenBounds.top + fullscreenBounds.bottom) / 2f

        assertTrue(abs(minimizeCaptionCenterY - captionCenterY) <= 1f)
        assertTrue(
            abs(dismissCenterY - captionCenterY) <= 1f,
            "Expected Minimize player centerY ($dismissCenterY) to match caption centerY ($captionCenterY)",
        )
        assertTrue(
            abs(pipCenterY - captionCenterY) <= 1f,
            "Expected PiP centerY ($pipCenterY) to match caption centerY ($captionCenterY)",
        )
        assertTrue(
            abs(fullscreenCenterY - captionCenterY) <= 1f,
            "Expected Toggle fullscreen centerY ($fullscreenCenterY) to match caption centerY ($captionCenterY)",
        )
        assertTrue(
            dismissBounds.left >= closeBounds.right,
            "Expected Minimize player (${dismissBounds.left}) clear of leading caption button (${closeBounds.right})",
        )
        assertTrue(
            fullscreenBounds.right <= minimizeCaptionBounds.left,
            "Expected Toggle fullscreen (${fullscreenBounds.right}) clear of trailing caption button (${minimizeCaptionBounds.left})",
        )
    }

    @Test
    fun `persists system title bar preference with integrated title bar as default`() {
        val previous = DesktopAppearanceSettings.useSystemTitleBar.value
        try {
            assertFalse(previous)
            DesktopAppearanceSettings.setUseSystemTitleBar(true)
            assertTrue(DesktopAppearanceSettings.useSystemTitleBar.value)
            assertTrue(DesktopPersistence().boolean(DesktopAppearanceSettings.KEY_USE_SYSTEM_TITLE_BAR, false))
            DesktopAppearanceSettings.setUseSystemTitleBar(false)
            assertFalse(DesktopAppearanceSettings.useSystemTitleBar.value)
        } finally {
            DesktopAppearanceSettings.setUseSystemTitleBar(previous)
        }
    }
}
