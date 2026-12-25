package com.music.bitchord.desktop

import com.music.bitchord.playback.karaoke.KaraokeMaskSource
import com.music.bitchord.playback.karaoke.StemCut
import com.music.bitchord.playback.karaoke.StemSeparator
import com.music.bitchord.playback.karaoke.VocalCut
import com.music.bitchord.ui.player.KaraokeMix
import com.music.bitchord.ui.player.KaraokeStem

/**
 * Desktop DSP stage for Karaoke stem mixing:
 * - Full 4-stem [StemCut] when ONNX masks are available and 2-stem fallback is off.
 * - Lightweight 2-stem [VocalCut] when [DesktopAudioExtras.karaokeTwoStemFallback] is enabled.
 * - Real-time stereo mid-side vocal cut when no mask source is available yet.
 */
internal class DesktopKaraokeProcessor(
    private val channels: Int,
    private val sampleRate: Int,
) {
    @Volatile
    var enabled: Boolean = false

    @Volatile
    var source: KaraokeMaskSource? = null

    @Volatile
    private var vocalLevel: Float = 1f

    private val cut = if (channels == 2 && sampleRate > 0) StemCut(channels) else null
    private val vocalCut = if (channels == 2 && sampleRate > 0) VocalCut(channels) else null
    private var output = FloatArray(0)
    private val shares = FloatArray(StemSeparator.STEMS * StemSeparator.BINS)

    /** Latency introduced by the STFT overlap-add window, in microseconds. */
    val latencyUs: Long
        get() = if (enabled && cut != null && sampleRate > 0) {
            StemCut.LATENCY * 1_000_000L / sampleRate
        } else {
            0L
        }

    fun setMix(mix: KaraokeMix) {
        val v = mix[KaraokeStem.Vocals].coerceIn(0f, 1f)
        vocalLevel = v
        val active = cut ?: return
        active.levels[StemSeparator.VOCALS] = v
        active.levels[StemSeparator.DRUMS] = mix[KaraokeStem.Drums].coerceIn(0f, 1f)
        active.levels[StemSeparator.BASS] = mix[KaraokeStem.Bass].coerceIn(0f, 1f)
        active.levels[StemSeparator.OTHER] = mix[KaraokeStem.Other].coerceIn(0f, 1f)
    }

    fun reset(startSample: Long = 0L) {
        cut?.reset(startSample)
        vocalCut?.reset(startSample)
    }

    /**
     * Processes [count] interleaved samples in-place when [enabled] and stereo.
     */
    fun process(samples: FloatArray, count: Int) {
        if (!enabled || count <= 0 || channels != 2) return
        val frames = count / channels
        if (frames <= 0) return
        val maskSource = source
        val useTwoStem = DesktopAudioExtras.karaokeTwoStemFallback.value || maskSource == null

        if (useTwoStem) {
            if (maskSource != null && vocalCut != null) {
                if (output.size < count) output = FloatArray(count)
                vocalCut.level = vocalLevel
                vocalCut.process(samples, frames, output) { centreSample, channel, into ->
                    if (maskSource.sharesAt(centreSample, sampleRate, channel, shares)) {
                        val n = minOf(into.size, StemSeparator.BINS)
                        val vocalBase = StemSeparator.VOCALS * StemSeparator.BINS
                        for (b in 0 until n) into[b] = shares[vocalBase + b]
                        true
                    } else {
                        false
                    }
                }
                output.copyInto(samples, destinationOffset = 0, startIndex = 0, endIndex = frames * channels)
            } else {
                // Zero-model real-time mid/side vocal attenuation when no mask source is ready.
                val lvl = vocalLevel
                if (lvl < 0.999f) {
                    var i = 0
                    val end = frames * 2
                    while (i + 1 < end) {
                        val l = samples[i]
                        val r = samples[i + 1]
                        val mid = (l + r) * 0.5f
                        val side = (l - r) * 0.5f
                        samples[i] = mid * lvl + side
                        samples[i + 1] = mid * lvl - side
                        i += 2
                    }
                }
            }
            return
        }

        val active = cut ?: return
        if (output.size < count) output = FloatArray(count)
        active.process(samples, frames, output) { centreSample, channel, into ->
            if (maskSource.sharesAt(centreSample, sampleRate, channel, shares)) {
                shares.copyInto(into)
                true
            } else {
                false
            }
        }
        output.copyInto(samples, destinationOffset = 0, startIndex = 0, endIndex = frames * channels)
    }
}
