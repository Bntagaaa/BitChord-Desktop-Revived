package com.music.bitchord.desktop

import bitchord.desktopapp.generated.resources.Res
import java.awt.EventQueue
import java.awt.Window
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Multi-size window icon ladder + PNG-in-ICO encoder used to apply the chosen
 * [DesktopAppIcon] consistently across AWT/X11 windows, Windows `WM_SETICON`,
 * Windows shortcuts, and Linux hicolor/`.desktop` entries.
 */
internal object DesktopWindowIcon {
    val WINDOW_SIZES = listOf(16, 20, 24, 32, 48, 64, 128, 256)

    private val renderedCache = ConcurrentHashMap<DesktopAppIcon, List<BufferedImage>>()

    suspend fun renderAll(icon: DesktopAppIcon): List<BufferedImage> =
        renderedCache[icon] ?: withContext(Dispatchers.IO) {
            renderedCache[icon]?.let { return@withContext it }
            val svg = runCatching { Res.readBytes(icon.svgPath) }.getOrNull() ?: return@withContext emptyList()
            val images = WINDOW_SIZES.mapNotNull { size -> renderTraySvg(svg, size)?.toImage() }
            if (images.isNotEmpty()) {
                // Keep at most one rendered icon ladder in memory.
                if (renderedCache.size >= 1) renderedCache.clear()
                renderedCache[icon] = images
            }
            images
        }

    fun applyAwt(window: Window, images: List<BufferedImage>) {
        if (images.isEmpty()) return
        val apply = {
            if (window.isDisplayable) {
                runCatching { window.iconImages = images }
            }
        }
        if (EventQueue.isDispatchThread()) {
            apply()
        } else {
            EventQueue.invokeLater(apply)
        }
    }

    suspend fun applyAndSync(window: Window, icon: DesktopAppIcon, syncSystemLauncher: Boolean = true) {
        val images = renderAll(icon)
        if (images.isEmpty()) return
        var attempts = 0
        while (!window.isDisplayable && attempts < 80) {
            delay(25)
            attempts++
        }
        if (!window.isDisplayable) return
        applyAwt(window, images)
        withContext(Dispatchers.IO) {
            if (DesktopPlatform.isWindows) {
                val icoFile = ensureVariantIco(icon, images)
                if (icoFile != null) {
                    DesktopWindowsWindowIcon.apply(window, icoFile)
                    if (syncSystemLauncher) {
                        DesktopWindowsShortcutIcon.sync(icon, icoFile)
                    }
                }
            } else if (syncSystemLauncher && isLinuxSession()) {
                DesktopLinuxIconSync.sync(icon, images)
            }
        }
    }

    fun release(window: Window) {
        if (DesktopPlatform.isWindows) {
            DesktopWindowsWindowIcon.release(window)
        }
    }

    internal fun ensureVariantIco(
        icon: DesktopAppIcon,
        images: List<BufferedImage>,
        directory: File = defaultIconStorageDir(),
    ): File? = runCatching {
        directory.mkdirs()
        val target = File(directory, "bitchord-${icon.slug}.ico")
        val bytes = encodeMultiSizeIco(images)
        if (bytes.isEmpty()) return@runCatching null
        if (!target.isFile || target.length() != bytes.size.toLong() || !target.readBytes().contentEquals(bytes)) {
            val tmp = File(directory, "${target.name}.tmp")
            try {
                tmp.writeBytes(bytes)
                try {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (_: AccessDeniedException) {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
        target
    }.getOrNull()

    /**
     * Encodes PNG-compressed images into a standard Windows Vista+ multi-size `.ico`.
     * No native encoder is required; `LoadImageW` and Windows Explorer read PNG-in-ICO directly.
     */
    internal fun encodeMultiSizeIco(images: List<BufferedImage>): ByteArray {
        val payloads = images.mapNotNull { image ->
            if (image.width <= 0 || image.height <= 0 || image.width > 256 || image.height > 256) {
                return@mapNotNull null
            }
            val png = ByteArrayOutputStream().use { out ->
                if (!ImageIO.write(image, "png", out)) return@mapNotNull null
                out.toByteArray()
            }
            Triple(image.width, image.height, png)
        }
        if (payloads.isEmpty()) return ByteArray(0)

        val headerSize = 6
        val entrySize = 16
        var offset = headerSize + entrySize * payloads.size
        val totalSize = offset + payloads.sumOf { it.third.size }
        val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        // ICONDIR
        buffer.putShort(0) // reserved
        buffer.putShort(1) // type = 1 (icon)
        buffer.putShort(payloads.size.toShort())

        // ICONDIRENTRY array
        for ((w, h, png) in payloads) {
            buffer.put(if (w >= 256) 0.toByte() else w.toByte())
            buffer.put(if (h >= 256) 0.toByte() else h.toByte())
            buffer.put(0) // palette colors
            buffer.put(0) // reserved
            buffer.putShort(1) // color planes
            buffer.putShort(32) // bits per pixel
            buffer.putInt(png.size)
            buffer.putInt(offset)
            offset += png.size
        }

        // Image payloads
        for ((_, _, png) in payloads) {
            buffer.put(png)
        }
        return buffer.array()
    }

    private fun defaultIconStorageDir(): File {
        val appData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
        val base = if (appData != null) File(appData, "BitChord") else File(System.getProperty("user.home"), ".bitchord")
        return File(base, "icons")
    }
}
