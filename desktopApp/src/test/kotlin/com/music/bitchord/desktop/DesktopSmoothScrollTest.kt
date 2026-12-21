package com.music.bitchord.desktop

import com.music.bitchord.desktop.runtime.SharedLoadCache
import com.music.bitchord.ui.screens.DesktopScrollInputClassifier
import com.music.bitchord.ui.screens.DesktopSmoothScrollPhysics
import com.music.bitchord.ui.screens.isDiscreteMouseWheelDelta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopSmoothScrollTest {

    @Test
    fun msdPhysicsSettlesToTargetWithoutOvershoot() {
        val physics = DesktopSmoothScrollPhysics()
        val target = 104f
        physics.addDelta(target)

        var traveled = 0f
        var frames = 0
        while (physics.isActive && frames < 120) {
            val step = physics.step(1f / 60f)
            assertTrue(step >= 0f, "Critically damped spring must not oscillate backwards: $step")
            traveled += step
            frames++
        }

        assertFalse(physics.isActive, "Physics should settle cleanly within 120 frames")
        assertTrue(abs(traveled - target) < 1f, "Expected ~$target px traveled, got $traveled")
    }

    @Test
    fun msdPhysicsStacksVelocityAndReversesCrisply() {
        val physics = DesktopSmoothScrollPhysics()
        physics.addDelta(104f)
        physics.step(1f / 60f)
        val velocityAfterOne = physics.velocityPxPerSec
        assertTrue(velocityAfterOne > 0f)

        // Second notch in same direction preserves momentum and grows remaining distance.
        val remainingBefore = physics.remainingPx
        physics.addDelta(104f)
        assertTrue(physics.remainingPx > remainingBefore + 100f)
        assertEquals(velocityAfterOne, physics.velocityPxPerSec)

        // Opposite notch immediately cancels stale momentum for responsive reversal.
        physics.addDelta(-104f)
        assertEquals(-104f, physics.remainingPx)
        assertEquals(0f, physics.velocityPxPerSec)
    }

    @Test
    fun discreteMouseWheelDetectionSeparatesTouchpadAndSyntheticJumps() {
        assertTrue(isDiscreteMouseWheelDelta(0f, 1f))
        assertTrue(isDiscreteMouseWheelDelta(0f, -2f))
        assertTrue(isDiscreteMouseWheelDelta(0f, 0.5f))

        // Precision touchpad fractional deltas pass through 1:1.
        assertFalse(isDiscreteMouseWheelDelta(0f, 0.12f))
        assertFalse(isDiscreteMouseWheelDelta(0f, -0.31f))
        // Horizontal gestures pass through.
        assertFalse(isDiscreteMouseWheelDelta(1f, 0.2f))
        // Huge synthetic test jumps pass through.
        assertFalse(isDiscreteMouseWheelDelta(0f, 1500f))
    }

    @Test
    fun windowsScrollClassifierSeparatesWheelTicksFromPrecisionTouchpad() {
        val classifier = DesktopScrollInputClassifier(isWindows = true)
        var nowNs = 1_000_000_000L

        // Discrete mouse wheel notches spaced 50ms apart receive smoothing.
        assertTrue(classifier.shouldSmoothWheel(0f, 1f, nowNs))
        nowNs += 50_000_000L
        assertTrue(classifier.shouldSmoothWheel(0f, -1f, nowNs))
        nowNs += 50_000_000L
        assertTrue(classifier.shouldSmoothWheel(0f, 2f, nowNs))

        // Windows precision touchpad half-steps stay 1:1 native.
        classifier.reset()
        assertFalse(classifier.shouldSmoothWheel(0f, 0.5f, nowNs))
        assertFalse(classifier.shouldSmoothWheel(0f, -0.5f, nowNs + 10_000_000L))
        assertFalse(classifier.shouldSmoothWheel(0f, 1.5f, nowNs + 20_000_000L))

        // Precision touchpad swipe hitting 1.0f mid-gesture stays latched 1:1 native,
        // and recovers to mouse wheel smoothing after 450ms idle.
        classifier.reset()
        nowNs = 2_000_000_000L
        assertFalse(classifier.shouldSmoothWheel(0f, 0.2f, nowNs))
        nowNs += 10_000_000L
        assertFalse(classifier.shouldSmoothWheel(0f, 0.5f, nowNs))
        nowNs += 10_000_000L
        assertFalse(classifier.shouldSmoothWheel(0f, 1.0f, nowNs))
        nowNs += 10_000_000L
        assertFalse(classifier.shouldSmoothWheel(0f, 0.75f, nowNs))
        nowNs += 10_000_000L
        assertFalse(classifier.shouldSmoothWheel(0f, 1.0f, nowNs))
        nowNs += 450_000_000L
        assertTrue(classifier.shouldSmoothWheel(0f, 1.0f, nowNs))

        // Horizontal scroll latches touchpad mode.
        classifier.reset()
        nowNs = 3_000_000_000L
        assertFalse(classifier.shouldSmoothWheel(0.4f, 0.0f, nowNs))
        nowNs += 50_000_000L
        assertFalse(classifier.shouldSmoothWheel(0f, 1.0f, nowNs))
    }

    @Test
    fun sharedLoadCachePeekReturnsCachedValueSynchronously() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val cache = SharedLoadCache<String, String>(scope, budgetBytes = 1024, sizeOf = { it.length.toLong() })
        try {
            assertNull(cache.peek("k1"))
            val loaded = cache.load("k1") { "thumbnail-data" }
            assertEquals("thumbnail-data", loaded)
            assertEquals("thumbnail-data", cache.peek("k1"))
            cache.clear()
            assertNull(cache.peek("k1"))
        } finally {
            cache.close()
            scope.cancel()
        }
    }
}
