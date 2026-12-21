package com.music.bitchord.desktop

import androidx.compose.ui.graphics.Color
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File
import java.util.concurrent.TimeUnit

/** Best-effort native OS appearance; no credentials, installation or network dependency. */
internal object DesktopSystemTheme {
    fun isDark(): Boolean = when {
        DesktopPlatform.isWindows -> windowsDark()
        DesktopPlatform.isLinux -> linuxDark()
        else -> false
    }

    fun accentColor(): Color? = when {
        DesktopPlatform.isWindows -> windowsAccentColor()
        DesktopPlatform.isLinux -> linuxAccentColor()
        else -> null
    }

    private fun windowsDark(): Boolean = runCatching {
        val key = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"
        // AppsUseLightTheme is the Windows Apps theme, distinct from the taskbar theme.
        Advapi32Util.registryGetIntValue(
            WinReg.HKEY_CURRENT_USER, key, "AppsUseLightTheme",
        ) == 0
    }.getOrDefault(false)

    private fun windowsAccentColor(): Color? = runCatching {
        val key = "Software\\Microsoft\\Windows\\DWM"
        if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, "AccentColor")) {
            // DWM AccentColor is stored as 0xAABBGGRR.
            val abgr = Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, key, "AccentColor")
            val r = abgr and 0xFF
            val g = (abgr ushr 8) and 0xFF
            val b = (abgr ushr 16) and 0xFF
            return@runCatching Color(r, g, b)
        }
        if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, "ColorizationColor")) {
            // ColorizationColor is stored as 0xAARRGGBB.
            val argb = Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, key, "ColorizationColor")
            return@runCatching Color((argb and 0x00FFFFFF) or 0xFF000000.toInt())
        }
        null
    }.getOrNull()

    private fun linuxDark(): Boolean {
        // GTK 4 / GNOME: 'prefer-dark'; KDE, GTK 3 and other desktops may instead
        // expose a dark gtk-theme name. All probes are bounded and fail open to light.
        val scheme = command("gsettings", "get", "org.gnome.desktop.interface", "color-scheme")
        if (scheme?.contains("prefer-dark", ignoreCase = true) == true) return true
        if (scheme?.contains("prefer-light", ignoreCase = true) == true) return false
        val gtk = command("gsettings", "get", "org.gnome.desktop.interface", "gtk-theme")
        if (gtk?.contains("dark", ignoreCase = true) == true) return true
        return System.getenv("GTK_THEME")?.contains("dark", ignoreCase = true) == true
    }

    private fun linuxAccentColor(): Color? {
        val portal = command(
            "dbus-send",
            "--session",
            "--print-reply=literal",
            "--dest=org.freedesktop.portal.Desktop",
            "/org/freedesktop/portal/desktop",
            "org.freedesktop.portal.Settings.Read",
            "string:org.freedesktop.appearance",
            "string:accent-color",
        )
        if (portal != null) {
            parsePortalAccentColor(portal)?.let { return it }
        }
        val gnomeAccent = command("gsettings", "get", "org.gnome.desktop.interface", "accent-color")
        if (gnomeAccent != null) {
            gnomeNamedAccentColor(gnomeAccent)?.let { return it }
        }
        return kdeAccentColor()
    }

    internal fun parsePortalAccentColor(output: String): Color? {
        val values = Regex("""double\s+([0-9]+(?:\.[0-9]+)?)""")
            .findAll(output)
            .mapNotNull { it.groupValues[1].toFloatOrNull() }
            .toList()
        if (values.size < 3) return null
        val (r, g, b) = values
        if (r !in 0f..1f || g !in 0f..1f || b !in 0f..1f) return null
        return Color(red = r, green = g, blue = b, alpha = 1f)
    }

    internal fun gnomeNamedAccentColor(raw: String): Color? =
        when (raw.trim().trim('\'', '"').lowercase()) {
            "blue" -> Color(0xFF3584E4)
            "teal" -> Color(0xFF2190A4)
            "green" -> Color(0xFF3A944A)
            "yellow" -> Color(0xFFC88800)
            "orange" -> Color(0xFFED5B00)
            "red" -> Color(0xFFE62D42)
            "pink" -> Color(0xFFD56199)
            "purple" -> Color(0xFF9141AC)
            "slate" -> Color(0xFF6F8396)
            else -> null
        }

    private fun kdeAccentColor(): Color? = runCatching {
        val configHome = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
            ?: File(System.getProperty("user.home"), ".config").path
        val kdeglobals = File(configHome, "kdeglobals")
        if (!kdeglobals.isFile) return null
        var inGeneral = false
        for (rawLine in kdeglobals.readLines()) {
            val line = rawLine.trim()
            if (line.startsWith("[")) {
                inGeneral = line.equals("[General]", ignoreCase = true)
                continue
            }
            if (inGeneral && line.startsWith("AccentColor=")) {
                val rgb = line.substringAfter('=').split(',').mapNotNull { it.trim().toIntOrNull() }
                if (rgb.size >= 3 && rgb.take(3).all { it in 0..255 }) {
                    return Color(rgb[0], rgb[1], rgb[2])
                }
            }
        }
        null
    }.getOrNull()

    private fun command(vararg args: String): String? = runCatching {
        val p = ProcessBuilder(*args).redirectErrorStream(true).start()
        if (!p.waitFor(1200, TimeUnit.MILLISECONDS)) {
            p.destroyForcibly()
            null
        } else if (p.exitValue() != 0) null else p.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()
}
