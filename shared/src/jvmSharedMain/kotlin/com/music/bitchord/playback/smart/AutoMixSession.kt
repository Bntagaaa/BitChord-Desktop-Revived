package com.music.bitchord.playback.smart

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtProvider
import ai.onnxruntime.OrtSession
import ai.onnxruntime.OrtSession.SessionOptions.ExecutionMode
import ai.onnxruntime.OrtSession.SessionOptions.OptLevel
import java.io.File

/**
 * Runtime configuration for ONNX sessions across AutoMix and Karaoke.
 * Desktop sets [desktopAccelerated] to true to opt into GPU providers (DirectML/CUDA/ROCm)
 * and desktop CPU arena/memory-pattern optimizations while Android retains phone-safe RAM limits.
 */
object OnnxRuntimeConfig {
    @Volatile
    var desktopAccelerated: Boolean = false
}

internal fun openAutoMixSession(label: String, path: String, threads: Int): OrtSession =
    openOnnxSession(label, path, threads)

internal fun openOnnxSession(label: String, path: String, threads: Int): OrtSession {
    val model = File(path).absolutePath
    if (OnnxRuntimeConfig.desktopAccelerated) {
        val providers = runCatching { OrtEnvironment.getAvailableProviders() }.getOrDefault(emptySet())
        if (OrtProvider.DIRECT_ML in providers) {
            runCatching {
                return withAutoMixOptimization("$label-DirectML") { level ->
                    OrtSession.SessionOptions().use { options ->
                        options.setIntraOpNumThreads(threads)
                        options.setOptimizationLevel(level)
                        options.setExecutionMode(ExecutionMode.SEQUENTIAL)
                        options.setMemoryPatternOptimization(false)
                        options.addDirectML(0)
                        OrtEnvironment.getEnvironment().createSession(model, options)
                    }
                }.also { AnalysisLog.warn("$label model opened on DirectML GPU") }
            }.onFailure {
                AnalysisLog.warn("$label GPU provider unavailable (DirectML); falling back", it)
            }
        }
        if (OrtProvider.CUDA in providers) {
            runCatching {
                return withAutoMixOptimization("$label-CUDA") { level ->
                    OrtSession.SessionOptions().use { options ->
                        options.setIntraOpNumThreads(threads)
                        options.setOptimizationLevel(level)
                        options.addCUDA(0)
                        OrtEnvironment.getEnvironment().createSession(model, options)
                    }
                }.also { AnalysisLog.warn("$label model opened on CUDA GPU") }
            }.onFailure {
                AnalysisLog.warn("$label GPU provider unavailable (CUDA); falling back", it)
            }
        }
        if (OrtProvider.ROCM in providers) {
            runCatching {
                return withAutoMixOptimization("$label-ROCm") { level ->
                    OrtSession.SessionOptions().use { options ->
                        options.setIntraOpNumThreads(threads)
                        options.setOptimizationLevel(level)
                        options.addROCM(0)
                        OrtEnvironment.getEnvironment().createSession(model, options)
                    }
                }.also { AnalysisLog.warn("$label model opened on ROCm GPU") }
            }.onFailure {
                AnalysisLog.warn("$label GPU provider unavailable (ROCm); falling back", it)
            }
        }
        return withAutoMixOptimization(label) { level ->
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(threads)
                options.setOptimizationLevel(level)
                options.setCPUArenaAllocator(true)
                options.setMemoryPatternOptimization(true)
                OrtEnvironment.getEnvironment().createSession(model, options)
            }
        }.also { AnalysisLog.warn("$label model opened on CPU ($threads threads, arena=on)") }
    }
    return withAutoMixOptimization(label) { level ->
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(threads)
            options.setOptimizationLevel(level)
            // Keep the application from retaining each model's largest scratch allocation.
            options.setCPUArenaAllocator(false)
            options.setMemoryPatternOptimization(false)
            OrtEnvironment.getEnvironment().createSession(model, options)
        }
    }
}

internal fun <T> withAutoMixOptimization(label: String, open: (OptLevel) -> T): T =
    try {
        open(OptLevel.ALL_OPT)
    } catch (failure: OrtException) {
        // Full optimization can fuse operators that are absent in a reduced ORT build.
        AnalysisLog.warn("$label model failed at ALL_OPT; retrying at BASIC_OPT", failure)
        try {
            open(OptLevel.BASIC_OPT)
        } catch (retry: OrtException) {
            retry.addSuppressed(failure)
            throw retry
        }
    }
