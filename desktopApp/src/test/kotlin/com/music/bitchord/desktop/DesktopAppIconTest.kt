package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import bitchord.desktopapp.generated.resources.Res
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopAppIconTest {
    @Test fun selectionSavesAcrossReadsAndUpdatesThePickerWithoutChangingTheme() = runDesktopComposeUiTest(width = 680, height = 560) {
        val previous = DesktopAppIconSettings.selected.value
        val theme = DesktopTheme.mode
        try {
            DesktopAppIconSettings.select(DesktopAppIcon.DARK)
            setContent {
                MaterialTheme {
                    Column(Modifier.fillMaxSize().background(DesktopTheme.palette.background).padding(24.dp)) {
                        Text("App icon", color = DesktopTheme.palette.foreground)
                        DesktopAppIconPicker()
                    }
                }
            }
            onNodeWithTag("app-icon-dark").assertIsSelected()
            onNodeWithTag("app-icon-light").performClick().assertIsSelected()
            onNodeWithTag("app-icon-dark").assertIsNotSelected()
            runOnIdle {
                assertEquals(DesktopAppIcon.LIGHT, DesktopAppIconSettings.read(DesktopPersistence().preferences))
                assertEquals(theme, DesktopTheme.mode)
            }

            onNodeWithTag("app-icon-glass-red").performClick().assertIsSelected()
            onNodeWithTag("app-icon-echo-dark").performClick().assertIsSelected()
            onNodeWithTag("app-icon-glass-red").assertIsNotSelected()
            runOnIdle {
                assertEquals(DesktopAppIcon.ECHO_DARK, DesktopAppIconSettings.read(DesktopPersistence().preferences))
                assertEquals(theme, DesktopTheme.mode)
            }

            // Capture actual asset previews and selected-state styling for review.
            val bitmap = onRoot().captureToImage()
            val pixels = bitmap.toPixelMap()
            val output = java.awt.image.BufferedImage(bitmap.width, bitmap.height, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) output.setRGB(x, y, pixels[x, y].toArgb())
            val target = File("build/reports/desktop-app-icons.png")
            target.parentFile.mkdirs()
            javax.imageio.ImageIO.write(output, "png", target)

            onNodeWithTag("app-icon-dark").performClick().assertIsSelected()
            runOnIdle { assertEquals(DesktopAppIcon.DARK, DesktopAppIconSettings.read(DesktopPersistence().preferences)) }
        } finally {
            DesktopAppIconSettings.select(previous)
        }
    }

    @Test fun missingOrUnknownPreferenceUsesDark() {
        val preferences = Preferences.userRoot().node("com.music.bitchord.desktop.test.icons_${UUID.randomUUID()}")
        try {
            assertEquals(DesktopAppIcon.DARK, DesktopAppIconSettings.read(preferences))
            preferences.put(DesktopAppIconSettings.KEY, "removed-option")
            assertEquals(DesktopAppIcon.DARK, DesktopAppIconSettings.read(preferences))
        } finally { preferences.removeNode() }
    }

    @Test fun allIconVariantsRenderDistinctTrayPixelsAtEverySupportedSize() = runBlocking {
        assertEquals(13, DesktopAppIcon.entries.size)
        val rendered32 = mutableListOf<ByteArray>()
        for (icon in DesktopAppIcon.entries) {
            for (size in listOf(22, 32, 48)) {
                val pixmap = assertNotNull(renderTraySvg(Res.readBytes(icon.svgPath), size), "${icon.name} at ${size}px")
                assertEquals(size * size * 4, pixmap.data.size)
                val visiblePixels = (0 until size * size).count { idx ->
                    (pixmap.data[idx * 4].toInt() and 0xff) > 200
                }
                assertTrue(visiblePixels > (size * size) / 4, "${icon.name} at ${size}px must have visible pixels")
                if (size == 32) rendered32 += pixmap.data
            }
        }

        val distinctCount = rendered32.map { it.contentHashCode() }.toSet().size
        assertEquals(DesktopAppIcon.entries.size, distinctCount, "Every icon variant must render distinct 32px pixels")

        // Verify Dark vs Light background luminance
        for (size in listOf(22, 32, 48)) {
            val dark = assertNotNull(renderTraySvg(Res.readBytes(DesktopAppIcon.DARK.svgPath), size))
            val light = assertNotNull(renderTraySvg(Res.readBytes(DesktopAppIcon.LIGHT.svgPath), size))
            val at = ((size / 5) * size + size / 2) * 4
            fun channel(icon: TrayPixmap, offset: Int) = icon.data[at + offset].toInt() and 0xff
            assertTrue(channel(dark, 0) > 240, "Dark tray background must be visible")
            assertTrue(channel(light, 0) > 240, "Light tray background must be visible")
            assertTrue(channel(dark, 1) < 90, "Dark tray pixels must stay dark")
            assertTrue(channel(light, 1) > 220, "Light tray pixels must stay light")
        }

        // Verify Echo Dark (<style> inlined) has bright white wave pixels, not an all-black fallback
        val echo = assertNotNull(renderTraySvg(Res.readBytes(DesktopAppIcon.ECHO_DARK.svgPath), 48))
        val brightEchoPixels = (0 until 48 * 48).count { idx ->
            val a = echo.data[idx * 4].toInt() and 0xff
            val r = echo.data[idx * 4 + 1].toInt() and 0xff
            val g = echo.data[idx * 4 + 2].toInt() and 0xff
            val b = echo.data[idx * 4 + 3].toInt() and 0xff
            a > 200 && r > 180 && g > 180 && b > 180
        }
        assertTrue(brightEchoPixels > 20, "Echo Dark must render white wave bars, got $brightEchoPixels bright pixels")

        // Verify Glass Red has red-dominant pixels and Neon Cyan has cyan-dominant pixels
        val glassRed = assertNotNull(renderTraySvg(Res.readBytes(DesktopAppIcon.GLASS_RED.svgPath), 48))
        val redPixels = (0 until 48 * 48).count { idx ->
            val r = glassRed.data[idx * 4 + 1].toInt() and 0xff
            val g = glassRed.data[idx * 4 + 2].toInt() and 0xff
            val b = glassRed.data[idx * 4 + 3].toInt() and 0xff
            r > 150 && r > g + 50 && r > b + 50
        }
        assertTrue(redPixels > 200, "Glass Red must render red background pixels")

        val neonCyan = assertNotNull(renderTraySvg(Res.readBytes(DesktopAppIcon.NEON_CYAN.svgPath), 48))
        val cyanPixels = (0 until 48 * 48).count { idx ->
            val r = neonCyan.data[idx * 4 + 1].toInt() and 0xff
            val g = neonCyan.data[idx * 4 + 2].toInt() and 0xff
            val b = neonCyan.data[idx * 4 + 3].toInt() and 0xff
            g > 120 && b > 120 && g > r + 40 && b > r + 40
        }
        assertTrue(cyanPixels > 40, "Neon Cyan must render cyan glow/tube pixels")
    }

    @Test fun multiSizeIcoEncodingWritesValidPngInIcoForAllVariants() = runBlocking {
        val tempDir = Files.createTempDirectory("bitchord-ico-test").toFile()
        try {
            val allIcoHashes = mutableSetOf<Int>()
            for (icon in DesktopAppIcon.entries) {
                val images = DesktopWindowIcon.renderAll(icon)
                assertEquals(DesktopWindowIcon.WINDOW_SIZES.size, images.size, "${icon.name} image ladder size")

                val ico = assertNotNull(DesktopWindowIcon.ensureVariantIco(icon, images, tempDir))
                assertEquals("bitchord-${icon.slug}.ico", ico.name)
                val bytes = ico.readBytes()

                val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                assertEquals(0.toShort(), header.short)
                assertEquals(1.toShort(), header.short)
                assertEquals(DesktopWindowIcon.WINDOW_SIZES.size.toShort(), header.short)
                allIcoHashes += bytes.contentHashCode()
            }
            assertEquals(DesktopAppIcon.entries.size, allIcoHashes.size, "Every variant ICO must be distinct")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test fun linuxDesktopSyncUpdatesOnlyMatchingEntryAndWritesHicolorIcons() = runBlocking {
        val xdg = Files.createTempDirectory("bitchord-xdg-test").toFile()
        try {
            val apps = File(xdg, "applications").apply { mkdirs() }
            val matching = File(apps, "custom-player.desktop").apply {
                writeText(
                    """
                    [Desktop Entry]
                    Type=Application
                    Name=BitChord
                    Icon=bitchord
                    StartupWMClass=com-music-bitchord-desktop-MainKt

                    [Desktop Action PlayPause]
                    Name=Play/Pause
                    Icon=media-playback-start
                    """.trimIndent() + "\n",
                )
            }
            val unrelated = File(apps, "other.desktop").apply {
                writeText("[Desktop Entry]\nName=Other\nIcon=other\n")
            }

            val lightImages = DesktopWindowIcon.renderAll(DesktopAppIcon.LIGHT)
            val changed = DesktopLinuxIconSync.sync(
                icon = DesktopAppIcon.LIGHT,
                images = lightImages,
                xdgDataHome = xdg,
                refreshCaches = false,
            )
            assertTrue(changed)

            val updated = matching.readText()
            assertTrue(updated.contains("Icon=bitchord-light"))
            assertTrue(updated.contains("Icon=media-playback-start"), "Desktop Action icon must stay untouched")
            assertEquals("[Desktop Entry]\nName=Other\nIcon=other\n", unrelated.readText())
            for (size in listOf(48, 128, 256)) {
                assertTrue(File(xdg, "icons/hicolor/${size}x${size}/apps/bitchord-light.png").isFile)
            }
        } finally {
            xdg.deleteRecursively()
        }
    }

    @Test fun linuxDesktopEntryUpdateInsertsMissingIconLineAndEscapesPowerShell() {
        val inserted = DesktopLinuxIconSync.updateDesktopEntryIcon(
            "[Desktop Entry]\nName=BitChord\n\n[Desktop Action Next]\nName=Next\n",
            "bitchord-dark",
        )
        assertEquals(
            "[Desktop Entry]\nName=BitChord\nIcon=bitchord-dark\n\n[Desktop Action Next]\nName=Next\n",
            inserted,
        )
        assertEquals("C:\\Users\\O''Brien\\BitChord.ico", DesktopWindowsShortcutIcon.escapePowerShellSingleQuoted("C:\\Users\\O'Brien\\BitChord.ico"))
    }
}
