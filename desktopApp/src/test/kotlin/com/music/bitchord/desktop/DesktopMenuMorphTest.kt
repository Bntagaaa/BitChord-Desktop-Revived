package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopMenuMorphTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun springCurvesMatchElectronEndpointsAndOvershoot() {
        assertEquals(0f, DesktopMenuMotion.SpringHero.transform(0f), 1e-4f)
        assertEquals(1f, DesktopMenuMotion.SpringHero.transform(1f), 1e-4f)
        val heroPeak = (0..100).maxOf { DesktopMenuMotion.SpringHero.transform(it / 100f) }
        assertTrue(heroPeak in 1.019f..1.021f, "Expected SpringHero overshoot ~1.0199, got $heroPeak")

        assertEquals(0f, DesktopMenuMotion.SpringSoft.transform(0f), 1e-4f)
        assertEquals(1f, DesktopMenuMotion.SpringSoft.transform(1f), 1e-4f)
        val softPeak = (0..100).maxOf { DesktopMenuMotion.SpringSoft.transform(it / 100f) }
        assertTrue(softPeak in 1.007f..1.009f, "Expected SpringSoft overshoot ~1.0077, got $softPeak")

        assertEquals(0f, DesktopMenuMotion.SpringClose.transform(0f), 1e-4f)
        assertEquals(1f, DesktopMenuMotion.SpringClose.transform(1f), 1e-4f)
        val closePeak = (0..100).maxOf { DesktopMenuMotion.SpringClose.transform(it / 100f) }
        assertTrue(closePeak <= 1.001f, "Expected SpringClose critically damped <= 1.001, got $closePeak")
    }

    @Test
    fun openMorphExpandsFromAnchorOver500MsAndSettles() {
        val oldReduce = DesktopAppearanceSettings.reduceAnimation.value
        DesktopAppearanceSettings.setReduceAnimation(false)
        try {
            val portal = DesktopMenuPortalState()
            val anchorId = Any()
            val open = mutableStateOf(false)
            var capturedMorph: DesktopMenuMorphState? = null
            compose.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalDesktopMenuPortal provides portal) {
                        Box(Modifier.size(800.dp, 600.dp)) {
                            if (open.value) {
                                DesktopMenuSurface(
                                    onDismiss = { open.value = false },
                                    anchor = Rect(500f, 100f, 534f, 134f),
                                    overlayAnchor = true,
                                    anchorId = anchorId,
                                    modifier = Modifier.testTag("morph-menu"),
                                ) {
                                    capturedMorph = LocalDesktopMenuMorph.current
                                    Box(Modifier.fillMaxWidth().height(160.dp)) { Text("Item") }
                                }
                            }
                            DesktopMenuPortal(portal)
                        }
                    }
                }
            }

            compose.mainClock.autoAdvance = false
            compose.runOnIdle { open.value = true }
            compose.mainClock.advanceTimeBy(32)

            assertTrue(portal.isAnchorHidden(anchorId), "Anchor should hide while menu is opening")
            val morph = assertNotNull(capturedMorph)
            assertFalse(morph.settled, "Menu should not be settled at 32ms")
            assertTrue(morph.sizeProgress < 0.5f, "Size morph should still be expanding at 32ms: ${morph.sizeProgress}")
            assertEquals(DesktopMenuCorner.TOP_END, morph.corner)

            compose.mainClock.advanceTimeBy(520)
            assertTrue(morph.settled, "Menu should settle after 520ms")
            assertEquals(1f, morph.sizeProgress, 0.01f)
            assertEquals(1f, morph.contentAlpha, 0.01f)
            assertEquals(1f, morph.contentScale, 0.01f)
        } finally {
            DesktopAppearanceSettings.setReduceAnimation(oldReduce)
        }
    }

    @Test
    fun closeMorphCollapsesOver310MsAndRevealsAnchorAt190Ms() {
        val oldReduce = DesktopAppearanceSettings.reduceAnimation.value
        DesktopAppearanceSettings.setReduceAnimation(false)
        try {
            val portal = DesktopMenuPortalState()
            val anchorId = Any()
            val open = mutableStateOf(true)
            var dismisses = 0
            var closedEvents = 0
            portal.onClosed = { closedEvents++ }
            compose.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalDesktopMenuPortal provides portal) {
                        Box(Modifier.size(800.dp, 600.dp).testTag("root")) {
                            if (open.value) {
                                DesktopMenuSurface(
                                    onDismiss = {
                                        dismisses++
                                        open.value = false
                                    },
                                    anchor = Rect(100f, 100f, 134f, 134f),
                                    overlayAnchor = true,
                                    anchorId = anchorId,
                                    modifier = Modifier.testTag("morph-menu"),
                                ) {
                                    Box(Modifier.fillMaxWidth().height(160.dp)) { Text("Action") }
                                }
                            }
                            DesktopMenuPortal(portal)
                        }
                    }
                }
            }

            compose.waitForIdle()
            compose.onNodeWithTag("morph-menu").assertIsDisplayed()

            compose.mainClock.autoAdvance = false
            compose.onNodeWithTag("root").performMouseInput { click(Offset(10f, 10f)) }
            compose.mainClock.advanceTimeBy(150)

            assertNotNull(portal.closingOwner.value, "Portal should be in closing morph at 150ms")
            assertTrue(portal.isAnchorHidden(anchorId), "Anchor should stay hidden until 190ms")
            assertEquals(0, closedEvents)
            compose.onNodeWithTag("morph-menu").assertIsDisplayed()

            compose.mainClock.advanceTimeBy(60)
            assertFalse(portal.isAnchorHidden(anchorId), "Anchor should reveal at 190ms (checked at 210ms)")

            compose.mainClock.advanceTimeBy(130)
            compose.waitForIdle()
            assertNull(portal.entry.value)
            assertNull(portal.closingOwner.value)
            assertEquals(1, closedEvents)
            assertEquals(1, dismisses)
            compose.onNodeWithTag("morph-menu").assertDoesNotExist()
        } finally {
            DesktopAppearanceSettings.setReduceAnimation(oldReduce)
        }
    }

    @Test
    fun reduceAnimationOpensAndClosesImmediately() {
        val oldReduce = DesktopAppearanceSettings.reduceAnimation.value
        DesktopAppearanceSettings.setReduceAnimation(true)
        try {
            val portal = DesktopMenuPortalState()
            val open = mutableStateOf(false)
            var capturedMorph: DesktopMenuMorphState? = null
            var closedEvents = 0
            portal.onClosed = { closedEvents++ }
            compose.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalDesktopMenuPortal provides portal) {
                        Box(Modifier.size(800.dp, 600.dp).testTag("root")) {
                            if (open.value) {
                                DesktopMenuSurface(
                                    onDismiss = { open.value = false },
                                    anchor = Rect(100f, 100f, 134f, 134f),
                                    overlayAnchor = true,
                                    modifier = Modifier.testTag("morph-menu"),
                                ) {
                                    capturedMorph = LocalDesktopMenuMorph.current
                                    Box(Modifier.fillMaxWidth().height(120.dp)) { Text("Instant") }
                                }
                            }
                            DesktopMenuPortal(portal)
                        }
                    }
                }
            }

            compose.mainClock.autoAdvance = false
            compose.runOnIdle { open.value = true }
            compose.mainClock.advanceTimeBy(32)
            val morph = assertNotNull(capturedMorph)
            assertTrue(morph.settled)
            assertEquals(1f, morph.sizeProgress)

            compose.onNodeWithTag("root").performMouseInput { click(Offset(10f, 10f)) }
            compose.mainClock.advanceTimeBy(16)
            assertNull(portal.entry.value)
            assertEquals(1, closedEvents)
            compose.onNodeWithTag("morph-menu").assertDoesNotExist()
        } finally {
            DesktopAppearanceSettings.setReduceAnimation(oldReduce)
        }
    }
}
