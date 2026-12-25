package com.music.bitchord.desktop

import com.music.bitchord.data.model.HomeLayout
import com.music.bitchord.data.model.HomeSectionPref
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.Song
import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Desktop-port of mobile's six Content Preferences options.
 * Shares persistent DesktopPersistence keys with the runtime policies below.
 */
internal object DesktopContentPreferences {
    private val persistence = DesktopPersistence()
    var preferMusicOnly by mutableStateOf(persistence.boolean("content_prefer_music_only", false))
        private set
    var hideRecents by mutableStateOf(persistence.boolean("content_hide_recents", false))
        private set
    var hideHomeVideos by mutableStateOf(persistence.boolean("content_hide_home_videos", false))
        private set
    var hideTopPicks by mutableStateOf(persistence.boolean("content_hide_top_picks", false))
        private set
    var hideHomeMoods by mutableStateOf(persistence.boolean("content_hide_home_moods", false))
        private set
    var homeSpeedDial by mutableStateOf(persistence.boolean("content_home_speed_dial", false))
        private set
    var hideHomeChips by mutableStateOf(persistence.boolean("content_hide_home_chips", false))
        private set
    var showPodcasts by mutableStateOf(persistence.boolean("content_show_podcasts", true))
        private set
    var squareVideos by mutableStateOf(persistence.boolean("content_square_video_thumbnails", false))
        private set
    private val layoutJson = Json { ignoreUnknownKeys = true }
    var homeLayout by mutableStateOf(loadHomeLayout())
        private set

    private fun loadHomeLayout(): HomeLayout {
        val raw = persistence.string(KEY_HOME_LAYOUT, "").trim()
        if (raw.isBlank()) return HomeLayout.Default
        return runCatching { layoutJson.decodeFromString<HomeLayout>(raw) }
            .getOrDefault(HomeLayout.Default)
    }

    fun updatePreferMusicOnly(value: Boolean) { preferMusicOnly = value; persistence.saveBoolean("content_prefer_music_only", value) }
    fun updateHideRecents(value: Boolean) {
        hideRecents = value
        persistence.saveBoolean("content_hide_recents", value)
        syncSectionVisibility(HomeLayout.RECENTS, !value)
    }
    fun updateHideHomeVideos(value: Boolean) { hideHomeVideos = value; persistence.saveBoolean("content_hide_home_videos", value) }
    fun updateHideTopPicks(value: Boolean) {
        hideTopPicks = value
        persistence.saveBoolean("content_hide_top_picks", value)
        syncSectionVisibility(HomeLayout.TOP_PICKS, !value)
    }
    fun updateHideHomeMoods(value: Boolean) {
        hideHomeMoods = value
        persistence.saveBoolean("content_hide_home_moods", value)
        syncSectionVisibility(HomeLayout.FIND_YOUR_MOOD, !value)
    }
    fun updateHomeSpeedDial(value: Boolean) {
        homeSpeedDial = value
        persistence.saveBoolean("content_home_speed_dial", value)
        _homeSpeedDialFlow.value = value
    }
    fun updateHideHomeChips(value: Boolean) {
        hideHomeChips = value
        persistence.saveBoolean("content_hide_home_chips", value)
    }
    fun updateShowPodcasts(value: Boolean) {
        showPodcasts = value
        persistence.saveBoolean("content_show_podcasts", value)
    }
    private val _homeSpeedDialFlow = kotlinx.coroutines.flow.MutableStateFlow(homeSpeedDial)
    val homeSpeedDialFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = _homeSpeedDialFlow
    fun updateSquareVideos(value: Boolean) { squareVideos = value; persistence.saveBoolean("content_square_video_thumbnails", value) }

    fun updateHomeLayout(layout: HomeLayout) {
        homeLayout = layout
        if (layout.isDefault) {
            persistence.saveString(KEY_HOME_LAYOUT, "")
        } else {
            persistence.saveString(KEY_HOME_LAYOUT, layoutJson.encodeToString(layout))
        }
        // Keep legacy quick-toggles aligned when a built-in section's visibility is edited.
        val recentsVisible = layout.isVisible(HomeLayout.RECENTS)
        if (hideRecents != !recentsVisible) {
            hideRecents = !recentsVisible
            persistence.saveBoolean("content_hide_recents", hideRecents)
        }
        val topPicksVisible = layout.isVisible(HomeLayout.TOP_PICKS)
        if (hideTopPicks != !topPicksVisible) {
            hideTopPicks = !topPicksVisible
            persistence.saveBoolean("content_hide_top_picks", hideTopPicks)
        }
        val moodsVisible = layout.isVisible(HomeLayout.FIND_YOUR_MOOD)
        if (hideHomeMoods != !moodsVisible) {
            hideHomeMoods = !moodsVisible
            persistence.saveBoolean("content_hide_home_moods", hideHomeMoods)
        }
    }

