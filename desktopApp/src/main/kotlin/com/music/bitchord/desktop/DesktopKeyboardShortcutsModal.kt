package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.IconButton
import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable as plainClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch

@Composable
internal fun DesktopKeyboardShortcutsModal(onDismiss: () -> Unit) {
    val reduceMotion by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val closingRef = remember { booleanArrayOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            progress.snapTo(1f)
        } else if (!closingRef[0]) {
            progress.animateTo(1f, tween(durationMillis = 240, easing = MinimalGlassOpenEasing))
        }
    }

    val requestDismiss: () -> Unit = {
        if (!closingRef[0]) {
            if (reduceMotion) {
                onDismiss()
            } else {
                closingRef[0] = true
                scope.launch {
                    progress.animateTo(0f, tween(durationMillis = 160, easing = MinimalGlassCloseEasing))
                    onDismiss()
                }
            }
        }
    }

    DesktopRegisterFlyout(DesktopFlyoutLayer.SHORTCUTS, onDismiss = requestDismiss)

    val scrimColor = Color.Black.copy(alpha = 0.54f)
    val panelScrim = Color.Black.copy(alpha = if (DesktopTheme.isDark) 0.48f else 0.14f)
    val panelForegroundTint = if (DesktopTheme.isDark) {
        Color(0xFF232225).copy(alpha = 0.42f)
    } else {
        Color(0xFFF6F7FA).copy(alpha = 0.54f)
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val availableHeight = maxHeight
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value }
                .background(scrimColor)
                .focusProperties { canFocus = false }
                .plainClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = requestDismiss,
                ),
        )
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .padding(16.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .heightIn(max = (availableHeight - 32.dp).coerceAtLeast(0.dp))
                .graphicsLayer {
                    val v = progress.value
                    val startScale = if (closingRef[0]) 0.97f else 0.965f
                    alpha = v.coerceAtLeast(0.01f)
                    val s = lerp(startScale, 1f, v)
                    scaleX = s
                    scaleY = s
                }
                .desktopDialogGlass(shape, scrim = panelScrim)
                .background(panelForegroundTint, shape),
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .focusProperties { canFocus = false }
                    .plainClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            )
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Keyboard Shortcuts",
                        modifier = Modifier.weight(1f),
                        color = DesktopForeground,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = requestDismiss) {
                        Icon(DesktopIcons.Actions.Close, contentDescription = "Close keyboard shortcuts", tint = DesktopSecondary)
                    }
                }
                Row(
                    Modifier.padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Press", color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                    ShortcutKeycap("Ctrl")
                    ShortcutKeycap("/")
                    Text("to toggle this modal.", color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = (availableHeight - 160.dp).coerceAtLeast(0.dp)),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 22.dp, end = 22.dp, top = 10.dp, bottom = 20.dp,
                    ),
                ) {
                    DesktopShortcutCategory.entries.forEach { category ->
                        item(key = "category:${category.name}") {
                            Text(
                                category.label.uppercase(),
                                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                                color = DesktopSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        items(
                            DesktopShortcut.entries.filter { it.category == category },
                            key = { it.name },
                        ) { shortcut ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    shortcut.label,
                                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                                    color = DesktopForeground,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    shortcut.keycaps.forEach { ShortcutKeycap(it) }
                                }
                            }
                        }
                        item(key = "space:${category.name}") { Spacer(Modifier.height(8.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutKeycap(label: String) {
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, DesktopForeground.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        color = DesktopForeground,
        style = MaterialTheme.typography.labelMedium,
    )
}
