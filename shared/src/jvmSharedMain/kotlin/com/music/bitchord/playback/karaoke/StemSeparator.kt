package com.music.bitchord.playback.karaoke

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.music.bitchord.playback.smart.AnalysisLog
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
    private var paddedBuffer: FloatArray? = null
    private var fftRe: FloatArray? = null
    private var fftIm: FloatArray? = null
    private var stemReRows: Array<FloatArray>? = null
    private var stemImRows: Array<FloatArray>? = null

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
            paddedBuffer = null
            fftRe = null
            fftIm = null
            stemReRows = null
            stemImRows = null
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
        spectrumOf(left, 0, array)
        spectrumOf(right, 1, array)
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
        val spectrum = byteBuf.asFloatBuffer().apply {
            clear()
            put(array)
            rewind()
        }
        val shape = longArrayOf(1, 4, BINS.toLong(), FRAMES.toLong())
        val frames = (left.size - 1) / HOP + 1
        return runInference(spectrum, shape, mean, std, frames, left.size, started)
    }

    private fun runInference(
        spectrum: java.nio.FloatBuffer,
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
            OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), spectrum, shape).use { tensor ->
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
                spectrum.rewind()
                return runInference(spectrum, shape, mean, std, frames, sampleCount, started, allowCpuFallback = false)
            }
            AnalysisLog.warn("Stem separation failed", error)
            null
        }
    }

    /** One channel's STFT into input channels `2c` (real) and `2c + 1` (imaginary). */
    private fun spectrumOf(samples: FloatArray, channel: Int, into: FloatArray) {
        // The segment zero-padded to PADDED_SAMPLES, then reflect-padded by FFT / 2 each side.
        val half = FFT / 2
        val padded = paddedBuffer ?: FloatArray(PADDED_SAMPLES + FFT).also { paddedBuffer = it }
        val copyCount = minOf(samples.size, PADDED_SAMPLES)
        samples.copyInto(padded, half, 0, copyCount)
        if (copyCount < PADDED_SAMPLES) padded.fill(0f, half + copyCount, half + PADDED_SAMPLES)
        for (i in 1..half) {
            padded[half - i] = if (i < samples.size) samples[i] else 0f
            val tailIdx = PADDED_SAMPLES - 1 - i
            padded[half + PADDED_SAMPLES - 1 + i] = if (tailIdx < samples.size) samples[tailIdx] else 0f
        }
        val re = fftRe ?: FloatArray(FFT).also { fftRe = it }
        val im = fftIm ?: FloatArray(FFT).also { fftIm = it }
        val norm = 1f / sqrt(FFT.toFloat())
        val realBase = (2 * channel) * BINS * FRAMES
        val imagBase = (2 * channel + 1) * BINS * FRAMES
        for (frame in 0 until FRAMES) {
            padded.copyInto(re, 0, frame * HOP, frame * HOP + FFT)
            im.fill(0f)
            KaraokeFft.transform(re, im, inverse = false)
            for (bin in 0 until BINS) {
                into[realBase + bin * FRAMES + frame] = re[bin] * norm
                into[imagBase + bin * FRAMES + frame] = im[bin] * norm
            }
        }
    }

    /** Each stem's share of every bin's power, from the model's normalised stem spectra. */
    private fun sharesOf(out: java.nio.FloatBuffer, mean: Float, std: Float, frames: Int): Stems {
        val values = ByteArray(STEMS * CHANNELS * BINS * frames)
        val reRows = stemReRows ?: Array(STEMS) { FloatArray(FRAMES) }.also { stemReRows = it }
        val imRows = stemImRows ?: Array(STEMS) { FloatArray(FRAMES) }.also { stemImRows = it }
        val power = FloatArray(STEMS)
        for (channel in 0 until CHANNELS) {
            for (bin in 0 until BINS) {
                for (stem in 0 until STEMS) {
                    val reBase = ((stem * 4 + 2 * channel) * BINS + bin) * FRAMES
                    val imBase = ((stem * 4 + 2 * channel + 1) * BINS + bin) * FRAMES
                    out.position(reBase)
                    out.get(reRows[stem], 0, frames)
                    out.position(imBase)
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
        return Stems(values, frames)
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
