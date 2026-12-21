package com.music.bitchord.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Snapshot state driving the Samsung One UI inspired wavy playback progress animation.
 *
 * Wave phase and amplitude live in snapshot state read only inside draw scopes so frame ticks
 * redraw the canvas without recomposing parent player layouts.
 */
@Stable
class WavyProgressState internal constructor() {
    internal val amplitudeAnim = Animatable(0f)
    var phase1 by mutableFloatStateOf(0f)
        private set
    var phase2 by mutableFloatStateOf(0f)
        private set
    private var phase1Acc = 0.0
    private var phase2Acc = 0.0

    /** Current wave swell 0..1: rises smoothly while playing and settles flat when paused. */
    val amplitude: Float get() = amplitudeAnim.value

    internal fun advance(dtNanos: Long) {
        val dtSec = dtNanos / 1_000_000_000.0
        phase1Acc = (phase1Acc + dtSec * WAVE_SPEED_PRIMARY) % 1.0
        phase2Acc = (phase2Acc + dtSec * WAVE_SPEED_SECONDARY) % 1.0
        phase1 = phase1Acc.toFloat()
        phase2 = phase2Acc.toFloat()
    }
}

/**
 * Runs the wavy progress bar clock while [enabled] and [playing] are true.
 *
 * When [reduceAnimation] is enabled, continuous frame ticks are skipped while preserving the
 * static wave silhouette during playback.
 */
@Composable
fun rememberWavyProgressState(
    enabled: Boolean,
    playing: Boolean,
    reduceAnimation: Boolean,
): WavyProgressState {
    val state = remember { WavyProgressState() }
    val targetAmplitude = if (enabled && playing) 1f else 0f
    LaunchedEffect(enabled, playing, reduceAnimation) {
        if (reduceAnimation) {
            state.amplitudeAnim.animateTo(targetAmplitude, snap())
        } else {
            state.amplitudeAnim.animateTo(
                targetAmplitude,
                tween(durationMillis = WAVE_SETTLE_MS, easing = FastOutSlowInEasing),
            )
        }
    }
    LaunchedEffect(enabled, playing, reduceAnimation) {
        if (!enabled || reduceAnimation) return@LaunchedEffect
        var lastFrameNanos = Long.MIN_VALUE
        while (playing || state.amplitudeAnim.value > 0.001f) {
            withFrameNanos { frameTimeNanos ->
                if (lastFrameNanos != Long.MIN_VALUE) {
                    val dt = (frameTimeNanos - lastFrameNanos).coerceIn(0L, MAX_WAVE_FRAME_NANOS)
                    state.advance(dt)
                }
                lastFrameNanos = frameTimeNanos
            }
        }
    }
    return state
}

/**
 * Center X coordinate of a circular thumb of [thumbRadius] across a track of [width] so the
 * thumb stays strictly inside `[0, width]` at both `0f` and `1f`.
 */
fun wavyThumbCenterX(fraction: Float, width: Float, thumbRadius: Float): Float {
    val clamped = fraction.coerceIn(0f, 1f)
    val usable = (width - thumbRadius * 2f).coerceAtLeast(0f)
    return thumbRadius.coerceAtMost(width / 2f) + clamped * usable
}

/**
 * Converts a pointer X coordinate inside a track of [width] to a `0f..1f` progress fraction
 * matching [wavyThumbCenterX].
 */
