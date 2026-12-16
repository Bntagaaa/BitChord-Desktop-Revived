package com.music.bitchord.playback.karaoke

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.music.bitchord.playback.smart.AnalysisLog
import java.io.File
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.roundToInt

/**
 * Vocal-only stem separator backed by `UVR_MDXNET_1_9703.onnx` (`n_fft = 6144`, `hop = 1024`,
 * `dim_f = 2048`, `frames = 256`, `compensate = 1.035`). Produces [StemSeparator.Stems] with
 * clean `VOCALS` vs `OTHER` shares mapped onto [StemCut]'s 4096-FFT bin grid.
 */
class MdxVocalSeparator(
    private val modelPath: () -> String,
    private val threads: Int,
    private val configureSession: (OrtSession.SessionOptions) -> Unit = {},
) {
    @Volatile private var session: OrtSession? = null
    @Volatile private var acceleratorDisabled = false
    @Volatile private var usingAccelerator = false
    private val lock = Any()

    private var inputArray: FloatArray? = null
    private var inputBuffer: ByteBuffer? = null
    private var paddedLeft: FloatArray? = null
    private var paddedRight: FloatArray? = null
    private var fftRe: FloatArray? = null
    private var fftIm: FloatArray? = null
    private var r0: FloatArray? = null
    private var i0: FloatArray? = null
    private var r1: FloatArray? = null
    private var i1: FloatArray? = null
    private var r2: FloatArray? = null
    private var i2: FloatArray? = null
    private var outRows: Array<FloatArray>? = null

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
                            AnalysisLog.warn("MDX accelerator unavailable; falling back to CPU", it)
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
            }.onFailure { AnalysisLog.warn("MDX vocal model unavailable", it) }.getOrNull()
        }
    }

    private fun openWithOptFallback(path: String, applyAccelerator: Boolean): OrtSession =
        runCatching { open(path, OrtSession.SessionOptions.OptLevel.ALL_OPT, applyAccelerator) }
            .recoverCatching {
                AnalysisLog.warn("MDX model failed at ALL_OPT; retrying at BASIC_OPT", it)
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
            setCPUArenaAllocator(false)
            setMemoryPatternOptimization(false)
            if (applyAccelerator) configureSession(this)
        }
        return OrtEnvironment.getEnvironment().createSession(path, options)
    }

    /** Releases the ONNX session and all reusable buffers. */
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
            r0 = null; i0 = null
            r1 = null; i1 = null
            r2 = null; i2 = null
            outRows = null
        }
    }

    fun separate(left: FloatArray, right: FloatArray): StemSeparator.Result? {
        require(left.size == right.size && left.size in 1..SEGMENT_SAMPLES)
        val started = System.currentTimeMillis()
        val count = 4 * DIM_F * FRAMES
        val array = inputArray ?: FloatArray(count).also { inputArray = it }
        MdxFft.spectrumStereo(
            left = left,
            right = right,
            into = array,
            hop = HOP,
            dimF = DIM_F,
            frames = FRAMES,
            paddedSamples = SEGMENT_SAMPLES,
            pLeft = paddedLeft ?: FloatArray(SEGMENT_SAMPLES + FFT).also { paddedLeft = it },
            pRight = paddedRight ?: FloatArray(SEGMENT_SAMPLES + FFT).also { paddedRight = it },
            re = fftRe ?: FloatArray(FFT).also { fftRe = it },
            im = fftIm ?: FloatArray(FFT).also { fftIm = it },
            r0 = r0 ?: FloatArray(FFT / 3).also { r0 = it },
            i0 = i0 ?: FloatArray(FFT / 3).also { i0 = it },
            r1 = r1 ?: FloatArray(FFT / 3).also { r1 = it },
            i1 = i1 ?: FloatArray(FFT / 3).also { i1 = it },
            r2 = r2 ?: FloatArray(FFT / 3).also { r2 = it },
            i2 = i2 ?: FloatArray(FFT / 3).also { i2 = it },
        )
        val byteBuf = inputBuffer
            ?: ByteBuffer.allocateDirect(count * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).also {
                inputBuffer = it
            }
        (byteBuf as Buffer).clear()
        byteBuf.asFloatBuffer().put(array)
        val shape = longArrayOf(1, 4, DIM_F.toLong(), FRAMES.toLong())
        val realFrames = (left.size - 1) / HOP + 1
        return runInference(byteBuf, array, shape, realFrames, left.size, started)
    }

    private fun runInference(
        byteBuf: ByteBuffer,
        inputArray: FloatArray,
        shape: LongArray,
        realFrames: Int,
        sampleCount: Int,
        started: Long,
        allowCpuFallback: Boolean = true,
    ): StemSeparator.Result? {
        val active = session() ?: return null
        val usedAccel = usingAccelerator
        return runCatching {
            OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), byteBuf.asFloatBuffer(), shape).use { tensor ->
                active.run(mapOf(active.inputNames.first() to tensor)).use { outputs ->
                    val out = (outputs.get(0) as OnnxTensor).floatBuffer
                    val stems = sharesOf(inputArray, out, realFrames)
                    StemSeparator.Result(stems, System.currentTimeMillis() - started).also {
                        AnalysisLog.warn("mdx vocals $sampleCount samples in ${it.millis}ms")
                    }
                }
            }
        }.getOrElse { error ->
            if (usedAccel && allowCpuFallback) {
                AnalysisLog.warn("Accelerated MDX run failed; retrying on CPU", error)
                synchronized(lock) {
                    runCatching { session?.close() }
                    session = null
                    acceleratorDisabled = true
                    usingAccelerator = false
                }
                return runInference(byteBuf, inputArray, shape, realFrames, sampleCount, started, allowCpuFallback = false)
            }
            AnalysisLog.warn("MDX vocal separation failed", error)
            null
        }
    }

    /**
     * Computes phase-aware Wiener vocal share (`|V|^2 / (|V|^2 + |M - V|^2)`) in MDX's 6144-FFT
     * grid and maps it onto [StemCut]'s 4096-FFT bins.
     */
    private fun sharesOf(input: FloatArray, out: FloatBuffer, realFrames: Int): StemSeparator.Stems {
        val cutBins = StemSeparator.BINS
        val values = ByteArray(StemSeparator.STEMS * StemSeparator.CHANNELS * cutBins * realFrames)
        val rows = outRows ?: Array(4) { FloatArray(FRAMES) }.also { outRows = it }
        val planeStride = DIM_F * FRAMES
        val cutChannelStride = cutBins * realFrames
        val vocalBase = StemSeparator.VOCALS * StemSeparator.CHANNELS * cutChannelStride
        val otherBase = StemSeparator.OTHER * StemSeparator.CHANNELS * cutChannelStride

        for (channel in 0 until StemSeparator.CHANNELS) {
            val rePlane = 2 * channel
            val imPlane = 2 * channel + 1
            for (cutBin in 0 until cutBins) {
                val mdxBin = (cutBin * FFT + StemSeparator.FFT / 2) / StemSeparator.FFT
                val dstOffset = channel * cutChannelStride + cutBin * realFrames
                if (mdxBin >= DIM_F) {
                    for (f in 0 until realFrames) {
                        values[vocalBase + dstOffset + f] = 0
                        values[otherBase + dstOffset + f] = 255.toByte()
                    }
                    continue
                }
                val reRowOffset = rePlane * planeStride + mdxBin * FRAMES
                val imRowOffset = imPlane * planeStride + mdxBin * FRAMES
                (out as Buffer).position(reRowOffset)
                out.get(rows[0], 0, realFrames)
                (out as Buffer).position(imRowOffset)
                out.get(rows[1], 0, realFrames)

                for (f in 0 until realFrames) {
                    val vRe = rows[0][f] * COMPENSATE
                    val vIm = rows[1][f] * COMPENSATE
                    val iRe = input[reRowOffset + f] - vRe
                    val iIm = input[imRowOffset + f] - vIm
                    val vPow = vRe * vRe + vIm * vIm
                    val iPow = iRe * iRe + iIm * iIm
                    val total = vPow + iPow
                    val vocalByte = if (total > 1e-10f) ((vPow / total) * 255f).roundToInt().coerceIn(0, 255) else 0
                    values[vocalBase + dstOffset + f] = vocalByte.toByte()
                    values[otherBase + dstOffset + f] = (255 - vocalByte).toByte()
                }
            }
        }
        return StemSeparator.Stems(values, realFrames)
    }

    companion object {
        const val RATE = 44_100.0
        const val FFT = MdxFft.SIZE
        const val HOP = 1024
        const val DIM_F = 2048
        const val FRAMES = 256
        const val SEGMENT_SAMPLES = (FRAMES - 1) * HOP
        const val SEGMENT_SECONDS = SEGMENT_SAMPLES / RATE
        const val STEP_SECONDS = 5.4
        private const val COMPENSATE = 1.035f
    }
}
