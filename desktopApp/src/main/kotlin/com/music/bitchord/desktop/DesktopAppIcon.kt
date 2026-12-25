package com.music.bitchord.desktop

import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.app_icon_dark
import bitchord.desktopapp.generated.resources.app_icon_default
import bitchord.desktopapp.generated.resources.app_icon_echo_dark
import bitchord.desktopapp.generated.resources.app_icon_glass_clear
import bitchord.desktopapp.generated.resources.app_icon_glass_clear_dark
import bitchord.desktopapp.generated.resources.app_icon_glass_dark
import bitchord.desktopapp.generated.resources.app_icon_glass_red
import bitchord.desktopapp.generated.resources.app_icon_light_source
import bitchord.desktopapp.generated.resources.app_icon_monochrome
import bitchord.desktopapp.generated.resources.app_icon_neon_cyan
import bitchord.desktopapp.generated.resources.app_icon_neon_default
import bitchord.desktopapp.generated.resources.app_icon_neon_silver
import bitchord.desktopapp.generated.resources.app_icon_neon_violet
import java.util.prefs.Preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.DrawableResource

/** Independent of the app theme: a light window can still use any app icon variant. */
internal enum class DesktopAppIcon(
    val resource: DrawableResource,
    val svgPath: String,
    val labelKey: String,
    val defaultLabel: String,
) {
    DARK(Res.drawable.app_icon_dark, "drawable/app_icon_dark.svg", "d_app_icon_dark", "Dark"),
    LIGHT(Res.drawable.app_icon_light_source, "drawable/app_icon_light_source.svg", "d_app_icon_light", "Light"),
    DEFAULT(Res.drawable.app_icon_default, "drawable/app_icon_default.svg", "d_app_icon_default", "Default"),
    MONOCHROME(Res.drawable.app_icon_monochrome, "drawable/app_icon_monochrome.svg", "d_app_icon_monochrome", "Monochrome"),
    GLASS_RED(Res.drawable.app_icon_glass_red, "drawable/app_icon_glass_red.svg", "d_app_icon_glass_red", "Glass Red"),
    GLASS_DARK(Res.drawable.app_icon_glass_dark, "drawable/app_icon_glass_dark.svg", "d_app_icon_glass_dark", "Glass Dark"),
    GLASS_CLEAR(Res.drawable.app_icon_glass_clear, "drawable/app_icon_glass_clear.svg", "d_app_icon_glass_clear", "Glass Clear"),
    GLASS_CLEAR_DARK(Res.drawable.app_icon_glass_clear_dark, "drawable/app_icon_glass_clear_dark.svg", "d_app_icon_glass_clear_dark", "Glass Clear Dark"),
    NEON_DEFAULT(Res.drawable.app_icon_neon_default, "drawable/app_icon_neon_default.svg", "d_app_icon_neon_default", "Neon Default"),
    NEON_SILVER(Res.drawable.app_icon_neon_silver, "drawable/app_icon_neon_silver.svg", "d_app_icon_neon_silver", "Neon Silver"),
    NEON_CYAN(Res.drawable.app_icon_neon_cyan, "drawable/app_icon_neon_cyan.svg", "d_app_icon_neon_cyan", "Neon Cyan"),
    NEON_VIOLET(Res.drawable.app_icon_neon_violet, "drawable/app_icon_neon_violet.svg", "d_app_icon_neon_violet", "Neon Violet"),
    ECHO_DARK(Res.drawable.app_icon_echo_dark, "drawable/app_icon_echo_dark.svg", "d_app_icon_echo_dark", "Echo Dark"),
    ;

    val slug: String
        get() = name.lowercase().replace('_', '-')
}

internal object DesktopAppIconSettings {
    internal const val KEY = "desktop_app_icon"
    private val persistence = DesktopPersistence()
    private val _selected = MutableStateFlow(read(persistence.preferences))
    val selected: StateFlow<DesktopAppIcon> = _selected

    fun select(icon: DesktopAppIcon) {
        if (_selected.value == icon) return
        persistence.saveString(KEY, icon.name)
        _selected.value = icon
    }

    internal fun read(preferences: Preferences): DesktopAppIcon =
        DesktopAppIcon.entries.firstOrNull { it.name == DesktopPreferenceChunks.read(preferences, KEY) }
            ?: DesktopAppIcon.DARK
}
