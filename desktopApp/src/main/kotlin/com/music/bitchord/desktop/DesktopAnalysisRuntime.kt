package com.music.bitchord.desktop

import com.music.bitchord.playback.smart.AnalysisLog
import com.music.bitchord.playback.smart.NativeAnalysisLibrary
import com.music.bitchord.playback.smart.OnnxRuntimeConfig
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime

/** Unpacks what the analyser needs out of the jar, once per install. */
internal object DesktopAnalysisRuntime {

    private val nativeLoadLock = Any()
    private val loadedNatives = mutableSetOf<String>()

    /** Where unpacked resources live, alongside the desktop log. */
    private val home: Path by lazy {
        val base = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
            ?: "${System.getProperty("user.home")}/.local/share"
        Path.of(base, "bitchord", "analysis")
    }

    fun legacyHome(): Path = home

    /** Where unpacked resources and cached analyses live. */
    fun analysisHome(): java.io.File = home.toFile().also { Files.createDirectories(home) }

    /** True once the native analyser is loaded and usable. */
    val available: Boolean get() = ensureStarted().let { NativeAnalysisLibrary.available }

    fun ensureStarted() {
        installation.value
        ensureDirectMlLoaded()
    }

    private val installation = lazy {
        val started = System.nanoTime()
        OnnxRuntimeConfig.desktopAccelerated = true
        AnalysisLog.install { message, error ->
            DesktopTrackLog.log(
                when {
                    error == null -> message
                    else -> "$message: ${error.message}" + hintFor(error)
                },
            )
        }
        NativeAnalysisLibrary.install {
            // `mapLibraryName` gives `libbitchord_analysis.so` on Linux and `bitchord_analysis.dll`
            // on Windows.
            val fileName = System.mapLibraryName(NativeAnalysisLibrary.LIBRARY_NAME)
            System.load(unpack("/native/$fileName", fileName).toString())
        }
        DesktopStartupDiagnostics.record(
            DesktopStartupDiagnostics.Milestone.ANALYSIS_RUNTIME_INIT,
            durationNanos = System.nanoTime() - started,
        )
    }

    /** A sentence worth adding to a failure whose real cause is off-screen. */
    private fun hintFor(error: Throwable): String {
        if (!DesktopPlatform.isWindows) return ""
        val text = generateSequence(error, Throwable::cause).mapNotNull { it.message }.joinToString(" ")
        val missingRuntime = "dependent libraries" in text ||
            "OrtSession" in text ||
            "onnxruntime" in text && "UnsatisfiedLink" in error::class.java.simpleName
        return if (missingRuntime) {
            " — install the Microsoft Visual C++ Redistributable (x64); ONNX Runtime is built against it"
        } else {
            ""
        }
    }

    /**
     * Unpacks and loads a native library that travels in the jar.
     *
     * The analyser's own load goes through [NativeAnalysisLibrary]; this is the
     * same unpack for anything else that ships beside it, so there is one place
     * that knows where the jar keeps them.
     */
    fun loadNative(name: String) {
        synchronized(nativeLoadLock) {
            if (name in loadedNatives) return
            val fileName = System.mapLibraryName(name)
            System.load(unpack("/native/$fileName", fileName).toString())
            loadedNatives += name
        }
    }

    /** Preloads bundled DirectML.dll on Windows before ONNX Runtime initializes its providers. */
    fun ensureDirectMlLoaded() {
        if (!DesktopPlatform.isWindows) return
        synchronized(nativeLoadLock) {
            if ("DirectML" in loadedNatives) return
            if (javaClass.getResourceAsStream("/native/DirectML.dll") == null) return
            runCatching {
                System.load(unpack("/native/DirectML.dll", "DirectML.dll").toString())
                loadedNatives += "DirectML"
            }.onFailure {
                DesktopTrackLog.log("DirectML preload unavailable: ${it.message}")
            }
        }
    }

    /** The absolute path of a model, unpacked on first use. */
    fun modelPath(asset: String): String = unpack("/models/$asset", asset).toString()

    /**
     * Copies a classpath resource to [name] under [home], skipping the copy when the file already
     * there is the same size and no older than the resource.
     *
     * Size alone is not enough: a rebuilt library can come out byte-for-byte the same length as the
     * one it replaces, and the stale copy was then loaded forever — a native fix that never ran.
     */
    private fun unpack(resource: String, name: String): Path {
        Files.createDirectories(home)
        val target = home.resolve(name)
        val stream = javaClass.getResourceAsStream(resource)
            ?: error("$resource is missing from this build")
        stream.use { input ->
            val connection = javaClass.getResource(resource)?.openConnection()
            val expected = connection?.contentLengthLong ?: -1L
            val builtAt = connection?.lastModified ?: 0L
            if (Files.exists(target) && expected > 0 && Files.size(target) == expected &&
                Files.getLastModifiedTime(target).toMillis() >= builtAt
            ) {
                return target
            }
            val partial = Files.createTempFile(home, "$name.", ".partial")
            try {
                Files.copy(input, partial, StandardCopyOption.REPLACE_EXISTING)
                try {
                    Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING)
                } catch (e: IOException) {
                    if (Files.exists(target) && expected > 0 && Files.size(target) == expected) {
                        return target
                    }
                    throw e
                }
                runCatching {
                    Files.setLastModifiedTime(
                        target,
                        FileTime.fromMillis(maxOf(System.currentTimeMillis(), builtAt)),
                    )
                }
            } finally {
                runCatching { Files.deleteIfExists(partial) }
            }
        }
        return target
    }
}
