package com.music.bitchord.desktop

import com.music.bitchord.playback.karaoke.KaraokeMaskSource
import com.music.bitchord.playback.karaoke.StemCut
import com.music.bitchord.playback.karaoke.StemSeparator
import com.music.bitchord.ui.player.KaraokeMix
import com.music.bitchord.ui.player.KaraokeStem

/**
 * Desktop DSP stage for Karaoke stem mixing ([StemCut]), operating on interleaved stereo PCM.
 */
internal class DesktopKaraokeProcessor(
    private val channels: Int,
    private val sampleRate: Int,
) {
    @Volatile
    var enabled: Boolean = false

    @Volatile
    var source: KaraokeMaskSource? = null

    private val cut = if (channels == 2 && sampleRate > 0) StemCut(channels) else null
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
        val active = cut ?: return
        active.levels[StemSeparator.VOCALS] = mix[KaraokeStem.Vocals].coerceIn(0f, 1f)
        active.levels[StemSeparator.DRUMS] = mix[KaraokeStem.Drums].coerceIn(0f, 1f)
        active.levels[StemSeparator.BASS] = mix[KaraokeStem.Bass].coerceIn(0f, 1f)
        active.levels[StemSeparator.OTHER] = mix[KaraokeStem.Other].coerceIn(0f, 1f)
    }

    fun reset(startSample: Long = 0L) {
        cut?.reset(startSample)
    }

    /**
     * Processes [count] interleaved samples in-place when [enabled] and stereo.
     */
    fun process(samples: FloatArray, count: Int) {
        if (!enabled || count <= 0) return
        val active = cut ?: return
        val frames = count / channels
        if (frames <= 0) return
        if (output.size < count) output = FloatArray(count)
        val maskSource = source
        active.process(samples, frames, output) { centreSample, channel, into ->
            val src = maskSource ?: return@process false
            if (src.sharesAt(centreSample, sampleRate, channel, shares)) {
                shares.copyInto(into)
                true
            } else {
                false
            }
        }
        output.copyInto(samples, destinationOffset = 0, startIndex = 0, endIndex = frames * channels)
    }
}
