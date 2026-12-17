package com.music.bitchord.desktop

import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

/**
 * Downloads and verifies Karaoke's SCNet stem separation ONNX model on demand.
 */
internal object DesktopKaraokeModels {
    private const val SOURCE = "https://github.com/kushagrasinghx/BitChord/releases/download/v1.11/model_"

    val STEMS = DesktopAutomixModel(
        name = "stems_scnet_q8.onnx",
        size = 26_844_182L,
        sha256 = "2b7ea1b451dc18a4c51d25ffbd4e4b3d4570bd9a1798425ba421f05b29abede5",
    )

    private val directory: Path by lazy {
        val userHome = Path.of(System.getProperty("user.home"))
        val base = if (DesktopPlatform.isWindows) {
            System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let(Path::of)
                ?: userHome.resolve("AppData/Local")
        } else {
            System.getenv("XDG_DATA_HOME")?.takeIf(String::isNotBlank)?.let(Path::of)
                ?: userHome.resolve(".local/share")
        }
        base.resolve("bitchord/karaoke-models/scnet-v1")
    }

    val manager by lazy {
        DesktopAutomixModelManager(
            directory = directory,
            legacyDirectory = DesktopAnalysisRuntime.legacyHome(),
            models = listOf(STEMS),
        ) { model -> URI.create(SOURCE + model.name) }
    }

    fun inspect() {
        manager.inspect()
    }

    fun download() {
        manager.download()
    }

    fun pathIfReady(): String? {
        if (manager.state.value != DesktopAutomixModelState.Ready) return null
        val file = directory.resolve(STEMS.name)
        return if (Files.isRegularFile(file)) file.toAbsolutePath().toString() else null
    }
}