    private fun syncSectionVisibility(key: String, visible: Boolean) {
        if (homeLayout.isDefault) return
        val index = homeLayout.sections.indexOfFirst { it.key == key }
        if (index < 0) return
        val updated = homeLayout.sections.toMutableList().apply {
            this[index] = this[index].copy(visible = visible)
        }
        updateHomeLayout(HomeLayout(updated))
    }

    /**
     * Session-scoped videos chosen explicitly (by manual switch or handoff from a peer)
     * so "Prefer music-only version" does not revert them back to audio even if their
     * [Song.queueEntryId] changes during queue sync.
     */
    var manualVideoKeys by mutableStateOf<Set<Any>>(emptySet())
        private set

    fun markManualVideo(song: Song) {
        val keys = buildSet<Any> {
            add(song.videoId)
            song.queueEntryId?.let(::add)
        }
        manualVideoKeys = manualVideoKeys + keys
    }

    fun clearManualVideo(song: Song, alsoRemoveVideoId: String? = null) {
        val keys = buildSet<Any> {
            add(song.videoId)
            song.queueEntryId?.let(::add)
            alsoRemoveVideoId?.let(::add)
        }
        manualVideoKeys = manualVideoKeys - keys
    }

    private const val KEY_HOME_LAYOUT = "home_layout_v1"
}

/**
 * Whether [song] should be automatically converted from video to catalogue audio
 * under "Prefer music-only version".
 *
 * Videos that the listener explicitly chose — either by manually switching to
 * video or by playing directly from Search — are respected instead of forced
 * back to audio.
 */
internal fun shouldAutoPreferMusicAudio(
    song: Song,
    preferMusicOnly: Boolean,
    manualVideoKeys: Set<Any>,
): Boolean {
    if (!preferMusicOnly || !song.isVideo) return false
    if (song.localUri != null || song.localPath != null) return false
    if (song.playbackSourceType == PlaybackSourceType.SEARCH) return false
    if (song.videoId in manualVideoKeys) return false
    val entryId = song.queueEntryId
    if (entryId != null && entryId in manualVideoKeys) return false
    return true
}

internal fun DesktopSettingsRows.contentPreferenceRows(
    onCustomizeHome: (() -> Unit)? = null,
) {
    val prefs = DesktopContentPreferences
    if (onCustomizeHome != null) {
        val title = DesktopStrings["customize_home", "Customize Home"]
        val subtitle = DesktopStrings["customize_home_subtitle", "Reorder or hide sections on the Home feed"]
        row(
            title,
            subtitle,
            "home layout sections order hide top picks recents moods",
            icon = true,
        ) {
            DesktopSettingsRow(
                title,
                subtitle = subtitle,
                icon = DesktopIcons.Navigation.GridView,
                onClick = onCustomizeHome,
            )
        }
    }
    toggle("Prefer music-only version",
        "Playlist and queue videos play as their audio version; manual video switches and Search videos still play as video.",
        prefs.preferMusicOnly, prefs::updatePreferMusicOnly, icon = DesktopIcons.Player.MusicVideo)
    toggle("Hide Recents", null, prefs.hideRecents, prefs::updateHideRecents, icon = DesktopIcons.Settings.VisibilityOff)
    toggle("Hide videos from Home",
        "Video-only shelves are hidden. Search, artists and playlists remain unchanged.",
        prefs.hideHomeVideos, prefs::updateHideHomeVideos, icon = DesktopIcons.Settings.VisibilityOff)
    toggle("Hide Top Picks for You", null, prefs.hideTopPicks, prefs::updateHideTopPicks, icon = DesktopIcons.Status.Sparkles)
    toggle("Speed dial",
        "Show YouTube's Listen again shelf as a compact 3-row horizontal grid on Home.",
        prefs.homeSpeedDial, prefs::updateHomeSpeedDial, icon = DesktopIcons.Navigation.GridView)
    toggle("Hide Category Chips",
        "Hides the mood and activity filter chips across the top of Home.",
        prefs.hideHomeChips, prefs::updateHideHomeChips, icon = DesktopIcons.Settings.VisibilityOff)
    toggle("Show Podcasts",
        "Include podcast shelves and episodes on Home and New feeds.",
        prefs.showPodcasts, prefs::updateShowPodcasts, icon = DesktopIcons.Player.MusicVideo)
    toggle("Hide Find Your Mood", null, prefs.hideHomeMoods, prefs::updateHideHomeMoods, icon = DesktopIcons.Player.Like)
    toggle("Square video thumbnails",
        "Display music videos with square covers wherever thumbnail layout supports it.",
        prefs.squareVideos, prefs::updateSquareVideos, icon = DesktopIcons.Navigation.GridView)
}
