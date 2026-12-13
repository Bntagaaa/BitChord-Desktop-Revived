package com.music.bitchord.desktop

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.HomeLayout
import com.music.bitchord.data.model.HomeSectionPref
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.TrackMatcher
import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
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
    val key: Any = song.queueEntryId ?: song.videoId
    return key !in manualVideoKeys
}

internal const val ADDON_MUSIC_ONLY_PREFERENCE_WINDOW_MS = 400L

internal fun Song.asMusicOnlyOf(video: Song): Song = copy(
    isVideoOrigin = false,
    thumbnailUrl = thumbnailUrl ?: video.thumbnailUrl,
    durationText = durationText ?: video.durationText,
    artistId = artistId ?: video.artistId,
    artists = artists.ifEmpty { video.artists },
    albumId = albumId ?: video.albumId,
    albumName = albumName ?: video.albumName,
    isExplicit = isExplicit ?: video.isExplicit,
    setVideoId = setVideoId ?: video.setVideoId,
    feedbackToken = feedbackToken ?: video.feedbackToken,
    queueTier = video.queueTier,
    queueEntryId = video.queueEntryId,
    radioName = video.radioName,
    playbackSource = video.playbackSource,
    playbackSourceType = video.playbackSourceType,
    playbackSourceId = video.playbackSourceId,
)

internal suspend fun resolveAudioTrackForVideo(
    video: Song,
    hasAddons: Boolean = DesktopSourceRegistry.activeAddonConfigs().isNotEmpty(),
    addonLookup: suspend (TrackMatcher.Target) -> Song? = { target ->
        DesktopSourceRegistry.addonAudioFor(target, targetSong = video)
    },
    youtubeLookup: suspend (Song) -> Song? = { song ->
        runCatching { YtMusicRepository.resolveAudio(song) }.getOrNull()
    },
    rememberAddonMatch: (String, Song) -> Unit = YtMusicRepository::rememberAudioVersion,
    cachedAudio: (String) -> Song? = YtMusicRepository::cachedAudioVersion,
): Song? {
    if (!video.isVideo) return null
    cachedAudio(video.videoId)?.takeIf { !it.isVideo && it.videoId != video.videoId }?.let { return it }
    if (!hasAddons) {
        return youtubeLookup(video)?.takeIf { !it.isVideo && it.videoId != video.videoId }
    }
    return coroutineScope {
        val target = TrackMatcher.targetOf(video)
        val addon = async(Dispatchers.IO) { runCatching { addonLookup(target) }.getOrNull() }
        val youtube = async(Dispatchers.IO) { runCatching { youtubeLookup(video) }.getOrNull() }
        val addonFirst = select<Boolean> {
            addon.onAwait { true }
            youtube.onAwait { false }
        }
        if (addonFirst) {
            val found = addon.await()?.takeIf { !it.isVideo && it.videoId != video.videoId }
            if (found != null) {
                youtube.cancel()
                rememberAddonMatch(video.videoId, found)
                return@coroutineScope found
            }
            return@coroutineScope youtube.await()?.takeIf { !it.isVideo && it.videoId != video.videoId }
        }
        val fromYouTube = youtube.await()?.takeIf { !it.isVideo && it.videoId != video.videoId }
        if (fromYouTube == null) {
            val found = addon.await()?.takeIf { !it.isVideo && it.videoId != video.videoId }
            if (found != null) rememberAddonMatch(video.videoId, found)
            return@coroutineScope found
        }
        val nearby = withTimeoutOrNull(ADDON_MUSIC_ONLY_PREFERENCE_WINDOW_MS) {
            addon.await()?.takeIf { !it.isVideo && it.videoId != video.videoId }
        }
        addon.cancel()
        if (nearby != null) {
            rememberAddonMatch(video.videoId, nearby)
            nearby
        } else {
            fromYouTube
        }
    }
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
    toggle("Replace music videos with tracks",
        "Play the audio track instead of the video. Installed addons are tried first, then the YouTube Music audio version; falls back to the video if none matches.",
        prefs.preferMusicOnly, prefs::updatePreferMusicOnly, icon = DesktopIcons.Player.MusicVideo)
    toggle("Hide Recents", null, prefs.hideRecents, prefs::updateHideRecents, icon = DesktopIcons.Settings.VisibilityOff)
    toggle("Hide videos from Home",
        "Video-only shelves are hidden. Search, artists and playlists remain unchanged.",
        prefs.hideHomeVideos, prefs::updateHideHomeVideos, icon = DesktopIcons.Settings.VisibilityOff)
    toggle("Hide Top Picks for You", null, prefs.hideTopPicks, prefs::updateHideTopPicks, icon = DesktopIcons.Status.Sparkles)
    toggle("Hide Find Your Mood", null, prefs.hideHomeMoods, prefs::updateHideHomeMoods, icon = DesktopIcons.Player.Like)
    toggle("Square video thumbnails",
        "Display music videos with square covers wherever thumbnail layout supports it.",
        prefs.squareVideos, prefs::updateSquareVideos, icon = DesktopIcons.Navigation.GridView)
}
