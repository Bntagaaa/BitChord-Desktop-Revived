package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class DesktopSidebarHeaderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun expandedHeaderShowsBackBrandAndCollapseToggle() {
        var backClicks = 0
        var toggleClicks = 0

        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(196.dp)) {
                    DesktopSidebarHeader(
                        collapsed = false,
                        canGoBack = true,
                        onBack = { backClicks++ },
                        onToggleCollapse = { toggleClicks++ },
                    )
                }
            }
        }

        compose.onNodeWithTag("sidebar_back_button").assertIsDisplayed().assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("BitChord").assertIsDisplayed()
        compose.onNodeWithContentDescription("Collapse sidebar").assertIsDisplayed().performClick()

        assertEquals(1, backClicks)
        assertEquals(1, toggleClicks)
    }

    @Test
    fun expandedHeaderDisablesBackWhenHistoryEmpty() {
        var backClicks = 0

        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(196.dp)) {
                    DesktopSidebarHeader(
                        collapsed = false,
                        canGoBack = false,
                        onBack = { backClicks++ },
                        onToggleCollapse = {},
                    )
                }
            }
        }

        compose.onNodeWithTag("sidebar_back_button").assertIsDisplayed().assertIsNotEnabled()
        assertEquals(0, backClicks)
    }

    @Test
    fun collapsedHeaderUsesBitChordLogoToExpandAndKeepsBackButton() {
        var backClicks = 0
        var toggleClicks = 0

        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(48.dp)) {
                    DesktopSidebarHeader(
                        collapsed = true,
                        canGoBack = true,
                        onBack = { backClicks++ },
                        onToggleCollapse = { toggleClicks++ },
                    )
                }
            }
        }

        compose.onNodeWithContentDescription("Expand sidebar").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Collapse sidebar").assertDoesNotExist()
        compose.onNodeWithContentDescription("BitChord").assertDoesNotExist()
        compose.onNodeWithTag("sidebar_back_button").assertIsDisplayed().assertIsEnabled().performClick()

        assertEquals(1, toggleClicks)
        assertEquals(1, backClicks)
    }
}
