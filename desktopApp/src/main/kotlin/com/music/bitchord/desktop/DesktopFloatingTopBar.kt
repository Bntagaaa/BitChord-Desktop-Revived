package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.icons.BitChordIcons

/**
 * Floating liquid-glass top capsules shown in modern floating-player mode:
 * - Left capsule: Back and Forward history navigation (greyed out when unavailable).
 * - Right capsule: Lyrics, Queue, and Picture-in-Picture only.
 */
@Composable
internal fun DesktopFloatingTopBar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    sidePanel: DesktopSidePanel?,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    pipOpen: Boolean,
    hasSong: Boolean,
    onOpenPip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("floating-top-bar"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiquidGlassCapsule(
            modifier = Modifier
                .registerTitleBarInteractive("floating_top_nav")
                .testTag("floating-top-nav-pill"),
        ) {
            FloatingTopIconButton(
                icon = DesktopIcons.Navigation.ChevronLeft,
                label = "Back",
                enabled = canGoBack,
                active = false,
                onClick = onBack,
                testTag = "floating-top-back",
            )
            FloatingTopIconButton(
                icon = DesktopIcons.Navigation.ChevronRight,
                label = "Forward",
                enabled = canGoForward,
                active = false,
                onClick = onForward,
                testTag = "floating-top-forward",
            )
        }

        LiquidGlassCapsule(
            modifier = Modifier
                .registerTitleBarInteractive("floating_top_tools")
                .testTag("floating-top-tools-pill"),
        ) {
            FloatingTopIconButton(
                icon = BitChordIcons.LyricsQuote,
                label = DesktopStrings["lyrics", "Lyrics"],
                enabled = true,
                active = sidePanel == DesktopSidePanel.LYRICS,
                onClick = onOpenLyrics,
                testTag = "floating-top-lyrics",
            )
            FloatingTopIconButton(
                icon = DesktopIcons.Player.Queue,
                label = DesktopStrings["queue", "Queue"],
                enabled = true,
                active = sidePanel == DesktopSidePanel.QUEUE,
                onClick = onOpenQueue,
                testTag = "floating-top-queue",
            )
            FloatingTopIconButton(
                icon = DesktopIcons.Window.PictureInPicture,
                label = "Picture in picture",
                enabled = hasSong,
                active = pipOpen,
                onClick = onOpenPip,
                testTag = "floating-top-pip",
            )
        }
    }
}

@Composable
private fun LiquidGlassCapsule(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(percent = 50)
    val glassSurface = if (DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.FLOATING_PLAYER)) {
        Modifier.desktopBarGlass(shape, DesktopBlurArea.FLOATING_PLAYER)
    } else {
        Modifier
            .background(DesktopTheme.palette.floatingPlayerSurface, shape)
            .border(0.5.dp, DesktopBarEdge, shape)
    }
    Surface(
        modifier = modifier
            .shadow(
                elevation = 16.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.22f),
                spotColor = Color.Black.copy(alpha = 0.30f),
            )
            .clip(shape)
            .then(glassSurface)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (DesktopTheme.isDark) 0.045f else 0.32f),
                        Color.Transparent,
                        Color.Black.copy(alpha = if (DesktopTheme.isDark) 0.055f else 0.025f),
                    ),
                ),
            ),
        shape = shape,
        color = Color.Transparent,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FloatingTopIconButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val tint = when {
        !enabled -> DesktopSecondary.copy(alpha = 0.38f)
        active -> DesktopAccent
        else -> DesktopForeground
    }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        focusable = false,
    ) {
        DesktopToolbarButton(
            onClick = onClick,
            enabled = enabled,
            size = 32.dp,
            modifier = Modifier.testTag(testTag),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
