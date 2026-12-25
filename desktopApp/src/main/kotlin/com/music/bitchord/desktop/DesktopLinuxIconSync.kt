package com.music.bitchord.desktop

import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/**
 * Best-effort Linux launcher/dock icon sync.
 *
 * Wayland compositors and docks (GNOME Shell, KDE Plasma, Dash-to-Dock) prefer the
 * `.desktop` entry's `Icon=` over runtime `_NET_WM_ICON`. When a user-local BitChord
 * `.desktop` file exists under `$XDG_DATA_HOME/applications`, this writes the selected
 * icon PNGs into `icons/hicolor/` and updates `Icon=` atomically, then refreshes caches
 * if the helper tools are installed.
 */
internal object DesktopLinuxIconSync {
    private const val STARTUP_WM_CLASS = "StartupWMClass=com-music-bitchord-desktop-MainKt"
    private val HICOLOR_SIZES = listOf(48, 128, 256)

    @Volatile
    private var lastSyncedIconName: String? = null

    fun sync(
        icon: DesktopAppIcon,
        images: List<BufferedImage>,
        xdgDataHome: File = defaultXdgDataHome(),
        refreshCaches: Boolean = true,
    ): Boolean {
        val iconName = "bitchord-${icon.slug}"
        val key = "${xdgDataHome.absolutePath}:$iconName"
        if (lastSyncedIconName == key) return false

        val desktopFiles = findUserDesktopEntries(xdgDataHome)
        if (desktopFiles.isEmpty()) {
            lastSyncedIconName = key
            return false
        }

        val wroteIcons = writeHicolorIcons(xdgDataHome, iconName, images)
        var changed = false
        if (wroteIcons) {
            for (file in desktopFiles) {
                val original = runCatching { file.readText() }.getOrNull() ?: continue
                val updated = updateDesktopEntryIcon(original, iconName) ?: continue
                if (updated != original) {
                    writeAtomically(file, updated)
                    changed = true
                }
            }
        }
        if (changed && refreshCaches) {
            runBestEffort("gtk-update-icon-cache", "-q", "-t", File(xdgDataHome, "icons/hicolor").absolutePath)
            runBestEffort("update-desktop-database", File(xdgDataHome, "applications").absolutePath)
        }
        lastSyncedIconName = key
        return changed
    }

    internal fun findUserDesktopEntries(xdgDataHome: File): List<File> {
        val appsDir = File(xdgDataHome, "applications")
        if (!appsDir.isDirectory) return emptyList()
        return appsDir.listFiles()
            ?.filter { file ->
                file.isFile && file.extension.equals("desktop", ignoreCase = true) && isBitChordDesktopEntry(file)
            }
            ?: emptyList()
    }

    internal fun isBitChordDesktopEntry(file: File): Boolean {
        if (file.name.equals("bitchord.desktop", ignoreCase = true)) return true
        return runCatching { file.readText().contains(STARTUP_WM_CLASS) }.getOrDefault(false)
    }

    /**
     * Replaces (or inserts) `Icon=<iconName>` inside the `[Desktop Entry]` section only.
     * Returns null when `[Desktop Entry]` is absent.
     */
    internal fun updateDesktopEntryIcon(content: String, iconName: String): String? {
        val lineSeparator = if (content.contains("\r\n")) "\r\n" else "\n"
        val hadTrailingNewline = content.endsWith("\n")
        val lines = content.replace("\r\n", "\n").split("\n").toMutableList()
        if (hadTrailingNewline && lines.lastOrNull()?.isEmpty() == true) {
            lines.removeAt(lines.lastIndex)
        }

        val entryStart = lines.indexOfFirst { it.trim() == "[Desktop Entry]" }
        if (entryStart < 0) return null

        var entryEnd = lines.size
        for (i in entryStart + 1 until lines.size) {
            val trimmed = lines[i].trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                entryEnd = i
                break
            }
        }

        var replaced = false
        for (i in entryStart + 1 until entryEnd) {
            if (lines[i].startsWith("Icon=")) {
                lines[i] = "Icon=$iconName"
                replaced = true
                break
            }
        }
        if (!replaced) {
            var insertAt = entryEnd
            while (insertAt > entryStart + 1 && lines[insertAt - 1].isBlank()) {
                insertAt--
            }
            lines.add(insertAt, "Icon=$iconName")
        }

        val joined = lines.joinToString(lineSeparator)
        return if (hadTrailingNewline) joined + lineSeparator else joined
    }

    internal fun writeHicolorIcons(xdgDataHome: File, iconName: String, images: List<BufferedImage>): Boolean {
        val bySize = images.associateBy { it.width }
        var anyWritten = false
        for (size in HICOLOR_SIZES) {
            val image = bySize[size] ?: continue
            val dir = File(xdgDataHome, "icons/hicolor/${size}x${size}/apps")
            if (!dir.mkdirs() && !dir.isDirectory) continue
            val target = File(dir, "$iconName.png")
            val tmp = File(dir, "$iconName.png.tmp")
            val written = runCatching {
                try {
                    ImageIO.write(image, "png", tmp) &&
                        run {
                            moveReplacing(tmp, target)
                            true
                        }
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
            }.getOrDefault(false)
            if (written) anyWritten = true
        }
        return anyWritten
    }

    private fun writeAtomically(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            tmp.writeText(content)
            moveReplacing(tmp, target)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun moveReplacing(source: File, target: File) {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun runBestEffort(vararg command: String) {
        runCatching {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            if (!process.waitFor(4, TimeUnit.SECONDS)) {
                process.destroyForcibly()
            }
        }
    }

    private fun defaultXdgDataHome(): File {
        val env = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
        return if (env != null) File(env) else File(System.getProperty("user.home"), ".local/share")
    }
}
