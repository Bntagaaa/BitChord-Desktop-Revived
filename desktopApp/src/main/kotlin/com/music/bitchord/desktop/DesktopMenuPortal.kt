package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.clickable
import androidx.compose.foundation.clickable as plainClickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Renders menus in the main window so Haze can sample the actual page below them. */
internal class DesktopMenuPortalState {
    internal val entry: MutableState<DesktopMenuPortalEntry?> = mutableStateOf(null)
    internal val closingOwner: MutableState<Any?> = mutableStateOf(null)
    internal val hiddenAnchorId: MutableState<Any?> = mutableStateOf(null)
    internal var onClosed: () -> Unit = {}
    internal var originInRoot: Offset = Offset.Zero
    private var press: Offset? = null
    private var pressedAt = 0L
    private var closingNotifyDismiss: Boolean = false

    internal fun isAnchorHidden(id: Any?): Boolean = id != null && hiddenAnchorId.value === id

    internal fun show(next: DesktopMenuPortalEntry) {
        val previous = entry.value
        if (previous?.owner === next.owner && closingOwner.value === next.owner) return
        if (previous?.owner === next.owner && previous.anchor == next.anchor &&
            previous.horizontalBiasPx == next.horizontalBiasPx && previous.keepAdjacent == next.keepAdjacent &&
            previous.overlayAnchor == next.overlayAnchor && previous.anchorId === next.anchorId &&
            previous.anchorCornerRadiusPx == next.anchorCornerRadiusPx &&
            previous.content === next.content
        ) return

        val previousWasClosing = previous != null && closingOwner.value === previous.owner
        closingOwner.value = null
        closingNotifyDismiss = false
        entry.value = next
        hiddenAnchorId.value = next.anchorId
        if (previous != null && previous.owner !== next.owner && !previousWasClosing) {
            previous.onDismiss()
        }
    }

    internal fun requestClose(owner: Any, fromDispose: Boolean = false) {
        val current = entry.value ?: return
        if (current.owner !== owner) return
        if (DesktopAppearanceSettings.reduceAnimation.value) {
            entry.value = null
            closingOwner.value = null
            hiddenAnchorId.value = null
            closingNotifyDismiss = false
            onClosed()
            if (!fromDispose) current.onDismiss()
            return
        }
        if (closingOwner.value !== owner) {
            closingNotifyDismiss = !fromDispose
            closingOwner.value = owner
        }
    }

    internal fun completeClose(owner: Any) {
        val current = entry.value ?: return
        if (current.owner !== owner) return
        val shouldNotify = closingNotifyDismiss
        entry.value = null
        closingOwner.value = null
        hiddenAnchorId.value = null
        closingNotifyDismiss = false
        onClosed()
        if (shouldNotify) current.onDismiss()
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
    val overlayAnchor: Boolean = false,
    val anchorId: Any? = null,
    val anchorCornerRadiusPx: Float? = null,
)

internal class DesktopMenuMorphState(reduceAnimation: Boolean) {
    val sizeAnim = Animatable(if (reduceAnimation) 1f else 0f)
    val radiusAnim = Animatable(if (reduceAnimation) 1f else 0f)
    val panelAlphaAnim = Animatable(if (reduceAnimation) 1f else 0f)
    val contentAlphaAnim = Animatable(if (reduceAnimation) 1f else 0f)
    val contentScaleAnim = Animatable(if (reduceAnimation) 1f else DesktopMenuMotion.CONTENT_START_SCALE)

    val sizeProgress: Float get() = sizeAnim.value
    val radiusProgress: Float get() = radiusAnim.value
    val panelAlpha: Float get() = panelAlphaAnim.value
    val contentAlpha: Float get() = contentAlphaAnim.value
    val contentScale: Float get() = contentScaleAnim.value

