package com.music.bitchord.ui.screens

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Enables Zen/Firefox-style Mass-Spring-Damper (MSD) smooth wheel scrolling on desktop
 * scrollable containers. Disabled by default in shared UI so Android and non-desktop tests
 * retain default scroll behavior unless explicitly opted in.
 */
val LocalDesktopSmoothScrollEnabled = staticCompositionLocalOf { false }

/**
 * Critically-damped Mass-Spring-Damper (MSD) physics accumulator for discrete mouse wheel ticks.
 * Accumulates momentum on consecutive wheel notches, reverses crisply when the user changes
 * direction, and settles cleanly without overshoot.
 */
class DesktopSmoothScrollPhysics(
    private val omegaRadPerSec: Float = DEFAULT_OMEGA_RAD_PER_SEC,
) {
    var remainingPx: Float = 0f
        private set
    var velocityPxPerSec: Float = 0f
        private set

    val isActive: Boolean
        get() = abs(remainingPx) >= SETTLE_EPSILON_PX || abs(velocityPxPerSec) >= SETTLE_VELOCITY_PX_PER_SEC

    fun addDelta(deltaPx: Float) {
        if (deltaPx == 0f) return
        // Crisp direction reversal: drop stale momentum from the opposite direction.
        if (remainingPx != 0f && sign(remainingPx) != sign(deltaPx)) {
            remainingPx = deltaPx
            velocityPxPerSec = 0f
        } else {
            remainingPx += deltaPx
        }
    }

    /** Advances one frame by [dtSeconds] and returns the pixel delta to dispatch. */
    fun step(dtSeconds: Float): Float {
        val dt = dtSeconds.coerceIn(MIN_DT_SECONDS, MAX_DT_SECONDS)
        if (!isActive) {
            val finalDelta = remainingPx
            reset()
            return finalDelta
        }
        val accel = omegaRadPerSec * omegaRadPerSec * remainingPx - 2f * omegaRadPerSec * velocityPxPerSec
        velocityPxPerSec += accel * dt
        val delta = velocityPxPerSec * dt
        // Guard against overshooting the remaining target on low frame rates.
        return if (abs(delta) >= abs(remainingPx) && sign(delta) == sign(remainingPx) &&
            abs(remainingPx) < SNAP_THRESHOLD_PX
        ) {
            val finalDelta = remainingPx
            reset()
            finalDelta
        } else {
            remainingPx -= delta
            delta
        }
    }

    fun reset() {
        remainingPx = 0f
        velocityPxPerSec = 0f
    }

    companion object {
        /** ~22 rad/s critically-damped spring: snappy initial kick, silky ~240ms settle. */
        const val DEFAULT_OMEGA_RAD_PER_SEC = 22f
        private const val MIN_DT_SECONDS = 1f / 240f
        /** Cap dt so a single composition/GC frame spike never causes a jarring visual jump. */
        private const val MAX_DT_SECONDS = 1f / 45f
        private const val SETTLE_EPSILON_PX = 0.45f
        private const val SETTLE_VELOCITY_PX_PER_SEC = 4f
        private const val SNAP_THRESHOLD_PX = 2f
    }
}

/**
 * Distinguishes discrete mouse-wheel notches (integer / half-integer steps) from precision
 * touchpad gestures (dense fractional deltas) and synthetic test jumps so only mouse wheels
 * receive MSD smoothing while touchpads stay 1:1 native.
 */
fun isDiscreteMouseWheelDelta(dx: Float, dy: Float): Boolean {
    val absY = abs(dy)
    if (absY < 0.45f || absY > 12f) return false
    if (abs(dx) > absY * 0.5f) return false
    val doubled = absY * 2f
    val nearestHalf = doubled.roundToInt().toFloat()
    return abs(doubled - nearestHalf) < 0.08f
}

private fun isWindowsHost(): Boolean =
    System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)

/**
 * Stateful scroll-input classifier that separates discrete mouse wheel ticks from precision
 * touchpad gestures and inertia frames. On Windows, WM_MOUSEWHEEL ticks are exact integer
 * multiples of WHEEL_DELTA (1.0, 2.0, ...), whereas precision touchpads emit high-frequency
 * fractional deltas (including 0.5 steps and occasional 1.0/2.0 frames mid-swipe) that must
 * stay 1:1 native.
 */
