package com.music.bitchord.desktop

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopSpatialAudioLimiterTest {

    @Test
    fun `spatial peak limiter caps out-of-phase overs below ceiling without muting`() {
        val sampleRate = 48_000
        val spatial = DesktopSpatialAudio(channels = 2, sampleRate = sampleRate).apply { enabled = true }
        val frames = 512
        val samples = FloatArray(frames * 2)
        for (f in 0 until frames) {
            val s = 0.95f * sin(2.0 * PI * 100.0 * f / sampleRate).toFloat()
            samples[f * 2] = s
            samples[f * 2 + 1] = -s
        }

        spatial.process(samples, samples.size)

        var peak = 0f
        for (sample in samples) peak = maxOf(peak, abs(sample))
        assertTrue(peak <= DesktopPeakLimiter.CEILING + 1e-5f, "Expected peak <= ceiling, got $peak")
        assertTrue(peak > 0.8f, "Expected limiter to preserve widened signal, got $peak")
    }

    @Test
    fun `peak limiter leaves quiet signals untouched and recovers on reset`() {
        val limiter = DesktopPeakLimiter(48_000)
        assertEquals(1.0f, limiter.gainFor(0.5f), 1e-5f)

        val attenuated = limiter.gainFor(2.0f)
        assertTrue(attenuated < 0.5f, "Expected gain reduction on overshoot, got $attenuated")

        limiter.reset()
        assertEquals(1.0f, limiter.gainFor(0.5f), 1e-5f)
    }
}
