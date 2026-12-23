package com.music.bitchord.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.music.bitchord.ui.graphics.ColorUtils
import com.sun.jna.Function
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.Guid
import com.sun.jna.platform.win32.WinReg
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * OS accent palette. Platforms that supply dedicated light- and dark-mode shades (such as
 * Windows `UISettings` / `AccentPalette`) populate [light] and [dark] directly so controls match
 * native styling in both themes; single-color platforms leave them null.
 */
internal data class DesktopSystemAccentColors(
    val base: Color,
    val light: Color? = null,
    val dark: Color? = null,
) {
    fun forTheme(isDarkTheme: Boolean): Color = (if (isDarkTheme) dark else light) ?: base
}

/** Best-effort native OS appearance; no credentials, installation or network dependency. */
internal object DesktopSystemTheme {
    private const val WIN_AUTO_COLORIZATION_KEY = "Control Panel\\Desktop"
    private const val WIN_ACCENT_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\Accent"
    private const val WIN_DWM_KEY = "Software\\Microsoft\\Windows\\DWM"

    private const val RUNTIME_CLASS_UI_SETTINGS = "Windows.UI.ViewManagement.UISettings"
    private const val IID_IUI_SETTINGS_3 = "03021be4-5254-4781-8194-5168f7d06d7b"
    private const val RO_INIT_MULTITHREADED = 1
    private const val S_OK = 0
    private const val S_FALSE = 1
    private const val RPC_E_CHANGED_MODE = 0x80010106.toInt()

    // Windows.UI.ViewManagement.UIColorType enum values.
    private const val UI_COLOR_TYPE_ACCENT_DARK_1 = 4
    private const val UI_COLOR_TYPE_ACCENT = 5
    private const val UI_COLOR_TYPE_ACCENT_LIGHT_2 = 7

    // IUnknown (0..2), IInspectable (3..5), IUISettings3 (6..).
    private const val VTABLE_QUERY_INTERFACE = 0L
    private const val VTABLE_RELEASE = 2L
    private const val VTABLE_GET_COLOR_VALUE = 6L

    private interface CombaseApi : StdCallLibrary {
        fun RoInitialize(initType: Int): Int
        fun RoUninitialize()
        fun WindowsCreateString(sourceString: WString, length: Int, outString: PointerByReference): Int
        fun WindowsDeleteString(hstring: Pointer): Int
        fun RoActivateInstance(activatableClassId: Pointer, instance: PointerByReference): Int
    }

    private val combase: CombaseApi? by lazy {
        if (!DesktopPlatform.isWindows) null else runCatching {
            Native.load("combase", CombaseApi::class.java)
        }.getOrNull()
    }

    // Lazily allocated only on Windows so Linux callers never touch native JNA memory.
    private val uiSettings3Iid: Guid.IID by lazy {
        Guid.IID(IID_IUI_SETTINGS_3)
    }

    fun isDark(): Boolean = when {
        DesktopPlatform.isWindows -> windowsDark()
        DesktopPlatform.isLinux -> linuxDark()
        else -> false
    }

    fun accentColor(): Color? = accentColors()?.base

    fun accentColors(): DesktopSystemAccentColors? = when {
        DesktopPlatform.isWindows -> windowsAccentColors()
        DesktopPlatform.isLinux -> linuxAccentColor()?.let { DesktopSystemAccentColors(base = it) }
        else -> null
    }

    private fun windowsDark(): Boolean = runCatching {
        val key = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"
        // AppsUseLightTheme is the Windows Apps theme, distinct from the taskbar theme.
        Advapi32Util.registryGetIntValue(
            WinReg.HKEY_CURRENT_USER, key, "AppsUseLightTheme",
        ) == 0
    }.getOrDefault(false)

    private fun windowsAccentColors(): DesktopSystemAccentColors? =
        windowsUiSettingsAccentColors() ?: windowsRegistryAccentColors()

