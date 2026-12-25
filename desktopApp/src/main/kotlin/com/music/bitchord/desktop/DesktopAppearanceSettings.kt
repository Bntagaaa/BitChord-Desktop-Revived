package com.music.bitchord.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Each area has a separate persisted preference. Existing installations keep their previous
 * appearance because all six areas start enabled; Reduce dynamic blur remains authoritative.
 */
internal enum class DesktopBlurArea(val title: String, val description: String, val preferenceKey: String) {
    SIDE_PANELS(
        "Lyrics, Queue & Details panels",
        "The floating Lyrics, Queue and Details panels",
        "blur_side_panels",
    ),
    QUICK_SEARCH(
        "Quick Search",
        "The Ctrl+K search popup",
        "blur_quick_search",
    ),
    SEARCH_PAGE(
        "Search",
        "The search field, suggestions and Explore landing",
        "blur_search_page",
    ),
    FLOATING_PLAYER(
        "Floating player",
        "The bottom music player and compact navigation",
        "blur_floating_player",
    ),
    MENUS_POPUPS(
        "Menus & popups",
        "Profile selector, sign-in prompts and dropdown menus",
        "blur_menus_popups",
    ),
    APP_CHROME(
        "Top bar & navigation",
        "The in-app toolbar and navigation glass, not the native title bar",
        "blur_app_chrome",
    ),
}

internal enum class DesktopPerformanceProfile(val label: String, val description: String) {
    FULL("Full", "Full visual richness and frosted glass effects across all surfaces"),
    BALANCED("Balanced", "Balanced aesthetic with optimized blur effects"),
    PERFORMANCE("Performance", "Maximum rendering responsiveness with minimal blur"),
    AUTO("Auto", "Automatically select based on system CPU and memory capabilities"),
    ;

    fun resolved(): DesktopPerformanceProfile = when (this) {
        AUTO -> detectHardwareProfile()
        else -> this
    }
}

internal fun detectHardwareProfile(): DesktopPerformanceProfile {
    return runCatching {
        val cores = Runtime.getRuntime().availableProcessors()
        val maxMemoryMb = Runtime.getRuntime().maxMemory() / (1024 * 1024)
        when {
            cores <= 1 || maxMemoryMb < 512 -> DesktopPerformanceProfile.PERFORMANCE
            cores in 2..4 -> DesktopPerformanceProfile.BALANCED
            else -> DesktopPerformanceProfile.FULL
        }
    }.getOrDefault(DesktopPerformanceProfile.BALANCED)
}

/**
 * Master override invariant: Whenever reduceDynamicBlur is true, ALL dynamic blur effects
 * MUST be disabled regardless of performance profile, per-area preferences, or component.
 */
internal fun effectiveDesktopBlur(
    reduceDynamicBlur: Boolean,
    selected: Boolean = true,
    profile: DesktopPerformanceProfile = DesktopPerformanceProfile.FULL,
    powerSavingActive: Boolean = false,
): Boolean {
    // The UI now exposes one global setting: old per-area preferences and graphics profiles
    // must not silently disable blur after those controls have been removed.
    // OS power saving always forces reduced blur regardless of the Reduce Blur toggle.
    return !reduceDynamicBlur && !powerSavingActive
}

internal fun resolveInitialLiquidGlass(prefs: DesktopPersistence): Boolean {
    if (!prefs.boolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS_MIGRATED_1_10_5, false)) {
        prefs.saveBoolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS, false)
        prefs.saveBoolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS_MIGRATED_1_10_5, true)
        return false
    }
    return prefs.boolean(DesktopAppearanceSettings.KEY_LIQUID_GLASS, false)
}

internal fun resolveInitialSidebarGlow(prefs: DesktopPersistence): Boolean {
    if (!prefs.boolean(DesktopAppearanceSettings.KEY_SIDEBAR_GLOW_MIGRATED_1_10_5, false)) {
        val blurWasDisabled = prefs.boolean(DesktopAppearanceSettings.KEY_REDUCE_DYNAMIC_BLUR, false)
        val defaultSidebarGlow = !blurWasDisabled
        prefs.saveBoolean(DesktopAppearanceSettings.KEY_SIDEBAR_GLOW, defaultSidebarGlow)
        prefs.saveBoolean(DesktopAppearanceSettings.KEY_SIDEBAR_GLOW_MIGRATED_1_10_5, true)
        return defaultSidebarGlow
    }
    return prefs.boolean(DesktopAppearanceSettings.KEY_SIDEBAR_GLOW, true)
}

