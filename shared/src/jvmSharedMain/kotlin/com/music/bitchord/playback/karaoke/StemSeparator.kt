package com.music.bitchord.playback.karaoke

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.music.bitchord.playback.smart.AnalysisLog
import java.io.File
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Karaoke's stem separator: SCNet (MIT, github.com/starrytong/SCNet), as exported by
 * demixr/scnet-executorch v0.1.2, splitting a 7.8 s segment into drums, bass, other and
 * vocals.
 *
 * The export keeps the STFT and its normalisation outside the model; this does them as the
 * official SCNet does: a rectangular-window, `normalized` STFT of [FFT] every [HOP], centred
 * (reflect-padded), the right edge padded to an odd number of hops, and the whole spectrum
 * shifted and scaled by its mean and standard deviation. The model returns each stem's
 * complex spectrum on the same frames.
 *
 * What Karaoke keeps of that is each stem's share of every bin's power ([Stems]), on the
 * frame grid the cut reads by (frame `f` centred on sample `f * HOP` at [RATE]): the cut then
 * turns each bin to the sliders' levels weighted by those shares, so with every slider at
 * 100% the song plays as it is.
 */
class StemSeparator(
    /** Where the model lives, resolved when a session is first needed. */
    private val modelPath: () -> String,
    private val threads: Int,
    private val useArena: Boolean = false,
    private val configureSession: (OrtSession.SessionOptions) -> Unit = {},
) {
    /**
     * Each stem's share of every bin, 0 none of it to 255 all of it, `[stem][channel][bin][frame]`
     * over the segment's real frames.
     */
    class Stems(val values: ByteArray, val frames: Int) {
        fun share(stem: Int, channel: Int, bin: Int, frame: Int): Int =
            values[((stem * CHANNELS + channel) * BINS + bin) * frames + frame].toInt() and 0xFF
    }

    /** The stems of one segment, and how long working them out took (for the device check). */
    class Result(val stems: Stems, val millis: Long)

    @Volatile private var session: OrtSession? = null
    @Volatile private var acceleratorDisabled = false
    @Volatile private var usingAccelerator = false
    private val lock = Any()

    // Reusable buffers to avoid ~50 MB+ of churn per 7.8 s segment; released in close().
    private var inputArray: FloatArray? = null
    private var inputBuffer: ByteBuffer? = null
    private var paddedLeft: FloatArray? = null
    private var paddedRight: FloatArray? = null
    private var fftRe: FloatArray? = null
    private var fftIm: FloatArray? = null
    private var stemReRows0: Array<FloatArray>? = null
    private var stemImRows0: Array<FloatArray>? = null
    private var stemReRows1: Array<FloatArray>? = null
    private var stemImRows1: Array<FloatArray>? = null

    private fun session(): OrtSession? {
        session?.let { return it }
        synchronized(lock) {
            session?.let { return it }
            return runCatching {
                val path = File(modelPath()).absolutePath
                if (!acceleratorDisabled) {
                    val accelerated = runCatching { openWithOptFallback(path, applyAccelerator = true) }
                        .onFailure {
                            acceleratorDisabled = true
                            AnalysisLog.warn("Stem accelerator unavailable; falling back to CPU", it)
                        }
                        .getOrNull()
                    if (accelerated != null) {
                        usingAccelerator = true
                        session = accelerated
                        return@runCatching accelerated
                    }
                }
                usingAccelerator = false
                openWithOptFallback(path, applyAccelerator = false).also { session = it }
            }.onFailure { AnalysisLog.warn("Stem model unavailable", it) }.getOrNull()
        }
    }

    private fun openWithOptFallback(path: String, applyAccelerator: Boolean): OrtSession =
        runCatching { open(path, OrtSession.SessionOptions.OptLevel.ALL_OPT, applyAccelerator) }
            .recoverCatching {
                AnalysisLog.warn("Stem model failed at ALL_OPT; retrying at BASIC_OPT", it)
                open(path, OrtSession.SessionOptions.OptLevel.BASIC_OPT, applyAccelerator)
            }
            .getOrThrow()

    private fun open(
        path: String,
        level: OrtSession.SessionOptions.OptLevel,
        applyAccelerator: Boolean,
    ): OrtSession {
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads)
            setOptimizationLevel(level)
            // Arena allocator improves inference speed at higher peak RAM; enabled on 6 GB+ devices.
            setCPUArenaAllocator(useArena)
            setMemoryPatternOptimization(useArena)
            if (applyAccelerator) configureSession(this)
        }
        return OrtEnvironment.getEnvironment().createSession(path, options)
    }

    /** Lets the model go, with the memory it holds. The next [separate] opens it again. */
    fun close() {
        synchronized(lock) {
            runCatching { session?.close() }
            session = null
            usingAccelerator = false
            inputArray = null
            inputBuffer = null
            paddedLeft = null
            paddedRight = null
            fftRe = null
            fftIm = null
            stemReRows0 = null
            stemImRows0 = null
            stemReRows1 = null
            stemImRows1 = null
        }
    }

    /**
     * The stems of planar stereo at [RATE], at most [SEGMENT_SAMPLES] long (shorter is
     * zero-padded, as at a track's end), or null when the model can't run.
     */
    fun separate(left: FloatArray, right: FloatArray): Result? {
        require(left.size == right.size && left.size in 1..SEGMENT_SAMPLES)
        val started = System.currentTimeMillis()
        val count = 4 * BINS * FRAMES
        val array = inputArray ?: FloatArray(count).also { inputArray = it }
        spectrumStereo(left, right, array)
        var sum = 0.0
        for (i in 0 until count) sum += array[i]
        val mean = (sum / count).toFloat()
        var squares = 0.0
        for (i in 0 until count) {
            val d = array[i] - mean
            squares += d * d
        }
        val std = sqrt(squares / (count - 1)).toFloat()
        val scale = 1f / (1e-5f + std)
        for (i in 0 until count) array[i] = (array[i] - mean) * scale

        val byteBuf = inputBuffer
            ?: ByteBuffer.allocateDirect(count * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).also {
                inputBuffer = it
            }
        (byteBuf as Buffer).clear()
        byteBuf.asFloatBuffer().put(array)
        val shape = longArrayOf(1, 4, BINS.toLong(), FRAMES.toLong())
        val frames = (left.size - 1) / HOP + 1
        return runInference(byteBuf, shape, mean, std, frames, left.size, started)
    }

    private fun runInference(
        byteBuf: ByteBuffer,
        shape: LongArray,
        mean: Float,
        std: Float,
        frames: Int,
        sampleCount: Int,
        started: Long,
        allowCpuFallback: Boolean = true,
    ): Result? {
        val active = session() ?: return null
        val usedAccel = usingAccelerator
        return runCatching {
            OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), byteBuf.asFloatBuffer(), shape).use { tensor ->
                active.run(mapOf(active.inputNames.first() to tensor)).use { outputs ->
                    val out = (outputs.get(0) as OnnxTensor).floatBuffer
                    val stems = sharesOf(out, mean, std, frames)
                    Result(stems, System.currentTimeMillis() - started).also {
                        AnalysisLog.warn("stems $sampleCount samples in ${it.millis}ms")
                    }
                }
            }
        }.getOrElse { error ->
            if (usedAccel && allowCpuFallback) {
                AnalysisLog.warn("Accelerated stem run failed; retrying on CPU", error)
                synchronized(lock) {
                    runCatching { session?.close() }
                    session = null
                    acceleratorDisabled = true
                    usingAccelerator = false
                }
                return runInference(byteBuf, shape, mean, std, frames, sampleCount, started, allowCpuFallback = false)
            }
            AnalysisLog.warn("Stem separation failed", error)
            null
        }
    }

    private fun reflectPad(samples: FloatArray, padded: FloatArray) {
        val half = FFT / 2
        val copyCount = minOf(samples.size, PADDED_SAMPLES)
        samples.copyInto(padded, half, 0, copyCount)
        if (copyCount < PADDED_SAMPLES) padded.fill(0f, half + copyCount, half + PADDED_SAMPLES)
        for (i in 1..half) {
            padded[half - i] = if (i < samples.size) samples[i] else 0f
            val tailIdx = PADDED_SAMPLES - 1 - i
            padded[half + PADDED_SAMPLES - 1 + i] = if (tailIdx < samples.size) samples[tailIdx] else 0f
        }
    }

    /**
     * Stereo STFT into `[L_re, L_im, R_re, R_im]` using 2-channel real FFT packing
     * (`z = left + j*right`), halving the number of complex FFTs per segment (676 -> 338).
     */
    internal fun spectrumStereo(left: FloatArray, right: FloatArray, into: FloatArray) {
        val pLeft = paddedLeft ?: FloatArray(PADDED_SAMPLES + FFT).also { paddedLeft = it }
        val pRight = paddedRight ?: FloatArray(PADDED_SAMPLES + FFT).also { paddedRight = it }
        reflectPad(left, pLeft)
        reflectPad(right, pRight)
        val re = fftRe ?: FloatArray(FFT).also { fftRe = it }
        val im = fftIm ?: FloatArray(FFT).also { fftIm = it }
        val norm = 1f / sqrt(FFT.toFloat())
        val halfNorm = 0.5f * norm
        val planeStride = BINS * FRAMES
        val lReBase = 0
        val lImBase = planeStride
        val rReBase = 2 * planeStride
        val rImBase = 3 * planeStride
        val nyquist = FFT / 2
        for (frame in 0 until FRAMES) {
            val offset = frame * HOP
            pLeft.copyInto(re, 0, offset, offset + FFT)
            pRight.copyInto(im, 0, offset, offset + FFT)
            KaraokeFft.transform(re, im, inverse = false)

            into[lReBase + frame] = re[0] * norm
            into[lImBase + frame] = 0f
            into[rReBase + frame] = im[0] * norm
            into[rImBase + frame] = 0f

            into[lReBase + nyquist * FRAMES + frame] = re[nyquist] * norm
            into[lImBase + nyquist * FRAMES + frame] = 0f
            into[rReBase + nyquist * FRAMES + frame] = im[nyquist] * norm
            into[rImBase + nyquist * FRAMES + frame] = 0f

            for (bin in 1 until nyquist) {
                val mirror = FFT - bin
                val reK = re[bin]
                val imK = im[bin]
                val reM = re[mirror]
                val imM = im[mirror]
                val rowOffset = bin * FRAMES + frame
                into[lReBase + rowOffset] = (reK + reM) * halfNorm
                into[lImBase + rowOffset] = (imK - imM) * halfNorm
                into[rReBase + rowOffset] = (imK + imM) * halfNorm
                into[rImBase + rowOffset] = (reM - reK) * halfNorm
            }
        }
    }

    /** Each stem's share of every bin's power, parallelized across left and right channels. */
    private fun sharesOf(out: java.nio.FloatBuffer, mean: Float, std: Float, frames: Int): Stems {
        val values = ByteArray(STEMS * CHANNELS * BINS * frames)
        val re0 = stemReRows0 ?: Array(STEMS) { FloatArray(FRAMES) }.also { stemReRows0 = it }
        val im0 = stemImRows0 ?: Array(STEMS) { FloatArray(FRAMES) }.also { stemImRows0 = it }
        val re1 = stemReRows1 ?: Array(STEMS) { FloatArray(FRAMES) }.also { stemReRows1 = it }
        val im1 = stemImRows1 ?: Array(STEMS) { FloatArray(FRAMES) }.also { stemImRows1 = it }
        val outRight = out.duplicate()
        val rightTask = CompletableFuture.runAsync {
            fillChannelShares(outRight, channel = 1, mean, std, frames, re1, im1, values)
        }
        fillChannelShares(out, channel = 0, mean, std, frames, re0, im0, values)
        rightTask.join()
        return Stems(values, frames)
    }

    private fun fillChannelShares(
        out: java.nio.FloatBuffer,
        channel: Int,
        mean: Float,
        std: Float,
        frames: Int,
        reRows: Array<FloatArray>,
        imRows: Array<FloatArray>,
        values: ByteArray,
    ) {
        val power = FloatArray(STEMS)
        for (bin in 0 until BINS) {
            for (stem in 0 until STEMS) {
                val reBase = ((stem * 4 + 2 * channel) * BINS + bin) * FRAMES
                val imBase = ((stem * 4 + 2 * channel + 1) * BINS + bin) * FRAMES
                (out as Buffer).position(reBase)
                out.get(reRows[stem], 0, frames)
                (out as Buffer).position(imBase)
                out.get(imRows[stem], 0, frames)
            }
            for (frame in 0 until frames) {
                var total = 0f
                for (stem in 0 until STEMS) {
                    val re = reRows[stem][frame] * std + mean
                    val im = imRows[stem][frame] * std + mean
                    val p = re * re + im * im
                    power[stem] = p
                    total += p
                }
                val invTotal = if (total > 0f) 255f / total else 0f
                for (stem in 0 until STEMS) {
                    val byteVal = if (total > 0f) (power[stem] * invTotal).roundToInt() else 64
                    values[((stem * CHANNELS + channel) * BINS + bin) * frames + frame] = byteVal.toByte()
                }
            }
        }
    }

    companion object {
        /** The model's sample rate and the segment it was exported for (~7.8 s). */
        const val RATE = 44_100.0
        const val SEGMENT_SAMPLES = 343_980
        const val SEGMENT_SECONDS = SEGMENT_SAMPLES / RATE

        const val FFT = KaraokeFft.SIZE
        const val HOP = 1024
        const val BINS = FFT / 2 + 1
        const val CHANNELS = 2

        /** SCNet's own right padding: up to a whole number of hops, and an odd one. */
        private const val PADDED_SAMPLES = 345_088
        private const val FRAMES = PADDED_SAMPLES / HOP + 1

        /** In the model's order. */
        const val STEMS = 4
        const val DRUMS = 0
        const val BASS = 1
        const val OTHER = 2
        const val VOCALS = 3
    }
}