    /**
     * Queries WinRT `Windows.UI.ViewManagement.UISettings` (`IUISettings3::GetColorValue`), which
     * matches Windows Settings for both manual swatches and Automatic (wallpaper-derived) accents
     * and exposes the exact `AccentLight2` (dark mode) and `AccentDark1` (light mode) shades.
     */
    private fun windowsUiSettingsAccentColors(): DesktopSystemAccentColors? = runCatching {
        val api = combase ?: return@runCatching null
        val initHr = api.RoInitialize(RO_INIT_MULTITHREADED)
        val shouldUninit = initHr == S_OK || initHr == S_FALSE
        if (!shouldUninit && initHr != RPC_E_CHANGED_MODE) return@runCatching null

        var hstring: Pointer? = null
        var inspectable: Pointer? = null
        var uiSettings3: Pointer? = null
        try {
            val hstringRef = PointerByReference()
            val className = WString(RUNTIME_CLASS_UI_SETTINGS)
            if (api.WindowsCreateString(className, RUNTIME_CLASS_UI_SETTINGS.length, hstringRef) < 0) {
                return@runCatching null
            }
            hstring = hstringRef.value ?: return@runCatching null

            val inspectableRef = PointerByReference()
            if (api.RoActivateInstance(hstring, inspectableRef) < 0) {
                return@runCatching null
            }
            inspectable = inspectableRef.value ?: return@runCatching null

            val settingsRef = PointerByReference()
            val refIid = Guid.REFIID(uiSettings3Iid)
            val queryHr = vtableFunction(inspectable, VTABLE_QUERY_INTERFACE)
                .invokeInt(arrayOf(inspectable, refIid, settingsRef))
            if (queryHr < 0) return@runCatching null
            uiSettings3 = settingsRef.value ?: return@runCatching null

            val base = queryUiSettingsColor(uiSettings3, UI_COLOR_TYPE_ACCENT) ?: return@runCatching null
            val light = queryUiSettingsColor(uiSettings3, UI_COLOR_TYPE_ACCENT_DARK_1)
            val dark = queryUiSettingsColor(uiSettings3, UI_COLOR_TYPE_ACCENT_LIGHT_2)
            if (light != null && dark != null) {
                DesktopSystemAccentColors(base = base, light = light, dark = dark)
            } else {
                val derived = deriveWindowsAccentShades(base)
                DesktopSystemAccentColors(
                    base = base,
                    light = light ?: derived.light,
                    dark = dark ?: derived.dark,
                )
            }
        } finally {
            uiSettings3?.let { ptr -> runCatching { releaseComObject(ptr) } }
            inspectable?.let { ptr -> runCatching { releaseComObject(ptr) } }
            hstring?.let { ptr -> runCatching { api.WindowsDeleteString(ptr) } }
            if (shouldUninit) {
                runCatching { api.RoUninitialize() }
            }
        }
    }.getOrNull()

    private fun vtableFunction(instance: Pointer, index: Long): Function {
        val vtable = instance.getPointer(0)
        return Function.getFunction(
            vtable.getPointer(index * Native.POINTER_SIZE),
            Function.ALT_CONVENTION,
        )
    }

    private fun releaseComObject(instance: Pointer) {
        vtableFunction(instance, VTABLE_RELEASE).invokeInt(arrayOf(instance))
    }

    private fun queryUiSettingsColor(uiSettings3: Pointer, colorType: Int): Color? {
        val outColor = IntByReference()
        val hr = vtableFunction(uiSettings3, VTABLE_GET_COLOR_VALUE)
            .invokeInt(arrayOf(uiSettings3, colorType, outColor))
        if (hr < 0 || (outColor.value and 0xFF) == 0) return null
        return parseWinRtColor(outColor.value)
    }

    private fun windowsRegistryAccentColors(): DesktopSystemAccentColors? {
        val autoColorization = readRegistryInt(WIN_AUTO_COLORIZATION_KEY, "AutoColorization") == 1
        val accentPalette = readRegistryBinary(WIN_ACCENT_KEY, "AccentPalette")
        val accentColorAbgr = readRegistryInt(WIN_DWM_KEY, "AccentColor")
        val colorizationColorArgb = readRegistryInt(WIN_DWM_KEY, "ColorizationColor")
        return resolveWindowsRegistryAccentColors(
            autoColorization = autoColorization,
            accentPalette = accentPalette,
            accentColorAbgr = accentColorAbgr,
            colorizationColorArgb = colorizationColorArgb,
        )
    }