fun wavyPointerFraction(pointerX: Float, width: Float, thumbRadius: Float): Float {
    val usable = width - thumbRadius * 2f
    if (usable <= 1f) return (pointerX / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
    return ((pointerX - thumbRadius) / usable).coerceIn(0f, 1f)
}

/**
 * Draws a centered flat progress track with a perfectly aligned circular thumb dot.
 */
fun DrawScope.drawCenteredProgressTrack(
    fraction: Float,
    thumbRadius: Float,
    trackHeight: Float,
    activeColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
) {
    val centerY = size.height / 2f
    val trackTop = centerY - trackHeight / 2f
    val radius = CornerRadius(trackHeight / 2f)
    val thumbX = wavyThumbCenterX(fraction, size.width, thumbRadius)
    val unplayedWidth = (size.width - thumbX).coerceAtLeast(0f)
    if (unplayedWidth > 0f) {
        drawRoundRect(
            color = inactiveColor,
            topLeft = Offset(thumbX, trackTop),
            size = Size(unplayedWidth, trackHeight),
            cornerRadius = radius,
        )
    }
    if (thumbX > 0f) {
        drawRoundRect(
            color = activeColor,
            topLeft = Offset(0f, trackTop),
            size = Size(thumbX.coerceAtLeast(trackHeight).coerceAtMost(size.width), trackHeight),
            cornerRadius = radius,
        )
    }
    drawCircle(
        color = thumbColor,
        radius = thumbRadius,
        center = Offset(thumbX, centerY),
    )
}

/**
 * Draws the played portion `[0, filledEnd]` as an organic Samsung One UI inspired fluid wave
 * ribbon swelling smoothly around the track and tapering cleanly into the left cap and thumb.
 */
fun DrawScope.drawWavyTrackFill(
    path: Path,
    filledEnd: Float,
    centerY: Float,
    trackHeight: Float,
    maxAmplitude: Float,
    wavelength: Float,
    waveAmplitude: Float,
    phase1: Float,
    phase2: Float,
    color: Color,
) {
    val end = filledEnd.coerceIn(0f, size.width)
    if (end <= 0f) return
    val half = trackHeight / 2f
    val trackTop = centerY - half
    val trackBottom = centerY + half
    if (end <= trackHeight || waveAmplitude <= 0.001f) {
        drawRoundRect(
            color = color,
            topLeft = Offset(0f, trackTop),
            size = Size(end.coerceAtLeast(trackHeight).coerceAtMost(size.width), trackHeight),
            cornerRadius = CornerRadius(half),
        )
        return
    }

    val span = end - half
    val spanScale = (span / (wavelength * 0.42f)).coerceIn(0f, 1f)
    val effectiveAmplitude = maxAmplitude * waveAmplitude * spanScale
    val maxTaper = (wavelength * 0.28f).coerceAtLeast(14.dp.toPx())
    val taper = minOf(span * 0.36f, maxTaper).coerceAtLeast(1f)
    val wavelength2 = wavelength * SECONDARY_WAVELENGTH_RATIO
    val stepPx = 1.dp.toPx().coerceIn(1f, 2f)
    val steps = (span / stepPx).toInt().coerceIn(32, 260)
    val twoPi = (2.0 * PI).toFloat()

    fun swellAt(x: Float): Float {
        val envLeft = cosineTaper(((x - half) / taper).coerceIn(0f, 1f))
        val envRight = cosineTaper(((end - x) / taper).coerceIn(0f, 1f))
        val s1 = 0.5f + 0.5f * sin(twoPi * (x / wavelength - phase1))
        val s2 = 0.5f + 0.5f * sin(twoPi * (x / wavelength2 - phase2) + 1.2f)
        val wave = 0.72f * s1 + 0.28f * s2
        return envLeft * envRight * (0.14f + 0.86f * wave)
    }

    path.reset()
    path.moveTo(half, trackBottom)
    path.arcTo(
        rect = Rect(0f, trackTop, trackHeight, trackBottom),
        startAngleDegrees = 90f,
        sweepAngleDegrees = 180f,
        forceMoveTo = false,
    )
    for (i in 1..steps) {
        val x = half + span * (i / steps.toFloat())
        val topY = trackTop - effectiveAmplitude * TOP_SWELL_SHARE * swellAt(x)
        path.lineTo(x, topY)
    }
    for (i in steps downTo 0) {
        val x = half + span * (i / steps.toFloat())
        val bottomY = trackBottom + effectiveAmplitude * BOTTOM_SWELL_SHARE * swellAt(x)
        path.lineTo(x, bottomY)
    }
    path.close()
    drawPath(path = path, color = color)
}

private fun cosineTaper(t: Float): Float = 0.5f - 0.5f * cos(PI.toFloat() * t)

private const val TOP_SWELL_SHARE = 0.78f
private const val BOTTOM_SWELL_SHARE = 0.22f
private const val WAVE_SPEED_PRIMARY = 0.52
private const val WAVE_SPEED_SECONDARY = 0.31
private const val SECONDARY_WAVELENGTH_RATIO = 1.43f
private const val WAVE_SETTLE_MS = 420
private const val MAX_WAVE_FRAME_NANOS = 100_000_000L