    var settled by mutableStateOf(reduceAnimation)
    var isClosing by mutableStateOf(false)
    var startWidthPx by mutableFloatStateOf(0f)
    var startHeightPx by mutableFloatStateOf(0f)
    var startRadiusPx by mutableFloatStateOf(0f)
    var pivotX by mutableFloatStateOf(0f)
    var pivotY by mutableFloatStateOf(0f)
    val transformOrigin: TransformOrigin get() = TransformOrigin(pivotX, pivotY)
}

internal val LocalDesktopMenuPortal = staticCompositionLocalOf<DesktopMenuPortalState?> { null }
internal val LocalDesktopMenuMorph = compositionLocalOf<DesktopMenuMorphState?> { null }

/** Only the fullscreen player's popup needs a negative placement bias. */
internal val LocalDesktopMenuHorizontalBias = staticCompositionLocalOf { 0.dp }

/**
 * Immediate, un-dimmed context menu. Keep the existing transparent full-screen
 * hit target for outside-click/Escape dismissal and scrolling protection.
 * Only the menu card uses Haze; nothing draws over the page behind it.
 */
@Composable
internal fun DesktopMenuPortal(state: DesktopMenuPortalState) {
    val shown = state.entry.value ?: return
    val isClosing = state.closingOwner.value === shown.owner
    val focusRequester = remember(shown.owner) { FocusRequester() }
    val reduceAnimation = DesktopAppearanceSettings.reduceAnimation.value
    val morph = remember(shown.owner) { DesktopMenuMorphState(reduceAnimation) }
    var lockedPlaceAbove by remember(shown.owner) { mutableStateOf<Boolean?>(null) }
    var lockedAlignEnd by remember(shown.owner) { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(shown.owner, isClosing) {
        if (!isClosing) {
            focusRequester.requestFocus()
            if (reduceAnimation) {
                morph.sizeAnim.snapTo(1f)
                morph.radiusAnim.snapTo(1f)
                morph.panelAlphaAnim.snapTo(1f)
                morph.contentAlphaAnim.snapTo(1f)
                morph.contentScaleAnim.snapTo(1f)
                morph.settled = true
            } else {
                launch {
                    morph.sizeAnim.animateTo(
                        1f,
                        tween(durationMillis = DesktopMenuMotion.OPEN_SIZE_MS, easing = DesktopMenuMotion.SpringHero),
                    )
                }
                launch {
                    morph.radiusAnim.animateTo(
                        1f,
                        tween(durationMillis = DesktopMenuMotion.OPEN_RADIUS_MS, easing = DesktopMenuMotion.EaseOut),
                    )
                }
                launch {
                    morph.panelAlphaAnim.animateTo(
                        1f,
                        tween(durationMillis = DesktopMenuMotion.OPEN_PANEL_ALPHA_MS, easing = DesktopMenuMotion.EaseOut),
                    )
                }
                launch {
                    morph.contentAlphaAnim.animateTo(
                        1f,
                        tween(
                            durationMillis = DesktopMenuMotion.OPEN_CONTENT_ALPHA_MS,
                            delayMillis = DesktopMenuMotion.OPEN_CONTENT_ALPHA_DELAY_MS,
                            easing = DesktopMenuMotion.EaseOut,
                        ),
                    )
                }
                launch {
                    morph.contentScaleAnim.animateTo(
                        1f,
                        tween(
                            durationMillis = DesktopMenuMotion.OPEN_CONTENT_SCALE_MS,
                            delayMillis = DesktopMenuMotion.OPEN_CONTENT_SCALE_DELAY_MS,
                            easing = DesktopMenuMotion.SpringSoft,
                        ),
                    )
                }
                delay(DesktopMenuMotion.OPEN_SETTLE_MS.toLong())
                morph.settled = true
            }
        } else {
            morph.settled = false
            morph.isClosing = true
            if (reduceAnimation) {
                state.completeClose(shown.owner)
            } else {
                launch {
                    morph.sizeAnim.animateTo(
                        0f,
                        tween(durationMillis = DesktopMenuMotion.CLOSE_SIZE_MS, easing = DesktopMenuMotion.SpringClose),
                    )
                }
                launch {
                    morph.radiusAnim.animateTo(
                        0f,
                        tween(durationMillis = DesktopMenuMotion.CLOSE_RADIUS_MS, easing = DesktopMenuMotion.EaseOut),
                    )
                }
                launch {
                    morph.panelAlphaAnim.animateTo(
                        0f,
                        tween(
                            durationMillis = DesktopMenuMotion.CLOSE_PANEL_ALPHA_MS,
                            delayMillis = DesktopMenuMotion.CLOSE_PANEL_ALPHA_DELAY_MS,
                            easing = DesktopMenuMotion.EaseOut,
                        ),
                    )
                }
                launch {
                    morph.contentAlphaAnim.animateTo(
                        0f,
                        tween(durationMillis = DesktopMenuMotion.CLOSE_CONTENT_ALPHA_MS, easing = DesktopMenuMotion.EaseIn),
                    )
                }
                launch {
                    morph.contentScaleAnim.animateTo(
                        DesktopMenuMotion.CONTENT_START_SCALE,
                        tween(durationMillis = DesktopMenuMotion.CLOSE_CONTENT_SCALE_MS, easing = DesktopMenuMotion.EaseIn),
                    )
                }
                launch {
                    delay(DesktopMenuMotion.CLOSE_REVEAL_ANCHOR_MS.toLong())
                    if (state.hiddenAnchorId.value === shown.anchorId) {
                        state.hiddenAnchorId.value = null
                    }
                }
                delay(DesktopMenuMotion.CLOSE_FINISH_MS.toLong())
                state.completeClose(shown.owner)
            }
        }
    }

    Box(
        Modifier.fillMaxSize()
            .focusRequester(focusRequester)
            .onPreviewKeyEvent {
                if (!isClosing && it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    state.requestClose(shown.owner)
                    true
                } else false
            }
            .focusable(),
    ) {
        val density = LocalDensity.current
        if (!isClosing) {
            Box(
                Modifier.fillMaxSize()
                    .focusProperties { canFocus = false }
                    .plainClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { state.requestClose(shown.owner) }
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
        }
        val margin = with(density) { 12.dp.roundToPx() }
        val overlayPad = with(density) { 8.dp.roundToPx() }
        val minAdjacentHeight = with(density) { 96.dp.roundToPx() }
        Layout(
            content = {
                CompositionLocalProvider(LocalDesktopMenuMorph provides morph) {
                    Box(
                        Modifier.pointerInput(isClosing) {
                            if (isClosing) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        },
                    ) {
                        key(shown.owner) { shown.content() }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val anchor = shown.anchor.translate(-state.originInRoot)
            morph.startWidthPx = 0f
            morph.startHeightPx = 0f
            morph.startRadiusPx = 0f

            val useOverlayAnchor = shown.overlayAnchor && anchor.width > 1f && anchor.height > 1f
            val pad = if (useOverlayAnchor) overlayPad else margin
            val maxWindowWidth = (constraints.maxWidth - 2 * pad).coerceAtLeast(0)
            val maxWindowHeight = (constraints.maxHeight - 2 * pad).coerceAtLeast(0)

            val maxHeight = if (useOverlayAnchor) {
                maxWindowHeight
            } else {
                val below = anchor.bottom.roundToInt() + margin
                val adjacentHeight = maxOf(
                    anchor.top.roundToInt() - 2 * margin,
                    constraints.maxHeight - below - margin,
                )
                if (shown.keepAdjacent && adjacentHeight >= minAdjacentHeight) {
                    minOf(maxWindowHeight, adjacentHeight)
                } else maxWindowHeight
            }

            val child = measurables.single().measure(constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = maxWindowWidth,
                maxHeight = maxHeight,
            ))

            val finalX: Int
            val finalY: Int

            if (useOverlayAnchor) {
                val fitsBelow = anchor.top.roundToInt() + child.height + overlayPad <= constraints.maxHeight
                val fitsAbove = anchor.bottom.roundToInt() - child.height >= overlayPad
                val placeAbove = lockedPlaceAbove ?: (!fitsBelow && fitsAbove)
                if (lockedPlaceAbove == null) lockedPlaceAbove = placeAbove
                val rawY = if (placeAbove) anchor.bottom.roundToInt() - child.height else anchor.top.roundToInt()
                finalY = rawY.coerceIn(
                    overlayPad,
                    (constraints.maxHeight - child.height - overlayPad).coerceAtLeast(overlayPad),
                )

                val leftAligned = anchor.left.roundToInt()
                val rightAligned = anchor.right.roundToInt() - child.width
                val computedAlignEnd = (anchor.center.x >= constraints.maxWidth * 0.5f ||
                    leftAligned + child.width + overlayPad > constraints.maxWidth) &&
                    rightAligned >= overlayPad
                val alignEnd = lockedAlignEnd ?: computedAlignEnd
                if (lockedAlignEnd == null) lockedAlignEnd = alignEnd
                val rawX = if (alignEnd) rightAligned else leftAligned
                finalX = rawX.coerceIn(
                    overlayPad,
                    (constraints.maxWidth - child.width - overlayPad).coerceAtLeast(overlayPad),
                )
            } else {
                val below = anchor.bottom.roundToInt() + margin
                val above = anchor.top.roundToInt() - child.height - margin
                val placeAbove = lockedPlaceAbove ?: (below + child.height + margin > constraints.maxHeight && above >= margin)
                if (lockedPlaceAbove == null) lockedPlaceAbove = placeAbove
                val y = if (placeAbove) above else below
                finalX = (anchor.left.roundToInt() + shown.horizontalBiasPx).coerceIn(
                    margin,
                    (constraints.maxWidth - child.width - margin).coerceAtLeast(margin),
                )
                finalY = y.coerceIn(
                    margin,
                    (constraints.maxHeight - child.height - margin).coerceAtLeast(margin),
                )
            }

            morph.pivotX = if (child.width > 0) {
                ((anchor.center.x - finalX) / child.width.toFloat()).coerceIn(0f, 1f)
            } else 0.5f
            morph.pivotY = if (child.height > 0) {
                ((anchor.center.y - finalY) / child.height.toFloat()).coerceIn(0f, 1f)
            } else 0f

            layout(constraints.maxWidth, constraints.maxHeight) {
                child.place(finalX, finalY)
            }
        }
    }
}