/**
 * The toggles read far from the Settings sheet that sets them.
 *
 * Mirrors Android's `AppSettings` for these few: a composable deep in the player or the lyrics
 * pane can collect one without it being threaded down through every caller.
 */
internal object DesktopAppearanceSettings {

    private fun flag(key: String, default: Boolean) =
        MutableStateFlow(DesktopPersistence().boolean(key, default))

    private val _reduceAnimation = flag(KEY_REDUCE_ANIMATION, false)
    private val _animateLyricsWhileUnfocused = flag(KEY_ANIMATE_LYRICS_WHILE_UNFOCUSED, false)
    private val _reduceDynamicBlur = flag(KEY_REDUCE_DYNAMIC_BLUR, false)
    private val _disableBlendEffects = flag(KEY_DISABLE_BLEND_EFFECTS, false)
    private val _liquidGlass = MutableStateFlow(resolveInitialLiquidGlass(DesktopPersistence()))
    private val _sidebarGlow = MutableStateFlow(resolveInitialSidebarGlow(DesktopPersistence()))
    private val _useOldFullscreenControls = flag(KEY_USE_OLD_FULLSCREEN_CONTROLS, false)
    private val _blurPreferences = DesktopBlurArea.entries.associateWith { flag(it.preferenceKey, true) }
    private val _performanceProfile = MutableStateFlow(
        runCatching {
            DesktopPerformanceProfile.valueOf(DesktopPersistence().string(KEY_PERFORMANCE_PROFILE, "AUTO"))
        }.getOrDefault(DesktopPerformanceProfile.AUTO),
    )
    // Mica-style navigation is lightweight wallpaper tinting, independent of blur.
    private val _micaSidebar = flag(KEY_MICA_SIDEBAR, DesktopSidebarMica.isSupported)
    private val _hideVolumeBar = flag(KEY_HIDE_VOLUME_BAR, false)
    private val _showQueueHistory = flag(KEY_SHOW_QUEUE_HISTORY, true)
    private val _hideSongStatus = flag(KEY_HIDE_SONG_STATUS, false)
    private val _showListenTogetherButton = flag(KEY_SHOW_LISTEN_TOGETHER_BUTTON, true)
    private val _disableArtistVideo = flag(KEY_DISABLE_ARTIST_VIDEO, false)
    private val _fullBleedDetailArtwork = flag(KEY_FULL_BLEED_DETAIL_ARTWORK, false)
    private val _glassPerformance = flag(KEY_GLASS_PERFORMANCE, false)
    private val _hideLyricsPreview = flag(KEY_HIDE_LYRICS_PREVIEW, false)
    private val _showTotalDuration = flag(KEY_SHOW_TOTAL_DURATION, false)
    private val _disableSpotifyCanvas = flag(KEY_DISABLE_SPOTIFY_CANVAS, false)
    private val _useSystemTitleBar = flag(KEY_USE_SYSTEM_TITLE_BAR, false)
    // New floating bottom player is the default. The original top player is opt-in.
    private val _enableOldTopMusicPlayerStyle = flag(KEY_ENABLE_OLD_TOP_MUSIC_PLAYER_STYLE, false)
    // v1.8 Explore cards remain the default; the classic v1.7 sleeve can be opted into.
    private val _useOldExploreCards = flag(KEY_USE_OLD_EXPLORE_CARDS, false)

    /** Freezes the main player's gradient instead of drifting. */
    val reduceAnimation: StateFlow<Boolean> = _reduceAnimation

    /** Keep synced lyrics moving on a visible, unfocused desktop window when enabled. */
    val animateLyricsWhileUnfocused: StateFlow<Boolean> = _animateLyricsWhileUnfocused

    /** Swaps frosted glass for solid fills across the app. */
    val reduceDynamicBlur: StateFlow<Boolean> = _reduceDynamicBlur

    /** Shows player icons, text and dark menus in plain white instead of tinting them with the artwork. */
    val disableBlendEffects: StateFlow<Boolean> = _disableBlendEffects

    /** Uses refractive Liquid Glass shaders for floating surfaces. */
    val liquidGlass: StateFlow<Boolean> = _liquidGlass

    /** Enables subtle ambient color bleed along the sidebar. */
    val sidebarGlow: StateFlow<Boolean> = _sidebarGlow

    /** Restores the previous corner button layout in the fullscreen player. */
    val useOldFullscreenControls: StateFlow<Boolean> = _useOldFullscreenControls

    /** Performance profile for graphics rendering. */
    val performanceProfile: StateFlow<DesktopPerformanceProfile> = _performanceProfile

