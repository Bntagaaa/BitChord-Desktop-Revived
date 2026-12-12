package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.clickable
import androidx.compose.foundation.clickable as plainClickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Renders menus in the main window so Haze can sample the actual page below them. */
internal class DesktopMenuPortalState {
    internal val entry: MutableState<DesktopMenuPortalEntry?> = mutableStateOf(null)
    internal var onClosed: () -> Unit = {}
    internal var originInRoot: Offset = Offset.Zero
    private var press: Offset? = null
    private var pressedAt = 0L

    internal fun show(next: DesktopMenuPortalEntry) {
        val previous = entry.value
        if (previous?.owner === next.owner && previous.anchor == next.anchor &&
            previous.horizontalBiasPx == next.horizontalBiasPx && previous.keepAdjacent == next.keepAdjacent &&
            previous.content === next.content
        ) return

        entry.value = next
        if (previous?.owner !== next.owner) previous?.onDismiss?.invoke()
    }

    internal fun recordPress(position: Offset) {
        press = position + originInRoot
        pressedAt = System.nanoTime()
    }

    internal fun recentPress(): Rect? = press
        ?.takeIf { System.nanoTime() - pressedAt < 500_000_000L }
        ?.let { Rect(it, Size.Zero) }
}

internal fun Modifier.desktopMenuPointer(state: DesktopMenuPortalState): Modifier =
    onGloballyPositioned { state.originInRoot = it.positionInRoot() }
        .pointerInput(state) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press) {
                        event.changes.firstOrNull()?.let { state.recordPress(it.position) }
                    }
                }
            }
        }

internal data class DesktopMenuPortalEntry(
    val owner: Any,
    val horizontalBiasPx: Int = 0,
    val anchor: Rect,
    val onDismiss: () -> Unit,
    val content: @Composable () -> Unit,
    val keepAdjacent: Boolean = false,
)

internal val LocalDesktopMenuPortal = staticCompositionLocalOf<DesktopMenuPortalState?> { null }
/** Only the fullscreen player's popup needs a negative placement bias. */
internal val LocalDesktopMenuHorizontalBias = staticCompositionLocalOf { 0.dp }

private class PortalPlacementState {
    var origin: TransformOrigin = TransformOrigin(0.5f, 0f)
    var placedAbove: Boolean = false
}

/**
 * Immediate, un-dimmed context menu. Keep the existing transparent full-screen
 * hit target for outside-click/Escape dismissal and scrolling protection.
 * Only the menu card uses Haze; nothing draws over the page behind it.
 */
@Composable
internal fun DesktopMenuPortal(state: DesktopMenuPortalState) {
    val shown = state.entry.value ?: return
    val focusRequester = remember(shown.owner) { FocusRequester() }
    val reduceAnimation = DesktopAppearanceSettings.reduceAnimation.value
    val enterAlpha = remember(shown.owner) { Animatable(if (reduceAnimation) 1f else 0f) }
    val enterScale = remember(shown.owner) { Animatable(if (reduceAnimation) 1f else 0.93f) }
    val enterOffsetProgress = remember(shown.owner) { Animatable(if (reduceAnimation) 0f else 1f) }
    val placement = remember(shown.owner) { PortalPlacementState() }

    LaunchedEffect(shown.owner) {
        focusRequester.requestFocus()
        if (reduceAnimation) {
            enterAlpha.snapTo(1f)
            enterScale.snapTo(1f)
            enterOffsetProgress.snapTo(0f)
        } else {
            launch { enterAlpha.animateTo(1f, tween(durationMillis = 140, easing = FastOutSlowInEasing)) }
            launch {
                enterScale.animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                )
            }
            launch { enterOffsetProgress.animateTo(0f, tween(durationMillis = 160, easing = FastOutSlowInEasing)) }
        }
    }

    Box(
        Modifier.fillMaxSize()
            .focusRequester(focusRequester)
            .onPreviewKeyEvent {
                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    shown.onDismiss()
                    true
                } else false
            }
            .focusable(),
    ) {
        val density = LocalDensity.current
        Box(
            Modifier.fillMaxSize()
                .focusProperties { canFocus = false }
                .plainClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { shown.onDismiss() }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                },
        )
        val margin = with(density) { 12.dp.roundToPx() }
        val minAdjacentHeight = with(density) { 96.dp.roundToPx() }
        val enterShiftPx = with(density) { 6.dp.toPx() }
        Layout(
            content = {
                Box(
                    Modifier.graphicsLayer {
                        alpha = enterAlpha.value
                        scaleX = enterScale.value
                        scaleY = enterScale.value
                        translationY = (if (placement.placedAbove) enterShiftPx else -enterShiftPx) * enterOffsetProgress.value
                        transformOrigin = placement.origin
                    },
                ) {
                    key(shown.owner) { shown.content() }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val anchor = shown.anchor.translate(-state.originInRoot)
            val below = anchor.bottom.roundToInt() + margin
            val maxWindowHeight = (constraints.maxHeight - 2 * margin).coerceAtLeast(0)
            val adjacentHeight = maxOf(
                anchor.top.roundToInt() - 2 * margin,
                constraints.maxHeight - below - margin,
            )
            val maxHeight = if (shown.keepAdjacent && adjacentHeight >= minAdjacentHeight) {
                minOf(maxWindowHeight, adjacentHeight)
            } else maxWindowHeight
            val child = measurables.single().measure(constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = (constraints.maxWidth - 2 * margin).coerceAtLeast(0),
                maxHeight = maxHeight,
            ))
            val above = anchor.top.roundToInt() - child.height - margin
            val placeAbove = below + child.height + margin > constraints.maxHeight && above >= margin
            val y = if (placeAbove) above else below
            val x = (anchor.left.roundToInt() + shown.horizontalBiasPx).coerceIn(
                margin, (constraints.maxWidth - child.width - margin).coerceAtLeast(margin),
            )
            val finalY = y.coerceIn(
                margin, (constraints.maxHeight - child.height - margin).coerceAtLeast(margin),
            )
            val pivotX = if (child.width > 0) {
                ((anchor.center.x - x) / child.width.toFloat()).coerceIn(0.1f, 0.9f)
            } else 0.5f
            placement.origin = TransformOrigin(pivotX, if (placeAbove) 1f else 0f)
            placement.placedAbove = placeAbove
            layout(constraints.maxWidth, constraints.maxHeight) {
                child.place(x, finalY)
            }
        }
    }
}
