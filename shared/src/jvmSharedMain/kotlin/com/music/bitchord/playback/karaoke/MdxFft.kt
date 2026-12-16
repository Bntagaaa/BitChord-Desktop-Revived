package com.music.bitchord.playback.karaoke

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * In-place 6144-point (`3 * 2048`) mixed-radix FFT and stereo periodic-Hann STFT front-end
 * for UVR MDX-Net models (`n_fft = 6144`, `hop = 1024`, `dim_f = 2048`, `frames = 256`).
 */
internal object MdxFft {
    const val SIZE = 6144
    private const val SUB = 2048

    private val COS_SUB = FloatArray(SUB / 2) { cos(2 * PI * it / SUB).toFloat() }
    private val SIN_SUB = FloatArray(SUB / 2) { sin(2 * PI * it / SUB).toFloat() }
    private val REVERSED_SUB = IntArray(SUB).also { table ->
        var j = 0
        for (i in 1 until SUB) {
            var bit = SUB shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            table[i] = j
        }
    }

    // Twiddle factors W_6144^(n0 * k) for n0 in {1, 2}, k in [0, 2048).
    private val TW1_RE = FloatArray(SUB) { cos(2 * PI * it / SIZE).toFloat() }
    private val TW1_IM = FloatArray(SUB) { sin(2 * PI * it / SIZE).toFloat() }
    private val TW2_RE = FloatArray(SUB) { cos(4 * PI * it / SIZE).toFloat() }
    private val TW2_IM = FloatArray(SUB) { sin(4 * PI * it / SIZE).toFloat() }

    private val WINDOW = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / SIZE)).toFloat() }
    private val SQRT3_2 = kotlin.math.sqrt(3.0).toFloat() * 0.5f

    private fun fft2048(re: FloatArray, im: FloatArray, sign: Float) {
        for (i in 0 until SUB) {
            val j = REVERSED_SUB[i]
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var length = 2
        while (length <= SUB) {
            val half = length / 2
            val stride = SUB / length
            var start = 0
            while (start < SUB) {
                for (k in 0 until half) {
                    val wr = COS_SUB[k * stride]
                    val wi = sign * SIN_SUB[k * stride]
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
    }

    /** In-place 6144-point complex FFT; inverse is scaled by 1/N. */
    fun transform(
        re: FloatArray,
        im: FloatArray,
        inverse: Boolean = false,
        r0: FloatArray = FloatArray(SUB),
        i0: FloatArray = FloatArray(SUB),
        r1: FloatArray = FloatArray(SUB),
        i1: FloatArray = FloatArray(SUB),
        r2: FloatArray = FloatArray(SUB),
        i2: FloatArray = FloatArray(SUB),
    ) {
        val sign = if (inverse) 1f else -1f
        for (n1 in 0 until SUB) {
            val base = n1 * 3
            r0[n1] = re[base]; i0[n1] = im[base]
            r1[n1] = re[base + 1]; i1[n1] = im[base + 1]
            r2[n1] = re[base + 2]; i2[n1] = im[base + 2]
        }
        fft2048(r0, i0, sign)
        fft2048(r1, i1, sign)
        fft2048(r2, i2, sign)

        val sinW3 = sign * SQRT3_2
        for (k in 0 until SUB) {
            val aRe = r0[k]
            val aIm = i0[k]

            val w1r = TW1_RE[k]
            val w1i = sign * TW1_IM[k]
            val bRe = r1[k] * w1r - i1[k] * w1i
            val bIm = r1[k] * w1i + i1[k] * w1r

            val w2r = TW2_RE[k]
            val w2i = sign * TW2_IM[k]
            val cRe = r2[k] * w2r - i2[k] * w2i
            val cIm = r2[k] * w2i + i2[k] * w2r

            val sumBCRe = bRe + cRe
            val sumBCIm = bIm + cIm
            val diffBCRe = bRe - cRe
            val diffBCIm = bIm - cIm

            re[k] = aRe + sumBCRe
            im[k] = aIm + sumBCIm

            val halfRe = aRe - 0.5f * sumBCRe
            val halfIm = aIm - 0.5f * sumBCIm
            val rotRe = -sinW3 * diffBCIm
            val rotIm = sinW3 * diffBCRe

            re[k + SUB] = halfRe + rotRe
            im[k + SUB] = halfIm + rotIm
            re[k + 2 * SUB] = halfRe - rotRe
            im[k + 2 * SUB] = halfIm - rotIm
        }
        if (inverse) {
            for (i in 0 until SIZE) {
                re[i] /= SIZE
                im[i] /= SIZE
            }
        }
    }

    private fun reflectPad(samples: FloatArray, padded: FloatArray, paddedSamples: Int) {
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
     * Stereo unnormalized Hann STFT into `[L_re, L_im, R_re, R_im]` (`[1, 4, dimF, frames]`)
     * using 2-channel real FFT packing.
     */
    fun spectrumStereo(
        left: FloatArray,
        right: FloatArray,
        into: FloatArray,
        hop: Int,
        dimF: Int,
        frames: Int,
        paddedSamples: Int,
        pLeft: FloatArray = FloatArray(paddedSamples + SIZE),
        pRight: FloatArray = FloatArray(paddedSamples + SIZE),
        re: FloatArray = FloatArray(SIZE),
        im: FloatArray = FloatArray(SIZE),
        r0: FloatArray = FloatArray(SUB),
        i0: FloatArray = FloatArray(SUB),
        r1: FloatArray = FloatArray(SUB),
        i1: FloatArray = FloatArray(SUB),
        r2: FloatArray = FloatArray(SUB),
        i2: FloatArray = FloatArray(SUB),
    ) {
        reflectPad(left, pLeft, paddedSamples)
        reflectPad(right, pRight, paddedSamples)
        val planeStride = dimF * frames
        val lReBase = 0
        val lImBase = planeStride
        val rReBase = 2 * planeStride
        val rImBase = 3 * planeStride
        for (frame in 0 until frames) {
            val offset = frame * hop
            for (t in 0 until SIZE) {
                val w = WINDOW[t]
                re[t] = pLeft[offset + t] * w
                im[t] = pRight[offset + t] * w
            }
            transform(re, im, inverse = false, r0 = r0, i0 = i0, r1 = r1, i1 = i1, r2 = r2, i2 = i2)

            into[lReBase + frame] = re[0]
            into[lImBase + frame] = 0f
            into[rReBase + frame] = im[0]
            into[rImBase + frame] = 0f

            for (bin in 1 until dimF) {
                val mirror = SIZE - bin
                val reK = re[bin]
                val imK = im[bin]
                val reM = re[mirror]
                val imM = im[mirror]
                val rowOffset = bin * frames + frame
                into[lReBase + rowOffset] = 0.5f * (reK + reM)
                into[lImBase + rowOffset] = 0.5f * (imK - imM)
                into[rReBase + rowOffset] = 0.5f * (imK + imM)
                into[rImBase + rowOffset] = 0.5f * (reM - reK)
            }
        }
    }
}
