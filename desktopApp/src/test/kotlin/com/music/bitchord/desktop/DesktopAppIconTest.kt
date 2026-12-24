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
    @Test fun selectionSavesAcrossReadsAndUpdatesThePickerWithoutChangingTheme() = runDesktopComposeUiTest(width = 640, height = 340) {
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
            // Capture actual asset previews and selected-state styling for review.
            val bitmap = onRoot().captureToImage()
            val pixels = bitmap.toPixelMap()
            val output = java.awt.image.BufferedImage(bitmap.width, bitmap.height, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) output.setRGB(x, y, pixels[x, y].toArgb())
            val target = java.io.File("build/reports/desktop-app-icons.png")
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

    @Test fun bothUploadedIconsRenderDistinctTrayPixelsAtEverySupportedSize() = runBlocking {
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
    }

    @Test fun multiSizeIcoEncodingWritesValidPngInIcoForBothVariants() = runBlocking {
        val tempDir = Files.createTempDirectory("bitchord-ico-test").toFile()
        try {
            val darkImages = DesktopWindowIcon.renderAll(DesktopAppIcon.DARK)
            val lightImages = DesktopWindowIcon.renderAll(DesktopAppIcon.LIGHT)
            assertEquals(DesktopWindowIcon.WINDOW_SIZES.size, darkImages.size)
            assertEquals(DesktopWindowIcon.WINDOW_SIZES.size, lightImages.size)

            val darkIco = assertNotNull(DesktopWindowIcon.ensureVariantIco(DesktopAppIcon.DARK, darkImages, tempDir))
            val lightIco = assertNotNull(DesktopWindowIcon.ensureVariantIco(DesktopAppIcon.LIGHT, lightImages, tempDir))
            val darkBytes = darkIco.readBytes()
            val lightBytes = lightIco.readBytes()

            val header = ByteBuffer.wrap(darkBytes).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0.toShort(), header.short)
            assertEquals(1.toShort(), header.short)
            assertEquals(DesktopWindowIcon.WINDOW_SIZES.size.toShort(), header.short)
            assertTrue(!darkBytes.contentEquals(lightBytes), "Dark and Light ICO files must differ")
            assertTrue(darkIco.name == "bitchord-dark.ico")
            assertTrue(lightIco.name == "bitchord-light.ico")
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