    private fun readRegistryInt(key: String, value: String): Int? = runCatching {
        if (!Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, value)) return@runCatching null
        Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, key, value)
    }.getOrNull()

    private fun readRegistryBinary(key: String, value: String): ByteArray? = runCatching {
        if (!Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, value)) return@runCatching null
        Advapi32Util.registryGetBinaryValue(WinReg.HKEY_CURRENT_USER, key, value)
    }.getOrNull()

    /** `Windows.UI.Color` is `{ BYTE A; BYTE R; BYTE G; BYTE B; }` in little-endian memory. */
    internal fun parseWinRtColor(packed: Int): Color = Color(
        red = (packed ushr 8) and 0xFF,
        green = (packed ushr 16) and 0xFF,
        blue = (packed ushr 24) and 0xFF,
    )

    /**
     * `Explorer\Accent\AccentPalette` stores 8 `[R, G, B, A]` quads:
     * 0=Light3, 1=Light2, 2=Light1, 3=Accent, 4=Dark1, 5=Dark2, 6=Dark3, 7=unused.
     * WinUI 3 dark mode uses `AccentLight2` (1) and light mode uses `AccentDark1` (4).
     */
    internal fun parseWindowsAccentPalette(bytes: ByteArray?): DesktopSystemAccentColors? {
        if (bytes == null || bytes.size < 28) return null
        fun slot(index: Int): Color {
            val offset = index * 4
            return Color(
                red = bytes[offset].toInt() and 0xFF,
                green = bytes[offset + 1].toInt() and 0xFF,
                blue = bytes[offset + 2].toInt() and 0xFF,
            )
        }
        val base = slot(3)
        val light = slot(4)
        val dark = slot(1)
        if (base == Color.Black && light == Color.Black && dark == Color.Black) return null
        return DesktopSystemAccentColors(base = base, light = light, dark = dark)
    }

    internal fun resolveWindowsRegistryAccentColors(
        autoColorization: Boolean,
        accentPalette: ByteArray?,
        accentColorAbgr: Int?,
        colorizationColorArgb: Int?,
    ): DesktopSystemAccentColors? {
        val palette = parseWindowsAccentPalette(accentPalette)
        // DWM AccentColor is stored as 0xAABBGGRR.
        val accentColor = accentColorAbgr?.let { abgr ->
            Color(
                red = abgr and 0xFF,
                green = (abgr ushr 8) and 0xFF,
                blue = (abgr ushr 16) and 0xFF,
            )
        }
        // ColorizationColor is stored as 0xAARRGGBB; its high byte is glass opacity, not alpha.
        val colorizationColor = colorizationColorArgb?.let { argb ->
            Color((argb and 0x00FFFFFF) or 0xFF000000.toInt())
        }
        if (autoColorization) {
            // In Automatic mode Windows often leaves DWM\AccentColor on the last manual swatch
            // while updating ColorizationColor (and usually AccentPalette) from the wallpaper.
            if (colorizationColor != null) {
                if (palette != null && isSameColorFamily(palette.base, colorizationColor)) {
                    return palette
                }
                return deriveWindowsAccentShades(colorizationColor)
            }
            return palette ?: accentColor?.let(::deriveWindowsAccentShades)
        }
        if (palette != null && (accentColor == null || isSameColorFamily(palette.base, accentColor))) {
            return palette
        }
        return (accentColor ?: colorizationColor)?.let(::deriveWindowsAccentShades)
    }

    internal fun deriveWindowsAccentShades(base: Color): DesktopSystemAccentColors {
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(base.toArgb(), it) }
        val darkHsl = hsl.copyOf().apply {
            if (this[2] < 0.64f) this[2] = 0.69f
        }
        val lightHsl = hsl.copyOf().apply {
            if (this[2] > 0.46f) this[2] = 0.42f
        }
        return DesktopSystemAccentColors(
            base = base,
            light = Color(ColorUtils.HSLToColor(lightHsl)),
            dark = Color(ColorUtils.HSLToColor(darkHsl)),
        )
    }

    private fun isSameColorFamily(a: Color, b: Color): Boolean {
        val maxChannelDelta = maxOf(
            abs(a.red - b.red),
            abs(a.green - b.green),
            abs(a.blue - b.blue),
        )
        if (maxChannelDelta <= 0.18f) return true
        val hslA = FloatArray(3).also { ColorUtils.colorToHSL(a.toArgb(), it) }
        val hslB = FloatArray(3).also { ColorUtils.colorToHSL(b.toArgb(), it) }
        if (hslA[1] < 0.12f && hslB[1] < 0.12f) return true
        if (hslA[1] < 0.12f || hslB[1] < 0.12f) return false
        val rawHueDiff = abs(hslA[0] - hslB[0])
        val hueDiff = minOf(rawHueDiff, 360f - rawHueDiff)
        return hueDiff <= 25f
    }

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