    /** Individual preferences, observed live by the components that draw the glass. */
    fun blurPreference(area: DesktopBlurArea): StateFlow<Boolean> = requireNotNull(_blurPreferences[area])

    /** True when blur is effectively reduced either by the user toggle or OS power saving. */
    @Composable
    fun isBlurReduced(): Boolean {
        val reduced by reduceDynamicBlur.collectAsState()
        val powerSaving by DesktopPowerSaving.active.collectAsState()
        return reduced || powerSaving
    }

    /** Includes the master override and OS power saving, so no caller can ignore either. */
    @Composable
    fun blurEnabled(area: DesktopBlurArea): Boolean {
        val reduced by reduceDynamicBlur.collectAsState()
        val powerSaving by DesktopPowerSaving.active.collectAsState()
        val selected by blurPreference(area).collectAsState()
        val profile by performanceProfile.collectAsState()
        return effectiveDesktopBlur(reduced, selected, profile, powerSaving)
    }

    /** Windows 11 wallpaper-tinted, opaque navigation material. */
    val micaSidebar: StateFlow<Boolean> = _micaSidebar

    /** Removes the volume slider from the main player. */
    val hideVolumeBar: StateFlow<Boolean> = _hideVolumeBar

    /** Shows up to 25 previously played songs above Now Playing in the queue. */
    val showQueueHistory: StateFlow<Boolean> = _showQueueHistory

    val hideSongStatus: StateFlow<Boolean> = _hideSongStatus
    val showListenTogetherButton: StateFlow<Boolean> = _showListenTogetherButton
    val disableArtistVideo: StateFlow<Boolean> = _disableArtistVideo
    val fullBleedDetailArtwork: StateFlow<Boolean> = _fullBleedDetailArtwork
    val glassPerformance: StateFlow<Boolean> = _glassPerformance

    /** Hides the lyrics preview strip on the main player screen. */
    val hideLyricsPreview: StateFlow<Boolean> = _hideLyricsPreview

    /** Shows total track duration instead of remaining time on the player scrubber. */
    val showTotalDuration: StateFlow<Boolean> = _showTotalDuration

    /** Disables Spotify Canvas lookups and playback across the player and details panel. */
    val disableSpotifyCanvas: StateFlow<Boolean> = _disableSpotifyCanvas

    /** Uses the OS system title bar instead of the integrated window controls. */
    val useSystemTitleBar: StateFlow<Boolean> = _useSystemTitleBar

    /** Restores the original desktop top player instead of the floating bottom dock. */
    val enableOldTopMusicPlayerStyle: StateFlow<Boolean> = _enableOldTopMusicPlayerStyle

    /** Switches Explore category artwork between current and classic v1.7 cards. */
    val useOldExploreCards: StateFlow<Boolean> = _useOldExploreCards

    /** Whether the lyrics pane carries its own log console. */

    fun setReduceAnimation(value: Boolean) = write(KEY_REDUCE_ANIMATION, value, _reduceAnimation)

    fun setAnimateLyricsWhileUnfocused(value: Boolean) =
        write(KEY_ANIMATE_LYRICS_WHILE_UNFOCUSED, value, _animateLyricsWhileUnfocused)

    fun setReduceDynamicBlur(value: Boolean) = write(KEY_REDUCE_DYNAMIC_BLUR, value, _reduceDynamicBlur)

    fun setDisableBlendEffects(value: Boolean) = write(KEY_DISABLE_BLEND_EFFECTS, value, _disableBlendEffects)

    fun setLiquidGlass(value: Boolean) = write(KEY_LIQUID_GLASS, value, _liquidGlass)

    fun setSidebarGlow(value: Boolean) = write(KEY_SIDEBAR_GLOW, value, _sidebarGlow)

    fun setUseOldFullscreenControls(value: Boolean) =
        write(KEY_USE_OLD_FULLSCREEN_CONTROLS, value, _useOldFullscreenControls)

    fun setPerformanceProfile(profile: DesktopPerformanceProfile) {
        DesktopPersistence().saveString(KEY_PERFORMANCE_PROFILE, profile.name)
        _performanceProfile.value = profile
    }

    fun setBlurPreference(area: DesktopBlurArea, enabled: Boolean) =
        write(area.preferenceKey, enabled, requireNotNull(_blurPreferences[area]))

    fun setMicaSidebar(value: Boolean) = write(KEY_MICA_SIDEBAR, value, _micaSidebar)

    fun setHideVolumeBar(value: Boolean) = write(KEY_HIDE_VOLUME_BAR, value, _hideVolumeBar)

