package com.music.bitchord.desktop

import com.music.bitchord.playback.PeakLimiter
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Per-track loudness normalizer with automatic RMS loudness leveling (~-14 LUFS),
 * smooth gain gliding, crossfade blend headroom trim, and a stereo-linked [PeakLimiter]
 * to prevent clipping from EQ boosts or track overlaps.
 *
 * Bypassed automatically when bit-perfect hardware output is active.
 */
internal class DesktopLoudnessProcessor {
    private val limiter = PeakLimiter()
    private var sampleRate = 48_000
    private var currentGain = 1f
    private var currentTrim = 1f
    private var glideCoef = 1f
    private var rmsCoef = 0.001f
    private var smoothedPower = TARGET_RMS * TARGET_RMS
    private var autoGainTarget = 1f

    @Volatile
    var targetGain: Float = 0f

    @Volatile
    var blendTrimTarget: Float = 1f

    @Volatile
    var enabled: Boolean = false

    fun configure(sampleRate: Int) {
        this.sampleRate = sampleRate.coerceAtLeast(8_000)
        glideCoef = (1.0 - exp(-1.0 / (GLIDE_SECONDS * this.sampleRate))).toFloat()
        rmsCoef = (1.0 - exp(-1.0 / (RMS_WINDOW_SECONDS * this.sampleRate))).toFloat()
        limiter.configure(this.sampleRate)
    }

    fun reset() {
        currentGain = 1f
        currentTrim = 1f
        smoothedPower = TARGET_RMS * TARGET_RMS
        autoGainTarget = 1f
        targetGain = 0f
        limiter.reset()
    }

    /**
     * Updates the blend headroom trim for equal-power crossfades: `1 / sqrt(inGain + outGain)`.
     */
    fun updateBlendHeadroom(outGain: Float, inGain: Float) {
        val sum = (outGain + inGain).coerceAtLeast(1f)
        blendTrimTarget = (1f / sqrt(sum)).coerceIn(0.5f, 1f)
    }

    /** Processes interleaved float PCM in place across [channels]. */
    fun process(samples: FloatArray, frameCount: Int, channels: Int) {
        if (channels <= 0 || frameCount <= 0) return
        val desiredTrim = blendTrimTarget.coerceIn(0.5f, 1f)
        var offset = 0
        for (f in 0 until frameCount) {
            if (enabled && targetGain <= 0f) {
                var sumSq = 0f
                for (c in 0 until channels) {
                    val v = samples[offset + c]
                    sumSq += v * v
                }
                val framePower = sumSq / channels
                // Gate near-silence so quiet tails/intros do not pump noise floor.
                if (framePower > SILENCE_GATE_POWER) {
                    smoothedPower += (framePower - smoothedPower) * rmsCoef
                    val rms = sqrt(smoothedPower.coerceAtLeast(1e-6f))
                    autoGainTarget = (TARGET_RMS / rms).coerceIn(0.5f, 2.0f)
                }
            }
            val desiredGain = when {
                !enabled -> 1f
                targetGain > 0f -> targetGain.coerceIn(0.25f, 4.0f)
                else -> autoGainTarget
            }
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
        private const val RMS_WINDOW_SECONDS = 2.0
        private const val TARGET_RMS = 0.18f // roughly -14 dBFS / LUFS listening target
        private const val SILENCE_GATE_POWER = 0.0004f // ~-34 dBFS
    }
}
