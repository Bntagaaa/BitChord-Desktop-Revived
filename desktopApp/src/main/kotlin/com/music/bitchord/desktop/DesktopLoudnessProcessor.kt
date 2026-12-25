package com.music.bitchord.desktop

import com.music.bitchord.playback.PeakLimiter
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Per-track loudness normalizer with smooth gain gliding, crossfade blend headroom trim,
 * and a stereo-linked [PeakLimiter] to prevent clipping from EQ boosts or track overlaps.
 *
 * Bypassed automatically when bit-perfect hardware output is active.
 */
internal class DesktopLoudnessProcessor {
    private val limiter = PeakLimiter()
    private var sampleRate = 48_000
    private var currentGain = 1f
    private var currentTrim = 1f
    private var glideCoef = 1f

    @Volatile
    var targetGain: Float = 1f

    @Volatile
    var blendTrimTarget: Float = 1f

    @Volatile
    var enabled: Boolean = false

    fun configure(sampleRate: Int) {
        this.sampleRate = sampleRate.coerceAtLeast(8_000)
        glideCoef = (1.0 - exp(-1.0 / (GLIDE_SECONDS * this.sampleRate))).toFloat()
        limiter.configure(this.sampleRate)
    }

    fun reset() {
        currentGain = 1f
        currentTrim = 1f
        limiter.reset()
    }

    /**
     * Updates the blend headroom trim for equal-power crossfades: `1 / sqrt(inGain + outGain)`.
     * At the equal-power midpoint (`0.707 + 0.707 = 1.414`), this trims ~1.5 dB smoothly.
     */
    fun updateBlendHeadroom(outGain: Float, inGain: Float) {
        val sum = (outGain + inGain).coerceAtLeast(1f)
        blendTrimTarget = (1f / sqrt(sum)).coerceIn(0.5f, 1f)
    }

    /** Processes interleaved float PCM in place across [channels]. */
    fun process(samples: FloatArray, frameCount: Int, channels: Int) {
        if (channels <= 0 || frameCount <= 0) return
        val desiredGain = if (enabled) targetGain.coerceIn(0.25f, 4.0f) else 1f
        val desiredTrim = blendTrimTarget.coerceIn(0.5f, 1f)
        var offset = 0
        for (f in 0 until frameCount) {
            currentGain += (desiredGain - currentGain) * glideCoef
            currentTrim += (desiredTrim - currentTrim) * glideCoef
            val combined = currentGain * currentTrim
            var peak = 0f
            for (c in 0 until channels) {
                val idx = offset + c
                val v = samples[idx] * combined
                samples[idx] = v
                val a = abs(v)
                if (a > peak) peak = a
            }
            val limit = limiter.gainFor(peak)
            if (limit < 1f) {
                for (c in 0 until channels) {
                    samples[offset + c] *= limit
                }
            }
            offset += channels
        }
    }

    companion object {
        private const val GLIDE_SECONDS = 0.08
    }
}