    fun setShowQueueHistory(value: Boolean) = write(KEY_SHOW_QUEUE_HISTORY, value, _showQueueHistory)
    fun setHideSongStatus(value: Boolean) = write(KEY_HIDE_SONG_STATUS, value, _hideSongStatus)
    fun setShowListenTogetherButton(value: Boolean) = write(KEY_SHOW_LISTEN_TOGETHER_BUTTON, value, _showListenTogetherButton)
    fun setDisableArtistVideo(value: Boolean) = write(KEY_DISABLE_ARTIST_VIDEO, value, _disableArtistVideo)
    fun setFullBleedDetailArtwork(value: Boolean) = write(KEY_FULL_BLEED_DETAIL_ARTWORK, value, _fullBleedDetailArtwork)
    fun setGlassPerformance(value: Boolean) = write(KEY_GLASS_PERFORMANCE, value, _glassPerformance)

    fun setHideLyricsPreview(value: Boolean) = write(KEY_HIDE_LYRICS_PREVIEW, value, _hideLyricsPreview)

    fun setShowTotalDuration(value: Boolean) = write(KEY_SHOW_TOTAL_DURATION, value, _showTotalDuration)

    fun setDisableSpotifyCanvas(value: Boolean) = write(KEY_DISABLE_SPOTIFY_CANVAS, value, _disableSpotifyCanvas)

    fun setUseSystemTitleBar(value: Boolean) = write(KEY_USE_SYSTEM_TITLE_BAR, value, _useSystemTitleBar)

    fun setEnableOldTopMusicPlayerStyle(value: Boolean) =
        write(KEY_ENABLE_OLD_TOP_MUSIC_PLAYER_STYLE, value, _enableOldTopMusicPlayerStyle)

    fun setUseOldExploreCards(value: Boolean) =
        write(KEY_USE_OLD_EXPLORE_CARDS, value, _useOldExploreCards)


    private fun write(key: String, value: Boolean, into: MutableStateFlow<Boolean>) {
        DesktopPersistence().saveBoolean(key, value)
        into.value = value
    }

    internal const val KEY_REDUCE_ANIMATION = "reduce_animation"
    internal const val KEY_ANIMATE_LYRICS_WHILE_UNFOCUSED = "animate_lyrics_while_unfocused"
    internal const val KEY_REDUCE_DYNAMIC_BLUR = "reduce_dynamic_blur"
    internal const val KEY_DISABLE_BLEND_EFFECTS = "disable_blend_effects"
    internal const val KEY_LIQUID_GLASS = "liquid_glass"
    internal const val KEY_LIQUID_GLASS_MIGRATED_1_10_5 = "liquid_glass_migrated_1_10_5"
    internal const val KEY_SIDEBAR_GLOW = "sidebar_glow"
    internal const val KEY_SIDEBAR_GLOW_MIGRATED_1_10_5 = "sidebar_glow_migrated_1_10_5"
    internal const val KEY_USE_OLD_FULLSCREEN_CONTROLS = "use_old_fullscreen_controls"
    internal const val KEY_PERFORMANCE_PROFILE = "performance_profile"
    internal const val KEY_MICA_SIDEBAR = "mica_sidebar"
    internal const val KEY_HIDE_VOLUME_BAR = "hide_volume_bar"
    internal const val KEY_SHOW_QUEUE_HISTORY = "show_queue_history"
    internal const val KEY_HIDE_SONG_STATUS = "hide_song_status"
    internal const val KEY_SHOW_LISTEN_TOGETHER_BUTTON = "show_listen_together_button"
    internal const val KEY_DISABLE_ARTIST_VIDEO = "disable_artist_video"
    internal const val KEY_FULL_BLEED_DETAIL_ARTWORK = "full_bleed_detail_artwork"
    internal const val KEY_GLASS_PERFORMANCE = "glass_performance"
    internal const val KEY_HIDE_LYRICS_PREVIEW = "hide_lyrics_preview"
    internal const val KEY_SHOW_TOTAL_DURATION = "show_total_duration"
    internal const val KEY_DISABLE_SPOTIFY_CANVAS = "disable_spotify_canvas"
    internal const val KEY_USE_SYSTEM_TITLE_BAR = "use_system_title_bar"
    internal const val KEY_ENABLE_OLD_TOP_MUSIC_PLAYER_STYLE = "enable_old_top_music_player_style"
    internal const val KEY_USE_OLD_EXPLORE_CARDS = "use_old_explore_cards"
}
