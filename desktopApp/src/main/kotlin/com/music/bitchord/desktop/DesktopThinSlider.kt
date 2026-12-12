package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.handCursor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Apple Music's scrubber, ported from Android's `ThinSlider`. */
@Composable
internal fun DesktopThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    /** Sends a sheen travelling along the bar for as long as it is true. */
    mixing: Boolean = false,
    /**
     * Span of the track, as fractions of its duration, that the next Automix transition is planned
     * to occupy.
     */
    transitionWindow: ClosedFloatingPointRange<Float>? = null,
    idleHeight: Dp = 7.dp,
    activeHeight: Dp = 12.dp,
    activeColor: Color = DesktopForeground.copy(alpha = 0.92f),
    inactiveColor: Color = DesktopForeground.copy(alpha = if (DesktopTheme.isDark) 0.26f else 0.30f),
    /** Halfway between the two track colours: visible against unplayed, invisible under played. */
    markerColor: Color = DesktopForeground.copy(alpha = 0.50f),
    interactive: Boolean = true,
    onValueChangeCancelled: (() -> Unit)? = null,
) {
    var dragging by remember { mutableStateOf(false) }
    val changeValue by rememberUpdatedState(onValueChange)
    val finishChange by rememberUpdatedState(onValueChangeFinished)
    val cancelChange by rememberUpdatedState(onValueChangeCancelled)
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val height by animateDpAsState(
        targetValue = if (dragging) activeHeight else idleHeight,
        animationSpec = if (reduceAnimation) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "sliderHeight",
    )

    // An outgoing fade is paint-only. Removing this modifier also cancels any in-flight drag.
    val gesture = if (interactive) Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var released = false
            dragging = true
            try {
                changeValue((down.position.x / size.width).coerceIn(0f, 1f))
                while (true) {
                    val event = awaitPointerEvent()
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (cancelChange != null && pointer.isConsumed) break
                    if (!pointer.pressed) {
                        released = true
                        pointer.consume()
                        break
                    }
                    if (pointer.positionChanged()) {
                        changeValue((pointer.position.x / size.width).coerceIn(0f, 1f))
                        pointer.consume()
                    }
                }
            } finally {
                dragging = false
                if (released || cancelChange == null) finishChange?.invoke() else cancelChange?.invoke()
            }
        }
    } else Modifier
    Box(
        // Generous invisible hit target around the thin visible bar.
        modifier = modifier.height(activeHeight + 22.dp).then(gesture).handCursor(interactive),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(color = inactiveColor, cornerRadius = radius)
            // Between the two track colours, and drawn *under* the played fill.
            transitionWindow?.let { window ->
                val from = size.width * window.start.coerceIn(0f, 1f)
                val to = size.width * window.endInclusive.coerceIn(0f, 1f)
                if (to > from) {
                    drawRoundRect(
                        color = markerColor,
                        topLeft = Offset(from, 0f),
                        // Never thinner than the bar is tall, so a short transition still reads as
                        // a dot rather than a hairline.
                        size = Size((to - from).coerceAtLeast(size.height), size.height),
                        cornerRadius = radius,
                    )
                }
            }
            val filled = size.width * value.coerceIn(0f, 1f)
            if (filled > 0f && !mixing) {
                drawRoundRect(
                    color = activeColor,
                    size = Size(filled.coerceAtLeast(size.height), size.height),
                    cornerRadius = radius,
                )
            }
        }
        // Composed only while mixing rather than drawn conditionally inside the Canvas above.
        AnimatedVisibility(
            visible = mixing,
            enter = fadeIn(tween(durationMillis = 420)),
            exit = fadeOut(tween(durationMillis = 520)),
        ) {
            DesktopMixSheen(height = height)
        }
    }
}

/**
 * A single soft highlight travelling the length of the bar, over and over, while two tracks are
 * being mixed.
 */
@Composable
private fun DesktopMixSheen(height: Dp) {
    val transition = rememberInfiniteTransition(label = "mixSheen")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "mixSheenPhase",
    )
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val band = size.width * SHEEN_BAND_FRACTION
        // Travels from fully off the left edge to fully off the right, so the highlight enters and
        // leaves rather than materialising mid-bar.
        val centre = -band + (size.width + band * 2f) * phase
        drawRoundRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.95f),
                    1f to Color.Transparent,
                ),
                start = Offset(centre - band / 2f, 0f),
                end = Offset(centre + band / 2f, 0f),
            ),
            cornerRadius = CornerRadius(size.height / 2f),
        )
    }
}

/** Width of the travelling highlight, as a fraction of the whole bar. */
private const val SHEEN_BAND_FRACTION = 0.7f
