package com.music.bitchord.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DesktopFloatingTopBarTest {
    @Test
    fun backForwardAndPipRespectEnabledStateAndTriggerCallbacks() = runDesktopComposeUiTest(width = 800, height = 100) {
        var canGoBack by mutableStateOf(false)
        var canGoForward by mutableStateOf(false)
        var hasSong by mutableStateOf(false)
        var backClicks = 0
        var forwardClicks = 0
        var lyricsClicks = 0
        var queueClicks = 0
        var pipClicks = 0

        setContent {
            MaterialTheme {
                DesktopFloatingTopBar(
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    onBack = { backClicks++ },
                    onForward = { forwardClicks++ },
                    sidePanel = null,
                    onOpenLyrics = { lyricsClicks++ },
                    onOpenQueue = { queueClicks++ },
                    pipOpen = false,
                    hasSong = hasSong,
                    onOpenPip = { pipClicks++ },
                )
            }
        }

        onNodeWithTag("floating-top-nav-pill").assertIsDisplayed()
        onNodeWithTag("floating-top-tools-pill").assertIsDisplayed()

        onNodeWithTag("floating-top-back").assertIsNotEnabled()
        onNodeWithTag("floating-top-forward").assertIsNotEnabled()
        onNodeWithTag("floating-top-pip").assertIsNotEnabled()
        onNodeWithTag("floating-top-lyrics").assertIsEnabled().performClick()
        onNodeWithTag("floating-top-queue").assertIsEnabled().performClick()

        runOnIdle {
            assertEquals(0, backClicks)
            assertEquals(0, forwardClicks)
            assertEquals(0, pipClicks)
            assertEquals(1, lyricsClicks)
            assertEquals(1, queueClicks)
            canGoBack = true
            canGoForward = true
            hasSong = true
        }

        onNodeWithTag("floating-top-back").assertIsEnabled().performClick()
        onNodeWithTag("floating-top-forward").assertIsEnabled().performClick()
        onNodeWithTag("floating-top-pip").assertIsEnabled().performClick()

        runOnIdle {
            assertEquals(1, backClicks)
            assertEquals(1, forwardClicks)
            assertEquals(1, pipClicks)
        }
    }
}
