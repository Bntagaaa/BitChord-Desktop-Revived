package com.music.bitchord.playback.karaoke

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * In-place radix-2 FFT of [SIZE] points, for Karaoke's stem separator and its cut. The
 * inverse is scaled by 1/N. Not thread-safe only in the sense that the caller owns the
 * arrays; the tables are shared and read-only.
 */
internal object KaraokeFft {
    const val SIZE = 4096

    private val COS = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
    private val SIN = FloatArray(SIZE / 2) { sin(2 * PI * it / SIZE).toFloat() }
    private val REVERSED = IntArray(SIZE).also { table ->
        var j = 0
        for (i in 1 until SIZE) {
            var bit = SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            table[i] = j
        }
    }

    fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until SIZE) {
            val j = REVERSED[i]
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        val sign = if (inverse) 1f else -1f
        var length = 2
        while (length <= SIZE) {
            val half = length / 2
            val stride = SIZE / length
            var start = 0
            while (start < SIZE) {
                for (k in 0 until half) {
                    val wr = COS[k * stride]
                    val wi = sign * SIN[k * stride]
                    val a = start + k
                    val b = a + half
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
                start += length
            }
            length = length shl 1
        }
        if (inverse) for (i in 0 until SIZE) {
            re[i] /= SIZE
            im[i] /= SIZE
        }
    }

    internal fun reflectPad(samples: FloatArray, padded: FloatArray, paddedSamples: Int) {
        val half = SIZE / 2
        val copyCount = minOf(samples.size, paddedSamples)
        samples.copyInto(padded, half, 0, copyCount)
        if (copyCount < paddedSamples) padded.fill(0f, half + copyCount, half + paddedSamples)
        for (i in 1..half) {
            padded[half - i] = if (i < samples.size) samples[i] else 0f
            val tailIdx = paddedSamples - 1 - i
            padded[half + paddedSamples - 1 + i] = if (tailIdx < samples.size) samples[tailIdx] else 0f
        }
    }

    /**
     * Stereo STFT into `[L_re, L_im, R_re, R_im]` using 2-channel real FFT packing
     * (`z = left + j*right`), halving the number of complex FFTs per segment (676 -> 338).
     */
    internal fun spectrumStereo(
        left: FloatArray,
        right: FloatArray,
        into: FloatArray,
        hop: Int,
        bins: Int,
        frames: Int,
        paddedSamples: Int,
        pLeft: FloatArray = FloatArray(paddedSamples + SIZE),
        pRight: FloatArray = FloatArray(paddedSamples + SIZE),
        re: FloatArray = FloatArray(SIZE),
        im: FloatArray = FloatArray(SIZE),
    ) {
        reflectPad(left, pLeft, paddedSamples)
        reflectPad(right, pRight, paddedSamples)
        val norm = 1f / kotlin.math.sqrt(SIZE.toFloat())
        val halfNorm = 0.5f * norm
        val planeStride = bins * frames
        val lReBase = 0
        val lImBase = planeStride
        val rReBase = 2 * planeStride
        val rImBase = 3 * planeStride
        val nyquist = SIZE / 2
        for (frame in 0 until frames) {
            val offset = frame * hop
            pLeft.copyInto(re, 0, offset, offset + SIZE)
            pRight.copyInto(im, 0, offset, offset + SIZE)
            transform(re, im, inverse = false)

            into[lReBase + frame] = re[0] * norm
            into[lImBase + frame] = 0f
            into[rReBase + frame] = im[0] * norm
            into[rImBase + frame] = 0f

            into[lReBase + nyquist * frames + frame] = re[nyquist] * norm
            into[lImBase + nyquist * frames + frame] = 0f
            into[rReBase + nyquist * frames + frame] = im[nyquist] * norm
            into[rImBase + nyquist * frames + frame] = 0f

            for (bin in 1 until nyquist) {
                val mirror = SIZE - bin
                val reK = re[bin]
                val imK = im[bin]
                val reM = re[mirror]
                val imM = im[mirror]
                val rowOffset = bin * frames + frame
                into[lReBase + rowOffset] = (reK + reM) * halfNorm
                into[lImBase + rowOffset] = (imK - imM) * halfNorm
                into[rReBase + rowOffset] = (imK + imM) * halfNorm
                into[rImBase + rowOffset] = (reM - reK) * halfNorm
            }
        }
    }
}