class DesktopScrollInputClassifier(
    private val isWindows: Boolean = isWindowsHost(),
) {
    private var touchpadLatchUntilNanos: Long = 0L
    private var lastEventNanos: Long = 0L
    private var lastAbsY: Float = 0f

    fun shouldSmoothWheel(dx: Float, dy: Float, nowNanos: Long = System.nanoTime()): Boolean {
        val absX = abs(dx)
        val absY = abs(dy)
        if (absX > 0.01f) {
            touchpadLatchUntilNanos = nowNanos + TOUCHPAD_LATCH_NANOS
            lastEventNanos = nowNanos
            lastAbsY = absY
            return false
        }
        if (absY < 0.0001f || absY > 12f) {
            return false
        }

        val isDiscreteShape = if (isWindows) {
            absY >= 0.96f && abs(absY - absY.roundToInt().toFloat()) < 0.02f
        } else {
            isDiscreteMouseWheelDelta(dx, dy)
        }

        if (!isDiscreteShape) {
            touchpadLatchUntilNanos = nowNanos + TOUCHPAD_LATCH_NANOS
            lastEventNanos = nowNanos
            lastAbsY = absY
            return false
        }

        if (nowNanos < touchpadLatchUntilNanos) {
            touchpadLatchUntilNanos = nowNanos + TOUCHPAD_LATCH_NANOS
            lastEventNanos = nowNanos
            lastAbsY = absY
            return false
        }

        if (isWindows &&
            lastEventNanos != 0L &&
            (nowNanos - lastEventNanos) < HIGH_RATE_DELTA_WINDOW_NANOS &&
            abs(absY - lastAbsY) > 0.01f
        ) {
            touchpadLatchUntilNanos = nowNanos + TOUCHPAD_LATCH_NANOS
            lastEventNanos = nowNanos
            lastAbsY = absY
            return false
        }

        lastEventNanos = nowNanos
        lastAbsY = absY
        return true
    }

    fun reset() {
        touchpadLatchUntilNanos = 0L
        lastEventNanos = 0L
        lastAbsY = 0f
    }

    private companion object {
        const val TOUCHPAD_LATCH_NANOS = 400_000_000L
        const val HIGH_RATE_DELTA_WINDOW_NANOS = 22_000_000L
    }
}

private val WHEEL_STEP_DP = 104.dp

/**
 * Attaches Zen/Firefox-style MSD smooth wheel scrolling to any vertical [ScrollableState]
 * (`LazyListState`, `LazyGridState`, or `ScrollState`) when [LocalDesktopSmoothScrollEnabled]
 * is active. Precision touchpad gestures, horizontal scrolls, and Ctrl/Shift wheel combos
 * pass through untouched.
 */
fun Modifier.desktopSmoothWheelScroll(state: ScrollableState): Modifier = composed {
    val enabled = LocalDesktopSmoothScrollEnabled.current
    if (!enabled) return@composed this

    val density = LocalDensity.current
    val stepPx = with(density) { WHEEL_STEP_DP.toPx() }
    val scope = rememberCoroutineScope()
    val physics = remember(state) { DesktopSmoothScrollPhysics() }
    val classifier = remember(state) { DesktopScrollInputClassifier() }
    val jobHolder = remember(state) { arrayOfNulls<Job>(1) }

    LaunchedEffect(state) {
        // Ensure stale momentum is cleared if the scrollable state instance changes.
        physics.reset()
        classifier.reset()
    }

    this.pointerInput(state, stepPx) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                if (event.keyboardModifiers.isShiftPressed || event.keyboardModifiers.isCtrlPressed) continue

                val change = event.changes.firstOrNull() ?: continue
                if (change.isConsumed) continue

                val delta = change.scrollDelta
                if (!classifier.shouldSmoothWheel(delta.x, delta.y)) {
                    // Touchpad or non-wheel input: drop any pending wheel animation and pass through 1:1.
                    physics.reset()
                    jobHolder[0]?.cancel()
                    jobHolder[0] = null
                    continue
                }

                val targetDeltaPx = delta.y * stepPx
                val scrollingForward = targetDeltaPx > 0f
                val canScroll = if (scrollingForward) state.canScrollForward else state.canScrollBackward
                if (!canScroll) {
                    physics.reset()
                    continue
                }

                // Consume the discrete wheel tick before Compose's default MouseWheelScrollable
                // so our MSD spring drives the scroll state smoothly.
                change.consume()
                physics.addDelta(targetDeltaPx)

                if (jobHolder[0]?.isActive != true) {
                    jobHolder[0] = scope.launch {
                        try {
                            // Use state.scroll(UserInput) instead of dispatchRawDelta so
                            // state.isScrollInProgress stays true during the entire glide.
                            // That lets PausedWhileScrolling pause animated artwork / video clips
                            // and yields cleanly if the user grabs a scrollbar.
                            state.scroll(MutatePriority.UserInput) {
                                var lastFrameNanos = 0L
                                while (physics.isActive) {
                                    val frameDeltaPx = withFrameNanos { frameNanos ->
                                        val dt = if (lastFrameNanos == 0L) {
                                            1f / 60f
                                        } else {
                                            (frameNanos - lastFrameNanos) / 1_000_000_000f
                                        }
                                        lastFrameNanos = frameNanos
                                        physics.step(dt)
                                    }
                                    if (frameDeltaPx == 0f) continue
                                    val consumed = scrollBy(frameDeltaPx)
                                    // Hit the top or bottom boundary: stop immediately instead of fighting it.
                                    if (abs(consumed) < abs(frameDeltaPx) * 0.5f && abs(frameDeltaPx) > 1f) {
                                        physics.reset()
                                        break
                                    }
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            physics.reset()
                            throw cancelled
                        }
                    }
                }
            }
        }
    }
}
